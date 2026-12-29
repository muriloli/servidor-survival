package dev.servidorsurvival.compat;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.ClanDirectory;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.claims.api.IServerClaimsManagerAPI;
import xaero.pac.common.server.player.config.api.v2.IPlayerConfigAPI;
import xaero.pac.common.server.player.config.api.v2.PlayerConfigOptions;

/**
 * O coração do clã aumenta o limite de terreno de cada membro. O limite de quem joga solo é o {@code maxPlayerClaims} do outro mod.
 * O bônus fica gravado lá, para valer também com o dono desligado.
 */
final class ClaimLimits {
	private static @Nullable MinecraftServer server;

	private ClaimLimits() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(starting -> server = starting);
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> server = null);
		ServerPlayConnectionEvents.JOIN.register((listener, sender, running) -> {
			update(running, listener.player.getUUID());
			warnIfOver(running, listener.player);
		});
		ClanDirectory.onChange(players -> {
			MinecraftServer running = server;

			if (running != null) {
				players.forEach(player -> changed(running, player));
			}
		});
	}

	static boolean isClaimed(ServerLevel level, BlockPos at) {
		return OpenPACServerAPI.get(level.getServer()).getServerClaimsManager().get(level.dimension().identifier(), at) != null;
	}

	private static void changed(MinecraftServer running, UUID uuid) {
		ServerPlayer player = running.getPlayerList().getPlayer(uuid);

		if (update(running, uuid) < 0 && player != null) {
			warnIfOver(running, player);
		}
	}

	/** Devolve quanto o limite mudou. */
	private static int update(MinecraftServer running, UUID uuid) {
		IPlayerConfigAPI config = OpenPACServerAPI.get(running).getPlayerConfigManager().getLoadedConfig(uuid);
		int before = config.getEffective(PlayerConfigOptions.BONUS_CHUNK_CLAIMS);
		int bonus = ClanDirectory.of(uuid).map(clan -> clan.claimBonus(ServidorSurvival.config().clans())).orElse(0);

		if (bonus != before) {
			config.tryToSet(PlayerConfigOptions.BONUS_CHUNK_CLAIMS, bonus);
		}

		return bonus - before;
	}

	private static void warnIfOver(MinecraftServer running, ServerPlayer player) {
		OpenPACServerAPI claims = OpenPACServerAPI.get(running);
		IServerClaimsManagerAPI manager = claims.getServerClaimsManager();
		UUID uuid = player.getUUID();

		if (!manager.hasPlayerInfo(uuid)) {
			return;
		}

		int claimed = manager.getPlayerInfo(uuid).getClaimCount();
		int limit = manager.getPlayerBaseClaimLimit(uuid)
				+ claims.getPlayerConfigManager().getLoadedConfig(uuid).getEffective(PlayerConfigOptions.BONUS_CHUNK_CLAIMS);

		if (claimed > limit) {
			player.sendSystemMessage(Component.translatable("servidorsurvival.land_over_limit", claimed, limit, claimed - limit));
		}
	}
}
