package dev.servidorsurvival.gametest;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.compat.SpellCasting;
import dev.servidorsurvival.client.screen.HotbarHider;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Conjurar magia mostra a hotbar. Só roda com a RPG Series presente ({@code -Dfabric.addMods}). */
public final class SpellHotbarClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("wizards")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(client -> ClientState.config() != null);
			world.getServer().runOnServer(running -> {
				ServerPlayer player = running.getPlayerList().getPlayers().getFirst();
				player.setGameMode(GameType.SURVIVAL);
				player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("wizards:staff_fire"))));
				player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("runes:fire_stone")), 16));
			});
			context.waitTicks(10);
			context.waitFor(client -> HotbarHider.isHidden());
			context.waitTicks(3);
			context.takeScreenshot("magia_hotbar_escondida");

			context.getInput().holdKey(options -> options.keyUse);
			context.waitFor(client -> SpellCasting.isCasting(client.player));
			context.waitTicks(8);
			context.takeScreenshot("magia_conjurando");

			if (context.computeOnClient(client -> HotbarHider.isHidden())) {
				throw new AssertionError("Conjurar deveria mostrar a hotbar");
			}

			context.getInput().releaseKey(options -> options.keyUse);
		}
	}
}
