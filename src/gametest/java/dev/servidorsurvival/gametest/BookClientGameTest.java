package dev.servidorsurvival.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.screen.BookScreen;
import dev.servidorsurvival.client.screen.ClanScreen;
import dev.servidorsurvival.client.screen.ClassScreen;
import dev.servidorsurvival.client.screen.ContractsScreen;
import dev.servidorsurvival.client.screen.ForgePage;
import dev.servidorsurvival.client.screen.ForgeScreen;
import dev.servidorsurvival.client.screen.GraphicsScreen;
import dev.servidorsurvival.client.screen.MapScreen;
import dev.servidorsurvival.client.screen.MarketScreen;
import dev.servidorsurvival.client.screen.ProfileScreen;
import dev.servidorsurvival.client.screen.QuestsScreen;
import dev.servidorsurvival.client.screen.SellScreen;
import dev.servidorsurvival.client.screen.SkillsPage;
import dev.servidorsurvival.client.screen.SkillsScreen;
import dev.servidorsurvival.client.screen.StatusScreen;
import dev.servidorsurvival.config.QuestDefinition;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.quest.QuestTracker;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Abre, folheia e fecha o livro com o teclado e o mouse, e fotografa cada página. */
public final class BookClientGameTest implements FabricClientGameTest {
	private static final int FLIP_FRAMES = 14;

	private ClientGameTestContext context;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(client -> ClientState.config() != null);
			photographPages("sem_classe");
			ServidorSurvival.database().transaction(connection -> {
				try (Statement statement = connection.createStatement()) {
					for (String skill : List.of("golpe_firme", "maos_rapidas", "folego", "disciplina", "sangue_quente")) {
						statement.executeUpdate("INSERT INTO player_skills (player, skill_id) SELECT uuid, '" + skill + "' FROM players");
					}

					return statement.executeUpdate("UPDATE players SET balance = 48250, level = 32, season_xp = 8300, total_xp = 8300, class_id = 'guerreiro'");
				}
			}).join();
			world.getServer().runOnServer(running -> running.getPlayerList().getPlayers().getFirst().getInventory().add(new ItemStack(Items.DIAMOND_AXE)));
			context.setScreen(ProfileScreen::new);
			context.waitFor(client -> ClientState.profile().classId().equals("guerreiro"));
			photographPages("720p");

			sealsTheFinishedQuest(world.getServer());
			world.getServer().runCommand("temporada semana 3");
			context.waitFor(client -> ClientState.season() != null && ClientState.season().week() == 3);
			context.setScreen(ProfileScreen::new);
			photograph("temporada");
			opensTurnsAndCloses();
			typingDoesNotCloseTheBook();
			wideScreensComeBack();

