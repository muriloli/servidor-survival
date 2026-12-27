package dev.servidorsurvival.player;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.ClanDirectory;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Habilidade do Curandeiro: agachado, cura a si mesmo e os colegas de clã por perto. */
public final class HealingAura {
	private static final int INTERVAL_TICKS = 60;
	private static final double RADIUS = 6;

	/** Vida recuperada por pulso de quem tem a habilidade. Só a thread do servidor usa. */
	private static final Map<UUID, Double> HEALING = new HashMap<>();

	private HealingAura() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> HEALING.clear());
		ServerTickEvents.END_SERVER_TICK.register(HealingAura::tick);
	}

	/** Chamado sempre que o perfil muda: ao entrar, comprar ou redistribuir habilidades. */
	static void update(ServerPlayer player, PlayerProfile profile, GameConfig config) {
		double amount = profile.perk(config, Effect.PERK_HEALING_AURA);

		if (amount > 0) {
			HEALING.put(player.getUUID(), amount);
		} else {
			HEALING.remove(player.getUUID());
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % INTERVAL_TICKS != 0) {
			return;
		}

		for (ServerPlayer healer : server.getPlayerList().getPlayers()) {
			Double amount = HEALING.get(healer.getUUID());

			if (amount != null && healer.isShiftKeyDown() && healer.isAlive() && !healer.isSpectator()) {
				pulse(server, healer, amount.floatValue());
			}
		}
	}

	private static void pulse(MinecraftServer server, ServerPlayer healer, float amount) {
		ring(healer);

		for (ServerPlayer target : server.getPlayerList().getPlayers()) {
			if (!receives(healer, target)) {
				continue;
			}

			target.heal(amount);
			target.level().sendParticles(ParticleTypes.HEART, target.getX(), target.getY() + 2, target.getZ(), 3, 0.4, 0.2, 0.4, 0);
		}
	}

	private static boolean receives(ServerPlayer healer, ServerPlayer target) {
		boolean ally = target == healer
				|| ClanDirectory.of(healer.getUUID()).map(clan -> clan.member(target.getUUID()).isPresent()).orElse(false);

		return ally && target.isAlive() && !target.isSpectator() && target.level() == healer.level()
				&& target.distanceToSqr(healer) <= RADIUS * RADIUS && target.getHealth() < target.getMaxHealth();
	}

	// O anel mostra o alcance, mesmo quando ninguém precisa de cura.
	private static void ring(ServerPlayer healer) {
		for (int i = 0; i < 32; i++) {
			double angle = Math.PI * 2 * i / 32;
			healer.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, healer.getX() + Math.cos(angle) * RADIUS, healer.getY() + 0.3,
					healer.getZ() + Math.sin(angle) * RADIUS, 1, 0, 0, 0, 0);
		}

		healer.level().playSound(null, healer.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, 1);
	}
}
