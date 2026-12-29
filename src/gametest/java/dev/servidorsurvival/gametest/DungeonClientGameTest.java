package dev.servidorsurvival.gametest;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.DungeonType;
import dev.servidorsurvival.dungeon.gen.Rarity;
import dev.servidorsurvival.dungeon.play.AutoPlayer;
import dev.servidorsurvival.dungeon.play.Runs;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * Joga masmorras inteiras. A variável {@code MASMORRAS} escolhe quais, como {@code cripta:rara,vale}; sem ela vai uma amostra
 * curta. Com {@code -Dmasmorras.fotos=15} ele fotografa a partida a cada 15 quadros, e com
 * {@code -Dmasmorras.gigantes=true} só tira fotos da criatura gigante de cada masmorra. O
 * {@code -Dmasmorras.perigos=true} mostra todas as áreas de perigo juntas.
 */
public final class DungeonClientGameTest implements FabricClientGameTest {
	private static final String SAMPLE = "cripta:comum,serra:epica";
	private static final int STEPS = 20;
	private static final int PHOTO_EVERY = Integer.getInteger("masmorras.fotos", 0);
	private static final boolean GIANTS = Boolean.getBoolean("masmorras.gigantes");
	private static final boolean DANGERS = Boolean.getBoolean("masmorras.perigos");
	private static final int LIMIT = 60 * 60;

	private ClientGameTestContext context;
	private TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("PORTAIS") != null) {
			return;
		}
		this.context = context;
		context.runOnClient(client -> {
			client.options.enableVsync().set(false);
			client.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			client.options.framerateLimit().set(260);
			client.options.renderDistance().set(GIANTS ? 12 : 8);
			client.options.simulationDistance().set(8);
		});
		String chosen = System.getenv().getOrDefault("MASMORRAS", SAMPLE);
		List<String> failed = new ArrayList<>();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			context.waitFor(client -> ClientState.config() != null);
			server.runOnServer(running -> player(running).setGameMode(GameType.SURVIVAL));
			for (String entry : chosen.split(",")) {
				String[] parts = entry.split(":");
				long start = System.nanoTime();
				String result = play(parts[0], parts.length > 1 ? parts[1] : null, parts.length > 2 ? parts[2] : "teste");
				ServidorSurvival.LOGGER.info("MASMORRA {} | {} | {} s reais", entry, result, (System.nanoTime() - start) / 1_000_000_000L);
				if (!result.startsWith("ok")) {
					failed.add(entry + ": " + result);
				}
			}
		}
		if (!failed.isEmpty()) {
			throw new AssertionError(String.join("\n", failed));
		}
	}

	private String play(String typeId, String rarityId, String seed) {
		boolean[] answered = new boolean[1];
		server.runOnServer(running -> {
			Catalog catalog = Runs.catalog();
			DungeonType type = catalog.type(typeId);
			Rarity rarity = rarityId == null ? catalog.raritiesOf(type).getFirst() : catalog.rarity(rarityId);
			Runs.start(player(running), type, rarity, 1, seed, run -> answered[0] = true);
		});
		for (int k = 0; k < 1200 && !answered[0]; k++) {
			context.waitTick();
		}
		if (!server.computeOnServer(running -> AutoPlayer.inside(player(running)))) {
			return "não abriu";
		}
		context.waitTicks(40);
		context.takeScreenshot("masmorra-" + typeId);
		if (DANGERS) {
			server.runOnServer(running -> AutoPlayer.showDangers(player(running), 60));
			context.waitTicks(40);
			context.takeScreenshot("perigos-aviso");
			context.waitTicks(60);
			context.takeScreenshot("perigos-valendo");
			return "ok";
		}
		if (GIANTS) {
			return photographGiant(typeId);
		}
		AutoPlayer bot = server.computeOnServer(running -> new AutoPlayer(player(running)));
		boolean done = false;
		for (int k = 0; k < LIMIT && !done; k++) {
			// O cliente desenha um quadro a cada tantos passos do servidor, para a partida não levar minutos de verdade.
			done = server.computeOnServer(running -> {
				boolean over = false;
				for (int step = 0; step < STEPS && !over; step++) {
					over = bot.step();
					tick(running);
				}
				return over;
			});
			context.runOnClient(client -> client.gui.setScreen(null));
			context.waitTick();
			if (PHOTO_EVERY > 0 && k % PHOTO_EVERY == PHOTO_EVERY - 1) {
				context.takeScreenshot("luta-" + typeId);
			}
		}
		String report = server.computeOnServer(running -> bot.report());
		if (!done) {
			report = "não terminou: " + report;
		} else if (!server.computeOnServer(running -> bot.won()) && report.startsWith("ok")) {
			report = "não venceu: " + report;
		}
		context.takeScreenshot("masmorra-" + typeId + "-fim");
		server.runOnServer(running -> bot.leave());
		context.waitTicks(20);
		return server.computeOnServer(running -> DungeonDimension.is(player(running).level())) ? "não voltou para casa: " + report : report;
	}

	private String photographGiant(String typeId) {
		for (int distance : new int[] {45, 75}) {
			for (int k = 0; k < 3; k++) {
				server.runOnServer(running -> AutoPlayer.face(player(running), distance, 14));
				context.waitTicks(40);
				context.takeScreenshot("gigante-" + typeId);
			}
		}
		server.runOnServer(running -> new AutoPlayer(player(running)).leave());
		context.waitTicks(20);
		return "ok";
	}

	private static void tick(MinecraftServer running) {
		try {
			Method step = MinecraftServer.class.getDeclaredMethod("tickServer", BooleanSupplier.class);
			step.setAccessible(true);
			step.invoke(running, (BooleanSupplier) () -> true);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static ServerPlayer player(MinecraftServer running) {
		return running.getPlayerList().getPlayers().getFirst();
	}
}
