package dev.servidorsurvival.map;

import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.clan.ClanDirectory;
import dev.servidorsurvival.compat.ClaimsCompat;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/** Conta ao mapa do livro só o que é do jogador ou do clã dele. O terreno explorado fica no cliente. */
public final class MapService {
	private MapService() {
	}

	public static void send(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		String dimension = player.level().dimension().identifier().toString();
		Optional<Clan> clan = ClanDirectory.of(player.getUUID());
		List<UUID> colleagues = clan.stream().flatMap(own -> own.members().stream()).map(Clan.Member::uuid).filter(member -> !member.equals(player.getUUID())).toList();
		Set<ChunkPos> ownLand = ClaimsCompat.territoryOf(server, player.getUUID()).in(dimension);
		Set<ChunkPos> clanLand = new HashSet<>();
		colleagues.forEach(member -> clanLand.addAll(ClaimsCompat.territoryOf(server, member).in(dimension)));

		Requests.send(player, new ServerPayloads.MapInfo(
				player.level().dimension().identifier(),
				Optional.ofNullable(player.getRespawnConfig()).map(ServerPlayer.RespawnConfig::respawnData).filter(bed -> bed.dimension() == player.level().dimension()).map(bed -> bed.pos()),
				clan.map(Clan::heart).filter(heart -> heart.dimension().equals(dimension)).map(heart -> new BlockPos(heart.x(), heart.y(), heart.z())),
				colleagues.stream().map(server.getPlayerList()::getPlayer).filter(Objects::nonNull)
						.filter(member -> member.level() == player.level() && !member.isSpectator())
						.map(member -> new ServerPayloads.MapMember(member.getUUID(), member.getGameProfile().name(), member.getBlockX(), member.getBlockZ())).toList(),
				List.copyOf(ownLand), List.copyOf(clanLand)));
	}
}
