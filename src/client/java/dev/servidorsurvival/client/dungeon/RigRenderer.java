package dev.servidorsurvival.client.dungeon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.servidorsurvival.network.DungeonPayloads;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Desenha os portais do mundo e a criatura gigante da masmorra. */
final class RigRenderer {
	private static final int DARKEST = 5;

	private record Pose(Vec3 at, float yaw, float tilt, Vec3 eye, float awake, float time, boolean hunt, boolean fly, float fire, float beat, float @Nullable [] strike) implements VoxelRig.State {
		/** O ponto pedido é da criatura; o jogador é trazido para o lado dela. */
		private Vector3f target() {
			return new Vector3f((float) (eye.x - at.x), (float) (eye.y - at.y), (float) (eye.z - at.z)).rotateY(-yaw);
		}

		@Override
		public float look(float x, float z, float limit) {
			Vector3f target = target();
			return Mth.clamp((float) Math.atan2(target.x - x, target.z - z), -limit, limit);
		}

		@Override
		public float pitch(float x, float y, float z, float limit) {
			Vector3f target = target();
			return Mth.clamp((float) Math.atan2(y - target.y, Math.hypot(target.x - x, target.z - z)) - tilt, -limit, limit);
		}
	}

	private RigRenderer() {
	}

	static void draw(LevelRenderContext context, float partial) {
		Minecraft client = Minecraft.getInstance();
		Vec3 eye = client.player.getEyePosition(partial);
		float time = (DungeonState.ticks() + partial) / 20;
		double far = client.options.getEffectiveRenderDistance() * 16.0;
		for (DungeonState.Gate gate : DungeonState.gates()) {
			Vec3 at = Vec3.atLowerCornerOf(gate.view.at());
			if (at.distanceTo(eye) - gate.kind.radius < far) {
				Pose pose = new Pose(at, gate.view.turns() * Mth.HALF_PI, 0, eye, Mth.lerp(partial, gate.lastAwake, gate.awake), time, false, false, -1, 0, null);
				draw(context, "portal_" + gate.kind.id, pose, 1, gate.view.color(), client.level);
			}
		}
		DungeonPayloads.Titan titan = DungeonState.titan(), before = DungeonState.titanBefore();
		DungeonPayloads.Enter entered = DungeonState.entered();
		if (titan != null && before != null && entered != null) {
			float step = DungeonState.titanStep(partial);
			Vec3 at = new Vec3(Mth.lerp(step, before.x(), titan.x()), Mth.lerp(step, before.y(), titan.y()), Mth.lerp(step, before.z(), titan.z()));
			float yaw = before.yaw() + step * Mth.wrapDegrees((titan.yaw() - before.yaw()) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
			float[] strike = titan.arm().map(arm -> strike(arm, at, yaw)).orElse(null);
			Pose pose = new Pose(at, yaw, Mth.lerp(step, before.tilt(), titan.tilt()), eye, Mth.lerp(step, before.awake(), titan.awake()), time, titan.hunt(), titan.fly(),
					"dragao".equals(titan.portal()) ? Mth.lerp(step, before.fire(), titan.fire()) : -1, Mth.lerp(step, before.beat(), titan.beat()), strike);
			draw(context, "giant_" + titan.portal(), pose, titan.scale(), entered.color(), client.level);
		}
	}

	private static float[] strike(DungeonPayloads.Arm arm, Vec3 at, float yaw) {
		Vector3f spot = new Vector3f((float) (arm.x() - at.x), (float) (arm.y() - at.y), (float) (arm.z() - at.z)).rotateY(-yaw);
		return new float[] {arm.raise(), arm.angle() - yaw, spot.x, spot.y, spot.z};
	}

	private static void draw(LevelRenderContext context, String name, Pose pose, float scale, int color, ClientLevel level) {
		VoxelModels.Model model = VoxelModels.get(name);
		if (model == null) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Frustum frustum = context.levelState().cameraRenderState.cullFrustum;
		Matrix4f base = new Matrix4f().translate((float) (pose.at.x - camera.x), (float) (pose.at.y - camera.y), (float) (pose.at.z - camera.z)).rotateY(pose.yaw).rotateX(pose.tilt).scale(scale);
		@Nullable Matrix4f[] joints = model.rig().pose(pose);
		int light = light(level, model, pose.at);
		List<VoxelMesh> meshes = model.meshes();
		for (int i = 0; i < joints.length; i++) {
			VoxelMesh mesh = meshes.get(i);
			if (joints[i] == null || mesh.faces() == 0) {
				continue;
			}
			Matrix4f matrix = new Matrix4f(base).mul(joints[i]);
			if (!frustum.isVisible(box(mesh, matrix, camera))) {
				continue;
			}
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.cutoutMovingBlock(), (stack, out) -> mesh.draw(on(stack, matrix), out, false, light));
			if (mesh.hasGlass()) {
				context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.translucentMovingBlock(), (stack, out) -> mesh.draw(on(stack, matrix), out, true, light));
			}
		}
		for (VoxelRig.Rift rift : model.rig().rifts) {
			Matrix4f joint = rift.parent() < 0 ? base : joints[rift.parent()] == null ? null : new Matrix4f(base).mul(joints[rift.parent()]);
			if (joint != null) {
				Matrix4f matrix = new Matrix4f(joint).translate(rift.x(), rift.y(), rift.z());
				context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.debugQuads(), (stack, out) -> RiftSurface.draw(on(stack, matrix), out, rift, Math.max(0.02F, pose.awake), pose.time, color));
			}
		}
	}

	private static Matrix4f on(PoseStack.Pose stack, Matrix4f matrix) {
		return new Matrix4f(stack.pose()).mul(matrix);
	}

	private static AABB box(VoxelMesh mesh, Matrix4f matrix, Vec3 camera) {
		Vector3f low = new Vector3f(), high = new Vector3f();
		matrix.transformAab(mesh.low[0], mesh.low[1], mesh.low[2], mesh.high[0], mesh.high[1], mesh.high[2], low, high);
		return new AABB(low.x, low.y, low.z, high.x, high.y, high.z).move(camera);
	}

	/** Uma luz só para o modelo inteiro: a maior entre alguns pontos dele, para um bloco sólido no meio não o apagar. */
	private static int light(ClientLevel level, VoxelModels.Model model, Vec3 at) {
		int sky = 0, block = 0;
		float top = model.meshes().stream().map(mesh -> mesh.high[1]).max(Float::compare).orElse(1F);
		for (int step = 0; step <= 4; step++) {
			BlockPos pos = BlockPos.containing(at.x, at.y + 1 + (top - 2) * step / 4, at.z);
			sky = Math.max(sky, level.getBrightness(LightLayer.SKY, pos));
			block = Math.max(block, level.getBrightness(LightLayer.BLOCK, pos));
		}
		return LightCoordsUtil.pack(Math.max(block, DARKEST), sky);
	}

	/** Retângulo no espaço da matriz, para as superfícies sem textura. */
	static void quad(Matrix4f matrix, VertexConsumer out, float x0, float y0, float x1, float y1, float z, int color) {
		Vector3f point = new Vector3f();
		for (int i = 0; i < 4; i++) {
			matrix.transformPosition(i == 0 || i == 3 ? x0 : x1, i < 2 ? y0 : y1, z, point);
			out.addVertex(point.x, point.y, point.z).setColor(color);
		}
	}
}
