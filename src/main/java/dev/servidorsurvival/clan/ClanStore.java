package dev.servidorsurvival.clan;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.config.ClanRules;
import dev.servidorsurvival.economy.Wallet;
import dev.servidorsurvival.player.PlayerRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Regras dos clãs. Cada método roda dentro de uma transação do chamador. */
public final class ClanStore {
	public record HeartHit(Clan clan, int remainingHealth, long loot) {
		public boolean destroyed() {
			return remainingHealth <= 0;
		}
	}

	private ClanStore() {
	}

	public static Clan create(Connection connection, ClanRules rules, UUID leader, String name, String tag, Instant now) throws SQLException {
		if (!name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ]{1,22}[\\p{L}\\p{N}]") || !tag.matches("[A-Za-z0-9]{2,5}")) {
			throw new Refusal("clan_invalid_name");
		}

		requireNoClan(connection, leader);

		if (count(connection, "SELECT COUNT(*) FROM clans WHERE name = ? OR tag = ?", name, tag) > 0) {
			throw new Refusal("clan_name_taken");
		}

		Wallet.debit(connection, leader, rules.createCost(), "clan_create", now);
		long id;

		try (PreparedStatement statement = connection.prepareStatement("INSERT INTO clans (name, tag, created_at) VALUES (?, ?, ?) RETURNING id")) {
			statement.setString(1, name);
			statement.setString(2, tag);
			statement.setLong(3, now.toEpochMilli());

			try (ResultSet result = statement.executeQuery()) {
				id = result.getLong(1);
			}
		}

