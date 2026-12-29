package dev.servidorsurvival.client.dungeon;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.servidorsurvival.network.DungeonPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Áreas de perigo: a mancha enche durante o aviso e acende quando o golpe vale. */
final class DangerRenderer {
	private static final int CIRCLE = 0, RING = 1, LINE = 2, CONE = 3;
	private static final float LIFT = 0.03F;
	private static final float EDGE = 0.14F;
	private static final float RING_WIDTH = 0.84F;
	private static final int FAR = 90;
	private static final int DROP_FROM = 12;
	private static final int IRON = 0xFF6E7278, COPPER = 0xFFB86B47, ROCK = 0xFF7B746B;

	/** Uma forma no chão, com o ponto de partida na origem e o rumo para +z. */
	private record Brush(Matrix4f matrix, VertexConsumer out) {
		void corner(float x, float y, float z, int color) {
			Vector3f point = matrix.transformPosition(x, y, z, new Vector3f());
			out.addVertex(point.x, point.y, point.z).setColor(color);
		}

		void strip(float x0, float z0, float x1, float z1, float x2, float z2, float x3, float z3, int color) {
			corner(x0, LIFT, z0, color);
			corner(x1, LIFT, z1, color);
			corner(x2, LIFT, z2, color);
			corner(x3, LIFT, z3, color);
		}

		void band(float from, float to, float start, float arc, int color) {
			int steps = Math.max(6, Mth.ceil(Math.max(to, 2) * arc * 1.2F));
			for (int i = 0; i < steps; i++) {
				float a = start + arc * i / steps, b = start + arc * (i + 1) / steps;
				float sa = Mth.sin(a), ca = Mth.cos(a), sb = Mth.sin(b), cb = Mth.cos(b);
				strip(sa * from, ca * from, sa * to, ca * to, sb * to, cb * to, sb * from, cb * from, color);
			}
		}

		void box(float x0, float y0, float z0, float x1, float y1, float z1, int color) {
			int top = color, side = ARGB.scaleRGB(color, 0.8F), front = ARGB.scaleRGB(color, 0.62F), under = ARGB.scaleRGB(color, 0.5F);
			face(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, top);
			face(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, under);
			face(x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, side);
			face(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, side);
			face(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, front);
			face(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, front);
		}

		private void face(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, int color) {
			corner(ax, ay, az, color);
			corner(bx, by, bz, color);
			corner(cx, cy, cz, color);
			corner(dx, dy, dz, color);
		}
	}

	private DangerRenderer() {
	}

