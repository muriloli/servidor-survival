package com.shinyflvres.immersivevfx.sky;

import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;

public final class VfxSkyLut {
	public static native VfxSkyLut get();

	public native void bake(Matrix4fc matrix, CameraRenderState camera);
}