		addMember(connection, id, leader, Clan.Role.LEADER, now);
		return get(connection, id);
	}

	public static UUID invite(Connection connection, UUID author, String playerName, Instant now) throws SQLException {
		Clan clan = requireManager(connection, author);
		UUID target = PlayerRepository.findByName(connection, playerName).orElseThrow(() -> new Refusal("unknown_player", playerName));
		requireNoClan(connection, target);
		update(connection, "INSERT OR REPLACE INTO clan_invites (clan_id, player, created_at) VALUES (?, ?, ?)", clan.id(), target.toString(), now.toEpochMilli());
		return target;
	}

	public static Clan accept(Connection connection, ClanRules rules, UUID player, String tag, Instant now) throws SQLException {
		requireNoClan(connection, player);
		long clanId;

		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT c.id FROM clan_invites i JOIN clans c ON c.id = i.clan_id WHERE i.player = ? AND c.tag = ?")) {
			statement.setString(1, player.toString());
			statement.setString(2, tag);

			try (ResultSet result = statement.executeQuery()) {
				if (!result.next()) {
					throw new Refusal("clan_no_invite", tag);
				}

				clanId = result.getLong(1);
			}
		}

		if (get(connection, clanId).members().size() >= rules.maxMembers()) {
			throw new Refusal("clan_full");
		}

		addMember(connection, clanId, player, Clan.Role.MEMBER, now);
		update(connection, "DELETE FROM clan_invites WHERE player = ?", player.toString());
		return get(connection, clanId);
	}

	public static Clan leave(Connection connection, UUID player) throws SQLException {
		Clan clan = require(connection, player);

		if (role(clan, player) == Clan.Role.LEADER) {
			throw new Refusal("clan_leader_cannot_leave");
		}

		removeMember(connection, player);
		return clan;
	}

	public static UUID kick(Connection connection, UUID author, String playerName) throws SQLException {
		Clan clan = requireManager(connection, author);
		Clan.Member target = memberByName(clan, playerName);

		if (target.role() == Clan.Role.LEADER || target.role() == Clan.Role.OFFICER && role(clan, author) != Clan.Role.LEADER) {
			throw new Refusal("clan_no_permission");
		}

		removeMember(connection, target.uuid());
		return target.uuid();
	}

	/** Alterna entre membro e oficial. */
	public static Clan.Role toggleOfficer(Connection connection, UUID author, String playerName) throws SQLException {
		Clan clan = requireLeader(connection, author);
		Clan.Member target = memberByName(clan, playerName);

		if (target.role() == Clan.Role.LEADER) {
			throw new Refusal("clan_no_permission");
		}

		Clan.Role role = target.role() == Clan.Role.MEMBER ? Clan.Role.OFFICER : Clan.Role.MEMBER;
		setRole(connection, target.uuid(), role);
		return role;
	}

	public static void transfer(Connection connection, UUID author, String playerName) throws SQLException {
		Clan clan = requireLeader(connection, author);
		Clan.Member target = memberByName(clan, playerName);
		setRole(connection, author, Clan.Role.OFFICER);
		setRole(connection, target.uuid(), Clan.Role.LEADER);
	}

	public static void deposit(Connection connection, UUID player, long amount, Instant now) throws SQLException {
		requirePositive(amount);
		Clan clan = require(connection, player);
		Wallet.debit(connection, player, amount, "clan_deposit:" + clan.id(), now);
		update(connection, "UPDATE clans SET vault = vault + ? WHERE id = ?", amount, clan.id());
	}

	public static void withdraw(Connection connection, UUID player, long amount, Instant now) throws SQLException {
		requirePositive(amount);
		Clan clan = requireManager(connection, player);
		spendVault(connection, clan, amount);
		Wallet.credit(connection, player, amount, "clan_withdraw:" + clan.id(), now);
	}

	/** Desfaz o clã e devolve o cofre ao líder. */
	public static Clan disband(Connection connection, UUID player, Instant now) throws SQLException {
		Clan clan = requireLeader(connection, player);
		Wallet.credit(connection, player, clan.vault(), "clan_disband:" + clan.id(), now);
		update(connection, "DELETE FROM clans WHERE id = ?", clan.id());
		return clan;
	}

	public static Clan placeHeart(Connection connection, ClanRules rules, UUID player, String dimension, int x, int y, int z) throws SQLException {
		Clan clan = requireLeader(connection, player);

		if (clan.heart() != null) {
			throw new Refusal("heart_already_placed");
		}

		update(connection, "UPDATE clans SET heart_dimension = ?, heart_x = ?, heart_y = ?, heart_z = ?, heart_health = ? WHERE id = ?",
				dimension, x, y, z, rules.heart().maxHealth(clan.heartLevel()), clan.id());
		return get(connection, clan.id());
	}

	public static Clan removeHeart(Connection connection, UUID player) throws SQLException {
		Clan clan = requireLeader(connection, player);

		if (clan.heart() == null) {
			throw new Refusal("heart_not_placed");
		}

		update(connection, "UPDATE clans SET heart_dimension = NULL, heart_x = NULL, heart_y = NULL, heart_z = NULL, heart_health = NULL WHERE id = ?", clan.id());
		return clan;
	}

	/** Pago com o cofre. Subir de nível também cura o coração. */
	public static Clan upgradeHeart(Connection connection, ClanRules rules, UUID player) throws SQLException {
		Clan clan = requireManager(connection, player);

		if (clan.heartLevel() >= rules.heart().maxLevel()) {
			throw new Refusal("heart_maxed");
		}

		spendVault(connection, clan, rules.heart().upgradeCost(clan.heartLevel()));
		int level = clan.heartLevel() + 1;
		update(connection, "UPDATE clans SET heart_level = ? WHERE id = ?", level, clan.id());

		if (clan.heart() != null) {
			update(connection, "UPDATE clans SET heart_health = ? WHERE id = ?", rules.heart().maxHealth(level), clan.id());
		}

		return get(connection, clan.id());
	}

	/** Recupera todos os corações, para cada guerra começar do zero. */
	public static void healHearts(Connection connection, ClanRules rules) throws SQLException {
		update(connection, "UPDATE clans SET heart_health = ? + ? * (heart_level - 1) WHERE heart_health IS NOT NULL",
				rules.heart().baseHealth(), rules.heart().healthPerLevel());
	}

	public static Optional<Clan> heartAt(Connection connection, String dimension, int x, int y, int z) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT id FROM clans WHERE heart_dimension = ? AND heart_x = ? AND heart_y = ? AND heart_z = ?")) {
			bind(statement, dimension, x, y, z);

			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? Optional.of(get(connection, result.getLong(1))) : Optional.empty();
			}
		}
	}

	/** Só quem é de outro clã ataca. Ao cair, o clã é desfeito, o atacante leva parte do cofre e o resto volta ao líder. */
	public static HeartHit hitHeart(Connection connection, ClanRules rules, UUID attacker, long clanId, Instant now) throws SQLException {
		Clan target = get(connection, clanId);
		Clan attackers = require(connection, attacker);

		if (attackers.id() == clanId) {
			throw new Refusal("heart_own_clan");
		}

		if (target.heart() == null) {
			throw new Refusal("heart_not_placed");
		}

		int remaining = target.heart().health() - rules.heart().damagePerHit();

		if (remaining > 0) {
			update(connection, "UPDATE clans SET heart_health = ? WHERE id = ?", remaining, clanId);
			return new HeartHit(target, remaining, 0);
		}

		long loot = target.vault() * rules.heart().lootPercent() / 100;
		UUID leader = target.members().stream().filter(member -> member.role() == Clan.Role.LEADER).findFirst().orElseThrow().uuid();
		update(connection, "UPDATE clans SET vault = vault + ? WHERE id = ?", loot, attackers.id());
		Wallet.credit(connection, leader, target.vault() - loot, "clan_destroyed:" + clanId, now);
		update(connection, "DELETE FROM clans WHERE id = ?", clanId);
		return new HeartHit(target, 0, loot);
	}

	/** Colegas que recebem parte do XP: concluíram uma quest há pouco e já passaram da espera de entrada. */
	public static List<UUID> xpSharers(Connection connection, UUID author, ClanRules rules, Instant now) throws SQLException {
		List<UUID> sharers = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT other.player FROM clan_members own
				JOIN clan_members other ON other.clan_id = own.clan_id AND other.player <> own.player
				JOIN players p ON p.uuid = other.player
				WHERE own.player = ? AND own.joined_at <= ? AND other.joined_at <= ? AND p.last_quest_at >= ?
				""")) {
			long joinedBefore = now.minus(Duration.ofHours(rules.xpWaitHours())).toEpochMilli();
			bind(statement, author.toString(), joinedBefore, joinedBefore, now.minus(Duration.ofHours(rules.xpActiveHours())).toEpochMilli());

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					sharers.add(UUID.fromString(result.getString(1)));
				}
			}
		}

		return sharers;
	}

	public static Optional<Clan> of(Connection connection, UUID player) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT clan_id FROM clan_members WHERE player = ?")) {
			statement.setString(1, player.toString());

			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? Optional.of(get(connection, result.getLong(1))) : Optional.empty();
			}
		}
	}

	public static List<Clan> all(Connection connection) throws SQLException {
		List<Clan> clans = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement("SELECT id FROM clans"); ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				clans.add(get(connection, result.getLong(1)));
			}
		}

		return clans;
	}

	public static List<String> invites(Connection connection, UUID player) throws SQLException {
		List<String> tags = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT c.tag FROM clan_invites i JOIN clans c ON c.id = i.clan_id WHERE i.player = ? ORDER BY i.created_at DESC LIMIT 10")) {
			statement.setString(1, player.toString());

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					tags.add(result.getString(1));
				}
			}
		}

		return tags;
	}

	private static Clan get(Connection connection, long id) throws SQLException {
		List<Clan.Member> members = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT m.player, p.name, m.role, m.joined_at FROM clan_members m JOIN players p ON p.uuid = m.player WHERE m.clan_id = ?
				ORDER BY CASE m.role WHEN 'LEADER' THEN 0 WHEN 'OFFICER' THEN 1 ELSE 2 END, p.name COLLATE NOCASE
				""")) {
			statement.setLong(1, id);

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					members.add(new Clan.Member(UUID.fromString(result.getString(1)), result.getString(2), Clan.Role.valueOf(result.getString(3)), result.getLong(4)));
				}
			}
		}

		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT name, tag, vault, heart_level, heart_dimension, heart_x, heart_y, heart_z, heart_health FROM clans WHERE id = ?")) {
			statement.setLong(1, id);

			try (ResultSet result = statement.executeQuery()) {
				if (!result.next()) {
					throw new Refusal("clan_gone");
				}

				String dimension = result.getString(5);
				Clan.Heart heart = dimension == null ? null
						: new Clan.Heart(dimension, result.getInt(6), result.getInt(7), result.getInt(8), result.getInt(9));
				return new Clan(id, result.getString(1), result.getString(2), result.getLong(3), result.getInt(4), heart, List.copyOf(members));
			}
		}
	}

	private static Clan require(Connection connection, UUID player) throws SQLException {
		return of(connection, player).orElseThrow(() -> new Refusal("clan_none"));
	}

	private static Clan requireManager(Connection connection, UUID player) throws SQLException {
		Clan clan = require(connection, player);

		if (!role(clan, player).canManage()) {
			throw new Refusal("clan_no_permission");
		}

		return clan;
	}

	private static Clan requireLeader(Connection connection, UUID player) throws SQLException {
		Clan clan = require(connection, player);

		if (role(clan, player) != Clan.Role.LEADER) {
			throw new Refusal("clan_leader_only");
		}

		return clan;
	}

	private static void requireNoClan(Connection connection, UUID player) throws SQLException {
		if (of(connection, player).isPresent()) {
			throw new Refusal("clan_already_member");
		}
	}

	private static void requirePositive(long amount) {
		if (amount <= 0) {
			throw new Refusal("invalid_amount");
		}
	}

	private static Clan.Role role(Clan clan, UUID player) {
		return clan.member(player).orElseThrow().role();
	}

	private static Clan.Member memberByName(Clan clan, String name) {
		return clan.members().stream().filter(member -> member.name().equalsIgnoreCase(name)).findFirst()
				.orElseThrow(() -> new Refusal("unknown_player", name));
	}

	private static void spendVault(Connection connection, Clan clan, long amount) throws SQLException {
		if (clan.vault() < amount) {
			throw new Refusal("vault_insufficient", amount);
		}

		update(connection, "UPDATE clans SET vault = vault - ? WHERE id = ?", amount, clan.id());
	}

	private static void addMember(Connection connection, long clanId, UUID player, Clan.Role role, Instant now) throws SQLException {
		update(connection, "INSERT INTO clan_members (player, clan_id, role, joined_at) VALUES (?, ?, ?, ?)", player.toString(), clanId, role.name(), now.toEpochMilli());
	}

	private static void removeMember(Connection connection, UUID player) throws SQLException {
		update(connection, "DELETE FROM clan_members WHERE player = ?", player.toString());
	}

	private static void setRole(Connection connection, UUID player, Clan.Role role) throws SQLException {
		update(connection, "UPDATE clan_members SET role = ? WHERE player = ?", role.name(), player.toString());
	}

	private static int count(Connection connection, String sql, Object... values) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			bind(statement, values);

			try (ResultSet result = statement.executeQuery()) {
				return result.getInt(1);
			}
		}
	}

	private static void update(Connection connection, String sql, Object... values) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			bind(statement, values);
			statement.executeUpdate();
		}
	}

	private static void bind(PreparedStatement statement, Object... values) throws SQLException {
		for (int i = 0; i < values.length; i++) {
			statement.setObject(i + 1, values[i]);
		}
	}
}
