package com.shinyflvres.immersivevfx.client;

import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;

public final class VfxShadows {
	public static final BindGroupLayout SHADOW_LAYOUT = null;

	public static native VfxShadows get();

	public native boolean swapped();

	public native boolean enhancedLive();

	public native void beforeRender(LevelRenderState state);

	public native void sectionChanged(long section);

	public native void beforeMainPass(LevelRenderer renderer, LevelRenderState state, FeatureRenderDispatcher.PreparedFrame features);

	public native void bind(RenderPass pass);

	public native void bindGuard(RenderPass pass);

	public native void afterLevel();

	public native void afterRender();
}
