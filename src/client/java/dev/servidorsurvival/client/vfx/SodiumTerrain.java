package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.textures.GpuSampler;
import dev.servidorsurvival.client.mixin.vfx.SodiumUniformsAccessor;
import dev.servidorsurvival.client.mixin.vfx.SodiumWorldRendererAccessor;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

final class SodiumTerrain {
	private SodiumTerrain() {
	}

	static @Nullable Object renderer() {
		return SodiumWorldRenderer.instanceNullable();
	}

	static boolean prepare(Object renderer, Matrix4fc projection, Matrix4fc view, double x, double y, double z) {
		SodiumWorldRendererAccessor accessor = (SodiumWorldRendererAccessor) renderer;
		UniformBufferManager uniforms = accessor.servidorsurvival$uniforms();

		if (uniforms == null) {
			return false;
		}

		((SodiumUniformsAccessor) uniforms).servidorsurvival$setUpdated(false);
		uniforms.update(new ChunkRenderMatrices(projection, view), accessor.servidorsurvival$fog(), new CameraTransform(x, y, z));
		return true;
	}

	static void draw(Object renderer, Matrix4fc projection, Matrix4fc view, double x, double y, double z, GpuSampler sampler) {
		((SodiumWorldRenderer) renderer).drawChunkLayer(ChunkSectionLayerGroup.OPAQUE, new ChunkRenderMatrices(projection, view), x, y, z, sampler);
	}

	static void forgetCamera() {
		SodiumWorldRenderer renderer = SodiumWorldRenderer.instanceNullable();

		if (renderer != null && ((SodiumWorldRendererAccessor) renderer).servidorsurvival$uniforms() instanceof SodiumUniformsAccessor uniforms) {
			uniforms.servidorsurvival$setUpdated(false);
		}
	}
}