	static void draw(LevelRenderContext context, float partial) {
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (DungeonState.Danger danger : DungeonState.dangers()) {
			Vec3 at = new Vec3(danger.x(partial), danger.zone.y(), danger.z(partial));
			if (at.distanceTo(camera) > FAR + danger.zone.length()) {
				continue;
			}
			Matrix4f matrix = new Matrix4f().translate((float) (at.x - camera.x), (float) (at.y - camera.y), (float) (at.z - camera.z)).rotateY(danger.angle(partial));
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.debugQuads(), (stack, out) -> {
				Brush brush = new Brush(new Matrix4f(stack.pose()).mul(matrix), out);
				if ("drape".equals(danger.zone.look())) {
					drape(danger, partial, stack.pose(), camera, out);
				} else {
					paint(brush, danger, partial);
				}
				solid(brush, danger, partial);
			});
		}
	}

	private static int color(DungeonPayloads.Zone zone, float alpha) {
		return ARGB.color(alpha, zone.color());
	}

	private static float glow(DungeonState.Danger danger, float partial) {
		return danger.live() ? 0.42F + 0.08F * Mth.sin((danger.age + partial) * 0.4F) : 0.14F;
	}

	private static void paint(Brush brush, DungeonState.Danger danger, float partial) {
		DungeonPayloads.Zone zone = danger.zone;
		String look = zone.look();
		if (look.equals("cart") || look.equals("hand") && danger.live()) {
			return;
		}
		boolean soft = look.equals("mist") || look.equals("light");
		int back = color(zone, soft ? 0.18F : look.equals("honey") ? 0.62F : glow(danger, partial)), rim = color(zone, soft ? 0.3F : 0.9F), fill = color(zone, 0.3F);
		float full = danger.live() ? 0 : danger.warned(partial), r = danger.radius(partial);
		switch (zone.shape()) {
			case CIRCLE -> {
				brush.band(0, r, 0, Mth.TWO_PI, back);
				brush.band(0, r * full, 0, Mth.TWO_PI, fill);
				brush.band(r - EDGE, r, 0, Mth.TWO_PI, rim);
			}
			case RING -> brush.band(Math.max(0, r - RING_WIDTH / 2), r + RING_WIDTH / 2, 0, Mth.TWO_PI, danger.live() ? color(zone, 0.75F) : back);
			case LINE -> {
				float half = zone.width() / 2, length = zone.length();
				brush.strip(-half, 0, -half, length, half, length, half, 0, back);
				brush.strip(-half, 0, -half, length * full, half, length * full, half, 0, fill);
				brush.strip(-half, 0, -half, length, EDGE - half, length, EDGE - half, 0, rim);
				brush.strip(half - EDGE, 0, half - EDGE, length, half, length, half, 0, rim);
				brush.strip(-half, length - EDGE, -half, length, half, length, half, length - EDGE, rim);
			}
			case CONE -> {
				float arc = zone.arc(), start = -arc / 2;
				brush.band(0, r, start, arc, back);
				brush.band(0, r * full, start, arc, fill);
				brush.band(r - EDGE, r, start, arc, rim);
				brush.band(0.4F, r, start, EDGE / Math.max(r, 1) * 1.4F, rim);
				brush.band(0.4F, r, -start - EDGE / Math.max(r, 1) * 1.4F, EDGE / Math.max(r, 1) * 1.4F, rim);
			}
			default -> {
			}
		}
	}

	/** O que a zona mostra além da mancha: pedra caindo, raio, parede, carrinho. */
	private static void solid(Brush brush, DungeonState.Danger danger, float partial) {
		DungeonPayloads.Zone zone = danger.zone;
		float half = zone.width() / 2, length = zone.length(), r = zone.r();
		switch (zone.look()) {
			case "fall" -> {
				float y = danger.live() ? 0 : DROP_FROM * (1 - danger.warned(partial) * danger.warned(partial));
				brush.box(-r * 0.45F, y, -r * 0.45F, r * 0.45F, y + r * 0.9F, r * 0.45F, zone.color() == 0xff8a3c ? ARGB.opaque(0xE0702A) : ROCK);
			}
			case "cart" -> {
				brush.box(-0.55F, 0.2F, -0.75F, 0.55F, 0.35F, 0.75F, IRON);
				brush.box(-0.55F, 0.35F, -0.75F, 0.55F, 1, -0.65F, IRON);
				brush.box(-0.55F, 0.35F, 0.65F, 0.55F, 1, 0.75F, IRON);
				brush.box(-0.55F, 0.35F, -0.65F, -0.45F, 1, 0.65F, IRON);
				brush.box(0.45F, 0.35F, -0.65F, 0.55F, 1, 0.65F, IRON);
			}
			case "hand" -> brush.box(-half, 0.15F, 0, half, 0.5F, length, COPPER);
			default -> {
				if (danger.live()) {
					strike(brush, danger, half, length, r);
				}
			}
		}
	}

	private static void strike(Brush brush, DungeonState.Danger danger, float half, float length, float r) {
		DungeonPayloads.Zone zone = danger.zone;
		switch (zone.look()) {
			case "wall" -> brush.box(-half, 0, 0, half, 1.6F, length, color(zone, 0.8F));
			case "wave" -> {
				brush.box(-half, 0, 0, half, 1.1F, length, color(zone, 0.7F));
				brush.box(-half * 0.5F, 1.1F, 0, half * 1.2F, 1.5F, length, ARGB.color(0.8F, 0xE8F4FF));
			}
			case "beam" -> brush.box(-half, 0.6F, 0, half, 1.3F, length, color(zone, 0.75F));
			case "dart" -> brush.box(-0.06F, 0.9F, 0, 0.06F, 1.02F, length, color(zone, 0.8F));
			case "column" -> brush.box(-r * 0.6F, 0, -r * 0.6F, r * 0.6F, 4.5F, r * 0.6F, color(zone, 0.4F));
			case "bolt" -> bolt(brush, danger);
			default -> {
			}
		}
	}

	private static void bolt(Brush brush, DungeonState.Danger danger) {
		float x = 0, z = 0;
		for (int step = 0; step < 14; step++) {
			float nx = (Mth.frac(Mth.sin(step * 91.7F + danger.zone.id()) * 437.5F) - 0.5F) * 1.6F, nz = (Mth.frac(Mth.sin(step * 47.3F + danger.zone.id()) * 851.3F) - 0.5F) * 1.6F;
			brush.box(Math.min(x, nx) - 0.05F, step, Math.min(z, nz) - 0.05F, Math.max(x, nx) + 0.05F, step + 1, Math.max(z, nz) + 0.05F, 0xF0FFFFD0);
			x = nx;
			z = nz;
		}
	}

	/** Mancha que acompanha o relevo, bloco a bloco. */
	private static void drape(DungeonState.Danger danger, float partial, Matrix4f stack, Vec3 camera, VertexConsumer out) {
		DungeonPayloads.Zone zone = danger.zone;
		ClientLevel level = Minecraft.getInstance().level;
		double x = danger.x(partial), z = danger.z(partial);
		float angle = danger.angle(partial), sin = Mth.sin(angle), cos = Mth.cos(angle), r = danger.radius(partial), full = danger.live() ? 0 : danger.warned(partial);
		int reach = Mth.ceil(zone.shape() == LINE ? zone.length() + zone.width() : r) + 1, back = color(zone, glow(danger, partial)), fill = color(zone, 0.42F);
		Vector3f point = new Vector3f();
		for (int cx = Mth.floor(x) - reach; cx <= x + reach; cx++) {
			for (int cz = Mth.floor(z) - reach; cz <= z + reach; cz++) {
				double dx = cx + 0.5 - x, dz = cz + 0.5 - z;
				double along = dx * sin + dz * cos, side = dx * cos - dz * sin, distance = Math.hypot(dx, dz);
				boolean inside = zone.shape() == LINE ? along > 0 && along < zone.length() && Math.abs(side) < zone.width() / 2 : distance < r;
				if (!inside) {
					continue;
				}
				double share = zone.shape() == LINE ? along / zone.length() : distance / r;
				Integer floor = floor(level, cx, Mth.floor(zone.y()), cz);
				if (floor == null) {
					continue;
				}
				for (int i = 0; i < 4; i++) {
					stack.transformPosition((float) (cx + (i == 1 || i == 2 ? 1 : 0) - camera.x), (float) (floor + LIFT - camera.y), (float) (cz + (i > 1 ? 1 : 0) - camera.z), point);
					out.addVertex(point.x, point.y, point.z).setColor(share < full ? fill : back);
				}
			}
		}
	}

	static Integer floor(ClientLevel level, int x, int y, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int step = 5; step >= -7; step--) {
			if (level.getBlockState(pos.set(x, y + step, z)).isAir() && level.getBlockState(pos.set(x, y + step - 1, z)).blocksMotion()) {
				return y + step;
			}
		}
		return null;
	}
}
