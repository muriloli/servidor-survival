package dev.servidorsurvival.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Uma estrutura móvel anda, então o que vale é o lugar onde ela foi montada. */
public interface MachineOrigin {
	void servidorsurvival$setOrigin(Level level, BlockPos pos);

	boolean servidorsurvival$allows(Level level, BlockPos target);
}
