package dev.servidorsurvival.gametest;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.screen.ClassScreen;
import dev.servidorsurvival.firearm.Ammo;
import dev.servidorsurvival.firearm.Firearm;
import dev.servidorsurvival.firearm.FirearmItem;
import dev.servidorsurvival.firearm.Firearms;
import dev.servidorsurvival.network.ClientPayloads;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Escolhe a classe Atirador pela tela, recarrega e atira com cada arma e confere as balas gastas e o dano. */
public final class FirearmClientGameTest implements FabricClientGameTest {
	private static final int CARRIED = 128;

	private final List<String> problems = new ArrayList<>();
	private ClientGameTestContext context;
	private TestServerContext server;
	private ShootingRange range;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			range = new ShootingRange(context, server);
			context.waitFor(client -> ClientState.config() != null);
			server.runCommand("time set 6000");
			server.runCommand("gamerule spawn_mobs false");
			server.runOnServer(running -> ShootingRange.player(running).setGameMode(GameType.SURVIVAL));

			choosesTheClassAndTheWeapon();

			for (Firearm firearm : Firearm.values()) {
				reloadsAndFires(firearm);
				photographsFromOutside(firearm);
			}
		}

		if (!problems.isEmpty()) {
			throw new AssertionError(String.join("\n", problems));
		}
	}

	private void choosesTheClassAndTheWeapon() {
		sql("UPDATE players SET level = 10");

		for (String wrong : List.of("", "minecraft:diamond_sword", "servidorsurvival:iron_gatling")) {
			context.runOnClient(client -> ClientState.send(new ClientPayloads.ChooseClass("atirador", wrong)));
		}

		context.setScreen(ClassScreen::new);
		context.waitFor(client -> ClientState.profile() != null);
		context.waitTicks(20);
		check(context.computeOnClient(client -> ClientState.profile().classId().isEmpty()), "O servidor aceitou uma arma fora da lista");
		context.waitTicks(5);
		screenshot("classes");
		click("Atirador");
		context.waitTicks(3);
		screenshot("classe");
		click("Pederneira longa");
		context.waitTicks(3);
		screenshot("classe-escolhida");
		click("Escolher");
		click("Confirmar? Não tem volta");
		context.waitFor(client -> ClientState.profile().classId().equals("atirador"));
		context.waitTicks(20);
		screenshot("classe-depois");
		context.setScreen(() -> null);
		check(count(ShootingRange.item(Firearm.LONG_FLINTLOCK)) == 1, "A classe deveria entregar a Pederneira longa");
		check(count(ShootingRange.item(Firearm.HAND_CANNON)) == 0, "A classe deveria entregar só a arma escolhida");
		check(count(Firearms.ammo(Ammo.MEDIUM)) == 32, "A classe deveria entregar 32 balas médias: " + count(Firearms.ammo(Ammo.MEDIUM)));
	}

	private void reloadsAndFires(Firearm firearm) {
		String name = firearm.key();
		Firearm.Magazine magazine = firearm.magazine();
		Item bullet = Firearms.ammo(magazine.ammo());
		range.hold(new ItemStack(ShootingRange.item(firearm)));
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(15);
		screenshot(name + "-vazia");

		for (Ammo other : Ammo.values()) {
			if (other != magazine.ammo()) {
				give(Firearms.ammo(other), 64);
			}
		}

		context.getInput().holdKeyFor(options -> options.keyAttack, magazine.reloadTicks() + 10);
		check(rounds() == 0, name + " carregou com a bala errada");

		give(bullet, CARRIED);
		context.getInput().holdKey(options -> options.keyAttack);
		int step = Math.max(1, magazine.reloadTicks() / 6);

		for (int i = 0; i < 6; i++) {
			context.waitTicks(step);
			screenshot(name + "-recarga-" + i);
		}

		// Com o botão apertado, a gatling emendaria os tiros na recarga.
		for (int i = 0; i < 20 && rounds() == 0; i++) {
			context.waitTicks(1);
		}

		context.getInput().releaseKey(options -> options.keyAttack);
		check(rounds() == magazine.rounds(), name + " deveria ter " + magazine.rounds() + " tiros: " + rounds());
		check(count(bullet) == CARRIED - magazine.bullets(), name + " deveria gastar " + magazine.bullets() + " balas: sobraram " + count(bullet));
		context.waitTicks(10);
		screenshot(name + "-carregada");

		range.target();
		context.waitTicks(10);
		context.getInput().holdKey(options -> options.keyAttack);
		context.waitTicks(firearm.automatic() ? FirearmItem.SPIN_UP_TICKS + 11 : 2);
		screenshot(name + "-tiro");
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(1);
		screenshot(name + "-clarao");
		context.waitTicks(9);
		int fired = magazine.rounds() - rounds();
		double full = fired * firearm.shot().pellets() * firearm.shot().damage() / firearm.shot().share();
		float dealt = ShootingRange.TARGET_HEALTH - range.targetHealth();
		System.out.println("ARMA " + name + " tiros=" + fired + " dano=" + dealt + " de " + full);
		check(fired >= 1 && (firearm.automatic() || fired == 1), name + " deu " + fired + " tiros");
		check(dealt > full * 0.4 && dealt <= full * 1.15, name + " deveria causar perto de " + full + " de dano: " + dealt);
		range.removeTargets();
		aims(firearm);
	}

	/** Mira com o botão direito, atira mirando e confere se a visão aproximou e se um clique basta para recarregar. */
	private void aims(Firearm firearm) {
		String name = firearm.key();
		range.hold(loaded(firearm));
		give(Firearms.ammo(firearm.magazine().ammo()), CARRIED);
		range.target();
		context.waitTicks(15);
		float normal = context.computeOnClient(client -> client.gameRenderer.mainCamera().getFov());
		context.getInput().holdKey(options -> options.keyUse);
		context.waitTicks(15);
		float aimed = context.computeOnClient(client -> client.gameRenderer.mainCamera().getFov());
		screenshot(name + "-mira");
		check(Math.abs(normal / aimed - firearm.aim().zoom()) < 0.05, name + " deveria aproximar " + firearm.aim().zoom() + " vezes: " + normal / aimed);
		check(rounds() == 1, name + " atirou só com a mira");
		context.getInput().holdKeyFor(options -> options.keyAttack, firearm.automatic() ? FirearmItem.SPIN_UP_TICKS + 5 : 2);
		context.waitTicks(1);
		screenshot(name + "-mira-tiro");
		context.waitTicks(5);
		check(rounds() == 0, name + " não atirou com a mira");
		check(range.targetHealth() < ShootingRange.TARGET_HEALTH, name + " errou o alvo com a mira");
		context.getInput().holdKeyFor(options -> options.keyAttack, 1);
		context.waitTicks(firearm.magazine().reloadTicks() / 2);
		screenshot(name + "-mira-recarga");
		context.waitTicks(firearm.magazine().reloadTicks() / 2 + 10);
		check(rounds() == firearm.magazine().rounds(), name + " deveria recarregar com um clique: " + rounds());
		context.getInput().releaseKey(options -> options.keyUse);
		range.removeTargets();
		switchesAwayWhileReloading(firearm);
	}

	private void switchesAwayWhileReloading(Firearm firearm) {
		range.hold(new ItemStack(ShootingRange.item(firearm)));
		give(Firearms.ammo(firearm.magazine().ammo()), CARRIED);
		context.getInput().holdKeyFor(options -> options.keyAttack, 1);
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyHotbarSlots[8]);
		context.waitTicks(firearm.magazine().reloadTicks() + 5);
		context.getInput().pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(5);
		check(rounds() == 0, firearm.key() + " recarregou fora da mão");
	}

	private static ItemStack loaded(Firearm firearm) {
		ItemStack stack = new ItemStack(ShootingRange.item(firearm));
		stack.set(Firearms.ROUNDS, 1);
		return stack;
	}

	private void photographsFromOutside(Firearm firearm) {
		String name = firearm.key() + "-fora";
		ItemStack stack = new ItemStack(ShootingRange.item(firearm));
		range.hold(stack);
		give(Firearms.ammo(firearm.magazine().ammo()), CARRIED);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			client.options.fov().set(30);
		});
		context.waitTicks(15);
		screenshot(name + "-vazia");
		context.getInput().holdKey(options -> options.keyAttack);
		context.waitTicks(firearm.magazine().reloadTicks() / 2);
		screenshot(name + "-recarga");
		context.waitTicks(firearm.magazine().reloadTicks() / 2 + 5);
		context.getInput().releaseKey(options -> options.keyAttack);
		context.waitTicks(5);
		screenshot(name + "-carregada");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			client.options.fov().set(70);
		});
	}

	private int rounds() {
		return server.computeOnServer(running -> FirearmItem.rounds(ShootingRange.player(running).getMainHandItem()));
	}

	private void give(Item item, int count) {
		server.runOnServer(running -> ShootingRange.player(running).getInventory().add(new ItemStack(item, count)));
		context.waitTicks(2);
	}

	private int count(Item item) {
		return server.computeOnServer(running -> ShootingRange.player(running).getInventory().countItem(item));
	}

	private void click(String label) {
		Predicate<AbstractWidget> matches = button -> button.active && button.getMessage().getString().equals(label);
		context.waitFor(client -> client.gui.screen() != null && client.gui.screen().children().stream()
				.anyMatch(child -> child instanceof AbstractWidget button && matches.test(button)));
		context.runOnClient(client -> {
			AbstractWidget button = client.gui.screen().children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).filter(matches).findFirst().orElseThrow();
			client.gui.screen().mouseClicked(new MouseButtonEvent(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0,
					new MouseButtonInfo(0, 0)), false);
		});
		context.waitTicks(2);
	}

	private void screenshot(String name) {
		context.takeScreenshot("arma-" + name);
	}

	private static void sql(String sql) {
		ServidorSurvival.database().transaction(connection -> {
			try (Statement statement = connection.createStatement()) {
				return statement.executeUpdate(sql);
			}
		}).join();
	}

	private void check(boolean condition, String message) {
		if (!condition) {
			problems.add(message);
		}
	}
}
