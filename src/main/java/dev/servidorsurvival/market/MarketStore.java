package dev.servidorsurvival.market;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.economy.Wallet;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Regras do mercado. Cada método roda dentro de uma transação do chamador. */
public final class MarketStore {
	public static final int PAGE_SIZE = 7;

	private static final String SELECT = """
			SELECT l.id, l.seller, p.name, l.item_id, l.item_count, l.item_data, l.price, l.wanted_item_id, l.wanted_count, l.expires_at
			FROM market_listings l JOIN players p ON p.uuid = l.seller
			""";

	/** Taxa de um vendedor, em centésimos de 1%. */
	@FunctionalInterface
	public interface FeeLookup {
		int basisPoints(UUID seller) throws SQLException;
	}

	private MarketStore() {
	}

	public static long sell(Connection connection, UUID seller, StoredItem item, long price, int maxListings, Instant now, Instant expiresAt) throws SQLException {
		return insert(connection, seller, item, price, null, 0, maxListings, now, expiresAt);
	}

	public static long offerTrade(Connection connection, UUID seller, StoredItem item, String wantedItemId, int wantedCount, int maxListings,
			Instant now, Instant expiresAt) throws SQLException {
		return insert(connection, seller, item, 0, wantedItemId, wantedCount, maxListings, now, expiresAt);
	}

	/** Cobra o comprador, paga o vendedor já sem a taxa e põe o item nas entregas do comprador. */
	public static Listing buy(Connection connection, UUID buyer, long listingId, FeeLookup fee, Instant now) throws SQLException {
		Listing listing = close(connection, buyer, listingId, now);

		if (listing.isTrade()) {
			throw new Refusal("listing_is_trade");
		}

		Wallet.debit(connection, buyer, listing.price(), "market_buy:" + listingId, now);
		Wallet.credit(connection, listing.seller(), afterFee(listing.price(), fee.basisPoints(listing.seller())), "market_sell:" + listingId, now);
		Mailbox.add(connection, buyer, listing.item(), "market_buy", now);
		return listing;
	}

	/** {@code payment} já saiu do inventário do comprador; se a troca falhar, quem chama devolve. */
	public static Listing trade(Connection connection, UUID buyer, long listingId, StoredItem payment, Instant now) throws SQLException {
		Listing listing = close(connection, buyer, listingId, now);

		if (!listing.isTrade() || !listing.wantedItemId().equals(payment.itemId()) || listing.wantedCount() != payment.count()) {
			throw new Refusal("listing_changed");
		}

		Mailbox.add(connection, buyer, listing.item(), "market_trade", now);
		Mailbox.add(connection, listing.seller(), payment, "market_trade", now);
		return listing;
	}

	public static Listing cancel(Connection connection, UUID seller, long listingId, Instant now) throws SQLException {
		Listing listing = active(connection, listingId, now);

		if (!listing.seller().equals(seller)) {
			throw new Refusal("not_your_listing");
		}

		setStatus(connection, listingId, "CANCELLED", null, now);
		Mailbox.add(connection, seller, listing.item(), "market_cancelled", now);
		return listing;
	}

	/** Devolve os itens dos anúncios vencidos e informa os donos. */
	public static List<UUID> expire(Connection connection, Instant now) throws SQLException {
		List<Listing> expired = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE l.status = 'ACTIVE' AND l.expires_at <= ? LIMIT 200")) {
			statement.setLong(1, now.toEpochMilli());
			readAll(statement, expired);
		}

		for (Listing listing : expired) {
			setStatus(connection, listing.id(), "EXPIRED", null, now);
			Mailbox.add(connection, listing.seller(), listing.item(), "market_expired", now);
		}