			context.getInput().resizeWindow(1920, 1080);
			context.waitTicks(5);
			photographPages("1080p");
			context.getInput().resizeWindow(640, 480);
			context.waitTicks(5);
			context.setScreen(MarketScreen::new);
			photograph("estreita");
			clickRibbon("Quests");
			context.waitForScreen(QuestsScreen.class);
			context.getInput().resizeWindow(854, 480);
			context.waitTicks(5);
		}
	}

	private void photographPages(String name) {
		Map<String, Supplier<Screen>> pages = new LinkedHashMap<>();
		pages.put("1_perfil", ProfileScreen::new);
		pages.put("2_status", StatusScreen::new);
		pages.put("3_arvore", SkillsPage::new);
		pages.put("4_classe", ClassScreen::new);
		pages.put("5_forja", ForgePage::new);
		pages.put("6_mercado", MarketScreen::new);
		pages.put("6b_vender", SellScreen::new);
		pages.put("7_quests", QuestsScreen::new);
		pages.put("7b_contratos", ContractsScreen::new);
		pages.put("8_cla", ClanScreen::new);
		pages.put("9_mapa", MapScreen::new);
		pages.put("10_video", GraphicsScreen::new);
		pages.forEach((page, screen) -> {
			context.setScreen(screen);
			context.waitTicks(4);
			photograph(name + "_" + page);
		});
	}

	/** A quest termina com a página aberta, que é quando o lacre cai. */
	private void sealsTheFinishedQuest(TestServerContext server) {
		context.setScreen(QuestsScreen::new);
		context.waitFor(client -> ClientState.quests() != null && !ClientState.quests().entries().isEmpty());
		ServerPayloads.QuestEntry daily = context.computeOnClient(client -> ClientState.quests().entries().stream()
				.filter(entry -> ClientState.config().quest(entry.questId()).orElseThrow().kind() == QuestDefinition.Kind.DAILY).findFirst().orElseThrow());
		ServidorSurvival.database().transaction(connection -> {
			try (Statement statement = connection.createStatement()) {
				return statement.executeUpdate("INSERT INTO quest_progress (owner, quest_id, period, progress, completed_at) SELECT uuid, '" + daily.questId() + "', '"
						+ daily.period() + "', 99, 1 FROM players");
			}
		}).join();
		server.runOnServer(running -> QuestTracker.refresh(running.getPlayerList().getPlayers().getFirst()));
		context.waitFor(client -> ClientState.quests().entries().stream().anyMatch(ServerPayloads.QuestEntry::completed));
		context.takeScreenshot("lacre_caindo");
		waitMillis(300);
		photograph("lacre");
	}

	private void opensTurnsAndCloses() {
		context.setScreen(ProfileScreen::new);
		context.waitTicks(2);
		context.setScreen(() -> null);
		context.getInput().pressKey(InputConstants.KEY_R);
		photographFlip("abrir");
		check(context.computeOnClient(client -> client.gui.screen() instanceof ProfileScreen), "O livro deveria abrir no último capítulo");

		clickRibbon("Clã");
		context.waitForScreen(ClanScreen.class);
		photographFlip("folhear");
		clickRibbon("Forja");
		context.waitTick();
		clickRibbon("Mercado");
		context.waitForScreen(MarketScreen.class);
		context.getInput().pressKey(InputConstants.KEY_LEFT);
		context.waitForScreen(ForgePage.class);
		photographFlip("voltar");

		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitTick();
		check(context.computeOnClient(client -> client.gui.screen() == null), "Fechar deveria devolver o jogo na hora");
		photographFlip("fechar");
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitForScreen(ForgePage.class);
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitForScreen(ForgePage.class);
		waitMillis(2500);
		photograph("reaberto");
	}

	private void typingDoesNotCloseTheBook() {
		context.setScreen(MarketScreen::new);
		context.waitTicks(2);
		context.runOnClient(client -> client.gui.screen().setFocused(client.gui.screen().children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow()));
		context.getInput().typeChars("er");
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitTicks(20);
		check(context.computeOnClient(client -> client.gui.screen() instanceof MarketScreen && client.gui.screen().getFocused() instanceof EditBox),
				"A busca deveria continuar aberta e em foco");
		photograph("busca");
	}

	private void wideScreensComeBack() {
		context.setScreen(SkillsPage::new);
		context.waitTicks(2);
		press("Abrir a árvore inteira");
		context.waitForScreen(SkillsScreen.class);
		photograph("arvore_inteira");
		press("Voltar ao livro");
		context.waitForScreen(SkillsPage.class);
		context.setScreen(ForgePage::new);
		context.waitTicks(2);
		press("Ir para a forja");
		context.waitForScreen(ForgeScreen.class);
		photograph("forja_inteira");
		press("Voltar ao livro");
		context.waitForScreen(ForgePage.class);
	}

	private void press(String label) {
		context.runOnClient(client -> button(client.gui.screen(), label).onPress(null));
		context.waitTicks(2);
	}

	/** Clica com o mouse de verdade, para passar pela conversão de tamanho do livro. */
	private void clickRibbon(String label) {
		double[] target = context.computeOnClient(client -> {
			Screen screen = client.gui.screen();
			Button ribbon = button(screen, label);
			double shrink = Math.min(1, Math.min(screen.width / 427f, screen.height / 240f)) * client.getWindow().getGuiScale();
			return new double[] {(ribbon.getX() + ribbon.getWidth() / 2.0) * shrink, (ribbon.getY() + ribbon.getHeight() / 2.0) * shrink};
		});
		context.getInput().setCursorPos(target[0], target[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
	}

	private static Button button(Screen screen, String label) {
		return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
				.filter(button -> button.getMessage().getString().equals(label)).findFirst().orElseThrow();
	}

	private void photographFlip(String name) {
		for (int i = 0; i < FLIP_FRAMES; i++) {
			context.takeScreenshot("%s_%02d".formatted(name, i));
			waitMillis(60);
		}

		waitMillis(1500);
		context.waitTicks(2);
	}

	private void photograph(String name) {
		context.waitTicks(2);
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
