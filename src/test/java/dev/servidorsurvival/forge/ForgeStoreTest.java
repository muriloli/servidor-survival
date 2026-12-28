package dev.servidorsurvival.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.servidorsurvival.DatabaseFixture;
import dev.servidorsurvival.progress.Xp;
import org.junit.jupiter.api.Test;

class ForgeStoreTest extends DatabaseFixture {
	@Test
	void chargesOnlyWhoHasTheLevelAndTheMoney() {
		sql("UPDATE players SET balance = 500");
		assertRefused("level_required", connection -> {
			ForgeStore.pay(connection, ANA, config.forge().level(ForgeTier.COMMON), NOW);
			return null;
		});
		run(connection -> Xp.grant(connection, config, ANA, config.progression().xpToReach(15)));
		assertRefused("insufficient_funds", connection -> {
			ForgeStore.pay(connection, ANA, config.forge().level(ForgeTier.UNCOMMON), NOW);
			return null;
		});
		assertEquals(500, profile(ANA).balance());

		run(connection -> {
			ForgeStore.pay(connection, ANA, config.forge().level(ForgeTier.COMMON), NOW);
			return null;
		});
		assertEquals(300, profile(ANA).balance());
	}
}
