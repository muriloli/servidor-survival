package dev.servidorsurvival.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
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

	@Test
	void anotherProgramCanWriteBetweenTransactions() throws SQLException {
		try (Connection other = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("teste.db")); Statement statement = other.createStatement()) {
			statement.execute("PRAGMA busy_timeout = 0");
			statement.executeUpdate("UPDATE players SET balance = 7");
		}

		assertEquals(7, profile(ANA).balance());
	}
}
