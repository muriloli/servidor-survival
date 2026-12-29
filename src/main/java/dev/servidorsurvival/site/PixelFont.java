package dev.servidorsurvival.site;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.resources.Identifier;

/**
 * Converte a fonte do jogo, que é feita de imagens, em um arquivo TrueType que o navegador entende.
 * Cada ponto da imagem vira um quadrado, então ela fica nítida em tamanhos múltiplos de 8.
 */
final class PixelFont {
	private static final String FAMILY = "Fonte do jogo";
	private static final int PIXEL = 128;
	private static final int EM = 8 * PIXEL;
	private static final int ASCENT = 10;
	private static final int DESCENT = 2;
	private static final int SPACE_WIDTH = 4;
	private static final int DEFAULT_HEIGHT = 8;
	private static final long CHECKSUM_TOTAL = 0xB1B0AFBAL;

	/** {@code top} é a linha de cima, contada a partir da base das letras. */
	private record Glyph(boolean[][] pixels, int top, int advance) {
		private boolean filled(int x, int y) {
			int row = top - 1 - y;
			return row >= 0 && row < pixels.length && x >= 0 && x < pixels[row].length && pixels[row][x];
		}
	}

	private record Point(int x, int y) {
	}

	@FunctionalInterface
	private interface Content {
		void write(DataOutputStream output) throws IOException;
	}

	private PixelFont() {
	}

	/** Vazio enquanto os arquivos do jogo não estão no servidor. */
	static Optional<byte[]> read(GameAssets assets, boolean bold) throws IOException {
		Optional<JsonObject> definition = assets.json("font", Identifier.parse("minecraft:include/default"));

		if (definition.isEmpty()) {
			return Optional.empty();
		}

		TreeMap<Integer, Glyph> glyphs = new TreeMap<>();

		for (JsonElement provider : definition.get().getAsJsonArray("providers")) {
			if (provider.getAsJsonObject().get("type").getAsString().equals("bitmap")) {
				readBitmap(assets, provider.getAsJsonObject(), bold, glyphs);
			}
		}

		glyphs.put((int) ' ', new Glyph(new boolean[0][0], 0, SPACE_WIDTH));
		return Optional.of(write(glyphs, bold));
	}

	private static void readBitmap(GameAssets assets, JsonObject provider, boolean bold, Map<Integer, Glyph> glyphs) throws IOException {
		Identifier file = Identifier.parse(provider.get("file").getAsString());
		BufferedImage image = assets.texture(file.withPath(path -> path.replace(".png", ""))).orElseThrow(() -> new IOException("Falta " + file));
		JsonArray rows = provider.getAsJsonArray("chars");
		int width = image.getWidth() / rows.get(0).getAsString().codePointCount(0, rows.get(0).getAsString().length());
		int height = image.getHeight() / rows.size();

		if (height != (provider.has("height") ? provider.get("height").getAsInt() : DEFAULT_HEIGHT)) {
			throw new IOException("Letras de " + file + " em outro tamanho");
		}

		for (int row = 0; row < rows.size(); row++) {
			int[] characters = rows.get(row).getAsString().codePoints().toArray();

			for (int column = 0; column < characters.length; column++) {
				if (characters[column] > ' ' && Character.isBmpCodePoint(characters[column])) {
					glyphs.putIfAbsent(characters[column], glyph(image, column * width, row * height, width, height, provider.get("ascent").getAsInt(), bold));
				}
			}
		}
	}

