package dev.servidorsurvival.client.book;

import java.util.Arrays;

/** Folha de pontos em que a arte do livro é desenhada. Não usa a placa de vídeo, então pode ser pintada em qualquer thread. */
public final class Painting {
	/** Pontilhado ordenado: troca o degradê liso por pontos de duas cores vizinhas. */
	private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

	private final int width;
	private final int height;
	private final int[] pixels;

	public Painting(int width, int height) {
		this(width, height, new int[width * height]);
	}

	private Painting(int width, int height, int[] pixels) {
		this.width = width;
		this.height = height;
		this.pixels = pixels;
	}

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	public int at(int x, int y) {
		return pixels[y * width + x];
	}

	public Painting copy() {
		return new Painting(width, height, Arrays.copyOf(pixels, pixels.length));
	}

	public void dot(int x, int y, int color) {
		if (x < 0 || y < 0 || x >= width || y >= height) {
			return;
		}

		int alpha = color >>> 24;

		if (alpha == 0xFF) {
			pixels[y * width + x] = color;
		} else if (alpha > 0) {
			pixels[y * width + x] = blend(pixels[y * width + x], color, alpha);
		}
	}

	private static int blend(int under, int over, int alpha) {
		int underAlpha = under >>> 24;
		int outAlpha = alpha + underAlpha * (255 - alpha) / 255;
		int color = outAlpha << 24;

		for (int shift = 0; shift <= 16; shift += 8) {
			int mixed = ((over >> shift & 0xFF) * alpha + (under >> shift & 0xFF) * underAlpha * (255 - alpha) / 255) / outAlpha;
			color |= mixed << shift;
		}

		return color;
	}

	public void erase(int x, int y) {
		if (x >= 0 && y >= 0 && x < width && y < height) {
			pixels[y * width + x] = 0;
		}
	}

	public void block(int x, int y, int blockWidth, int blockHeight, int color) {
		for (int row = y; row < y + blockHeight; row++) {
			for (int column = x; column < x + blockWidth; column++) {
				dot(column, row, color);
			}
		}
	}

	public void line(int fromX, int fromY, int toX, int toY, int thickness, int color) {
		int steps = Math.max(1, Math.max(Math.abs(toX - fromX), Math.abs(toY - fromY)));

		for (int i = 0; i <= steps; i++) {
			block(Math.round(fromX + (toX - fromX) * i / (float) steps), Math.round(fromY + (toY - fromY) * i / (float) steps), thickness, thickness, color);
		}
	}

	public void disc(int centerX, int centerY, int radius, int color) {
		for (int y = -radius; y <= radius; y++) {
			int half = (int) Math.sqrt(radius * radius + radius * 0.6 - y * y);
			block(centerX - half, centerY + y, 2 * half + 1, 1, color);
		}
	}

	public void outline(int x, int y, int boxWidth, int boxHeight, int color) {
		block(x, y, boxWidth, 1, color);
		block(x, y + boxHeight - 1, boxWidth, 1, color);
		block(x, y, 1, boxHeight, color);
		block(x + boxWidth - 1, y, 1, boxHeight, color);
	}

	public void paste(Painting other, int x, int y) {
		for (int row = 0; row < other.height; row++) {
			for (int column = 0; column < other.width; column++) {
				dot(x + column, y + row, other.at(column, row));
			}
		}
	}

	public Painting part(int x, int y, int partWidth, int partHeight) {
		Painting part = new Painting(partWidth, partHeight);

		for (int row = 0; row < partHeight; row++) {
			System.arraycopy(pixels, (y + row) * width + x, part.pixels, row * partWidth, partWidth);
		}

		return part;
	}

	/** Limite do pontilhado neste ponto, de 0 a 1: pintar só onde a força passa dele. */
	public static double dither(int x, int y) {
		return (BAYER[(y & 3) * 4 + (x & 3)] + 0.5) / 16;
	}

	/** Cor da paleta para {@code value}, de 0, a mais escura, a 1. */
	static int shade(int[] palette, double value, int x, int y) {
		double dither = (BAYER[(y & 3) * 4 + (x & 3)] / 16.0 - 0.5) * 0.6;
		return palette[Math.clamp((int) Math.floor(value * palette.length + dither), 0, palette.length - 1)];
	}

	/** Número fixo entre 0 e 1 para cada ponto, para o papel ter sempre as mesmas manchas. */
	public static double random(int x, int y, int seed) {
		int n = x * 374761393 ^ y * 668265263 ^ seed * 1274126177;
		n = (n ^ n >>> 13) * 1274126177;
		return Integer.toUnsignedLong(n ^ n >>> 16) / 4294967296.0;
	}

	/** {@link #random} suavizado: manchas do tamanho de {@code step} pontos. */
	public static double cloud(int x, int y, int step, int seed) {
		int column = Math.floorDiv(x, step);
		int row = Math.floorDiv(y, step);
		double across = smooth(x / (double) step - column);
		double down = smooth(y / (double) step - row);
		double above = mix(random(column, row, seed), random(column + 1, row, seed), across);
		double below = mix(random(column, row + 1, seed), random(column + 1, row + 1, seed), across);
		return mix(above, below, down);
	}

	static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}

	private static double mix(double from, double to, double t) {
		return from + (to - from) * t;
	}
}
