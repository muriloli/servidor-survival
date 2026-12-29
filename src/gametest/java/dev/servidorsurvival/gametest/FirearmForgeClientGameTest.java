package dev.servidorsurvival.gametest;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.firearm.Ammo;
import dev.servidorsurvival.firearm.Firearm;
import dev.servidorsurvival.firearm.Firearms;
import dev.servidorsurvival.forge.ForgeData;
import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Atira com armas de fogo forjadas e confere os poderes. As magias só são testadas com o Spell Engine presente. */
public final class FirearmForgeClientGameTest implements FabricClientGameTest {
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

			forgedPowersReachTheTarget();

			if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
				spellsReachTheTarget();
			}

			showsEveryIcon();
		}

		if (!problems.isEmpty()) {
			throw new AssertionError(String.join("\n", problems));
		}
	}

	private void forgedPowersReachTheTarget() {
		range.target();

		for (String power : List.of("bala_brasa", "bala_gelada")) {
			ItemStack stack = new ItemStack(ShootingRange.item(Firearm.HAND_CANNON));
			stack.set(Firearms.ROUNDS, 1);
			stack.set(ForgeItems.DATA, new ForgeData(List.of(power), 0));
			range.hold(stack);
			context.waitTicks(10);
			context.getInput().holdKeyFor(options -> options.keyAttack, 2);
			context.waitTicks(8);
			boolean worked = server.computeOnServer(running -> {
				Husk husk = ShootingRange.husks(running).getFirst();
				return power.equals("bala_brasa") ? husk.isOnFire() : husk.hasEffect(MobEffects.SLOWNESS);
			});
			check(worked, "O poder " + power + " não chegou ao alvo");
		}

		range.removeTargets();
	}

	private void spellsReachTheTarget() {
		for (int option = 0; option < 2; option++) {
			int chosen = option;
			List<String> powers = server.computeOnServer(running -> ServidorSurvival.config().forge().weapon(new ItemStack(ShootingRange.item(Firearm.LONG_FLINTLOCK)))
					.orElseThrow().choices().stream().map(choices -> choices.get(chosen)).toList());
			ItemStack stack = new ItemStack(ShootingRange.item(Firearm.LONG_FLINTLOCK));
			stack.set(ForgeItems.DATA, new ForgeData(powers, ForgeTier.MAX_LEVEL - 1));
			range.hold(stack);
			context.waitTicks(20);

			for (int spell = 0; spell < 3; spell++) {
				String name = powers.get(2 * spell + 1);
				int key = spell;
				range.target();
				context.waitTicks(5);
				context.getInput().holdKey(options -> options.keyHotbarSlots[key]);
				context.waitTicks(12);
				context.takeScreenshot("magia-" + name + "-0");
				context.waitTicks(13);
				context.takeScreenshot("magia-" + name + "-1");
				context.getInput().releaseKey(options -> options.keyHotbarSlots[key]);
				context.waitTicks(25);
				context.takeScreenshot("magia-" + name + "-2");
				float dealt = ShootingRange.TARGET_HEALTH - range.targetHealth();
				boolean blind = server.computeOnServer(running -> ShootingRange.husks(running).getFirst().hasEffect(MobEffects.BLINDNESS));
				System.out.println("MAGIA " + name + " dano=" + dealt + " cegou=" + blind);
				check(dealt > 0 || blind, "A magia " + name + " não atingiu o alvo");
				range.removeTargets();
				context.waitTicks(30);
			}
		}
	}

	private void showsEveryIcon() {
		server.runOnServer(running -> {
			ServerPlayer player = ShootingRange.player(running);
			player.getInventory().clearContent();
			int slot = 9;

			for (String prefix : List.of("", "netherite_")) {
				for (Firearm firearm : Firearm.values()) {
					ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("servidorsurvival", prefix + firearm.key())));
					stack.set(Firearms.ROUNDS, firearm.magazine().rounds());
					player.getInventory().setItem(slot++, stack);
				}

				slot = 18;
			}

			for (Ammo ammo : Ammo.values()) {
				player.getInventory().setItem(27 + ammo.ordinal(), new ItemStack(Firearms.ammo(ammo), 16));
			}
		});
		context.waitTicks(5);
		context.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
		context.waitTicks(5);
		context.takeScreenshot("arma-icones");
		context.setScreen(() -> null);
	}

	private void check(boolean condition, String message) {
		if (!condition) {
			problems.add(message);
		}
	}
}
