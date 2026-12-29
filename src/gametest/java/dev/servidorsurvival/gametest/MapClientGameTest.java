package dev.servidorsurvival.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.map.MapAtlas;
import dev.servidorsurvival.client.map.Place;
import dev.servidorsurvival.client.map.Surveyor;
import dev.servidorsurvival.client.screen.MapScreen;
import dev.servidorsurvival.client.screen.BookScreen;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;

/** Explora um mundo de verdade, confere o que o mapa guardou e usa a página com o teclado e o mouse. */
public final class MapClientGameTest implements FabricClientGameTest {
	private static final int STEP = 176;

	private ClientGameTestContext context;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		context.runOnClient(client -> client.options.renderDistance().set(8));
		TestWorldSave save;

		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> settings.setSeed("cartografo")).create()) {
			save = world.getWorldSave();
			context.waitFor(client -> ClientState.config() != null);
			world.getServer().runCommand("gamemode spectator @a");
			opensWithItsOwnKey();
			explores(world);
			photographs(world);
			writesANote();
		}

		try (TestSingleplayerContext world = save.open()) {
			context.waitFor(client -> Surveyor.atlas() != null);
			check(context.computeOnClient(client -> Surveyor.atlas().isKnown(0, 0)), "O terreno explorado deveria continuar no mapa depois de sair do mundo");
			check(notes().equals(List.of("Mina de ferro")), "A anotação deveria continuar no mapa: " + notes());
		}
	}

	private void opensWithItsOwnKey() {
		context.waitTicks(40);
		context.getInput().pressKey(InputConstants.KEY_M);
		context.waitForScreen(MapScreen.class);

		for (int i = 0; i < 6; i++) {
			context.takeScreenshot("abrir_%02d".formatted(i));
			waitMillis(200);
		}

		waitMillis(600);
		context.waitTicks(2);
		photograph("comeco");
		context.getInput().pressKey(InputConstants.KEY_M);
		context.waitTick();
		check(context.computeOnClient(client -> client.gui.screen() == null), "M deveria fechar o mapa");
		waitMillis(600);
		context.waitTicks(2);
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitFor(client -> client.gui.screen() instanceof BookScreen && !(client.gui.screen() instanceof MapScreen));
		context.getInput().pressKey(InputConstants.KEY_M);
		context.waitForScreen(MapScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		waitMillis(600);
		context.waitTicks(2);
	}

	private void explores(TestSingleplayerContext world) {
		for (int row = -1; row <= 0; row++) {
			for (int column = -1; column <= 1; column++) {
				int x = (row % 2 == 0 ? column : -column) * STEP;
				world.getServer().runCommand("tp @a " + x + " 140 " + row * STEP);
				waitForLand(x, row * STEP);
			}
		}

		world.getServer().runCommand("tp @a 0 140 0");
		context.waitTicks(20);
	}

	private void waitForLand(int x, int z) {
		context.waitFor(client -> Surveyor.atlas() != null && Surveyor.atlas().isKnown(x + 100, z) && Surveyor.atlas().isKnown(x - 100, z) && Surveyor.atlas().isKnown(x, z + 100), 600);
	}

	private void photographs(TestSingleplayerContext world) {
		context.setScreen(MapScreen::new);
		showsLandAndClan(world);
		context.takeScreenshot("perto");
		scroll(1);
		photograph("bem_perto");
		scroll(-1);
		scroll(-1);
		photograph("medio");
		scroll(-1);
		scroll(-1);
		photograph("longe");
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(5);
		photograph("longe_1080p");
		scroll(1);
		scroll(1);
		photograph("medio_1080p");
		scroll(1);
		showsLandAndClan(world);
		context.takeScreenshot("perto_1080p");
		context.getInput().resizeWindow(640, 480);
		context.waitTicks(5);
		photograph("estreita");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(5);
	}

	/** Sozinho no mundo não há clã nem terreno, então o servidor manda um de mentira, que vale até o próximo pedido da tela. */
	private void showsLandAndClan(TestSingleplayerContext world) {
		context.waitTicks(5);
		world.getServer().runOnServer(server -> {
			List<ChunkPos> own = new ArrayList<>();

			for (int x = 2; x < 9; x++) {
				for (int z = -6; z < -1; z++) {
					if (x + z < 6) {
						own.add(new ChunkPos(x, z));
					}
				}
			}

			Requests.send(server.getPlayerList().getPlayers().getFirst(), new ServerPayloads.MapInfo(Identifier.withDefaultNamespace("overworld"),
					Optional.of(new BlockPos(-120, 70, 60)), Optional.of(new BlockPos(80, 70, -60)),
					List.of(new ServerPayloads.MapMember(new UUID(3, 4), "Ana", 170, 40)), own, List.of()));
		});
		context.waitFor(client -> ClientState.map() != null && !ClientState.map().members().isEmpty());
		context.waitTick();
	}

	private void scroll(double amount) {
		cursor(180, 100);
		context.getInput().scroll(amount);
		context.waitTicks(6);
	}

	private void writesANote() {
		cursor(110, 80);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(2);
		check(context.computeOnClient(client -> client.gui.screen().getFocused() instanceof EditBox), "O nome da anotação deveria estar em foco");
		context.getInput().typeChars("Mina de ferro");
		context.getInput().pressKey(InputConstants.KEY_M);
		context.waitTicks(2);
		check(context.computeOnClient(client -> client.gui.screen() instanceof MapScreen), "M dentro do nome não deveria fechar o mapa");
		cursor(272, 42);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		photograph("anotando");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(2);
		check(notes().equals(List.of("Mina de ferro")), "Enter deveria guardar a anotação: " + notes());

		cursor(110, 80);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(2);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		check(context.computeOnClient(client -> client.gui.screen() instanceof MapScreen), "Esc deveria fechar só o papel da anotação");

		cursor(180, 120);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		cursor(230, 140);
		context.waitTick();
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		cursor(160, 98);
		photograph("anotado_e_arrastado");
	}

	private List<String> notes() {
		return context.computeOnClient(client -> {
			MapAtlas atlas = Surveyor.atlas();
			return atlas.places().stream().filter(Place::isNote).map(Place::name).toList();
		});
	}

	/** Posição contada a partir do canto das páginas, como no código da tela. */
	private void cursor(double x, double y) {
		double[] target = context.computeOnClient(client -> {
			Screen screen = client.gui.screen();
			float shrink = Math.min(1, Math.min(screen.width / 427f, screen.height / 240f));
			int left = Math.round(screen.width / shrink - 373) / 2 + 6;
			int top = Math.round(screen.height / shrink - 224) / 2 + 6;
			double pixels = shrink * client.getWindow().getGuiScale();
			return new double[] {(left + x) * pixels, (top + y) * pixels};
		});
		context.getInput().setCursorPos(target[0], target[1]);
		context.waitTick();
	}

	private void photograph(String name) {
		context.waitTicks(4);
		context.takeScreenshot(name);
	}

	/** As folhas andam pelo relógio, não pelos ticks. */
	private static void waitMillis(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
