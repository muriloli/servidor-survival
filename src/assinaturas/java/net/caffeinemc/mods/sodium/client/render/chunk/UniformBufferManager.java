package net.caffeinemc.mods.sodium.client.render.chunk;

import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.caffeinemc.mods.sodium.client.util.FogParameters;

public class UniformBufferManager {
	public native void update(ChunkRenderMatrices matrices, FogParameters fog, CameraTransform camera);
}
