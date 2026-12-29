package dev.servidorsurvival.firearm;

import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.network.ServerPayloads.FirearmAction;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * O gatilho de cada jogador. Um clique atira ou começa a recarga, que termina sozinha se a arma continuar na mão. A gatling gira e atira
 * enquanto ele estiver apertado.
 */
public final class FirearmTrigger {
	private static final Map<UUID, Pull> PULLS = new HashMap<>();

	private static final class Pull {
		private boolean held;
		private FirearmAction action = FirearmAction.STOP;
		private ItemStack stack = ItemStack.EMPTY;
		private int elapsed;
		private int total;
	}

	private FirearmTrigger() {
	}

	static void register() {
		// Fora do limite de pedidos: perder o aviso de que o botão foi solto deixaria a gatling atirando sozinha.
		ServerPlayNetworking.registerGlobalReceiver(ClientPayloads.FirearmTrigger.TYPE, (payload, context) -> pull(context.player(), payload.held()));
		ServerTickEvents.END_SERVER_TICK.register(FirearmTrigger::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> PULLS.remove(listener.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PULLS.clear());
	}

	private static void pull(ServerPlayer player, boolean held) {
		Pull pull = PULLS.computeIfAbsent(player.getUUID(), id -> new Pull());
		boolean pressed = held && !pull.held;
		pull.held = held;

		if (!pressed || pull.action != FirearmAction.STOP || !canShoot(player) || !(player.getMainHandItem().getItem() instanceof FirearmItem gun)) {
			return;
		}

		ItemStack stack = player.getMainHandItem();

		if (FirearmItem.rounds(stack) == 0) {
			if (gun.canReload(player)) {
				start(player, pull, FirearmAction.RELOAD, gun.reloadTicks(player));
			}
		} else if (gun.firearm().automatic()) {
			start(player, pull, FirearmAction.SPIN, 0);
		} else {
			gun.fire(player.level(), player, stack);
			player.awardStat(Stats.ITEM_USED.get(gun));
		}
	}

	private static boolean canShoot(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping();
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Pull pull = PULLS.get(player.getUUID());

			if (pull != null && pull.action != FirearmAction.STOP) {
				advance(player, pull);
			}
		}
	}

	private static void advance(ServerPlayer player, Pull pull) {
		if (!canShoot(player) || player.getMainHandItem() != pull.stack || !(pull.stack.getItem() instanceof FirearmItem gun)) {
			stop(player, pull);
			return;
		}

		pull.elapsed++;

		if (pull.action == FirearmAction.RELOAD) {
			gun.playReload(player.level(), player, pull.elapsed, pull.total);

			if (pull.elapsed >= pull.total) {
				gun.reload(player.level(), player, pull.stack);
				stop(player, pull);

				if (pull.held && gun.firearm().automatic() && FirearmItem.rounds(pull.stack) > 0) {
					start(player, pull, FirearmAction.SPIN, 0);
				}
			}
		} else if (pull.held) {
			gun.spin(player.level(), player, pull.stack, pull.elapsed);

			if (pull.stack.isEmpty() || FirearmItem.rounds(pull.stack) == 0) {
				stop(player, pull);
			}
		} else {
			stop(player, pull);
		}
	}

	private static void start(ServerPlayer player, Pull pull, FirearmAction action, int total) {
		pull.action = action;
		pull.stack = player.getMainHandItem();
		pull.elapsed = 0;
		pull.total = total;
		announce(player, action, total);
	}

	private static void stop(ServerPlayer player, Pull pull) {
		pull.action = FirearmAction.STOP;
		announce(player, FirearmAction.STOP, 0);
	}

	static void announce(Player player, FirearmAction action, int ticks) {
		ServerPayloads.FirearmUse use = new ServerPayloads.FirearmUse(player.getId(), action, ticks);
		PlayerLookup.tracking(player).forEach(watcher -> Requests.send(watcher, use));

		if (player instanceof ServerPlayer shooter) {
			Requests.send(shooter, use);
		}
	}
}