		return expired.stream().map(Listing::seller).distinct().toList();
	}

	/** {@code itemIds} vazio traz tudo; {@code seller} nulo traz todos os vendedores. */
	public static ListingPage search(Connection connection, List<String> itemIds, UUID seller, MarketSort sort, int page, Instant now) throws SQLException {
		StringBuilder where = new StringBuilder("WHERE l.status = 'ACTIVE' AND l.expires_at > ?");

		if (!itemIds.isEmpty()) {
			where.append(" AND l.item_id IN (").append(String.join(", ", Collections.nCopies(itemIds.size(), "?"))).append(')');
		}

		if (seller != null) {
			where.append(" AND l.seller = ?");
		}

		int total;

		try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM market_listings l " + where)) {
			bindFilter(statement, itemIds, seller, now);

			try (ResultSet result = statement.executeQuery()) {
				total = result.getInt(1);
			}
		}

		int pageCount = Math.max(1, Math.ceilDiv(total, PAGE_SIZE));
		int validPage = Math.clamp(page, 0, pageCount - 1);
		List<Listing> listings = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(SELECT + where + " ORDER BY " + sort.orderBy + " LIMIT ? OFFSET ?")) {
			int next = bindFilter(statement, itemIds, seller, now);
			statement.setInt(next, PAGE_SIZE);
			statement.setInt(next + 1, validPage * PAGE_SIZE);
			readAll(statement, listings);
		}

		return new ListingPage(listings, validPage, pageCount);
	}

	public static List<Listing> newest(Connection connection, int limit, Instant now) throws SQLException {
		List<Listing> listings = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE l.status = 'ACTIVE' AND l.expires_at > ? ORDER BY l.id DESC LIMIT ?")) {
			statement.setLong(1, now.toEpochMilli());
			statement.setInt(2, limit);
			readAll(statement, listings);
		}

		return listings;
	}

	public static Listing active(Connection connection, long listingId, Instant now) throws SQLException {
		List<Listing> found = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE l.id = ? AND l.status = 'ACTIVE' AND l.expires_at > ?")) {
			statement.setLong(1, listingId);
			statement.setLong(2, now.toEpochMilli());
			readAll(statement, found);
		}

		if (found.isEmpty()) {
			throw new Refusal("listing_gone");
		}

		return found.getFirst();
	}

	// A taxa arredonda para cima, senão vender em lotes de poucas moedas escaparia dela.
	public static long afterFee(long price, int feeBasisPoints) {
		return price - Math.ceilDiv(price * feeBasisPoints, 10_000L);
	}

	private static Listing close(Connection connection, UUID buyer, long listingId, Instant now) throws SQLException {
		Listing listing = active(connection, listingId, now);

		if (listing.seller().equals(buyer)) {
			throw new Refusal("own_listing");
		}

		setStatus(connection, listingId, "SOLD", buyer, now);
		return listing;
	}

	private static long insert(Connection connection, UUID seller, StoredItem item, long price, String wantedItemId, int wantedCount, int maxListings,
			Instant now, Instant expiresAt) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM market_listings WHERE seller = ? AND status = 'ACTIVE'")) {
			statement.setString(1, seller.toString());

			try (ResultSet result = statement.executeQuery()) {
				if (result.getInt(1) >= maxListings) {
					throw new Refusal("too_many_listings", maxListings);
				}
			}
		}

		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO market_listings (seller, item_id, item_count, item_data, price, wanted_item_id, wanted_count, created_at, expires_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
				""")) {
			statement.setString(1, seller.toString());
			statement.setString(2, item.itemId());
			statement.setInt(3, item.count());
			statement.setBytes(4, item.data());

			if (wantedItemId == null) {
				statement.setLong(5, price);
				statement.setNull(6, Types.VARCHAR);
				statement.setNull(7, Types.INTEGER);
			} else {
				statement.setNull(5, Types.INTEGER);
				statement.setString(6, wantedItemId);
				statement.setInt(7, wantedCount);
			}

			statement.setLong(8, now.toEpochMilli());
			statement.setLong(9, expiresAt.toEpochMilli());

			try (ResultSet result = statement.executeQuery()) {
				return result.getLong(1);
			}
		}
	}

	private static void setStatus(Connection connection, long listingId, String status, UUID buyer, Instant now) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("UPDATE market_listings SET status = ?, buyer = ?, closed_at = ? WHERE id = ?")) {
			statement.setString(1, status);
			statement.setString(2, buyer == null ? null : buyer.toString());
			statement.setLong(3, now.toEpochMilli());
			statement.setLong(4, listingId);
			statement.executeUpdate();
		}
	}

	private static int bindFilter(PreparedStatement statement, List<String> itemIds, UUID seller, Instant now) throws SQLException {
		int index = 1;
		statement.setLong(index++, now.toEpochMilli());

		for (String itemId : itemIds) {
			statement.setString(index++, itemId);
		}

		if (seller != null) {
			statement.setString(index++, seller.toString());
		}

		return index;
	}

	private static void readAll(PreparedStatement statement, List<Listing> target) throws SQLException {
		try (ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				target.add(new Listing(
						result.getLong(1),
						UUID.fromString(result.getString(2)),
						result.getString(3),
						new StoredItem(result.getString(4), result.getInt(5), result.getBytes(6)),
						result.getLong(7),
						result.getString(8),
						result.getInt(9),
						result.getLong(10)));
			}
		}
	}
}
