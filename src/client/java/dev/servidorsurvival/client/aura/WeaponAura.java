package dev.servidorsurvival.client.aura;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.servidorsurvival.forge.AuraField;
import dev.servidorsurvival.forge.AuraLook;
import java.util.function.UnaryOperator;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** A aura de uma arma, do tamanho dela na tela: mede, anima e desenha em volta do modelo. */
public final class WeaponAura implements AutoCloseable {
	/** Células de uma ponta à outra da arma. */
	static final int MOST_CELLS = 62;
	/** Em primeira pessoa a arma ocupa boa parte da tela, e com {@link #MOST_CELLS} o contorno ficaria grosso demais. */
	private static final int MOST_CELLS_UP_CLOSE = 110;
	private static final int FEWEST_CELLS = 14;
	private static final float CELL_PIXELS = 3;
	/** Folga em volta da arma para as chamas. Vista de fora ela é maior, porque nada fica na frente da câmera. */
	private static final float MARGIN = 1.75f;
	private static final float WORLD_MARGIN = 2.6f;
	/** A grade só é trocada quando o tamanho muda de verdade, porque a animação recomeça. */
	private static final float TOLERANCE = 1.35f;
	/** Tamanho aparente da célula a partir do qual a aura começa a tapar a visão. */
	private static final float ROOMY_CELL = 0.0117f;
	private static final float NEAREST_CENTER = 0.1f;
	private static final int PATCHES = 16;
	private static final float BIAS = 0.004f;
	private static final int OVER_THE_ITEM = 1;
	/** Em comprimentos da arma por segundo: correr balança o braço a cerca de 3, e um golpe passa de 6. */
	private static final float SWING_SPEED = 4.5f;
	private static final float FULL_SWING_SPEED = 8;

	private @Nullable AuraCanvas canvas;
	private int cells;
	private float margin;
	private @Nullable Vector3f lastCenter;
	private float leftoverX;
	private float leftoverY;
	private @Nullable Vector3f lastPlace;
	private long lastNanos;
	private float swing;

	/** De onde se olha: a rotação da câmera, se há perspectiva e quantos pixels ocupa uma unidade a uma unidade de distância. */
	public record View(Quaternionfc rotation, boolean perspective, float pixels) {
		public static final View FLAT = new View(new Quaternionf(), false, 1);
	}

	@FunctionalInterface
	private interface Depth {
		float at(int x, int y);
	}

	public void burst() {
		if (canvas != null) {
			canvas.field().burst();
		}
	}

	public void push(float effort) {
		if (canvas != null) {
			canvas.field().push(effort);
		}
	}

	public void reset() {
		if (canvas != null) {
			canvas.field().reset();
		}
	}

	/**
	 * {@code origin} é a posição da câmera no mundo, ou nulo quando a arma está presa à câmera. {@code follow}, de 0 a 1, é o
	 * quanto a aura fica para trás quando a arma se move.
	 */
	void submit(ItemShape shape, AuraLook look, View view, @Nullable Vector3f origin, float follow, SubmitNodeCollector collector) {
		UnaryOperator<Vector3f> toView = point -> view.rotation().transformInverse(point, new Vector3f());
		Vector3f center = toView.apply(shape.center());
		boolean upClose = origin == null && view.perspective();

		if (upClose) {
			center.z = Math.min(center.z, -NEAREST_CENTER);
		}

		if (shape.faces().isEmpty() || view.perspective() && -center.z < NEAREST_CENTER) {
			return;
		}

		float length = 2 * shape.radius();
		float wanted = length * view.pixels() / (view.perspective() ? -center.z : 1) / CELL_PIXELS;

		if (wanted < FEWEST_CELLS / 2f) {
			return;
		}

		resize(Mth.clamp(Math.round(wanted), FEWEST_CELLS, upClose ? MOST_CELLS_UP_CLOSE : MOST_CELLS), origin == null ? MARGIN : WORLD_MARGIN);
		AuraField field = canvas.field();
		AuraPlane plane = upClose ? AuraPlane.upClose(center, length / cells) : AuraPlane.around(center, length / cells, view.perspective());
		plane.draw(shape, toView, field);

		if (origin == null) {
			drift(center, UnaryOperator.identity(), length / cells, follow, field);
		} else {
			drift(new Vector3f(shape.center()).add(origin), toView, length / cells, follow, field);
		}

		canvas.advance(look, view.perspective() ? Mth.clamp(ROOMY_CELL * MOST_CELLS / (plane.unit() * cells), AuraField.TIGHT, 1) : 1);
		canvas.upload(look, upClose);

		float bias = shape.radius() * BIAS;

		if (upClose) {
			// Atrás da arma, que esconde a sobra pixel a pixel. Seguindo a profundidade dela, a grade entortaria e atravessaria a lâmina.
			float behind = farthest(shape, toView) + bias;
			submit(plane, view.rotation(), (x, y) -> behind, collector);
		} else {
			submit(plane, view.rotation(), (x, y) -> field.depthAt(x, y, -center.z) - bias, collector);
		}

		if (look.grand()) {
			submit(shape, SurfaceLight.sweep(look, seconds()), collector);
		}
	}

