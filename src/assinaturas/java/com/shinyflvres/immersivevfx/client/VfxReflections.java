package com.shinyflvres.immersivevfx.client;

import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;

public final class VfxReflections {
	public static native VfxReflections get();

	public native void ensureFallback();

	public native RenderPass split(RenderPass pass, CameraRenderState camera, SkyRenderState sky);
}
