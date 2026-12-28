package dev.servidorsurvival.client.book;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.Minecraft;

/** Cópia do que a interface desenhou, para poder ser curvada como papel. Precisa ser fechada para liberar a memória de vídeo. */
final class Print implements AutoCloseable {
	private final int width;
	private final int height;
	private final TextureTarget texture;
	private final float scale;

	Print(int width, int height, float bookScale) {
		this.width = width;
		this.height = height;
		scale = bookScale * Minecraft.getInstance().getWindow().getGuiScale();
		texture = new TextureTarget("Book page", (int) Math.ceil(width * scale), (int) Math.ceil(height * scale), false, GpuFormat.RGBA8_UNORM);
	}

	TextureTarget texture() {
		return texture;
	}

	Surface surface() {
		return new Surface(texture.getColorTextureView(), width, height, width * scale / texture.width, height * scale / texture.height, true);
	}

	@Override
	public void close() {
		texture.destroyBuffers();
	}
}
