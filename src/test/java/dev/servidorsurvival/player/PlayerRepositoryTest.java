package dev.servidorsurvival.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerRepositoryTest extends DatabaseFixture {
	@Test
	void joiningAgainUpdatesTheNameAndKeepsTheBalance() {
		sql("UPDATE players SET balance = 55");
		run(connection -> {
			PlayerRepository.recordJoin(connection, ANA, "AnaNova", 1000, NOW);
			return null;
		});

		assertEquals("AnaNova", profile(ANA).name());
		assertEquals(55, profile(ANA).balance());
		assertEquals(Optional.of(ANA), run(connection -> PlayerRepository.findByName(connection, "ananova")));
	}

	@Test
	void unknownPlayerHasNoProfile() {
		assertTrue(run(connection -> PlayerRepository.find(connection, new UUID(9, 9))).isEmpty());
	}
}
