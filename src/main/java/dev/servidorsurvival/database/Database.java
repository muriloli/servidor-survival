package dev.servidorsurvival.database;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.sqlite.SQLiteConfig;

/**
 * Todas as transações passam por uma única thread, em ordem de chegada. Duas compras simultâneas
 * nunca se intercalam, e a thread do servidor não espera o disco.
 */
public final class Database implements AutoCloseable {
	private static final int BUSY_TIMEOUT_MS = 5_000;
	private static final int CLOSE_TIMEOUT_SECONDS = 30;

	private final Connection connection;
	private final ExecutorService executor = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().name("servidorsurvival-db").factory());

	private Database(Connection connection) {
		this.connection = connection;
	}

	public static Database open(Path file) throws SQLException {
		SQLiteConfig config = new SQLiteConfig();
		config.setJournalMode(SQLiteConfig.JournalMode.WAL);
		config.setSynchronous(SQLiteConfig.SynchronousMode.FULL);
		config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
		config.setBusyTimeout(BUSY_TIMEOUT_MS);
		config.enforceForeignKeys(true);

		Connection connection = config.createConnection("jdbc:sqlite:" + file.toAbsolutePath());

		try {
			connection.setAutoCommit(false);
			Migrations.apply(connection);
			connection.setAutoCommit(true);
			return new Database(connection);
		} catch (SQLException | RuntimeException e) {
			connection.close();
			throw e;
		}
	}

	/** Confirma tudo se {@code work} terminar e desfaz tudo se ele lançar uma exceção. */
	public <T> CompletableFuture<T> transaction(SqlWork<T> work) {
		return CompletableFuture.supplyAsync(() -> run(work), executor);
	}

	// O driver abre outra transação logo depois de commit(), o que seguraria a trava de escrita
	// entre um pedido e outro. Voltar ao modo automático confirma e solta a trava.
	private <T> T run(SqlWork<T> work) {
		boolean committed = false;

		try {
			connection.setAutoCommit(false);
			T result = work.run(connection);
			connection.setAutoCommit(true);
			committed = true;
			return result;
		} catch (SQLException e) {
			throw new CompletionException(e);
		} finally {
			if (!committed) {
				rollback();
			}
		}
	}

	private void rollback() {
		try {
			if (!connection.getAutoCommit()) {
				connection.rollback();
				connection.setAutoCommit(true);
			}
		} catch (SQLException e) {
			throw new CompletionException(e);
		}
	}

	@Override
	public void close() throws SQLException {
		executor.shutdown();

		try {
			if (!executor.awaitTermination(CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				throw new SQLException("O banco não terminou as transações pendentes a tempo");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			connection.close();
		}
	}
}
