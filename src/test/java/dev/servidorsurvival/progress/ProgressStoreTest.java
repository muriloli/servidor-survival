package dev.servidorsurvival.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProgressStoreTest extends DatabaseFixture {
	@Test
	void xpRaisesTheLevelFollowingTheCurve() {
		XpGain almost = run(connection -> Xp.grant(connection, config, ANA, 109));
		assertEquals(1, almost.newLevel());

		XpGain second = run(connection -> Xp.grant(connection, config, ANA, 1));
		assertTrue(second.leveledUp());
		assertEquals(2, second.newLevel());
		assertEquals(110, profile(ANA).totalXp());
	}

	@Test
	void levelStopsAtTheMaximum() {
		assertEquals(70, run(connection -> Xp.grant(connection, config, ANA, 10_000_000)).newLevel());
	}

	@Test
	void curveMatchesTheProposal() {
		long total = config.progression().xpToReach(70);
		assertEquals(31_050, total);
		assertEquals(69, config.progression().levelFor(total - 1));
		assertEquals(70, config.progression().levelFor(total));
	}

	@Test
	void statusCostsMoneyAndRespectsTheTier() {
		sql("UPDATE players SET balance = 100000");

		for (int level = 1; level <= 4; level++) {
			run(connection -> {
				ProgressStore.buyStatus(connection, config, ANA, "vida", NOW);
				return null;
			});
		}

		assertEquals(4, profile(ANA).statuses().get("vida"));
		assertEquals(100_000 - 200 - 320 - 512 - 819, profile(ANA).balance());
		assertRefused("status_tier_locked", connection -> {
			ProgressStore.buyStatus(connection, config, ANA, "vida", NOW);
			return null;
		});
	}

	@Test
	void skillsNeedPointsOrderAndClass() {
		assertRefused("level_required", connection -> unlock(connection, "golpe_firme"));
		setLevel(5);
		assertRefused("skill_requires_previous", connection -> unlock(connection, "maos_rapidas"));
		run(connection -> unlock(connection, "golpe_firme"));
		assertRefused("skill_owned", connection -> unlock(connection, "golpe_firme"));
		assertEquals(3, profile(ANA).availablePoints(config));

		setLevel(10);
		assertRefused("skill_other_class", connection -> unlock(connection, "estudo_arcano"));
		run(connection -> ProgressStore.chooseClass(connection, config, ANA, "mago"));
		run(connection -> unlock(connection, "estudo_arcano"));
		assertRefused("class_already_chosen", connection -> ProgressStore.chooseClass(connection, config, ANA, "ladino"));
		assertEquals(6, profile(ANA).availablePoints(config));
	}

	@Test
	void oneOfThePathsIsEnough() {
		setLevel(70);
		run(connection -> ProgressStore.chooseClass(connection, config, ANA, "mago"));
		List.of("estudo_arcano", "chama_interior", "geada").forEach(skill -> run(connection -> unlock(connection, skill)));
		assertRefused("skill_requires_previous", connection -> unlock(connection, "conjuracao"));

		List.of("mente_clara", "conjuracao", "arquimago").forEach(skill -> run(connection -> unlock(connection, skill)));
		assertEquals(69 - 2 - 2 - 3 - 3 - 5 - 10, profile(ANA).availablePoints(config));
	}

	@Test
	void pointsRunOut() {
		setLevel(2);
		run(connection -> unlock(connection, "golpe_firme"));
		assertRefused("not_enough_points", connection -> unlock(connection, "folego"));
	}

	@Test
	void resetReturnsThePointsForMoney() {
		sql("UPDATE players SET balance = 2500, level = 10");
		run(connection -> unlock(connection, "golpe_firme"));
		run(connection -> {
			ProgressStore.resetSkills(connection, config, ANA, NOW);
			return null;
		});

		assertEquals(9, profile(ANA).availablePoints(config));
		assertEquals(500, profile(ANA).balance());
	}

	private Object unlock(Connection connection, String skill) throws SQLException {
		ProgressStore.unlockSkill(connection, config, ANA, skill);
		return null;
	}

	private void setLevel(int level) {
		sql("UPDATE players SET level = " + level);
	}
}