	/**
	 * Percebe o golpe pela velocidade da arma, porque mods de combate usam animações próprias. {@code place} é a posição dela
	 * em relação ao dono. Devolve de 0 a 1.
	 */
	float swing(Vector3f place, float length) {
		long now = System.nanoTime();
		float seconds = (now - lastNanos) / 1.0e9f;

		if (lastPlace != null && seconds < 0.25f) {
			float speed = place.distance(lastPlace) / length / Math.max(seconds, 0.001f);
			// A média evita que um quadro irregular pareça um golpe.
			swing = Mth.lerp(0.5f, swing, Mth.clamp((speed - SWING_SPEED) / (FULL_SWING_SPEED - SWING_SPEED), 0, 1));
		} else {
			swing = 0;
		}

		lastPlace = place;
		lastNanos = now;
		return swing;
	}

	static void submit(ItemShape shape, SurfaceLight.Paint paint, SubmitNodeCollector collector) {
		collector.order(OVER_THE_ITEM).submitCustomGeometry(new PoseStack(), RenderTypes.eyes(SurfaceLight.TEXTURE),
				(pose, buffer) -> SurfaceLight.draw(shape, paint, buffer));
	}

	static float seconds() {
		return System.nanoTime() / 1_000_000 % 10_000_000 / 1000f;
	}

	private void resize(int wanted, float wantedMargin) {
		if (canvas != null && margin == wantedMargin && wanted < cells * TOLERANCE && wanted > cells / TOLERANCE) {
			return;
		}

		close();
		cells = wanted;
		margin = wantedMargin;
		canvas = new AuraCanvas(Math.round(cells * margin), (float) cells / MOST_CELLS);
	}

	private void drift(Vector3f center, UnaryOperator<Vector3f> toView, float cell, float follow, AuraField field) {
		if (lastCenter != null) {
			Vector3f moved = toView.apply(new Vector3f(center).sub(lastCenter)).mul(follow / cell);
			leftoverX -= moved.x;
			leftoverY += moved.y;
			int limit = field.size() / 6;
			int dx = Math.round(leftoverX);
			int dy = Math.round(leftoverY);

			if (Math.abs(dx) <= limit && Math.abs(dy) <= limit) {
				field.drift(dx, dy);
			}

			leftoverX -= dx;
			leftoverY -= dy;
		}

		lastCenter = center;
	}

	private static float farthest(ItemShape shape, UnaryOperator<Vector3f> toView) {
		float depth = 0;

		for (ItemShape.Face face : shape.faces()) {
			for (Vector3f corner : face.corners()) {
				depth = Math.max(depth, -toView.apply(corner).z);
			}
		}

		return depth;
	}

	/** Desenha a grade em pedaços, cada canto na sua profundidade. */
	private void submit(AuraPlane plane, Quaternionfc rotation, Depth depth, SubmitNodeCollector collector) {
		int size = canvas.field().size();
		Vector3f[] lattice = new Vector3f[(PATCHES + 1) * (PATCHES + 1)];

		for (int row = 0; row <= PATCHES; row++) {
			for (int column = 0; column <= PATCHES; column++) {
				float x = (float) column * size / PATCHES;
				float y = (float) row * size / PATCHES;
				lattice[row * (PATCHES + 1) + column] = rotation.transform(plane.toView(x, y, depth.at((int) x, (int) y), size));
			}
		}

		collector.order(OVER_THE_ITEM).submitCustomGeometry(new PoseStack(), RenderTypes.eyes(canvas.id()), (pose, buffer) -> {
			for (int row = 0; row < PATCHES; row++) {
				for (int column = 0; column < PATCHES; column++) {
					corner(buffer, lattice, column, row);
					corner(buffer, lattice, column, row + 1);
					corner(buffer, lattice, column + 1, row + 1);
					corner(buffer, lattice, column + 1, row);
				}
			}
		});
	}

	private static void corner(VertexConsumer buffer, Vector3f[] lattice, int column, int row) {
		SurfaceLight.vertex(buffer, lattice[row * (PATCHES + 1) + column], -1, (float) column / PATCHES, (float) row / PATCHES);
	}

	@Override
	public void close() {
		if (canvas != null) {
			canvas.close();
			canvas = null;
		}
	}
}
