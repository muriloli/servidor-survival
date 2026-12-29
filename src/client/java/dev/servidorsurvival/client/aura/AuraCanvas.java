package dev.servidorsurvival.client.aura;

import com.mojang.blaze3d.platform.NativeImage;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.forge.AuraField;
import dev.servidorsurvival.forge.AuraLook;
import java.util.SplittableRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Uma aura e a textura em que ela é pintada. */
final class AuraCanvas implements AutoCloseable {
	private static final double STEP_SECONDS = 1.0 / AuraField.STEPS_PER_SECOND;
	private static final int MOST_STEPS_AT_ONCE = 3;
	private static int created;

	private final AuraField field;
	private final Identifier id = ServidorSurvival.id("aura/" + created++);
	private final DynamicTexture texture;
	private long lastNanos = System.nanoTime();
	private double waiting;

	AuraCanvas(int size, float scale) {
		field = new AuraField(size, scale, new SplittableRandom());
		texture = new DynamicTexture(id::toString, size, size, true);
		Minecraft.getInstance().getTextureManager().register(id, texture);
	}

	AuraField field() {
		return field;
	}

	Identifier id() {
		return id;
	}

	/** Anda o tempo que passou desde o último quadro. Uma pausa longa não vira uma rajada de passos. */
	void advance(AuraLook look, float room) {
		long now = System.nanoTime();
		waiting = Math.min(waiting + (now - lastNanos) / 1.0e9, MOST_STEPS_AT_ONCE * STEP_SECONDS);
		lastNanos = now;

		for (; waiting >= STEP_SECONDS; waiting -= STEP_SECONDS) {
			field.step(look, room);
		}
	}

	/** {@code behind} indica que a aura será desenhada atrás da arma. */
	void upload(AuraLook look, boolean behind) {
		NativeImage pixels = texture.getPixels();

		for (int y = 0; y < field.size(); y++) {
			for (int x = 0; x < field.size(); x++) {
				pixels.setPixel(x, y, behind ? field.colorBehind(x, y, look) : field.colorAt(x, y, look));
			}
		}

		texture.upload();
	}

	@Override
	public void close() {
		Minecraft.getInstance().getTextureManager().release(id);
	}
}
