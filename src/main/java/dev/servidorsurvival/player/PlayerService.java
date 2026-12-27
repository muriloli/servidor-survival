package dev.servidorsurvival.player;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.progress.XpGain;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

public final class PlayerService {
	private PlayerService() {
	}

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> join(listener.player));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> refreshAttributes(newPlayer));
	}

	/** Relê o perfil, reaplica os bônus e atualiza a tela do jogador. */
	public static void sync(ServerPlayer player) {
		UUID uuid = player.getUUID();

		Requests.execute(player, connection -> PlayerRepository.get(connection, uuid), profile -> {
			AttributeSync.apply(player, profile, ServidorSurvival.config());
			Requests.send(player, new ServerPayloads.Profile(profile.balance(), profile.level(), profile.seasonXp(), profile.totalXp(),
					profile.classId(), profile.statuses(), profile.skills()));
		});
	}

	/** Avisa quem está online sobre o XP recebido e comemora quem subiu de nível. */
	public static void announce(MinecraftServer server, List<XpGain> gains) {
		for (XpGain gain : gains) {
			ServerPlayer player = server.getPlayerList().getPlayer(gain.player());

			if (player == null) {
				continue;
			}

			player.sendOverlayMessage(Component.translatable("servidorsurvival.xp_gained", gain.amount()));

			if (gain.leveledUp()) {
				server.getPlayerList().broadcastSystemMessage(
						Component.translatable("servidorsurvival.level_up", player.getDisplayName(), gain.newLevel()), false);
				player.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1, player.getZ(), 60, 0.5, 0.8, 0.5, 0.3);
				player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1, 1);
			}

			sync(player);
		}
	}

	// O perfil não é enviado aqui: quem ainda não fez login no EasyAuth não deve ver o saldo da conta.
	private static void join(ServerPlayer player) {
		UUID uuid = player.getUUID();
		String name = player.getGameProfile().name();
		GameConfig config = ServidorSurvival.config();
		Requests.send(player, new ServerPayloads.Config(ConfigFiles.toJson(config)));

		Requests.execute(player, connection -> {
			PlayerRepository.recordJoin(connection, uuid, name, config.economy().startingBalance(), Instant.now());
			return PlayerRepository.get(connection, uuid);
		}, profile -> AttributeSync.apply(player, profile, config));
	}

	private static void refreshAttributes(ServerPlayer player) {
		Requests.execute(player, connection -> PlayerRepository.get(connection, player.getUUID()), profile -> {
			AttributeSync.apply(player, profile, ServidorSurvival.config());
			player.setHealth(player.getMaxHealth());
		});
	}
}