	/** No jogo, o negrito é a mesma letra desenhada duas vezes, com um ponto de distância. */
	private static Glyph glyph(BufferedImage image, int left, int top, int width, int height, int ascent, boolean bold) {
		boolean[][] pixels = new boolean[height][width + 1];
		int used = 0;

		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				if (image.getRGB(left + x, top + y) >>> 24 != 0) {
					pixels[y][x] = true;
					pixels[y][x + 1] |= bold;
					used = Math.max(used, x + 1);
				}
			}
		}

		return new Glyph(pixels, ascent, used + (bold ? 2 : 1));
	}

	/** Contorno com o lado cheio à direita, como o TrueType pede. */
	private static List<List<Point>> contours(Glyph glyph) {
		Map<Point, Deque<Point>> edges = new LinkedHashMap<>();
		int width = glyph.pixels().length == 0 ? 0 : glyph.pixels()[0].length;

		for (int y = glyph.top() - glyph.pixels().length; y < glyph.top(); y++) {
			for (int x = 0; x < width; x++) {
				if (glyph.filled(x, y)) {
					edge(edges, !glyph.filled(x - 1, y), x, y, x, y + 1);
					edge(edges, !glyph.filled(x, y + 1), x, y + 1, x + 1, y + 1);
					edge(edges, !glyph.filled(x + 1, y), x + 1, y + 1, x + 1, y);
					edge(edges, !glyph.filled(x, y - 1), x + 1, y, x, y);
				}
			}
		}

		List<List<Point>> contours = new ArrayList<>();

		while (!edges.isEmpty()) {
			Point start = edges.keySet().iterator().next();
			List<Point> contour = new ArrayList<>();
			Point point = start;

			do {
				contour.add(point);
				Deque<Point> next = edges.get(point);
				Point end = next.pop();

				if (next.isEmpty()) {
					edges.remove(point);
				}

				point = end;
			} while (!point.equals(start));

			contours.add(corners(contour));
		}

		return contours;
	}

	private static void edge(Map<Point, Deque<Point>> edges, boolean visible, int fromX, int fromY, int toX, int toY) {
		if (visible) {
			edges.computeIfAbsent(new Point(fromX, fromY), key -> new ArrayDeque<>()).add(new Point(toX, toY));
		}
	}

	private static List<Point> corners(List<Point> contour) {
		List<Point> corners = new ArrayList<>();

		for (int i = 0; i < contour.size(); i++) {
			Point before = contour.get((i + contour.size() - 1) % contour.size());
			Point point = contour.get(i);
			Point after = contour.get((i + 1) % contour.size());

			if ((before.x() == point.x()) != (point.x() == after.x())) {
				corners.add(point);
			}
		}

		return corners;
	}

	private static byte[] write(TreeMap<Integer, Glyph> characters, boolean bold) throws IOException {
		List<Glyph> glyphs = new ArrayList<>();
		glyphs.add(new Glyph(new boolean[0][0], 0, SPACE_WIDTH));
		glyphs.addAll(characters.values());
		ByteArrayOutputStream outlines = new ByteArrayOutputStream();
		List<Integer> offsets = new ArrayList<>();
		int maxPoints = 0;
		int maxContours = 0;

		for (Glyph glyph : glyphs) {
			offsets.add(outlines.size());
			List<List<Point>> contours = contours(glyph);
			maxPoints = Math.max(maxPoints, contours.stream().mapToInt(List::size).sum());
			maxContours = Math.max(maxContours, contours.size());

			if (!contours.isEmpty()) {
				outlines.write(outline(contours));
			}
		}

		offsets.add(outlines.size());
		int widest = glyphs.stream().mapToInt(Glyph::advance).max().orElseThrow() * PIXEL;
		int points = maxPoints;
		int parts = maxContours;
		TreeMap<String, byte[]> tables = new TreeMap<>();
		tables.put("OS/2", table(output -> writeMetrics(output, characters, bold)));
		tables.put("cmap", characterMap(characters));
		tables.put("glyf", outlines.toByteArray());
		tables.put("head", table(output -> {
			output.writeInt(0x00010000);
			output.writeInt(0x00010000);
			output.writeInt(0);
			output.writeInt(0x5F0F3CF5);
			output.writeShort(3);
			output.writeShort(EM);
			output.writeLong(0);
			output.writeLong(0);
			shorts(output, 0, -DESCENT * PIXEL, widest, ASCENT * PIXEL, bold ? 1 : 0, DEFAULT_HEIGHT, 2, 1, 0);
		}));
		tables.put("hhea", table(output -> {
			output.writeInt(0x00010000);
			shorts(output, ASCENT * PIXEL, -DESCENT * PIXEL, 0, widest, 0, 0, widest, 1, 0, 0, 0, 0, 0, 0, 0, glyphs.size());
		}));
		tables.put("hmtx", table(output -> {
			for (Glyph glyph : glyphs) {
				shorts(output, glyph.advance() * PIXEL, 0);
			}
		}));
		tables.put("loca", table(output -> {
			for (int offset : offsets) {
				output.writeInt(offset);
			}
		}));
		tables.put("maxp", table(output -> {
			output.writeInt(0x00010000);
			shorts(output, glyphs.size(), points, parts, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0);
		}));
		tables.put("name", names(bold));
		tables.put("post", table(output -> {
			output.writeInt(0x00030000);
			output.writeInt(0);
			shorts(output, -PIXEL, PIXEL);
			output.write(new byte[20]);
		}));
		return assemble(tables);
	}

	private static byte[] outline(List<List<Point>> contours) throws IOException {
		List<Point> points = contours.stream().flatMap(List::stream).toList();
		byte[] data = table(output -> {
			shorts(output, contours.size(), points.stream().mapToInt(Point::x).min().orElseThrow() * PIXEL, points.stream().mapToInt(Point::y).min().orElseThrow() * PIXEL,
					points.stream().mapToInt(Point::x).max().orElseThrow() * PIXEL, points.stream().mapToInt(Point::y).max().orElseThrow() * PIXEL);
			int last = -1;

			for (List<Point> contour : contours) {
				last += contour.size();
				output.writeShort(last);
			}

			output.writeShort(0);

			for (int i = 0; i < points.size(); i++) {
				output.write(1);
			}

			int x = 0;

			for (Point point : points) {
				output.writeShort((point.x() - x) * PIXEL);
				x = point.x();
			}

			int y = 0;

			for (Point point : points) {
				output.writeShort((point.y() - y) * PIXEL);
				y = point.y();
			}
		});
		return Arrays.copyOf(data, (data.length + 3) & ~3);
	}

	private static void writeMetrics(DataOutputStream output, TreeMap<Integer, Glyph> characters, boolean bold) throws IOException {
		int average = (int) characters.values().stream().mapToInt(Glyph::advance).average().orElseThrow() * PIXEL;
		shorts(output, 4, average, bold ? 700 : 400, 5, 0, EM / 2, EM / 2, 0, EM / 8, EM / 2, EM / 2, 0, EM / 2, PIXEL, 3 * PIXEL, 0);
		output.write(new byte[10]);
		output.write(new byte[16]);
		output.write("NONE".getBytes(StandardCharsets.US_ASCII));
		shorts(output, bold ? 0x20 : 0x40, characters.firstKey(), characters.lastKey(), ASCENT * PIXEL, -DESCENT * PIXEL, 0, ASCENT * PIXEL, DESCENT * PIXEL);
		output.write(new byte[8]);
		shorts(output, 5 * PIXEL, 7 * PIXEL, 0, ' ', 1);
	}

	/** Os números das letras seguem a ordem dos códigos, então cada sequência sem buraco vira um trecho. */
	private static byte[] characterMap(TreeMap<Integer, Glyph> characters) throws IOException {
		List<int[]> runs = new ArrayList<>();
		int glyph = 1;

		for (int character : characters.keySet()) {
			if (runs.isEmpty() || runs.getLast()[1] != character - 1) {
				runs.add(new int[] {character, character, glyph - character});
			}

			runs.getLast()[1] = character;
			glyph++;
		}

		runs.add(new int[] {0xFFFF, 0xFFFF, 1});
		int count = runs.size();
		int power = Integer.highestOneBit(count);
		return table(output -> {
			shorts(output, 0, 1, 3, 1);
			output.writeInt(12);
			shorts(output, 4, 16 + count * 8, 0, count * 2, power * 2, Integer.numberOfTrailingZeros(power), (count - power) * 2);

			for (int[] run : runs) {
				output.writeShort(run[1]);
			}

			output.writeShort(0);

			for (int[] run : runs) {
				output.writeShort(run[0]);
			}

			for (int[] run : runs) {
				output.writeShort(run[2]);
			}

			output.write(new byte[count * 2]);
		});
	}

	private static byte[] names(boolean bold) throws IOException {
		String style = bold ? "Bold" : "Regular";
		List<String> names = List.of(FAMILY, style, FAMILY + " " + style, FAMILY + " " + style, "Version 1.0", "FonteDoJogo-" + style);
		return table(output -> {
			shorts(output, 0, names.size(), 6 + 12 * names.size());
			int offset = 0;

			for (int i = 0; i < names.size(); i++) {
				int length = names.get(i).length() * 2;
				shorts(output, 3, 1, 0x409, i + 1, length, offset);
				offset += length;
			}

			for (String name : names) {
				output.write(name.getBytes(StandardCharsets.UTF_16BE));
			}
		});
	}

	private static byte[] assemble(TreeMap<String, byte[]> tables) throws IOException {
		int count = tables.size();
		int power = Integer.highestOneBit(count);
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		byte[] directory = table(output -> {
			output.writeInt(0x00010000);
			shorts(output, count, power * 16, Integer.numberOfTrailingZeros(power), (count - power) * 16);

			for (Map.Entry<String, byte[]> table : tables.entrySet()) {
				output.write(table.getKey().getBytes(StandardCharsets.US_ASCII));
				output.writeInt((int) checksum(table.getValue()));
				output.writeInt(12 + 16 * count + body.size());
				output.writeInt(table.getValue().length);
				body.write(Arrays.copyOf(table.getValue(), (table.getValue().length + 3) & ~3));
			}
		});
		int head = tables.headMap("head").values().stream().mapToInt(table -> (table.length + 3) & ~3).sum() + directory.length;
		byte[] font = Arrays.copyOf(directory, directory.length + body.size());
		System.arraycopy(body.toByteArray(), 0, font, directory.length, body.size());
		ByteBuffer.wrap(font).putInt(head + 8, (int) (CHECKSUM_TOTAL - checksum(font)));
		return font;
	}

	private static long checksum(byte[] data) {
		ByteBuffer words = ByteBuffer.wrap(Arrays.copyOf(data, (data.length + 3) & ~3));
		long sum = 0;

		while (words.hasRemaining()) {
			sum += Integer.toUnsignedLong(words.getInt());
		}

		return sum & 0xFFFFFFFFL;
	}

	private static byte[] table(Content content) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		content.write(new DataOutputStream(bytes));
		return bytes.toByteArray();
	}

	private static void shorts(DataOutputStream output, int... values) throws IOException {
		for (int value : values) {
			output.writeShort(value);
		}
	}
}
