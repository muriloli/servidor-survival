package dev.servidorsurvival.client.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Pedaço do mapa de {@value #SIZE} casas de lado. Cada casa guarda o tipo e a altura do terreno. */
final class MapRegion {
	static final int SIZE = 256;

	private static final int FORMAT = 2;
	/** Antes, uma casa tinha o dobro do lado, na mesma área. */
	private static final int COARSE_FORMAT = 1;

	private final byte[] lands = new byte[SIZE * SIZE];
	private final short[] heights = new short[SIZE * SIZE];
	private int revision = 1;
	private boolean unsaved;

	Land land(int x, int z) {
		return Land.byId(lands[z * SIZE + x]);
	}

	int height(int x, int z) {
		return heights[z * SIZE + x];
	}

	void set(int x, int z, Land land, int height) {
		int index = z * SIZE + x;

		if (lands[index] != land.ordinal() || heights[index] != height) {
			lands[index] = (byte) land.ordinal();
			heights[index] = (short) height;
			revision++;
			unsaved = true;
		}
	}

	/** Cresce a cada mudança, para saber quando desenhar de novo. */
	int revision() {
		return revision;
	}

	/** Os dados para gravar, ou nulo se nada mudou desde a última vez. */
	byte[] takeUnsaved() {
		if (!unsaved) {
			return null;
		}

		unsaved = false;
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
			out.writeByte(FORMAT);
			out.write(lands);

			for (short height : heights) {
				out.writeShort(height);
			}
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}

		return bytes.toByteArray();
	}

	static MapRegion read(byte[] saved) throws IOException {
		MapRegion region = new MapRegion();

		try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(saved)))) {
			int format = in.readUnsignedByte();

			if (format != FORMAT && format != COARSE_FORMAT) {
				throw new IOException("Formato de mapa desconhecido: " + format);
			}

			int repeat = format == COARSE_FORMAT ? 2 : 1;
			int size = SIZE / repeat;
			byte[] lands = in.readNBytes(size * size);
			short[] heights = new short[size * size];

			for (int i = 0; i < heights.length; i++) {
				heights[i] = in.readShort();
			}

			for (int z = 0; z < SIZE; z++) {
				for (int x = 0; x < SIZE; x++) {
					region.lands[z * SIZE + x] = lands[z / repeat * size + x / repeat];
					region.heights[z * SIZE + x] = heights[z / repeat * size + x / repeat];
				}
			}
		}

		return region;
	}
}
