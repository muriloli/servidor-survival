package dev.servidorsurvival.network;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.database.SqlWork;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import org.jspecify.annotations.Nullable;

/**
 * Respostas do banco que precisam da thread do servidor. A fila do próprio jogo é descartada ao desligar,
 * e com ela iria um item já retirado das entregas; esta é esvaziada antes de salvar os jogadores.
 */
public final class ServerTasks {
	private static final long STOP_TIMEOUT_NANOS = Duration.ofSeconds(10).toNanos();
	private static final Queue<Runnable> READY = new ConcurrentLinkedQueue<>();
	private static final AtomicInteger PENDING = new AtomicInteger();

	private ServerTasks() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			READY.clear();
			PENDING.set(0);
		});
		ServerTickEvents.START_SERVER_TICK.register(server -> runReady());
		ServerTickEvents.END_SERVER_TICK.register(server -> runReady());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> finishAll());
	}

	/** {@code onDone} recebe o resultado ou o erro original, nunca os dois. */
	public static <T> void transaction(SqlWork<T> work, BiConsumer<T, @Nullable Throwable> onDone) {
		PENDING.incrementAndGet();

		ServidorSurvival.database().transaction(work).whenComplete((result, error) -> READY.add(() -> {
			try {
				onDone.accept(result, error instanceof CompletionException ? error.getCause() : error);
			} catch (RuntimeException e) {
				ServidorSurvival.LOGGER.error("Falha ao aplicar o resultado de uma transação", e);
			} finally {
				PENDING.decrementAndGet();
			}
		}));
	}

	private static void runReady() {
		for (Runnable task = READY.poll(); task != null; task = READY.poll()) {
			task.run();
		}
	}

	private static void finishAll() {
		long deadline = System.nanoTime() + STOP_TIMEOUT_NANOS;

		while (PENDING.get() > 0 && System.nanoTime() < deadline) {
			runReady();
			LockSupport.parkNanos(Duration.ofMillis(1).toNanos());
		}

		if (PENDING.get() > 0) {
			ServidorSurvival.LOGGER.error("{} transações não terminaram antes de desligar", PENDING.get());
		}
	}
}
