package dev.servidorsurvival.client.aura;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.forge.AuraLook;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Luz pintada sobre os pixels da própria arma: o reflexo do lendário em diante e o metal quente na bigorna. */
final class SurfaceLight {
	static final Identifier TEXTURE = ServidorSurvival.id("textures/entity/forge_light.png");
	private static final float LIFT = 0.004f;

	@FunctionalInterface
	interface Paint {
		/** Cor ARGB do pixel que está nesse ponto do modelo, ou 0 para não pintar. */
		int at(Vector3f model);
	}

	private SurfaceLight() {
	}

	/** Uma faixa estreita que atravessa a arma na diagonal a cada poucos segundos. */
	static Paint sweep(AuraLook look, float seconds) {
		int color = ARGB.srgbLerp(0.2f, look.tier().color(), 0xFFFFFFFF);
		float strength = 0.4f + 0.12f * (look.tier().ordinal() + 1);
		return model -> {
			float band = Mth.positiveModulo((model.x - model.y * 0.5f) * 32 - seconds * 12, 52);
			return band < 2 ? ARGB.color(Math.min(1, 0.5f * strength), color) : band < 6 ? ARGB.color(0.24f * strength, color) : 0;
		};
	}

	/** {@code heat} de 0 a 1. */
	static Paint embers(float heat, float seconds) {
		return model -> {
			float glow = Mth.clamp(heat * 1.2f - 0.25f + 0.12f * Mth.sin(model.x * 32 + model.y * 50 + seconds * 5), 0, 1);
			int color = ARGB.colorFromFloat(1, 0.75f + 0.25f * glow, 0.12f + 0.68f * glow, 0.03f + 0.32f * glow);
			return ARGB.color(Mth.clamp(heat * 1.4f, 0, 0.8f), color);
		};
	}

	static void draw(ItemShape shape, Paint paint, VertexConsumer buffer) {
		for (ItemShape.Face face : shape.faces()) {
			if (face.model() != null) {
				draw(face, paint, shape.radius() * LIFT, buffer);
			}
		}
	}

	/** Divide a face nos pixels da textura, para a luz seguir o desenho do item. */
	private static void draw(ItemShape.Face face, Paint paint, float lift, VertexConsumer buffer) {
		Vector3f[] corners = face.corners();
		int columns = pixels(face, 0, 3);
		int rows = pixels(face, 0, 1);
		Vector3f normal = new Vector3f(corners[1]).sub(corners[0]).cross(new Vector3f(corners[3]).sub(corners[0]));

		if (normal.lengthSquared() == 0) {
			return;
		}

		normal.normalize(face.mirrored() ? -lift : lift);

		for (int row = 0; row < rows; row++) {
			for (int column = 0; column < columns; column++) {
				float s = (column + 0.5f) / columns;
				float t = (row + 0.5f) / rows;
				int color = paint.at(blend(face.model(), s, t));

				if (color != 0 && face.solidAt(blend(face.u(), s, t), blend(face.v(), s, t))) {
					float left = (float) column / columns;
					float right = (column + 1f) / columns;
					float top = (float) row / rows;
					float bottom = (row + 1f) / rows;
					vertex(buffer, blend(corners, left, top).add(normal), color);
					vertex(buffer, blend(corners, left, bottom).add(normal), color);
					vertex(buffer, blend(corners, right, bottom).add(normal), color);
					vertex(buffer, blend(corners, right, top).add(normal), color);
				}
			}
		}
	}

	static void vertex(VertexConsumer buffer, Vector3f point, int color) {
		vertex(buffer, point, color, 0.5f, 0.5f);
	}

	static void vertex(VertexConsumer buffer, Vector3f point, int color, float u, float v) {
		buffer.addVertex(point.x, point.y, point.z, color, u, v, OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, 0, 1, 0);
	}

	private static int pixels(ItemShape.Face face, int from, int to) {
		float length = Math.abs(face.u()[to] - face.u()[from]) + Math.abs(face.v()[to] - face.v()[from]);
		return Mth.clamp(Math.round(length), 1, 64);
	}

	static Vector3f blend(Vector3f[] corners, float s, float t) {
		Vector3f start = new Vector3f(corners[0]).lerp(corners[1], t);
		return start.lerp(new Vector3f(corners[3]).lerp(corners[2], t), s);
	}

	static float blend(float[] corners, float s, float t) {
		return Mth.lerp(s, Mth.lerp(t, corners[0], corners[1]), Mth.lerp(t, corners[3], corners[2]));
	}
}
