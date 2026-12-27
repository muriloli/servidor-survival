package dev.servidorsurvival.site;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;

/**
 * Uma peça do mapa. O nível 0 é o terreno em 3D; os outros são imagens, cada vez com menos detalhe.
 * No caminho, cada algarismo da posição vira uma pasta: {@code x-1/2/z3} é a posição -12, 3.
 */
record MapTile(int level, int x, int z) {
	private static final Pattern PATH = Pattern.compile("([0-3])/x(-?\\d(?:/\\d){0,6})/z(-?\\d(?:/\\d){0,6})\\.(prbm|png)");
	private static final int MODEL_SIZE = 32;
	private static final int MODEL_OFFSET = 2;
	private static final int IMAGE_SIZE = 500;
	private static final int IMAGE_SCALE_STEP = 5;

	static Optional<MapTile> parse(String path) {
		Matcher matcher = PATH.matcher(path);

		if (!matcher.matches()) {
			return Optional.empty();
		}

		int level = Integer.parseInt(matcher.group(1));

		if (matcher.group(4).equals("prbm") != (level == 0)) {
			return Optional.empty();
		}

		return Optional.of(new MapTile(level, position(matcher.group(2)), position(matcher.group(3))));
	}

	boolean isModel() {
		return level == 0;
	}

	String file() {
		return level + "/x" + folders(x) + "/z" + folders(z) + (isModel() ? ".prbm.gz" : ".png");
	}

	/** Blocos por ponto da imagem. */
	int scale() {
		int scale = 1;

		for (int i = 1; i < level; i++) {
			scale *= IMAGE_SCALE_STEP;
		}

		return scale;
	}

	int startX() {
		return start(x);
	}

	int startZ() {
		return start(z);
	}

	boolean touches(Set<ChunkPos> chunks) {
		int size = isModel() ? MODEL_SIZE : IMAGE_SIZE * scale();
		return chunks.stream().anyMatch(chunk -> overlaps(chunk.x(), startX(), size) && overlaps(chunk.z(), startZ(), size));
	}

	private int start(int position) {
		return isModel() ? position * MODEL_SIZE + MODEL_OFFSET : position * IMAGE_SIZE * scale();
	}

	private static boolean overlaps(int chunk, int start, int size) {
		int chunkStart = SectionPos.sectionToBlockCoord(chunk);
		return chunkStart <= start + size && chunkStart + SectionPos.SECTION_SIZE >= start;
	}

	private static int position(String folders) {
		return Integer.parseInt(folders.replace("/", ""));
	}

	private static String folders(int position) {
		String digits = String.join("/", Integer.toString(Math.abs(position)).split(""));
		return position < 0 ? "-" + digits : digits;
	}
}
