package dev.servidorsurvival.client.mixin.vfx;

import dev.servidorsurvival.client.vfx.ChangedSections;
import java.util.Collection;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegionManager", remap = false)
abstract class SodiumRegionsMixin {
	@Inject(method = "uploadResults(Ljava/util/Collection;Lnet/caffeinemc/mods/sodium/client/render/chunk/UniformBufferManager;)V", at = @At("RETURN"))
	private void servidorsurvival$changed(Collection<BuilderTaskOutput> outputs, UniformBufferManager uniforms, CallbackInfo info) {
		for (BuilderTaskOutput output : outputs) {
			if (output instanceof ChunkBuildOutput) {
				ChangedSections.add(SectionPos.asLong(output.section.getChunkX(), output.section.getChunkY(), output.section.getChunkZ()));
			}
		}
	}
}
