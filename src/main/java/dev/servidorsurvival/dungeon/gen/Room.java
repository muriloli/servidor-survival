package dev.servidorsurvival.dungeon.gen;

import java.util.ArrayList;
import java.util.List;

/** Uma sala. Nas masmorras gigantes, uma área aberta também é uma sala, só que sem parede. */
public final class Room implements Cloneable {
	public record Track(int[][] cells, boolean alongX) {
	}

	public int id;
	public int x, y, z, rx, rz, h;
	public char size;
	public String shape = "rect";
	public String ceiling = "flat";
	public String tag = "";
	public String kind;
	public int depth;
	public String reward;
	public String holdsKey;
	public boolean holdsBossKey;
	public boolean secret;
	public List<Integer> links = new ArrayList<>();
	public int[] perch;
	public int[] pit;
	public Track track;
	public List<int[][]> hedges;

	public boolean wild;
	public boolean open;
	public int zone;
	public int hub;
	public int foot;
	public int extra;
	public int dir;
	public String style;
	/** Quanto a sala andou da planta até o lugar no mundo. */
	int moved;
	int door;
	int[][] path;

	/** A sala contém a coluna? `grow` aumenta a borda em blocos. */
	public boolean contains(int dx, int dz, int grow) {
		int wide = rx + grow, deep = rz + grow;
		int ax = Math.abs(dx), az = Math.abs(dz);
		if (ax > wide || az > deep) {
			return false;
		}
		return switch (shape) {
			case "circle" -> dx * dx + dz * dz <= (wide + 0.3) * (wide + 0.3);
			case "hex" -> ax * 0.5 + az * 0.8660254 <= wide * 0.93;
			case "oct" -> ax + az <= (wide + deep) * 0.72;
			case "organic" -> {
				double distance = Num.hypot((double) dx / wide, (double) dz / deep);
				if (distance < 0.72) {
					yield true;
				}
				double angle = Num.atan2(dz, dx);
				yield distance <= 0.8 + 0.24 * Noise.at(Num.cos(angle) * 1.7 + 9, Num.sin(angle) * 1.7 + 9, (x - moved) * 0.13 + z * 0.07, 77);
			}
			default -> true;
		};
	}

	public boolean contains(int dx, int dz) {
		return contains(dx, dz, 0);
	}

	public int ceilingAt(int dx, int dz) {
		if (ceiling.equals("dome")) {
			double d = Math.min(1, Num.hypot((double) dx / (rx + 1), (double) dz / (rz + 1)));
			return Math.max(4, Num.round(h * Math.sqrt(1 - d * d * 0.8)));
		}
		if (ceiling.equals("pyramid")) {
			double edge = Math.max((double) Math.abs(dx) / (rx + 1), (double) Math.abs(dz) / (rz + 1));
			return Math.max(5, Num.round(h * (1.15 - edge * 0.75)));
		}
		return h;
	}

	public interface Column {
		void visit(int dx, int dz);
	}

	public void eachColumn(int grow, Column visitor) {
		for (int dz = -rz - grow; dz <= rz + grow; dz++) {
			for (int dx = -rx - grow; dx <= rx + grow; dx++) {
				if (contains(dx, dz, grow)) {
					visitor.visit(dx, dz);
				}
			}
		}
	}

	Room copy() {
		try {
			Room copy = (Room) clone();
			copy.links = new ArrayList<>();
			return copy;
		} catch (CloneNotSupportedException e) {
			throw new AssertionError(e);
		}
	}
}
