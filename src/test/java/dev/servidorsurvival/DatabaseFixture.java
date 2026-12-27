package dev.servidorsurvival;

import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.database.Database;
import dev.servidorsurvival.database.SqlWork;
import dev.servidorsurvival.player.PlayerProfile;
import dev.servidorsurvival.player.PlayerRepository;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

public abstract class DatabaseFixture {
	protected static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");
	protected static final UUID ANA = new UUID(0, 1);
	protected static final UUID BIA = new UUID(0, 2);
	protected static final UUID CAIO = new UUID(0, 3);

	@TempDir
	protected Path directory;
	protected Database database;
	protected GameConfig config;

	@BeforeEach
	void openDatabase() throws SQLException, IOException {
		database = Database.open(directory.resolve("teste.db"));
		config = ConfigFiles.load(directory.resolve("config"));
		join(ANA, "Ana");
		join(BIA, "Bia");
		join(CAIO, "Caio");
	}

	@AfterEach
	void closeDatabase() throws SQLException {
		database.close();
	}

	protected <T> T run(SqlWork<T> work) {
		return database.transaction(work).join();
	}

	protected void sql(String sql) {
		run(connection -> {
			try (Statement statement = connection.createStatement()) {
				return statement.executeUpdate(sql);
			}
		});
	}

	protected PlayerProfile profile(UUID player) {
		return run(connection -> PlayerRepository.get(connection, player));
	}

	protected void assertRefused(String key, SqlWork<?> work) {
		CompletionException error = Assertions.assertThrows(CompletionException.class, () -> run(work));
		Assertions.assertInstanceOf(Refusal.class, error.getCause(), () -> "Erro inesperado: " + error.getCause());
		Assertions.assertEquals(key, error.getCause().getMessage());
	}

	private void join(UUID player, String name) {
		run(connection -> {
			PlayerRepository.recordJoin(connection, player, name, 1000, NOW);
			return null;
		});
	}
}
