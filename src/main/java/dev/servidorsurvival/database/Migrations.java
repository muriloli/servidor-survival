package dev.servidorsurvival.database;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

final class Migrations {
	// A posição na lista é a versão do banco: só acrescentar no fim, nunca editar ou reordenar as já lançadas.
	private static final List<String> FILES = List.of(
			"001_players.sql",
			"002_progress.sql",
			"003_market.sql",
			"004_quests.sql",
			"005_clans.sql",
			"006_season.sql",
			"007_contracts.sql",
			"008_skill_paths.sql"
	);

	private Migrations() {
	}

	static int latestVersion() {
		return FILES.size();
	}

	static void apply(Connection connection) throws SQLException {
		int current = currentVersion(connection);

		if (current > latestVersion()) {
			throw new SQLException("O banco está na versão " + current + ", mas este mod só conhece até a " + latestVersion());
		}

		for (int version = current + 1; version <= latestVersion(); version++) {
			try (Statement statement = connection.createStatement()) {
				statement.executeUpdate(read(FILES.get(version - 1)));
				statement.executeUpdate("PRAGMA user_version = " + version);
				connection.commit();
			} catch (SQLException e) {
				connection.rollback();
				throw e;
			}
		}
	}

	static int currentVersion(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("PRAGMA user_version")) {
			return result.getInt(1);
		} finally {
			connection.rollback();
		}
	}

	private static String read(String file) {
		try (InputStream input = Migrations.class.getResourceAsStream("/migrations/" + file)) {
			if (input == null) {
				throw new IllegalStateException("Migração não encontrada: " + file);
			}

			return new String(input.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
