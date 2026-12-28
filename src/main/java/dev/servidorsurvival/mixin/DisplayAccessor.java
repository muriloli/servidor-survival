package dev.servidorsurvival.mixin;

import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface DisplayAccessor {
	@Invoker("setTransformation")
	void servidorsurvival$setTransformation(Transformation transformation);

	@Invoker("setTransformationInterpolationDuration")
	void servidorsurvival$setTransformationInterpolationDuration(int ticks);

	@Invoker("setTransformationInterpolationDelay")
	void servidorsurvival$setTransformationInterpolationDelay(int ticks);

	@Invoker("setPosRotInterpolationDuration")
	void servidorsurvival$setPosRotInterpolationDuration(int ticks);

	@Invoker("setBillboardConstraints")
	void servidorsurvival$setBillboardConstraints(Display.BillboardConstraints constraints);

	@Invoker("setBrightnessOverride")
	void servidorsurvival$setBrightnessOverride(Brightness brightness);
}
