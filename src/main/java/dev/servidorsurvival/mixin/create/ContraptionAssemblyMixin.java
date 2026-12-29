package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.content.contraptions.bearing.BearingContraption;
import com.zurrtum.create.content.contraptions.bearing.ClockworkContraption;
import com.zurrtum.create.content.contraptions.bearing.StabilizedContraption;
import com.zurrtum.create.content.contraptions.piston.PistonContraption;
import dev.servidorsurvival.compat.create.MachineOrigin;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nestas estruturas, o ponto de apoio fica à frente da máquina e já pode estar do outro lado da divisa. */
@Mixin({PistonContraption.class, BearingContraption.class, ClockworkContraption.class, StabilizedContraption.class})
abstract class ContraptionAssemblyMixin {
	@Inject(method = "assemble", at = @At("HEAD"))
	private void servidorsurvival$rememberOrigin(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
		((MachineOrigin) this).servidorsurvival$setOrigin(level, pos);
	}
}
