package dev.servidorsurvival.client.book;

import com.mojang.blaze3d.textures.GpuTextureView;

/**
 * Imagem que uma folha no ar mostra, medida em pontos da interface.
 * {@code maxU} e {@code maxV} dizem que parte da textura ela ocupa, e {@code upsideDown} vale para o que o jogo desenhou nela.
 */
record Surface(GpuTextureView view, int width, int height, float maxU, float maxV, boolean upsideDown) {
	float u(float x) {
		return x / width * maxU;
	}

	float v(float y) {
		return upsideDown ? 1 - y / height * maxV : y / height * maxV;
	}
}
