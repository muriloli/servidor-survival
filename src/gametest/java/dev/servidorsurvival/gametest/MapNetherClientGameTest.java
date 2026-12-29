package dev.servidorsurvival.gametest;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.map.MapAtlas;
import dev.servidorsurvival.client.map.Place;
import dev.servidorsurvival.client.map.Stamp;
import dev.servidorsurvival.client.map.Surveyor;
import dev.servidorsurvival.client.screen.MapScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Em uma dimensão com teto, o mapa mostra as cavernas em volta do jogador e marca os portais que ele viu. */
public final class MapNetherClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> settings.setSeed("cartografo")).create()) {
			context.waitFor(client -> ClientState.config() != null);
			TestServerContext server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("temporada iniciar");
			server.runCommand("temporada semana 4");
			context.waitFor(client -> ClientState.season() != null && ClientState.season().week() == 4);
			server.runCommand("execute in minecraft:the_nether run tp @a 0 40 0");
			context.waitFor(client -> client.level != null && client.level.dimension().identifier().getPath().equals("the_nether"), 400);

			for (int x = 0; x <= 160; x += 40) {
				int from = x;
				server.runCommand("execute in minecraft:the_nether run tp @a " + x + " 40 " + x / 2);
				context.waitFor(client -> Surveyor.atlas() != null && Surveyor.atlas().isKnown(from + 40, from / 2), 400);
			}

			context.waitFor(client -> client.level.getChunkSource().getChunk(9, 4, ChunkStatus.FULL, false) != null, 400);
			server.runCommand("execute in minecraft:the_nether run fill 150 38 78 153 42 78 minecraft:obsidian");
			server.runCommand("execute in minecraft:the_nether run fill 151 39 78 152 41 78 minecraft:nether_portal");
			context.waitFor(client -> hasPortal(Surveyor.atlas()), 200);
			context.setScreen(MapScreen::new);
			context.waitTicks(10);
			context.takeScreenshot("nether");

			context.setScreen(() -> null);
			server.runCommand("execute in minecraft:the_nether run fill 150 38 78 153 42 78 minecraft:air");
			context.waitFor(client -> !hasPortal(Surveyor.atlas()), 200);
		}
	}

	private static boolean hasPortal(MapAtlas atlas) {
		return atlas.places().stream().map(Place::stamp).anyMatch(Stamp.NETHER_PORTAL::equals);
	}
}
