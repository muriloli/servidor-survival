package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.hypot;

/** Forma sólida: uma caixa e a distância até a superfície, negativa por dentro. */
record Shape(double[] box, Field field) {
	interface Field {
		double at(double x, double y, double z);
	}

	/** Recebe a posição e devolve o bloco, ou SKIP para deixar como está. */
	interface Material {
		int SKIP = -1;

		int at(int x, int y, int z, double depth);

		static Material of(String block) {
			int id = Palette.of(block);
			return (x, y, z, depth) -> id;
		}
	}

	static Shape of(double x0, double y0, double z0, double x1, double y1, double z1, Field field) {
		return new Shape(new double[] {x0, y0, z0, x1, y1, z1}, field);
	}

	static Shape ball(double x, double y, double z, double r) {
		return ball(x, y, z, r, r, r);
	}

	static Shape ball(double x, double y, double z, double rx, double ry, double rz) {
		double r = Math.min(Math.min(rx, ry), rz);
		return of(x - rx, y - ry, z - rz, x + rx, y + ry, z + rz, (a, b, c) -> (hypot((a - x) / rx, (b - y) / ry, (c - z) / rz) - 1) * r);
	}

	static double[] p(double x, double y, double z) {
		return new double[] {x, y, z};
	}

	static double[] mix(double[] a, double[] b, double t) {
		return p(Num.lerp(a[0], b[0], t), Num.lerp(a[1], b[1], t), Num.lerp(a[2], b[2], t));
	}

	static Shape limb(double[] a, double[] b, double r) {
		return limb(a, b, r, r);
	}

	static Shape limb(double[] a, double[] b, double ra, double rb) {
		double ax = a[0], ay = a[1], az = a[2], dx = b[0] - ax, dy = b[1] - ay, dz = b[2] - az;
		double sum = dx * dx + dy * dy + dz * dz, length = sum == 0 ? 1 : sum, r = Math.max(ra, rb);
		return of(Math.min(ax, b[0]) - r, Math.min(ay, b[1]) - r, Math.min(az, b[2]) - r, Math.max(ax, b[0]) + r, Math.max(ay, b[1]) + r, Math.max(az, b[2]) + r, (x, y, z) -> {
			double t = Num.clamp(((x - ax) * dx + (y - ay) * dy + (z - az) * dz) / length, 0, 1);
			return hypot(x - ax - dx * t, y - ay - dy * t, z - az - dz * t) - ra - (rb - ra) * t;
		});
	}

	static Shape slab(double x0, double y0, double z0, double x1, double y1, double z1) {
		double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, cz = (z0 + z1) / 2, hx = (x1 - x0) / 2, hy = (y1 - y0) / 2, hz = (z1 - z0) / 2;
		return of(x0, y0, z0, x1, y1, z1, (x, y, z) -> Math.max(Math.max(Math.abs(x - cx) - hx, Math.abs(y - cy) - hy), Math.abs(z - cz) - hz));
	}

	private static double[] around(Shape[] shapes, double grow) {
		double[] box = shapes[0].box.clone();
		for (Shape shape : shapes) {
			for (int i = 0; i < 3; i++) {
				box[i] = Math.min(box[i], shape.box[i]);
				box[i + 3] = Math.max(box[i + 3], shape.box[i + 3]);
			}
		}
		for (int i = 0; i < 3; i++) {
			box[i] -= grow;
			box[i + 3] += grow;
		}
		return box;
	}

	static Shape union(Shape... shapes) {
		return new Shape(around(shapes, 0), (x, y, z) -> {
			double best = Double.POSITIVE_INFINITY;
			for (Shape shape : shapes) {
				best = Math.min(best, shape.field.at(x, y, z));
			}
			return best;
		});
	}

	/** União que arredonda a junta, como carne sobre osso. */
	static Shape melt(double k, Shape... shapes) {
		return new Shape(around(shapes, k / 4), (x, y, z) -> {
			double a = shapes[0].field.at(x, y, z);
			for (int i = 1; i < shapes.length; i++) {
				double b = shapes[i].field.at(x, y, z), h = Math.max(k - Math.abs(a - b), 0) / k;
				a = Math.min(a, b) - h * h * k / 4;
			}
			return a;
		});
	}

	static Shape cut(Shape shape, Shape... holes) {
		return new Shape(shape.box, (x, y, z) -> {
			double value = shape.field.at(x, y, z);
			for (Shape hole : holes) {
				value = Math.max(value, -hole.field.at(x, y, z));
			}
			return value;
		});
	}

	static double[] radii(double... values) {
		return values;
	}

	/** Tubo que passa por vários pontos, com a grossura variando entre os raios dados. */
	static Shape tube(double[][] points, double[] radii, int steps) {
		int count = (points.length - 1) * steps;
		double[][] dots = new double[count + 1][];
		for (int k = 0; k <= count; k++) {
			boolean end = k == count;
			dots[k] = curve(points, end ? points.length - 2 : k / steps, end ? 1 : (double) (k % steps) / steps);
		}
		Shape[] limbs = new Shape[count];
		for (int k = 0; k < count; k++) {
			limbs[k] = limb(dots[k], dots[k + 1], width(radii, k, count), width(radii, k + 1, count));
		}
		return union(limbs);
	}

	private static double[] curve(double[][] points, int i, double t) {
		double[] a = points[Math.max(0, i - 1)], b = points[i], c = points[Math.min(points.length - 1, i + 1)], d = points[Math.min(points.length - 1, i + 2)];
		double[] made = new double[3];
		for (int n = 0; n < 3; n++) {
			made[n] = 0.5 * (2 * b[n] + (c[n] - a[n]) * t + (2 * a[n] - 5 * b[n] + 4 * c[n] - d[n]) * t * t + (3 * b[n] - a[n] - 3 * c[n] + d[n]) * Num.pow(t, 3));
		}
		return made;
	}

	private static double width(double[] radii, int k, int count) {
		double s = (double) k / count * (radii.length - 1);
		int i = Math.min(Num.floor(s), radii.length - 2);
		return Num.lerp(radii[i], radii[i + 1], s - i);
	}

	/** Do tom escuro ao claro conforme a altura, com manchas, para a pedra não parecer lisa. */
	static Material grade(double low, double high, int seed, double patch, double weight, String... tones) {
		int[] blocks = java.util.Arrays.stream(tones).mapToInt(Palette::of).toArray();
		return (x, y, z, depth) -> {
			double rise = Num.clamp((y - low) / (high - low), 0, 1);
			double stain = Noise.at(x / patch, y / patch, z / patch, seed);
			double t = rise * (1 - weight) + stain * weight + (Noise.cell(x, y, z, seed) - 0.5) * 0.22;
			return blocks[Num.clamp(Num.floor(t * blocks.length), 0, blocks.length - 1)];
		};
	}

	/** Rachaduras: linhas finas onde o ruído cruza o meio. */
	static Material cracked(Material base, String crack, int seed, double scale, double width) {
		int id = Palette.of(crack);
		return (x, y, z, depth) -> Math.abs(Noise.at(x / scale, y / scale, z / scale, seed) - 0.5) < width ? id : base.at(x, y, z, depth);
	}
}
