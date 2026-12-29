package dev.servidorsurvival.client.mixin.vfx;

import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = UniformBufferManager.class, remap = false)
public interface SodiumUniformsAccessor {
	@Accessor("hasUpdatedThisFrame")
	void servidorsurvival$setUpdated(boolean updated);
}
