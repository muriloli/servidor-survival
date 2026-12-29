package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class TileFilterTest {
	private static final Set<ChunkPos> OWN = Set.of(new ChunkPos(0, 0));
	private static final int POSITION_START = 20;

	/** Peça que começa no bloco 2, então o limite da área 0 fica em x = 14. */
	private static final MapTile MODEL = new MapTile(0, 0, 0);

	@Test
	void modelLosesEveryFaceOutsideTheTerritory() throws IOException {
		byte[] source = model(new float[][] {{5, 0}, {20, 0}});
		byte[] result = TileFilter.model(source, MODEL, OWN);

		assertEquals(source.length, result.length);
		assertArrayEquals(Arrays.copyOfRange(source, POSITION_START, POSITION_START + 36), Arrays.copyOfRange(result, POSITION_START, POSITION_START + 36));
		assertArrayEquals(new byte[36], Arrays.copyOfRange(result, POSITION_START + 36, POSITION_START + 72));
		assertArrayEquals(Arrays.copyOfRange(source, source.length - 16, source.length), Arrays.copyOfRange(result, result.length - 16, result.length));
	}

	@Test
	void wallOnTheBorderBelongsToTheBlockBehindIt() throws IOException {
		byte[] result = TileFilter.model(model(new float[][] {{14, 127}, {14, -127}}), MODEL, OWN);
		ByteBuffer data = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
		assertEquals(14, data.getFloat(POSITION_START));
		assertEquals(0, data.getFloat(POSITION_START + 36));
	}

	@Test
	void unknownModelIsRefusedInsteadOfShown() {
		assertThrows(IOException.class, () -> TileFilter.model(new byte[] {2, 7, 0, 0, 0, 0, 0, 0}, MODEL, OWN));
		byte[] complete = model(new float[][] {{5, 0}});
		assertThrows(IOException.class, () -> TileFilter.model(Arrays.copyOf(complete, 60), MODEL, OWN));
	}

	@Test
	void imageKeepsOnlyTheTerritory() throws IOException {
		BufferedImage source = new BufferedImage(501, 1002, BufferedImage.TYPE_INT_ARGB);

		for (int z = 0; z < 1002; z++) {
			for (int x = 0; x < 501; x++) {
				source.setRGB(x, z, 0xFF123456);
			}
		}

		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(source, "png", png);
		BufferedImage near = ImageIO.read(new ByteArrayInputStream(TileFilter.image(png.toByteArray(), new MapTile(1, 0, 0), OWN)));
		BufferedImage far = ImageIO.read(new ByteArrayInputStream(TileFilter.image(png.toByteArray(), new MapTile(2, 0, 0), OWN)));

		assertEquals(16 * 16, shown(near, 0));
		assertEquals(3 * 3, shown(far, 0));
	}

	@Test
	void heightOutsideRepeatsTheEdgeOfTheTerritory() throws IOException {
		BufferedImage source = new BufferedImage(501, 1002, BufferedImage.TYPE_INT_ARGB);

		for (int z = 0; z < 501; z++) {
			for (int x = 0; x < 501; x++) {
				source.setRGB(x, 501 + z, 0xFF000000 | (x < 16 && z < 16 ? 90 : 200));
			}
		}

		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(source, "png", png);
		BufferedImage result = ImageIO.read(new ByteArrayInputStream(TileFilter.image(png.toByteArray(), new MapTile(1, 0, 0), OWN)));

		for (int z = 0; z < 501; z++) {
			for (int x = 0; x < 501; x++) {
				assertEquals(0xFF000000 | 90, result.getRGB(x, 501 + z));
			}
		}
	}

	private static int shown(BufferedImage image, int startZ) {
		int count = 0;

		for (int z = 0; z < 501; z++) {
			for (int x = 0; x < 501; x++) {
				count += image.getRGB(x, startZ + z) == 0xFF123456 ? 1 : 0;
			}
		}

		return count;
	}

	/** Um triângulo por par de x e direção, no formato que o BlueMap grava. */
	static byte[] model(float[][] triangles) {
		int corners = triangles.length * 3;
		ByteBuffer data = ByteBuffer.allocate(corners * 40 + 200).order(ByteOrder.LITTLE_ENDIAN);
		data.put((byte) 1).put((byte) 7).put((byte) corners).put((byte) 0).put((byte) 0).put(new byte[3]);
		attribute(data, "position", 33);

		for (float[] triangle : triangles) {
			for (int corner = 0; corner < 3; corner++) {
				data.putFloat(triangle[0]).putFloat(64).putFloat(5);
			}
		}

		attribute(data, "normal", 99);

		for (float[] triangle : triangles) {
			for (int corner = 0; corner < 3; corner++) {
				data.put((byte) triangle[1]).put((byte) 0).put((byte) 0);
			}
		}

		fill(data, "color", 103, corners * 3);
		fill(data, "uv", 17, corners * 8);
		fill(data, "ao", 71, corners);
		fill(data, "blocklight", 3, corners);
		fill(data, "sunlight", 3, corners);
		align(data);
		data.putInt(4).putInt(0).putInt(corners).putInt(-1);
		return Arrays.copyOf(data.array(), data.position());
	}

	private static void fill(ByteBuffer data, String name, int type, int length) {
		attribute(data, name, type);
		byte[] values = new byte[length];
		Arrays.fill(values, (byte) 9);
		data.put(values);
	}

	private static void attribute(ByteBuffer data, String name, int type) {
		data.put(name.getBytes(StandardCharsets.US_ASCII)).put((byte) 0).put((byte) type);
		align(data);
	}

	private static void align(ByteBuffer data) {
		while (data.position() % 4 != 0) {
			data.put((byte) 0);
		}
	}
}
