package dev.servidorsurvival.gametest;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.DungeonType;
import dev.servidorsurvival.dungeon.portal.PortalKind;
import dev.servidorsurvival.dungeon.portal.Portals;
import dev.servidorsurvival.dungeon.play.Runs;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Fotografa os portais dormindo e acordados e entra em um deles. A variável {@code PORTAIS} escolhe quais; sem ela vai um só. */
public final class PortalClientGameTest implements FabricClientGameTest {
	private static final int ARRIVE = 1200;

	private ClientGameTestContext context;
	private TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("MASMORRAS") != null && System.getenv("PORTAIS") == null) {
			return;
		}
		this.context = context;
		context.runOnClient(client -> {
			client.options.enableVsync().set(false);
			client.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			client.options.renderDistance().set(12);
			client.options.simulationDistance().set(6);
		});
		String chosen = System.getenv().getOrDefault("PORTAIS", "comum");
		List<PortalKind> kinds = Arrays.stream(PortalKind.values()).filter(kind -> chosen.equals("todos") || List.of(chosen.split(",")).contains(kind.id)).toList();
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			server = world.getServer();
			context.waitFor(client -> ClientState.config() != null);
			BlockPos start = server.computeOnServer(running -> player(running).blockPosition());
			for (PortalKind kind : kinds) {
				photograph(kind, start);
			}
			enter(kinds.getLast(), start);
		}
		try (TestSingleplayerContext world = save.open()) {
			if (world.getServer().computeOnServer(Portals::closeAll) != 1) {
				throw new AssertionError("O portal não foi guardado com o mundo");
			}
		}
		ServidorSurvival.LOGGER.info("MASMORRA portais | ok");
	}

	private void photograph(PortalKind kind, BlockPos start) {
		server.runOnServer(running -> {
			Portals.closeAll(running);
			ServerPlayer player = player(running);
			player.setGameMode(GameType.SPECTATOR);
			player.teleportTo(running.overworld(), start.getX() + 0.5, start.getY(), start.getZ() + 0.5, Set.of(), 180, 0, true);
			Portals.place(player, kind, type(kind), Runs.catalog().rarity(kind.rarity));
		});
		context.waitTicks(60);
		stand(kind, start, kind.wake + 3);
		context.waitTicks(80);
		context.takeScreenshot("portal-" + kind.id + "-dormindo");
		server.runOnServer(running -> player(running).setGameMode(GameType.CREATIVE));
		stand(kind, start, kind.open);
		context.waitTicks(110);
		context.takeScreenshot("portal-" + kind.id + "-acordado");
	}

	/** O portal fica ao norte do ponto de partida, virado para o jogador. */
	private void stand(PortalKind kind, BlockPos start, int distance) {
		server.runOnServer(running -> player(running).teleportTo(running.overworld(), start.getX() + 0.5, start.getY() + 1, start.getZ() + 0.5 - (kind.wake + 6) + distance, Set.of(), 180,
				(float) -Math.toDegrees(Math.atan2(kind.radius * 0.45, distance)), true));
	}

	private void enter(PortalKind kind, BlockPos start) {
		stand(kind, start, kind.door + 1);
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(10);
		context.takeScreenshot("portal-pergunta");
		context.getInput().pressKey('1');
		context.waitFor(client -> client.level != null && DungeonDimension.is(client.level), ARRIVE);
		context.waitTicks(45);
		context.takeScreenshot("portal-dentro");
		context.getInput().pressKey('M');
		context.waitTicks(5);
		context.takeScreenshot("portal-mapa");
	}

	private static DungeonType type(PortalKind kind) {
		Catalog catalog = Runs.catalog();
		return catalog.types().stream().filter(DungeonType::vast).filter(type -> kind.id.equals(type.portal)).findFirst().orElseGet(() -> catalog.type("cripta"));
	}

	private static ServerPlayer player(MinecraftServer running) {
		return running.getPlayerList().getPlayers().getFirst();
	}
}
