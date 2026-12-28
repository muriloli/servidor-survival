package dev.servidorsurvival.client.aura;

import dev.servidorsurvival.forge.AuraField;
import java.util.function.UnaryOperator;
import org.joml.Vector3f;

/**
 * Liga as células da aura ao que a câmera vê. Na tela de jogo a grade fica em perspectiva; nas telas do mod, plana e com o eixo
 * vertical para baixo.
 */
record AuraPlane(float centerX, float centerY, float unit, boolean perspective) {
	private static final float NEAREST = 0.06f;

	static AuraPlane around(Vector3f center, float cell, boolean perspective) {
		return perspective
				? new AuraPlane(center.x / -center.z, center.y / -center.z, cell / -center.z, true)
				: new AuraPlane(center.x, center.y, cell, false);
	}

	boolean sees(Vector3f point) {
		return !perspective || -point.z > NEAREST;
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
			Vector3f[] corners = new Vector3f[4];
			boolean visible = true;

			for (int i = 0; i < 4; i++) {
				Vector3f point = toViewSpace.apply(face.corners()[i]);
				visible &= sees(point);
				corners[i] = point;
			}

			if (visible) {
				for (int i = 0; i < 4; i++) {
					corners[i] = toGrid(corners[i], field.size());
				}

				triangle(face, corners, 0, 1, 2, field);
				triangle(face, corners, 0, 2, 3, field);
			}
		}

		field.finishShape();
	}

	private void triangle(ItemShape.Face face, Vector3f[] corners, int first, int second, int third, AuraField field) {
		Vector3f a = corners[first];
		Vector3f b = corners[second];
		Vector3f c = corners[third];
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
				float u = (weightA * face.u()[first] + weightB * face.u()[second] + weightC * face.u()[third]) / sum;
				float v = (weightA * face.v()[first] + weightB * face.v()[second] + weightC * face.v()[third]) / sum;

				if (face.solidAt(u, v)) {
					field.cover(x, y, (weightA * a.z + weightB * b.z + weightC * c.z) / sum);
				}
			}
		}
	}
}
