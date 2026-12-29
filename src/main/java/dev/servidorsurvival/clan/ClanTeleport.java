package dev.servidorsurvival.clan;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.TeleportRules;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.season.SeasonService;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Teleporte até um colega de clã, depois de um tempo parado. Mover, lutar ou começar a guerra cancela. */
public final class ClanTeleport {
	private static final int TICKS_PER_SECOND = 20;
	private static final double MAX_MOVE_SQUARED = 0.25;

	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	private static final Map<UUID, Integer> LAST_TELEPORT = new HashMap<>();
	private static final Map<UUID, Integer> LAST_COMBAT = new HashMap<>();

	private record Pending(UUID target, ServerPlayer player, Vec3 start, int readyAt) {
	}

	private ClanTeleport() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			PENDING.clear();
			LAST_TELEPORT.clear();
			LAST_COMBAT.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (source.getEntity() instanceof LivingEntity attacker && attacker != entity) {
				markCombat(entity);
				markCombat(attacker);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(ClanTeleport::tick);
	}

	static void start(ServerPlayer player, String targetName) {
		MinecraftServer server = player.level().getServer();
		TeleportRules rules = ServidorSurvival.config().teleport();
		ServerPlayer target = server.getPlayerList().getPlayerByName(targetName);
		Refusal refusal = check(player, target, targetName);
		int cooldownLeft = LAST_TELEPORT.containsKey(player.getUUID())
				? LAST_TELEPORT.get(player.getUUID()) + rules.cooldownMinutes() * 60 * TICKS_PER_SECOND - server.getTickCount() : 0;

		if (refusal == null && cooldownLeft > 0) {
			refusal = new Refusal("teleport_cooldown", Math.ceilDiv(cooldownLeft, 60 * TICKS_PER_SECOND));
		}

		if (refusal != null) {
			Requests.refuse(player, refusal);
			return;
		}

		PENDING.put(player.getUUID(), new Pending(target.getUUID(), player, player.position(), server.getTickCount() + rules.standStillSeconds() * TICKS_PER_SECOND));
		Requests.succeed(player, "teleport_started", rules.standStillSeconds());
	}

	private static void tick(MinecraftServer server) {
		PENDING.values().removeIf(pending -> advance(server, pending));
	}

	/** Devolve verdadeiro quando o pedido terminou, com sucesso ou não. */
	private static boolean advance(MinecraftServer server, Pending pending) {
		ServerPlayer player = pending.player();

		if (player.hasDisconnected() || !player.isAlive()) {
			return true;
		}

		ServerPlayer target = server.getPlayerList().getPlayer(pending.target());
		Refusal refusal = player.position().distanceToSqr(pending.start()) > MAX_MOVE_SQUARED ? new Refusal("teleport_moved") : check(player, target, "");

		if (refusal != null) {
			Requests.refuse(player, refusal);
			return true;
		}

		if (server.getTickCount() < pending.readyAt()) {
			return false;
		}

		LAST_TELEPORT.put(player.getUUID(), server.getTickCount());
		player.teleport(new TeleportTransition(target.level(), target.position(), Vec3.ZERO, target.getYRot(), target.getXRot(),
				TeleportTransition.PLAY_PORTAL_SOUND));
		return true;
	}

	private static @Nullable Refusal check(ServerPlayer player, @Nullable ServerPlayer target, String targetName) {
		if (target == null || target == player) {
			return new Refusal("unknown_player", target == null ? targetName : player.getGameProfile().name());
		}

		Clan clan = ClanDirectory.of(player.getUUID()).orElse(null);

		if (clan == null || clan.member(target.getUUID()).isEmpty()) {
			return new Refusal("teleport_not_clan");
		}

		if (DungeonDimension.is(player.level()) || DungeonDimension.is(target.level())) {
			return new Refusal("teleport_dungeon");
		}

		if (SeasonService.isWarOpen()) {
			return new Refusal("teleport_war");
		}

		if (isInCombat(player) || isInCombat(target)) {
			return new Refusal("teleport_combat");
		}

		if (!target.isAlive() || target.isSpectator() || !target.onGround()) {
			return new Refusal("teleport_target_unsafe");
		}

		return SeasonService.isClosedFor(player, target.level()) ? new Refusal("teleport_closed") : null;
	}

	private static void markCombat(LivingEntity entity) {
		if (entity instanceof ServerPlayer player) {
			LAST_COMBAT.put(player.getUUID(), player.level().getServer().getTickCount());
		}
	}

	private static boolean isInCombat(ServerPlayer player) {
		Integer last = LAST_COMBAT.get(player.getUUID());
		return last != null && player.level().getServer().getTickCount() - last < ServidorSurvival.config().teleport().combatSeconds() * TICKS_PER_SECOND;
	}
}
