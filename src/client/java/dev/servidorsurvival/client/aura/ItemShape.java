package dev.servidorsurvival.client.aura;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** As faces do item exatamente como o jogo as desenha: o mesmo modelo, com a pose da mão já aplicada. */
final class ItemShape {
	/**
	 * {@code model} e {@code u}/{@code v} só existem em faces de textura, com u e v contados em pixels da imagem.
	 * {@code mirrored} indica uma pose que espelha o modelo, como a das telas.
	 */
	record Face(@Nullable SpriteContents sprite, Vector3f[] corners, Vector3f @Nullable [] model, float[] u, float[] v, boolean mirrored) {
		boolean solidAt(float pixelU, float pixelV) {
			return sprite == null || !sprite.isTransparent(0, Mth.clamp((int) pixelU, 0, sprite.width() - 1), Mth.clamp((int) pixelV, 0, sprite.height() - 1));
		}
	}

	private static final int END_SAMPLES = 16;
	private static boolean capturing;

	private final List<Face> faces = new ArrayList<>();
	private final Vector3f center = new Vector3f();
	private float radius;

	private ItemShape() {
	}

	static ItemShape capture(ItemStackRenderState state, PoseStack poseStack) {
		ItemShape shape = new ItemShape();
		SubmitNodeCollector collector = (SubmitNodeCollector) Proxy.newProxyInstance(ItemShape.class.getClassLoader(),
				new Class<?>[] {SubmitNodeCollector.class}, shape.new Recorder());
		capturing = true;

		try {
			state.submit(poseStack, collector, 0, OverlayTexture.NO_OVERLAY, 0);
		} finally {
			capturing = false;
		}

		shape.measure();
		return shape;
	}

	/** Durante a captura o item é "desenhado" de novo, e isso não pode pedir outra aura. */
	static boolean isCapturing() {
		return capturing;
	}

	List<Face> faces() {
		return faces;
	}

	Vector3f center() {
		return center;
	}

	/** Não muda quando a arma gira, então serve de medida para o tamanho das células. */
	float radius() {
		return radius;
	}

	/** As duas pontas da parte visível: o ponto mais longe do centro e o mais longe dele. */
	Vector3f[] ends() {
		List<Vector3f> points = new ArrayList<>();
		faces.forEach(face -> addSolid(face, points));
		Vector3f tip = farthest(points, center);
		return new Vector3f[] {farthest(points, tip), tip};
	}

	private static void addSolid(Face face, List<Vector3f> points) {
		if (face.sprite == null) {
			points.addAll(List.of(face.corners));
			return;
		}

		for (int i = 0; i < END_SAMPLES * END_SAMPLES; i++) {
			float s = (i % END_SAMPLES + 0.5f) / END_SAMPLES;
			float t = (i / END_SAMPLES + 0.5f) / END_SAMPLES;

			if (face.solidAt(SurfaceLight.blend(face.u, s, t), SurfaceLight.blend(face.v, s, t))) {
				points.add(SurfaceLight.blend(face.corners, s, t));
			}
		}
	}

	private static Vector3f farthest(List<Vector3f> points, Vector3f from) {
		Vector3f best = from;

		for (Vector3f point : points) {
			if (point.distanceSquared(from) > best.distanceSquared(from)) {
				best = point;
			}
		}

		return best;
	}

	private void measure() {
		for (Face face : faces) {
			for (Vector3f corner : face.corners) {
				center.add(corner);
			}
		}

		center.div(Math.max(1, faces.size() * 4));

		for (Face face : faces) {
			for (Vector3f corner : face.corners) {
				radius = Math.max(radius, corner.distance(center));
			}
		}
	}

	private void add(PoseStack.Pose pose, BakedQuad quad) {
		TextureAtlasSprite sprite = quad.materialInfo().sprite();
		Matrix4f matrix = pose.pose();
		Vector3f[] corners = new Vector3f[4];
		Vector3f[] model = new Vector3f[4];
		float[] u = new float[4];
		float[] v = new float[4];

		for (int i = 0; i < 4; i++) {
			model[i] = new Vector3f(quad.position(i));
			corners[i] = matrix.transformPosition(quad.position(i), new Vector3f());
			u[i] = (UVPair.unpackU(quad.packedUV(i)) - sprite.getU0()) / (sprite.getU1() - sprite.getU0()) * sprite.contents().width();
			v[i] = (UVPair.unpackV(quad.packedUV(i)) - sprite.getV0()) / (sprite.getV1() - sprite.getV0()) * sprite.contents().height();
		}

		faces.add(new Face(sprite.contents(), corners, model, u, v, matrix.determinant3x3() < 0));
	}

	/** Fica no lugar do coletor do jogo. É um proxy porque outros mods acrescentam métodos à interface. */
	private final class Recorder implements InvocationHandler {
		@Override
		public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
			if (method.getName().equals("order")) {
				return proxy;
			} else if (method.isDefault()) {
				return InvocationHandler.invokeDefault(proxy, method, arguments);
			} else if (method.getName().equals("submitItem")) {
				PoseStack.Pose pose = ((PoseStack) arguments[0]).last();

				for (Object argument : arguments) {
					if (argument instanceof List<?> quads) {
						quads.forEach(quad -> add(pose, (BakedQuad) quad));
					}
				}
			} else if (method.getName().equals("submitModel")) {
				record((Model<?>) arguments[0], arguments[1], (PoseStack) arguments[2]);
			}

			return null;
		}

		/** Itens como o tridente não têm faces prontas: o modelo é desenhado em vértices. */
		@SuppressWarnings("unchecked")
		private <S> void record(Model<S> model, Object state, PoseStack poseStack) {
			model.setupAnim((S) state);
			model.renderToBuffer(poseStack, new Corners(), 0, OverlayTexture.NO_OVERLAY, -1);
		}
	}

	private final class Corners implements VertexConsumer {
		private Vector3f[] pending = new Vector3f[4];
		private int count;

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			pending[count++] = new Vector3f(x, y, z);

			if (count == 4) {
				faces.add(new Face(null, pending, null, new float[4], new float[4], false));
				pending = new Vector3f[4];
				count = 0;
			}

			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			return this;
		}

		@Override
		public VertexConsumer setColor(int color) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(float width) {
			return this;
		}
	}
}
