package dev.servidorsurvival.compat;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.clan.ClanDirectory;
import dev.servidorsurvival.site.Territory;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;
import xaero.pac.common.claims.player.api.IPlayerChunkClaimAPI;
import xaero.pac.common.claims.player.api.IPlayerClaimPosListAPI;
import xaero.pac.common.event.api.OPACServerAddonRegister;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.claims.api.IServerClaimsManagerAPI;
import xaero.pac.common.server.parties.system.api.v2.IPlayerPartySystemAPI;

/**
 * Faz os clãs valerem como os grupos do Open Parties and Claims, para colegas terem acesso ao terreno um do outro.
 * Só funciona com {@code primaryPartySystem = "servidorsurvival"} na configuração dele.
 */
public final class ClaimsCompat {
	static final String CLAIMS_MOD = "openpartiesandclaims";

	private ClaimsCompat() {
	}

	public static void register() {
		if (FabricLoader.getInstance().isModLoaded(CLAIMS_MOD)) {
			Registration.run();
		}
	}

	/** Só na thread do servidor. */
	public static Territory territoryOf(MinecraftServer server, UUID player) {
		return FabricLoader.getInstance().isModLoaded(CLAIMS_MOD) ? Claims.territoryOf(server, player) : Territory.EMPTY;
	}

	/** Quantos chunks o jogador pode ter, ou 0 sem o mod de terrenos. Só na thread do servidor. */
	public static int claimLimit(MinecraftServer server, UUID player) {
		return FabricLoader.getInstance().isModLoaded(CLAIMS_MOD) ? Claims.limit(server, player) : 0;
	}

	/** Terreno do próprio servidor não conta como de outro jogador. Só na thread do servidor. */
	public static boolean belongsToOthers(MinecraftServer server, String dimension, ChunkPos chunk, Set<UUID> group) {
		return FabricLoader.getInstance().isModLoaded(CLAIMS_MOD) && Claims.belongsToOthers(server, dimension, chunk, group);
	}

	public static boolean isClaimed(ServerLevel level, BlockPos at) {
		return FabricLoader.getInstance().isModLoaded(CLAIMS_MOD) && ClaimLimits.isClaimed(level, at);
	}

	// Classe separada para a API do outro mod só ser carregada quando ele existe.
	private static final class Registration {
		private static void run() {
			OPACServerAddonRegister.EVENT.register((server, permissions, parties, claims) ->
					parties.register(ServidorSurvival.MOD_ID, new ClanPartySystem()));
			ClaimLimits.register();
		}
	}

	private static final class Claims {
		private static final UUID SERVER_OWNER = new UUID(0, 0);

		private static int limit(MinecraftServer server, UUID player) {
			return OpenPACServerAPI.get(server).getServerClaimsManager().getPlayerFullClaimLimit(player);
		}

		private static boolean belongsToOthers(MinecraftServer server, String dimension, ChunkPos chunk, Set<UUID> group) {
			IPlayerChunkClaimAPI claim = OpenPACServerAPI.get(server).getServerClaimsManager().get(Identifier.parse(dimension), chunk);
			return claim != null && !claim.getPlayerId().equals(SERVER_OWNER) && !group.contains(claim.getPlayerId());
		}

		private static Territory territoryOf(MinecraftServer server, UUID player) {
			IServerClaimsManagerAPI manager = OpenPACServerAPI.get(server).getServerClaimsManager();

			if (!manager.hasPlayerInfo(player)) {
				return Territory.EMPTY;
			}

			return new Territory(manager.getPlayerInfo(player).getStream().collect(Collectors.toMap(
					dimension -> dimension.getKey().toString(),
					dimension -> dimension.getValue().getStream().flatMap(IPlayerClaimPosListAPI::getStream).collect(Collectors.toSet()))));
		}
	}

	private static final class ClanPartySystem implements IPlayerPartySystemAPI<Clan> {
		@Override
		public @Nullable Clan getPartyByOwner(UUID owner) {
			return ClanDirectory.of(owner).filter(clan -> hasRole(clan, owner, Clan.Role.LEADER)).orElse(null);
		}

		@Override
		public @Nullable Clan getPartyByMember(UUID member) {
			return ClanDirectory.of(member).orElse(null);
		}

		// "Aliado" no outro mod é alguém de um grupo diferente, e ainda não existem alianças entre clãs.
		@Override
		public boolean isPlayerAllying(UUID player, UUID other) {
			return false;
		}

		@Override
		public boolean isPermittedToPartyClaim(UUID member) {
			return ClanDirectory.of(member).filter(clan -> !hasRole(clan, member, Clan.Role.MEMBER)).isPresent();
		}

		@Override
		public boolean canEditPartyConfig(UUID member) {
			return getPartyByOwner(member) != null;
		}

		@Override
		public boolean canCreatePartyConfigGroups(UUID member) {
			return getPartyByOwner(member) != null;
		}

		@Override
		public boolean canIncludeGroupsInPartyConfigGroups(UUID member) {
			return getPartyByOwner(member) != null;
		}

		@Override
		public boolean canIncludePlayersInPartyConfigGroups(UUID member) {
			return isPermittedToPartyClaim(member);
		}

		@Override
		public UUID getOwner(Clan clan) {
			return clan.members().stream().filter(member -> member.role() == Clan.Role.LEADER).findFirst().orElseThrow().uuid();
		}

		@Override
		public Component getName(Clan clan) {
			return Component.literal(clan.name());
		}

		@Override
		public int getMemberCount(Clan clan) {
			return clan.members().size();
		}

		private static boolean hasRole(Clan clan, UUID player, Clan.Role role) {
			return clan.member(player).filter(member -> member.role() == role).isPresent();
		}
	}
}
