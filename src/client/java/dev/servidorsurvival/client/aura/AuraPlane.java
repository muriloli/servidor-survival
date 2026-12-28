package dev.servidorsurvival.client.aura;

import dev.servidorsurvival.forge.AuraField;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Liga as células da aura ao que a câmera vê. Na tela de jogo a grade fica em perspectiva; nas telas do mod, plana e com o eixo
 * vertical para baixo.
 */
record AuraPlane(float centerX, float centerY, float unit, boolean perspective) {
	private static final float NEAREST = 0.06f;
	/** Maior célula em primeira pessoa. Com ela a grade ainda cobre a tela inteira. */
	private static final float LARGEST_UNIT = 0.034f;

	private record Corner(Vector3f point, float u, float v) {
	}

	static AuraPlane around(Vector3f center, float cell, boolean perspective) {
		return perspective
				? new AuraPlane(center.x / -center.z, center.y / -center.z, cell / -center.z, true)
				: new AuraPlane(center.x, center.y, cell, false);
	}

	/** Em um golpe a arma passa rente à câmera: a célula para de crescer e a grade fica na tela, onde está a parte visível. */
	static AuraPlane upClose(Vector3f center, float cell) {
		AuraPlane plane = around(center, cell, true);
		return plane.unit <= LARGEST_UNIT ? plane
				: new AuraPlane(Mth.clamp(plane.centerX, -1, 1), Mth.clamp(plane.centerY, -1, 1), LARGEST_UNIT, true);
	}

	/** Coluna, linha e distância até a câmera. */
	Vector3f toGrid(Vector3f point, int size) {
		float scale = perspective ? 1 / -point.z : 1;
		float x = (point.x * scale - centerX) / unit;
		float y = (point.y * scale - centerY) / unit;
		return new Vector3f(size / 2f + x, size / 2f + (perspective ? -y : y), -point.z);
	}

	Vector3f toView(float column, float row, float depth, int size) {
		float x = centerX + (column - size / 2f) * unit;
		float y = centerY + (perspective ? size / 2f - row : row - size / 2f) * unit;
		float scale = perspective ? depth : 1;
		return new Vector3f(x * scale, y * scale, -depth);
	}

	/** Pinta a silhueta do item na grade, respeitando os pixels transparentes da textura. */
	void draw(ItemShape shape, UnaryOperator<Vector3f> toViewSpace, AuraField field) {
		field.clearShape();

		for (ItemShape.Face face : shape.faces()) {
			List<Corner> corners = new ArrayList<>();

			for (int i = 0; i < 4; i++) {
				corners.add(new Corner(toViewSpace.apply(face.corners()[i]), face.u()[i], face.v()[i]));
			}

			List<Corner> visible = (perspective ? inFront(corners) : corners).stream()
					.map(corner -> new Corner(toGrid(corner.point, field.size()), corner.u, corner.v)).toList();

			for (int i = 2; i < visible.size(); i++) {
				triangle(face, visible.getFirst(), visible.get(i - 1), visible.get(i), field);
			}
		}

		field.finishShape();
	}

	/** Corta a parte da face que passa para trás da câmera. Descartar a face inteira abriria buracos na silhueta. */
	private static List<Corner> inFront(List<Corner> corners) {
		List<Corner> kept = new ArrayList<>();

		for (int i = 0; i < corners.size(); i++) {
			Corner from = corners.get(i);
			Corner to = corners.get((i + 1) % corners.size());
			boolean fromSeen = -from.point.z >= NEAREST;

			if (fromSeen) {
				kept.add(from);
			}

			if (fromSeen != -to.point.z >= NEAREST) {
				float part = (-NEAREST - from.point.z) / (to.point.z - from.point.z);
				kept.add(new Corner(new Vector3f(from.point).lerp(to.point, part), Mth.lerp(part, from.u, to.u), Mth.lerp(part, from.v, to.v)));
			}
		}

		return kept;
	}

	private void triangle(ItemShape.Face face, Corner first, Corner second, Corner third, AuraField field) {
		Vector3f a = first.point;
		Vector3f b = second.point;
		Vector3f c = third.point;
		float area = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);

		if (Math.abs(area) < 1.0e-5f) {
			return;
		}

		int limit = field.size() - 1;
		int left = Math.max(0, (int) Math.floor(Math.min(a.x, Math.min(b.x, c.x)) - 0.5f));
		int right = Math.min(limit, (int) Math.ceil(Math.max(a.x, Math.max(b.x, c.x))));
		int top = Math.max(0, (int) Math.floor(Math.min(a.y, Math.min(b.y, c.y)) - 0.5f));
		int bottom = Math.min(limit, (int) Math.ceil(Math.max(a.y, Math.max(b.y, c.y))));

		for (int y = top; y <= bottom; y++) {
			for (int x = left; x <= right; x++) {
				float pointX = x + 0.5f;
				float pointY = y + 0.5f;
				float weightC = ((b.x - a.x) * (pointY - a.y) - (b.y - a.y) * (pointX - a.x)) / area;
				float weightB = ((pointX - a.x) * (c.y - a.y) - (pointY - a.y) * (c.x - a.x)) / area;
				float weightA = 1 - weightB - weightC;

				if (weightA < 0 || weightB < 0 || weightC < 0) {
					continue;
				}

				// Em perspectiva, só o inverso da distância varia em linha reta pela tela.
				if (perspective) {
					weightA /= a.z;
					weightB /= b.z;
					weightC /= c.z;
				}

				float sum = weightA + weightB + weightC;
				float u = (weightA * first.u + weightB * second.u + weightC * third.u) / sum;
				float v = (weightA * first.v + weightB * second.v + weightC * third.v) / sum;

				if (face.solidAt(u, v)) {
					field.cover(x, y, (weightA * a.z + weightB * b.z + weightC * c.z) / sum);
				}
			}
		}
	}
}
