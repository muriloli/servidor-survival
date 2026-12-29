package dev.servidorsurvival.client.mixin.vfx;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "com.shinyflvres.immersivevfx.sky.VfxClouds", remap = false)
public interface VfxCloudsAccessor {
	@Invoker("wanted")
	boolean servidorsurvival$wanted();
}
