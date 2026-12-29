package dev.servidorsurvival.client.cloud;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.zip.GZIPInputStream;
import net.minecraft.util.Mth;

/**
 * Malhas geradas por scripts/nuvens/gerar.py, que descreve o formato do arquivo.
 * Os índices se repetem uma vez por direção de visão, cada vez com os triângulos de trás para a frente, porque as bordas são transparentes.
 */
record CloudModels(List<Model> models, ByteBuffer vertices, ByteBuffer indices, int indexCount) {
	static final int LEVELS = 3;
	static final int VERTEX_SIZE = 20;
	private static final int TURNS = 6;
	private static final int VIEWS = TURNS * 2;
	private static final float VIEW_SLOPE = 0.5F;
	private static final int VERSION = 2;
	private static final int BYTE_COLUMNS = 10;
	private static final String PATH = "/assets/servidorsurvival/clouds/clouds.bin.gz";

	/** Na ordem dos números gravados no arquivo. */
	enum Kind {
		FAIR, CEILING, SCRAP
	}

	record Level(int firstVertex, int firstIndex, int indexCount) {
	}

	/** Medidas em larguras de uma nuvem média. A base fica em y = 0. */
	record Model(Kind kind, float halfWidth, float height, float halfDepth, List<Level> levels) {
		boolean isLarge() {
			return halfWidth > 0.42F && height > 0.27F;
		}
	}

	static CloudModels load() {
		try (InputStream file = CloudModels.class.getResourceAsStream(PATH)) {
			if (file == null) {
				throw new IOException("Arquivo de nuvens ausente: " + PATH);
			}

			return read(new GZIPInputStream(new BufferedInputStream(file)).readAllBytes());
		} catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static CloudModels read(byte[] bytes) throws IOException {
		ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

		if (data.getInt() != VERSION) {
			throw new IOException("Versão desconhecida do arquivo de nuvens");
		}

		int modelCount = data.getInt();
		int vertexCount = data.getInt();
		int indexCount = data.getInt();
		List<Model> models = new ArrayList<>(modelCount);

		for (int i = 0; i < modelCount; i++) {
			Kind kind = Kind.values()[data.getInt()];
			float halfWidth = data.getFloat();
			float height = data.getFloat();
			float halfDepth = data.getFloat();
			List<Level> levels = new ArrayList<>(LEVELS);

			for (int level = 0; level < LEVELS; level++) {
				levels.add(new Level(data.getInt(), data.getInt(), data.getInt()));
			}

			models.add(new Model(kind, halfWidth, height, halfDepth, List.copyOf(levels)));
		}

		ByteBuffer vertices = ByteBuffer.allocateDirect(vertexCount * VERTEX_SIZE).order(ByteOrder.nativeOrder());

		for (int column = 0; column < 3; column++) {
			short value = 0;

			for (int vertex = 0; vertex < vertexCount; vertex++) {
				value += data.getShort();
				vertices.putShort(vertex * VERTEX_SIZE + column * 2, value);
			}
		}

		for (int column = 0; column < BYTE_COLUMNS; column++) {
			byte value = 0;
			int offset = column < 3 ? 8 + column : 9 + column;

			for (int vertex = 0; vertex < vertexCount; vertex++) {
				value += data.get();
				vertices.put(vertex * VERTEX_SIZE + offset, value);
			}
		}

		int[] unsorted = new int[indexCount];
		int index = 0;

		for (int i = 0; i < indexCount; i++) {
			index = index + data.getShort() & 0xFFFF;
			unsorted[i] = index;
		}

		ByteBuffer indices = ByteBuffer.allocateDirect(indexCount * 2 * VIEWS).order(ByteOrder.nativeOrder());
		IntStream.range(0, VIEWS).parallel().forEach(view -> {
			for (Model model : models) {
				for (Level level : model.levels) {
					sortBackToFront(model, level, view, vertices, unsorted, indices, view * indexCount);
				}
			}
		});
		return new CloudModels(List.copyOf(models), vertices, indices, indexCount);
	}

	/** @return a direção de visão mais próxima, dada a posição da nuvem em relação à câmera, sem o giro dela */
	static int view(float x, float y, float z) {
		int turn = Math.floorMod(Math.round((float) Math.atan2(z, x) / Mth.TWO_PI * TURNS), TURNS);
		return y >= 0 ? turn : TURNS + turn;
	}

	private static void sortBackToFront(Model model, Level level, int view, ByteBuffer vertices, int[] unsorted, ByteBuffer sorted, int offset) {
		float angle = view % TURNS * Mth.TWO_PI / TURNS;
		float x = Mth.cos(angle) * model.halfWidth;
		float y = (view < TURNS ? VIEW_SLOPE : -VIEW_SLOPE) * model.height;
		float z = Mth.sin(angle) * model.halfDepth;
		long[] order = new long[level.indexCount / 3];

		for (int triangle = 0; triangle < order.length; triangle++) {
			float distance = 0;

			for (int corner = 0; corner < 3; corner++) {
				int vertex = (level.firstVertex + unsorted[level.firstIndex + triangle * 3 + corner]) * VERTEX_SIZE;
				distance += vertices.getShort(vertex) * x + vertices.getShort(vertex + 2) * y + vertices.getShort(vertex + 4) * z;
			}

			order[triangle] = (long) -distance << 32 | triangle;
		}

		Arrays.sort(order);

		for (int i = 0; i < order.length; i++) {
			int triangle = (int) order[i];

			for (int corner = 0; corner < 3; corner++) {
				sorted.putShort((offset + level.firstIndex + i * 3 + corner) * 2, (short) unsorted[level.firstIndex + triangle * 3 + corner]);
			}
		}
	}

	GpuBuffer uploadVertices() {
		return RenderSystem.getDevice().createBuffer(() -> "Survival cloud vertices", GpuBuffer.USAGE_VERTEX, vertices);
	}

	GpuBuffer uploadIndices() {
		return RenderSystem.getDevice().createBuffer(() -> "Survival cloud indices", GpuBuffer.USAGE_INDEX, indices);
	}
}
