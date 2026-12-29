package dev.servidorsurvival.client.firearm;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.firearm.FirearmItem;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.network.ServerPayloads.FirearmAction;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Botão esquerdo no gatilho e direito na mira, e o que cada jogador por perto está fazendo com a arma. */
public final class FirearmControls {
	private static final float AIM_PER_TICK = 0.25f;

	private record Running(FirearmAction action, int startTick, int ticks) {
	}

	private static final Map<Integer, Running> RUNNING = new HashMap<>();
	private static boolean triggerHeld;
	private static float aim;
	private static float previousAim;

	private FirearmControls() {
	}

	static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(FirearmControls::tick);
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> holdsFirearm(player));
		ClientPlayNetworking.registerGlobalReceiver(ServerPayloads.FirearmUse.TYPE, (payload, context) -> {
			if (context.player().level().getEntity(payload.shooterId()) instanceof LivingEntity shooter) {
				receive(shooter, payload);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			RUNNING.clear();
			triggerHeld = false;
		});
	}

	private static void receive(LivingEntity shooter, ServerPayloads.FirearmUse use) {
		switch (use.action()) {
			case SHOT -> {
				FirearmMotion.kick(shooter);
				FirearmMuzzle.flash(shooter);
			}
			case RELOAD, SPIN -> RUNNING.put(shooter.getId(), new Running(use.action(), shooter.tickCount, use.ticks()));
			case STOP -> RUNNING.remove(shooter.getId());
		}
	}

	private static void tick(Minecraft client) {
		if (client.player == null) {
			return;
		}

		boolean holding = holdsFirearm(client.player) && client.gui.screen() == null;
		boolean clicked = false;

		while (holding && client.options.keyAttack.consumeClick()) {
			clicked = true;
		}

		boolean held = holding && client.options.keyAttack.isDown();

		// Um clique mais curto que um tick já foi solto, mas ainda conta.
		if (clicked && triggerHeld) {
			trigger(false);
		}

		if (clicked || held != triggerHeld) {
			trigger(clicked || held);
		}

		if (triggerHeld && !held) {
			trigger(false);
		}

		previousAim = aim;
		aim = Mth.clamp(aim + (FirearmItem.isAiming(client.player) && !isReloading(client.player.getId()) ? AIM_PER_TICK : -AIM_PER_TICK), 0, 1);
	}

	private static void trigger(boolean held) {
		triggerHeld = held;
		ClientState.send(new ClientPayloads.FirearmTrigger(held));
	}

	private static boolean holdsFirearm(Player player) {
		return !player.isSpectator() && player.getMainHandItem().getItem() instanceof FirearmItem;
	}

	static boolean isReloading(int shooter) {
		return RUNNING.get(shooter) instanceof Running running && running.action() == FirearmAction.RELOAD;
	}

	public static boolean isReloading(LivingEntity shooter) {
		return isReloading(shooter.getId());
	}

	static boolean isReloading(LivingEntity shooter, ItemStack stack) {
		return isReloading(shooter) && ItemStack.isSameItem(shooter.getMainHandItem(), stack);
	}

	static boolean isSpinning(LivingEntity shooter, ItemStack stack) {
		return RUNNING.get(shooter.getId()) instanceof Running running && running.action() == FirearmAction.SPIN && ItemStack.isSameItem(shooter.getMainHandItem(), stack);
	}

	/** Recarregando ou girando os canos, o jogador anda devagar e não corre, como ao mirar. */
	public static boolean isBusy(LivingEntity shooter) {
		return RUNNING.containsKey(shooter.getId()) && shooter.getMainHandItem().getItem() instanceof FirearmItem;
	}

	static float ticksRunning(LivingEntity shooter) {
		Running running = RUNNING.get(shooter.getId());
		return running == null ? 0 : shooter.tickCount - running.startTick() + partialTick();
	}

	public static float reloadProgress(LivingEntity shooter) {
		Running running = RUNNING.get(shooter.getId());
		return running == null ? 0 : Math.min(1, ticksRunning(shooter) / Math.max(1, running.ticks()));
	}

	/** De 0, arma na posição normal, a 1, mirando. */
	static float aim() {
		return (float) Mth.smoothstep(Mth.lerp(partialTick(), previousAim, aim));
	}

	public static float zoom(Player player) {
		return player.getMainHandItem().getItem() instanceof FirearmItem gun ? Mth.lerp(aim(), 1, gun.firearm().aim().zoom()) : 1;
	}

	static float partialTick() {
		return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
	}
}
