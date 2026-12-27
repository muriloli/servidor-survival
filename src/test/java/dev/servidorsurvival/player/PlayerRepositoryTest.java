package dev.servidorsurvival.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.database.Database;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlayerRepositoryTest {
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@TempDir
	private Path directory;

	@Test
	void joiningAgainUpdatesTheNameAndKeepsTheBalance() throws SQLException {
		try (Database database = Database.open(directory.resolve("teste.db"))) {
			Optional<PlayerProfile> profile = database.transaction(connection -> {
				PlayerRepository.recordJoin(connection, PLAYER, "Antigo", Instant.ofEpochMilli(1));

				try (Statement statement = connection.createStatement()) {
					statement.executeUpdate("UPDATE players SET balance = 55");
				}

				PlayerRepository.recordJoin(connection, PLAYER, "Novo", Instant.ofEpochMilli(2));
				return PlayerRepository.find(connection, PLAYER);
			}).join();

			assertEquals(Optional.of(new PlayerProfile(PLAYER, "Novo", 55)), profile);
		}
	}

	@Test
	void unknownPlayerHasNoProfile() throws SQLException {
		try (Database database = Database.open(directory.resolve("teste.db"))) {
			assertTrue(database.transaction(connection -> PlayerRepository.find(connection, PLAYER)).join().isEmpty());
		}
	}
}
