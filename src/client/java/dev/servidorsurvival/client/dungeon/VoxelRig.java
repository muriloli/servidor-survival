package dev.servidorsurvival.client.dungeon;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * Portal ou criatura feita de blocos, em peças que se movem. O arquivo sai de {@code prototipo-masmorras/ferramentas/exportar-modelos.cjs},
 * que também explica o formato dos movimentos.
 */
public final class VoxelRig {
	private static final float ON_STRIKE = 2;
	private static final float BLINKING = 3;

	/** Pose do momento. {@code pitch} e {@code look} são os ângulos até o jogador; {@code fire} negativo segue o despertar. */
	public interface State {
		float awake();

		float time();

		boolean hunt();

		boolean fly();

		float fire();

		float beat();

		/** Inclinação, ângulo e posição do golpe, ou nulo quando não há golpe. */
		float @Nullable [] strike();

		float look(float x, float z, float limit);

		float pitch(float x, float y, float z, float limit);
	}

	private record Factor(String name, float[] values) {
		float of(State state) {
			return switch (name) {
				case "ease" -> smooth(values[0], values[1], state.awake());
				case "wave" -> (float) Math.sin(state.time() * values[0] + values[1]);
				case "look" -> state.look(values[0], values[1], values[2]);
				case "pitch" -> state.pitch(values[0], values[1], values[2], values[3]);
				case "awake" -> state.awake();
				case "loose" -> state.hunt() ? 1 : 1 - smooth(0.75F, 1, state.awake()) * 0.85F;
				case "blink" -> state.awake() > 0.9F && state.time() % 9 < 0.22F ? 0.35F : 1;
				case "mouth" -> state.fire() >= 0 ? state.fire() : smooth(values[0], values[1], state.awake());
				case "fly" -> state.fly() ? 1 : 0;
				case "walk" -> state.fly() ? 0 : 1;
				case "beat" -> state.beat();
				case "strike" -> state.strike()[(int) values[0]];
				default -> throw new IllegalStateException("Movimento desconhecido: " + name);
			};
		}
	}

	private record Term(int channel, float amount, List<Factor> factors) {
	}

	/** {@code cells} são índices de {@link #palette}, na ordem y, z, x. */
	public record Part(int parent, boolean emissive, float show, List<Term> terms, float[] pivot, int[] origin, int[] size, short[] cells) {
		int cell(int x, int y, int z) {
			return x < 0 || y < 0 || z < 0 || x >= size[0] || y >= size[1] || z >= size[2] ? 0 : cells[(y * size[2] + z) * size[0] + x];
		}

		private boolean shown(State state) {
			if (show == ON_STRIKE) {
				return state.strike() != null;
			}
			if (show == BLINKING) {
				return state.awake() > 0.1F && !(state.awake() > 0.9F && state.time() % 7 < 0.18F);
			}
			return show < 0 || state.awake() > show;
		}

		private Matrix4f joint(State state) {
			float[] pose = {0, 0, 0, 0, 0, 0, 1};
			for (Term term : terms) {
				float value = term.amount;
				for (Factor factor : term.factors) {
					value *= factor.of(state);
				}
				pose[term.channel] += value;
			}
			return new Matrix4f().translate(pivot[0] + pose[3], pivot[1] + pose[4], pivot[2] + pose[5])
					.rotateY(pose[1]).rotateX(pose[0]).rotateZ(pose[2]).scale(pose[6]).translate(-pivot[0], -pivot[1], -pivot[2]);
		}
	}

	/** Superfície por onde se entra. */
	public record Rift(int parent, float x, float y, float z, float width, float height, String shape) {
	}

	public final List<String> palette;
	public final List<Part> parts;
	public final List<Rift> rifts;

	private VoxelRig(List<String> palette, List<Part> parts, List<Rift> rifts) {
		this.palette = palette;
		this.parts = parts;
		this.rifts = rifts;
	}

	/** Matriz de cada peça a partir da base, ou nulo na peça que não aparece agora. */
	public @Nullable Matrix4f[] pose(State state) {
		@Nullable Matrix4f[] joints = new Matrix4f[parts.size()];
		for (int i = 0; i < joints.length; i++) {
			Part part = parts.get(i);
			Matrix4f base = part.parent < 0 ? null : joints[part.parent];
			if (part.shown(state) && (part.parent < 0 || base != null)) {
				Matrix4f joint = part.joint(state);
				joints[i] = base == null ? joint : new Matrix4f(base).mul(joint);
			}
		}
		return joints;
	}

	static float smooth(float from, float to, float value) {
		float t = Mth.clamp((value - from) / (to - from), 0, 1);
		return t * t * (3 - 2 * t);
	}

	public static VoxelRig read(InputStream file) throws IOException {
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(file, 1 << 16))) {
			List<String> palette = new ArrayList<>();
			for (int left = varint(in); left > 0; left--) {
				palette.add(text(in));
			}
			List<Part> parts = new ArrayList<>();
			for (int left = varint(in); left > 0; left--) {
				parts.add(part(in));
			}
			List<Rift> rifts = new ArrayList<>();
			for (int left = varint(in); left > 0; left--) {
				rifts.add(new Rift(signed(in), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), text(in)));
			}
			return new VoxelRig(List.copyOf(palette), List.copyOf(parts), List.copyOf(rifts));
		}
	}

	private static Part part(DataInputStream in) throws IOException {
		int parent = signed(in);
		boolean emissive = varint(in) == 1;
		float show = in.readFloat();
		List<Term> terms = new ArrayList<>();
		for (int left = varint(in); left > 0; left--) {
			int channel = varint(in);
			float amount = in.readFloat();
			List<Factor> factors = new ArrayList<>();
			for (int rest = varint(in); rest > 0; rest--) {
				factors.add(new Factor(text(in), floats(in, varint(in))));
			}
			terms.add(new Term(channel, amount, List.copyOf(factors)));
		}
		float[] pivot = floats(in, 3);
		int[] origin = {signed(in), signed(in), signed(in)};
		int[] size = {varint(in), varint(in), varint(in)};
		short[] cells = new short[size[0] * size[1] * size[2]];
		for (int i = 0; i < cells.length;) {
			int run = varint(in);
			short id = (short) varint(in);
			for (int end = i + run; i < end; i++) {
				cells[i] = id;
			}
		}
		return new Part(parent, emissive, show, List.copyOf(terms), pivot, origin, size, cells);
	}

	private static float[] floats(DataInputStream in, int count) throws IOException {
		float[] values = new float[count];
		for (int i = 0; i < count; i++) {
			values[i] = in.readFloat();
		}
		return values;
	}

	private static int varint(DataInputStream in) throws IOException {
		int value = 0;
		for (int shift = 0;; shift += 7) {
			int next = in.readUnsignedByte();
			value |= (next & 127) << shift;
			if (next < 128) {
				return value;
			}
		}
	}

	private static int signed(DataInputStream in) throws IOException {
		int value = varint(in);
		return (value & 1) == 1 ? -(value + 1 >> 1) : value >> 1;
	}

	private static String text(DataInputStream in) throws IOException {
		return new String(in.readNBytes(varint(in)), StandardCharsets.UTF_8);
	}
}
