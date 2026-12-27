package dev.servidorsurvival.clan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import dev.servidorsurvival.progress.Xp;
import dev.servidorsurvival.progress.XpGain;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClanStoreTest extends DatabaseFixture {
	private static final Instant LATER = NOW.plus(Duration.ofHours(49));

	@BeforeEach
	void giveMoney() {
		sql("UPDATE players SET balance = 20000");
	}

	@Test
	void createInviteAcceptAndLeave() {
		create(ANA, "Lobos", "LOB");
		assertEquals(15_000, profile(ANA).balance());
		assertRefused("clan_no_invite", connection -> ClanStore.accept(connection, config.clans(), BIA, "LOB", NOW));
		join(BIA);
		assertRefused("clan_no_permission", connection -> ClanStore.invite(connection, BIA, "Caio", NOW));
		assertRefused("clan_leader_cannot_leave", connection -> ClanStore.leave(connection, ANA));
		run(connection -> ClanStore.leave(connection, BIA));
		assertEquals(1, clan(ANA).members().size());
	}

	@Test
	void namesAreUniqueAndValidated() {
		create(ANA, "Lobos", "LOB");
		assertRefused("clan_name_taken", connection -> ClanStore.create(connection, config.clans(), BIA, "LOBOS", "XYZ", NOW));
		assertRefused("clan_invalid_name", connection -> ClanStore.create(connection, config.clans(), BIA, "a", "XYZ", NOW));
		assertRefused("clan_invalid_name", connection -> ClanStore.create(connection, config.clans(), BIA, "Ursos", "§a", NOW));
	}

	@Test
	void vaultNeverGoesNegativeAndMembersCannotWithdraw() {
		create(ANA, "Lobos", "LOB");
		join(BIA);
		execute(connection -> ClanStore.deposit(connection, BIA, 500, NOW));
		assertRefused("clan_no_permission", connection -> {
			ClanStore.withdraw(connection, BIA, 1, NOW);
			return null;
		});
		assertRefused("vault_insufficient", connection -> {
			ClanStore.withdraw(connection, ANA, 501, NOW);
			return null;
		});
		assertRefused("invalid_amount", connection -> {
			ClanStore.deposit(connection, ANA, -5, NOW);
			return null;
		});
		execute(connection -> ClanStore.withdraw(connection, ANA, 500, NOW));
		assertEquals(0, clan(ANA).vault());
		assertEquals(15_500, profile(ANA).balance());
	}

	@Test
	void xpIsSharedOnlyWithActiveMembersAfterTheWait() {
		create(ANA, "Lobos", "LOB");
		join(BIA);
		join(CAIO);

		assertEquals(1, award(ANA, NOW).size());
		assertEquals(1, award(ANA, LATER).size());

		sql("UPDATE players SET last_quest_at = " + LATER.toEpochMilli() + " WHERE name = 'Bia'");
		List<XpGain> gains = award(ANA, LATER);
		assertEquals(List.of(80L, 20L), gains.stream().map(XpGain::amount).toList());
		assertEquals(BIA, gains.get(1).player());

		sql("UPDATE players SET last_quest_at = " + LATER.toEpochMilli());
		assertEquals(100, award(ANA, LATER).stream().mapToLong(XpGain::amount).sum());
	}

	@Test
	void destroyedHeartEndsTheClanAndSplitsTheVault() {
		create(ANA, "Lobos", "LOB");
		create(BIA, "Ursos", "URS");
		execute(connection -> ClanStore.deposit(connection, ANA, 1001, NOW));
		run(connection -> ClanStore.placeHeart(connection, config.clans(), ANA, "minecraft:overworld", 1, 64, 1));
		long target = clan(ANA).id();

		assertRefused("heart_own_clan", connection -> ClanStore.hitHeart(connection, config.clans(), ANA, target, NOW));
		assertRefused("clan_none", connection -> ClanStore.hitHeart(connection, config.clans(), CAIO, target, NOW));
		assertFalse(hit(target).destroyed());
		execute(connection -> ClanStore.healHearts(connection, config.clans()));
		assertEquals(100, clan(ANA).heart().health());

		for (int i = 0; i < 99; i++) {
			assertFalse(hit(target).destroyed());
		}

		ClanStore.HeartHit last = hit(target);
		assertTrue(last.destroyed());
		assertEquals(500, last.loot());
		assertEquals(500, clan(BIA).vault());
		assertEquals(20_000 - 5000 - 1001 + 501, profile(ANA).balance());
		assertTrue(run(connection -> ClanStore.of(connection, ANA)).isEmpty());
	}

	@Test
	void onlyAHeartInTheWorldGivesLand() {
		create(ANA, "Lobos", "LOB");
		assertEquals(0, clan(ANA).claimBonus(config.clans()));

		run(connection -> ClanStore.placeHeart(connection, config.clans(), ANA, "minecraft:overworld", 1, 64, 1));
		assertEquals(15, clan(ANA).claimBonus(config.clans()));

		execute(connection -> ClanStore.deposit(connection, ANA, 5000, NOW));
		run(connection -> ClanStore.upgradeHeart(connection, config.clans(), ANA));
		assertEquals(30, clan(ANA).claimBonus(config.clans()));

		run(connection -> ClanStore.removeHeart(connection, ANA));
		assertEquals(0, clan(ANA).claimBonus(config.clans()));
	}

	private ClanStore.HeartHit hit(long target) {
		return run(connection -> ClanStore.hitHeart(connection, config.clans(), BIA, target, NOW));
	}

	private List<XpGain> award(UUID player, Instant now) {
		return run(connection -> Xp.award(connection, config, player, 100, now));
	}

	private void create(UUID leader, String name, String tag) {
		run(connection -> ClanStore.create(connection, config.clans(), leader, name, tag, NOW));
	}

	private void join(UUID player) {
		run(connection -> ClanStore.invite(connection, ANA, profileName(player), NOW));
		run(connection -> ClanStore.accept(connection, config.clans(), player, "lob", NOW));
	}

	private static String profileName(UUID player) {
		return player.equals(BIA) ? "Bia" : "Caio";
	}

	private Clan clan(UUID member) {
		return run(connection -> ClanStore.of(connection, member)).orElseThrow();
	}

	private void execute(Action action) {
		run(connection -> {
			action.run(connection);
			return null;
		});
	}

	@FunctionalInterface
	private interface Action {
		void run(java.sql.Connection connection) throws java.sql.SQLException;
	}
}
