package com.shinyflvres.immersivevfx.client;

import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.state.level.CameraRenderState;

public final class VfxColoredLight {
	public static final BindGroupLayout LAYOUT = null;

	public static native VfxColoredLight get();

	public native void prepareFrame(CameraRenderState camera);

	public native void bind(RenderPass pass);
}
