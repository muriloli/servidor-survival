package dev.servidorsurvival.client.dungeon;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** A entrada do portal: fundo escuro com faíscas em várias camadas, que parece ter profundidade, e a borda acesa. */
final class RiftSurface {
	private static final int CELLS = 56;
	private static final int LAYERS = 5;

	private RiftSurface() {
	}

	static void draw(Matrix4f matrix, VertexConsumer out, VoxelRig.Rift rift, float open, float time, int color) {
		float halfX = rift.width() / 2, halfY = rift.height() / 2, cell = Math.max(0.125F, Math.max(rift.width(), rift.height()) / CELLS);
		Vector3f eye = new Matrix4f(matrix).invert().transformPosition(new Vector3f());
		float red = ARGB.red(color) / 255F, green = ARGB.green(color) / 255F, blue = ARGB.blue(color) / 255F;
		for (float y = -halfY; y < halfY; y += cell) {
			for (float x = -halfX; x < halfX; x += cell) {
				float cx = x + cell / 2, cy = y + cell / 2, edge = edge(rift.shape(), cx, cy, halfX, halfY, open);
				if (edge < 0) {
					continue;
				}
				float spark = sparks(cx, cy, cx - eye.x, cy - eye.y, -eye.z, halfX, rift.width() / rift.height(), time);
				float base = (0.02F + spark) * (0.25F + open * 0.95F) + (1 - VoxelRig.smooth(0, halfX * 0.55F, edge)) * 0.3F * open;
				float rim = (1 - VoxelRig.smooth(0, 0.45F, edge)) * (0.25F + open * 0.75F);
				RigRenderer.quad(matrix, out, x, y, x + cell, y + cell, 0, ARGB.colorFromFloat(1, shade(red, base, rim), shade(green, base, rim), shade(blue, base, rim)));
			}
		}
	}

	private static float shade(float tone, float base, float rim) {
		return Math.min(1, tone * base + (tone * 0.85F + 0.15F) * rim);
	}

	private static float edge(String shape, float x, float y, float halfX, float halfY, float open) {
		return switch (shape) {
			case "rect" -> Math.min(halfX - Math.abs(x), halfY - Math.abs(y));
			case "round" -> (1 - (float) Math.hypot(x / halfX, y / halfY)) * halfX;
			default -> halfX * open * (1 - y * y / (halfY * halfY)) + (hash(Mth.floor(y * 2), Math.signum(x)) - 0.5F) * 0.5F * open - Math.abs(x);
		};
	}

	private static float sparks(float x, float y, float rayX, float rayY, float rayZ, float halfX, float ratio, float time) {
		float length = (float) Math.sqrt(rayX * rayX + rayY * rayY + rayZ * rayZ), depth = Math.max(Math.abs(rayZ / length), 0.3F), sum = 0;
		for (int i = 0; i < LAYERS; i++) {
			float deep = (0.6F + i * i * 0.9F) / depth, qx = x + rayX / length * deep, qy = (y + rayY / length * deep) * ratio;
			float r = (float) Math.sqrt(qx * qx + qy * qy);
			float around = (float) Mth.atan2(qy, qx) / Mth.TWO_PI + 0.55F / (r + 0.8F) - time * 0.012F * (i + 1);
			if (hash(Mth.floor(around * (18 + i * 7)) + i * 17, Mth.floor(r * 1.6F + time * (1.5F - i * 0.18F)) + i * 17) > 0.87F) {
				sum += VoxelRig.smooth(halfX * 0.12F, halfX * 1.1F, r) * (0.7F - i * 0.1F);
			}
		}
		return sum;
	}

	private static float hash(float a, float b) {
		return Mth.frac(Mth.sin(a * 41.3F + b * 289.1F) * 43758.547F);
	}
}
