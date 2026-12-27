package dev.servidorsurvival.site;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

/** Apaga de uma peça do mapa tudo o que fica fora do território, antes de ela sair do servidor. */
final class TileFilter {
	/**
	 * Peça sem nenhuma face. Se uma peça 3D faltar, a página desenha a imagem de longe por cima das peças vizinhas.
	 */
	static final byte[] EMPTY_MODEL = {1, 1, 0, 0, 0, 0, 0, 0, 'p', 'o', 's', 'i', 't', 'i', 'o', 'n', 0, 33, 0, 0, -1, -1, -1, -1};

	private static final int MODEL_VERSION = 1;
	private static final int MODEL_ATTRIBUTES = 7;
	private static final int MODEL_HEADER_BYTES = 8;
	private static final int CORNERS = 3;
	private static final int OPAQUE = 0xFF000000;
	/** Recuo contra a direção da face, para ela contar como parte do bloco a que pertence, e não do vizinho. */
	private static final float INTO_BLOCK = 0.01F;

	private record Attribute(int start, int bytesPerCorner) {
	}

	private TileFilter() {
	}

	static byte[] model(byte[] source, MapTile tile, Set<ChunkPos> visible) throws IOException {
		byte[] result = source.clone();
		ByteBuffer data = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);

		if (result.length < MODEL_HEADER_BYTES || data.get(0) != MODEL_VERSION || data.get(1) != MODEL_ATTRIBUTES) {
			throw new IOException("Formato de peça do mapa desconhecido");
		}

		int corners = data.getInt(1) >>> 8;
		Map<String, Attribute> attributes = attributes(data, corners);
		Attribute position = attributes.get("position");
		Attribute normal = attributes.get("normal");

		if (position == null || normal == null) {
			throw new IOException("Peça do mapa sem posição ou direção");
		}

		for (int corner = 0; corner + CORNERS <= corners; corner += CORNERS) {
			int normalAt = normal.start() + corner * normal.bytesPerCorner();
			float x = tile.startX() + center(data, position, corner, 0) - Math.signum(data.get(normalAt)) * INTO_BLOCK;
			float z = tile.startZ() + center(data, position, corner, 2) - Math.signum(data.get(normalAt + 2)) * INTO_BLOCK;

			if (!isVisible(visible, (int) Math.floor(x), (int) Math.floor(z))) {
				for (Attribute attribute : attributes.values()) {
					int start = attribute.start() + corner * attribute.bytesPerCorner();
					Arrays.fill(result, start, start + CORNERS * attribute.bytesPerCorner(), (byte) 0);
				}
			}
		}

		return result;
	}

	/** A metade de cima da imagem tem a cor e a de baixo, a altura do terreno. */
	static byte[] image(byte[] source, MapTile tile, Set<ChunkPos> visible) throws IOException {
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(source));

		if (image == null || image.getHeight() % 2 != 0) {
			throw new IOException("Imagem do mapa em formato desconhecido");
		}

		int width = image.getWidth();
		int size = image.getHeight() / 2;
		int scale = tile.scale();
		int[] colors = new int[width * size];
		int[] heights = new int[width * size];

		for (int i = 0; i < colors.length; i++) {
			int x = i % width;
			int z = i / width;

			if (isVisible(visible, tile.startX() + x * scale + scale / 2, tile.startZ() + z * scale + scale / 2)) {
				colors[i] = image.getRGB(x, z);
				heights[i] = image.getRGB(x, size + z) | OPAQUE;
			}
		}

		extendHeights(heights, width);
		BufferedImage result = new BufferedImage(width, image.getHeight(), BufferedImage.TYPE_INT_ARGB);
		result.setRGB(0, 0, width, size, colors, 0, width);
		result.setRGB(0, size, width, size, heights, 0, width);

		ByteArrayOutputStream output = new ByteArrayOutputStream();
		ImageIO.write(result, "png", output);
		return output.toByteArray();
	}

	/**
	 * Repete a altura da beirada do território para fora dele. A página mede a altura em pontos bem afastados,
	 * que costumam cair fora do território, e uma altura zero ali puxaria o terreno para o fundo do mundo.
	 */
	private static void extendHeights(int[] heights, int width) {
		int[] queue = new int[heights.length];
		int end = 0;

		for (int i = 0; i < heights.length; i++) {
			if (heights[i] != 0) {
				queue[end++] = i;
			}
		}

		for (int next = 0; next < end; next++) {
			int from = queue[next];
			int x = from % width;

			for (int to : new int[] {x > 0 ? from - 1 : from, x < width - 1 ? from + 1 : from, from - width, from + width}) {
				if (to >= 0 && to < heights.length && heights[to] == 0) {
					heights[to] = heights[from];
					queue[end++] = to;
				}
			}
		}
	}

	private static Map<String, Attribute> attributes(ByteBuffer data, int corners) throws IOException {
		Map<String, Attribute> attributes = new HashMap<>();
		int offset = MODEL_HEADER_BYTES;

		try {
			for (int i = 0; i < MODEL_ATTRIBUTES; i++) {
				StringBuilder name = new StringBuilder();

				for (byte letter = data.get(offset++); letter != 0; letter = data.get(offset++)) {
					name.append((char) letter);
				}

				int type = data.get(offset++) & 0xFF;
				offset = Math.ceilDiv(offset, 4) * 4;
				Attribute attribute = new Attribute(offset, ((type >> 4 & 3) + 1) * numberBytes(type & 15));
				attributes.put(name.toString(), attribute);
				offset += corners * attribute.bytesPerCorner();
			}
		} catch (IndexOutOfBoundsException e) {
			throw new IOException("Peça do mapa incompleta", e);
		}

		if (offset > data.capacity()) {
			throw new IOException("Peça do mapa incompleta");
		}

		return attributes;
	}

	private static int numberBytes(int encoding) throws IOException {
		return switch (encoding) {
			case 3, 7 -> 1;
			case 4, 8 -> 2;
			case 1, 6, 10 -> 4;
			default -> throw new IOException("Tipo de número desconhecido na peça do mapa: " + encoding);
		};
	}

	private static float center(ByteBuffer data, Attribute position, int corner, int axis) {
		float sum = 0;

		for (int i = 0; i < CORNERS; i++) {
			sum += data.getFloat(position.start() + (corner + i) * position.bytesPerCorner() + axis * Float.BYTES);
		}

		return sum / CORNERS;
	}

	private static boolean isVisible(Set<ChunkPos> visible, int blockX, int blockZ) {
		return visible.contains(new ChunkPos(SectionPos.blockToSectionCoord(blockX), SectionPos.blockToSectionCoord(blockZ)));
	}
}
