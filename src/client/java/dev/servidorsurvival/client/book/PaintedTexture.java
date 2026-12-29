package dev.servidorsurvival.client.book;

import com.mojang.blaze3d.platform.NativeImage;
import dev.servidorsurvival.ServidorSurvival;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** Uma pintura na placa de vídeo. A textura é criada na primeira pintura e reaproveitada nas próximas. */
public final class PaintedTexture {
	private final Identifier id;
	private final int width;
	private final int height;
	private @Nullable DynamicTexture texture;

	public PaintedTexture(String name, int width, int height) {
		id = ServidorSurvival.id("book/" + name);
		this.width = width;
		this.height = height;
	}

	public void show(Painting painting) {
		if (texture == null) {
			texture = new DynamicTexture(id::toString, width, height, true);
			Minecraft.getInstance().getTextureManager().register(id, texture);
		}

		NativeImage pixels = texture.getPixels();

		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				pixels.setPixel(x, y, painting.at(x, y));
			}
		}

		texture.upload();
	}

	public void draw(GuiGraphicsExtractor graphics, int x, int y) {
		draw(graphics, x, y, 0, 0, width, height);
	}

	public void draw(GuiGraphicsExtractor graphics, int x, int y, int fromX, int fromY, int partWidth, int partHeight) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, id, x, y, fromX, fromY, partWidth, partHeight, width, height);
	}

	Surface surface() {
		return new Surface(texture.getTextureView(), width, height, 1, 1, false);
	}
}
