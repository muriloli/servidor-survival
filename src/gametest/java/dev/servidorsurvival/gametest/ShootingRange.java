package dev.servidorsurvival.gametest;

import dev.servidorsurvival.firearm.Firearm;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** Jogador parado e um alvo sem armadura à frente dele, para medir as armas de fogo. */
record ShootingRange(ClientGameTestContext context, TestServerContext server) {
	static final float TARGET_HEALTH = 500;

	void hold(ItemStack stack) {
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			player.getInventory().clearContent();
			player.setItemInHand(InteractionHand.MAIN_HAND, stack);
			player.connection.teleport(0.5, player.getY(), 0.5, 0, 0);
		});
		context.waitTicks(3);
	}

	void target() {
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			Husk husk = EntityTypes.HUSK.create(player.level(), EntitySpawnReason.COMMAND);
			husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(TARGET_HEALTH);
			husk.getAttribute(Attributes.ARMOR).setBaseValue(0);
			husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
			husk.setHealth(TARGET_HEALTH);
			husk.setNoAi(true);
			husk.setPos(0.5, player.getY(), 4.5);
			player.level().addFreshEntity(husk);
		});
	}

	void removeTargets() {
		server.runOnServer(running -> husks(running).forEach(Husk::discard));
	}

	float targetHealth() {
		return server.computeOnServer(running -> husks(running).getFirst().getHealth());
	}

	static List<Husk> husks(MinecraftServer running) {
		return player(running).level().getEntitiesOfClass(Husk.class, new AABB(-20, -80, -20, 20, 100, 20));
	}

	static Item item(Firearm firearm) {
		return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("servidorsurvival", firearm.key()));
	}

	static ServerPlayer player(MinecraftServer running) {
		return running.getPlayerList().getPlayers().getFirst();
	}

}
