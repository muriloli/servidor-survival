package dev.servidorsurvival.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import xaero.pac.common.server.api.OpenPACServerAPI;

/**
 * Diz se uma máquina pode mexer em um bloco. Em terreno protegido, só pode a que veio de um terreno do mesmo dono.
 * O Open Parties and Claims 0.34.1 já trata assim os pistões, mas traz desligada a parte do Create.
 */
public final class MachineClaims {
	private static final boolean INSTALLED = FabricLoader.getInstance().isModLoaded(ClaimsCompat.CLAIMS_MOD);

	private MachineClaims() {
	}

	public static boolean allows(Level level, BlockPos machine, BlockPos target) {
		return allows(GlobalPos.of(level.dimension(), machine), level, target);
	}

	public static boolean allows(GlobalPos machine, Level level, BlockPos target) {
		if (!INSTALLED || !(level instanceof ServerLevel to)) {
			return true;
		}

		ServerLevel from = to.getServer().getLevel(machine.dimension());
		return from != null && Rule.allows(from, ChunkPos.containing(machine.pos()), to, ChunkPos.containing(target));
	}

	// Classe separada para a API do outro mod só ser carregada quando ele existe.
	private static final class Rule {
		private static boolean allows(ServerLevel from, ChunkPos machine, ServerLevel to, ChunkPos target) {
			return !OpenPACServerAPI.get(to.getServer()).getChunkProtection()
					.onPosAffectedByAnotherPos(to, target, from, machine, false, true, false);
		}
	}
}
