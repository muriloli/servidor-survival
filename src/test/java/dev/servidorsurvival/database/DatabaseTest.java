package dev.servidorsurvival.database;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.servidorsurvival.player.PlayerRepository;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseTest {
	private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");

	@TempDir
	private Path directory;

	@Test
	void appliesMigrationsAndKeepsDataAfterReopening() throws SQLException {
		try (Database database = open()) {
			assertEquals(Migrations.latestVersion(), database.transaction(Migrations::currentVersion).join());
			createPlayer(database, 70);
		}

		try (Database database = open()) {
			assertEquals(70, balance(database));
		}
	}

	@Test
	void returnsSkillPointsOnlyOnce() throws SQLException {
		try (Database database = open()) {
			createPlayer(database, 0);
			learnSkill(database);
			database.transaction(connection -> execute(connection, "PRAGMA user_version = 7")).join();
		}

		try (Database database = open()) {
			assertEquals(Set.of(), skills(database));
			learnSkill(database);
		}

		try (Database database = open()) {
			assertEquals(Set.of("golpe_firme"), skills(database));
		}
	}

	@Test
	void rejectsDatabaseFromNewerMod() throws SQLException {
		try (Database database = open()) {
			database.transaction(connection -> execute(connection, "PRAGMA user_version = 999")).join();
		}

		assertThrows(SQLException.class, this::open);
	}

	@Test
	void rollsBackEverythingWhenTheWorkFails() throws SQLException {
		try (Database database = open()) {
			createPlayer(database, 100);

			CompletableFuture<Object> failed = database.transaction(connection -> {
				execute(connection, "UPDATE players SET balance = 40");
				throw new IllegalStateException("falha no meio da compra");
			});

			assertInstanceOf(IllegalStateException.class, assertThrows(CompletionException.class, failed::join).getCause());
			assertEquals(100, balance(database));
		}
	}

	@Test
	void refusesNegativeBalance() throws SQLException {
		try (Database database = open()) {
			createPlayer(database, 10);

			CompletableFuture<Integer> overdraft = database.transaction(
					connection -> execute(connection, "UPDATE players SET balance = balance - 11"));

			assertInstanceOf(SQLException.class, assertThrows(CompletionException.class, overdraft::join).getCause());
			assertEquals(10, balance(database));
		}
	}

	@Test
	void simultaneousSpendingNeverExceedsTheBalance() throws SQLException {
		try (Database database = open()) {
			createPlayer(database, 100);
			List<CompletableFuture<Integer>> purchases = new ArrayList<>();

			try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
				for (int i = 0; i < 50; i++) {
					purchases.add(CompletableFuture.supplyAsync(() -> database.transaction(connection -> execute(connection,
							"UPDATE players SET balance = balance - 30 WHERE balance >= 30")), threads).thenCompose(purchase -> purchase));
				}
			}

			assertEquals(3, purchases.stream().mapToInt(CompletableFuture::join).sum());
			assertEquals(10, balance(database));
		}
	}

	@Test
	void finishesPendingTransactionsBeforeClosing() throws SQLException {
		try (Database database = open()) {
			createPlayer(database, 0);

			for (int i = 0; i < 200; i++) {
				database.transaction(connection -> execute(connection, "UPDATE players SET balance = balance + 1"));
			}
		}

		try (Database database = open()) {
			assertEquals(200, balance(database));
		}
	}

	private Database open() throws SQLException {
		return Database.open(directory.resolve("teste.db"));
	}

	private static void createPlayer(Database database, long balance) {
		database.transaction(connection -> {
			PlayerRepository.recordJoin(connection, PLAYER, "Teste", 0, Instant.EPOCH);
			return execute(connection, "UPDATE players SET balance = " + balance);
		}).join();
	}

	private static long balance(Database database) {
		return database.transaction(connection -> PlayerRepository.find(connection, PLAYER)).join().orElseThrow().balance();
	}

	private static void learnSkill(Database database) {
		database.transaction(connection -> execute(connection, "INSERT INTO player_skills (player, skill_id) SELECT uuid, 'golpe_firme' FROM players")).join();
	}

	private static Set<String> skills(Database database) {
		return database.transaction(connection -> PlayerRepository.find(connection, PLAYER)).join().orElseThrow().skills();
	}

	private static int execute(Connection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			return statement.executeUpdate(sql);
		}
	}
}
