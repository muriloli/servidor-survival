package com.shinyflvres.immersivevfx.client;

import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;

public final class VfxShadows {
	public static native VfxShadows get();

	public native void beforeRender(LevelRenderState state);

	public native void sectionChanged(long section);

	public native void beforeMainPass(LevelRenderer renderer, LevelRenderState state, FeatureRenderDispatcher.PreparedFrame features);

	public native void bindGuard(RenderPass pass);

	public native void afterLevel();

	public native void afterRender();
}
