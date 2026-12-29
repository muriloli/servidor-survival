package net.caffeinemc.mods.sodium.client.render;

import com.mojang.blaze3d.textures.GpuSampler;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;

public class SodiumWorldRenderer {
	public static native SodiumWorldRenderer instanceNullable();

	public native void drawChunkLayer(ChunkSectionLayerGroup group, ChunkRenderMatrices matrices, double x, double y, double z, GpuSampler sampler);
}
