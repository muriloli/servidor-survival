package dev.servidorsurvival.contract;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.config.ContractRules;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.economy.Wallet;
import dev.servidorsurvival.market.Mailbox;
import dev.servidorsurvival.market.MarketStore;
import dev.servidorsurvival.market.StoredItem;
import dev.servidorsurvival.player.PlayerProfile;
import dev.servidorsurvival.player.PlayerRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Regras dos contratos. O pagamento sai do autor ao publicar e só volta se o contrato for cancelado ou vencer. */
public final class ContractStore {
	public static final int PAGE_SIZE = 6;

	private static final String SELECT = """
			SELECT c.id, c.author, p.name, c.item_id, c.item_count, c.reward, c.expires_at
			FROM contracts c JOIN players p ON p.uuid = c.author
			""";

	public record Page(List<Contract> contracts, int page, int pageCount) {
	}

	private ContractStore() {
	}

	public static long create(Connection connection, ContractRules rules, UUID author, String itemId, int count, long reward, Instant now) throws SQLException {
		requireLevel(connection, rules, author);

		if (count(connection, "WHERE c.status = 'ACTIVE' AND c.author = ?", author.toString()) >= rules.maxPerPlayer()) {
			throw new Refusal("too_many_contracts", rules.maxPerPlayer());
		}

		long id;

		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO contracts (author, item_id, item_count, reward, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?) RETURNING id
				""")) {
			bind(statement, author.toString(), itemId, count, reward, now.toEpochMilli(), now.plus(Duration.ofHours(rules.hours())).toEpochMilli());

			try (ResultSet result = statement.executeQuery()) {
				id = result.getLong(1);
			}
		}

		Wallet.debit(connection, author, reward, "contract_hold:" + id, now);
		return id;
	}

	/** {@code items} já saíram do inventário de quem cumpre; se falhar, quem chama devolve. */
	public static Contract fulfill(Connection connection, GameConfig config, UUID worker, long id, List<StoredItem> items, Instant now) throws SQLException {
		PlayerProfile profile = requireLevel(connection, config.contracts(), worker);
		Contract contract = active(connection, id, now);

		if (contract.author().equals(worker)) {
			throw new Refusal("own_contract");
		}

		if (items.stream().mapToInt(StoredItem::count).sum() != contract.itemCount() || items.stream().anyMatch(item -> !item.itemId().equals(contract.itemId()))) {
			throw new Refusal("contract_gone");
		}

		close(connection, id, "DONE", worker, now);

		for (StoredItem item : items) {
			Mailbox.add(connection, contract.author(), item, "contract", now);
		}

		Wallet.credit(connection, worker, MarketStore.afterFee(contract.reward(), feeBasisPoints(config, profile)), "contract_done:" + id, now);
		return contract;
	}

	public static Contract cancel(Connection connection, UUID author, long id, Instant now) throws SQLException {
		Contract contract = active(connection, id, now);

		if (!contract.author().equals(author)) {
			throw new Refusal("not_your_contract");
		}

		refund(connection, contract, "CANCELLED", now);
		return contract;
	}

	/** Devolve o pagamento dos contratos vencidos e informa os autores. */
	public static List<UUID> expire(Connection connection, Instant now) throws SQLException {
		List<Contract> expired = find(connection, "WHERE c.status = 'ACTIVE' AND c.expires_at <= ? LIMIT 200", now.toEpochMilli());

		for (Contract contract : expired) {
			refund(connection, contract, "EXPIRED", now);
		}

		return expired.stream().map(Contract::author).distinct().toList();
	}

	/** {@code author} nulo traz os contratos de todos. */
	public static Page search(Connection connection, UUID author, int page, Instant now) throws SQLException {
		String where = "WHERE c.status = 'ACTIVE' AND c.expires_at > ?" + (author == null ? "" : " AND c.author = ?");
		Object[] filter = author == null ? new Object[]{now.toEpochMilli()} : new Object[]{now.toEpochMilli(), author.toString()};
		int pageCount = Math.max(1, Math.ceilDiv(count(connection, where, filter), PAGE_SIZE));
		int validPage = Math.clamp(page, 0, pageCount - 1);
		return new Page(find(connection, where + " ORDER BY c.id DESC LIMIT " + PAGE_SIZE + " OFFSET " + validPage * PAGE_SIZE, filter), validPage, pageCount);
	}

	public static List<Contract> newest(Connection connection, int limit, Instant now) throws SQLException {
		return find(connection, "WHERE c.status = 'ACTIVE' AND c.expires_at > ? ORDER BY c.id DESC LIMIT ?", now.toEpochMilli(), limit);
	}

	public static Contract active(Connection connection, long id, Instant now) throws SQLException {
		return find(connection, "WHERE c.id = ? AND c.status = 'ACTIVE' AND c.expires_at > ?", id, now.toEpochMilli()).stream()
				.findFirst().orElseThrow(() -> new Refusal("contract_gone"));
	}

	private static int feeBasisPoints(GameConfig config, PlayerProfile worker) {
		return (int) Math.max(0, Math.round((config.contracts().feePercent() - worker.perk(config, Effect.PERK_CONTRACT_FEE)) * 100));
	}

	private static PlayerProfile requireLevel(Connection connection, ContractRules rules, UUID player) throws SQLException {
		PlayerProfile profile = PlayerRepository.get(connection, player);

		if (profile.level() < rules.minLevel()) {
			throw new Refusal("level_required", rules.minLevel());
		}

		return profile;
	}

	private static void refund(Connection connection, Contract contract, String status, Instant now) throws SQLException {
		close(connection, contract.id(), status, null, now);
		Wallet.credit(connection, contract.author(), contract.reward(), "contract_refund:" + contract.id(), now);
	}

	private static void close(Connection connection, long id, String status, UUID worker, Instant now) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("UPDATE contracts SET status = ?, worker = ?, closed_at = ? WHERE id = ?")) {
			bind(statement, status, worker == null ? null : worker.toString(), now.toEpochMilli(), id);
			statement.executeUpdate();
		}
	}

	private static int count(Connection connection, String where, Object... values) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM contracts c " + where)) {
			bind(statement, values);

			try (ResultSet result = statement.executeQuery()) {
				return result.getInt(1);
			}
		}
	}

	private static List<Contract> find(Connection connection, String where, Object... values) throws SQLException {
		List<Contract> contracts = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(SELECT + where)) {
			bind(statement, values);

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					contracts.add(new Contract(result.getLong(1), UUID.fromString(result.getString(2)), result.getString(3), result.getString(4),
							result.getInt(5), result.getLong(6), result.getLong(7)));
				}
			}
		}

		return contracts;
	}

	private static void bind(PreparedStatement statement, Object... values) throws SQLException {
		for (int i = 0; i < values.length; i++) {
			statement.setObject(i + 1, values[i]);
		}
	}
}
