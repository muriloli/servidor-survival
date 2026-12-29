package dev.servidorsurvival.dungeon.gen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reúne salas e ligações enquanto a forma é montada. Coordenadas livres: a grade as normaliza depois. */
public final class Plan {
	static final class Hollow {
		String kind;
		int x0, x1, z0, z1, y0, y1;
		int x, z, r, top;
		boolean wavy;

		static Hollow box(int x0, int x1, int z0, int z1, int y0, int y1) {
			Hollow made = new Hollow();
			made.kind = "box";
			made.x0 = x0;
			made.x1 = x1;
			made.z0 = z0;
			made.z1 = z1;
			made.y0 = y0;
			made.y1 = y1;
			return made;
		}

		static Hollow round(String kind, int r, int top, int y0, int y1) {
			Hollow made = new Hollow();
			made.kind = kind;
			made.r = r;
			made.top = top;
			made.y0 = y0;
			made.y1 = y1;
			return made;
		}
	}

	static final class Look {
		Integer rx, rz, h;
		String shape, ceiling, tag;

		Look rx(int value) {
			rx = value;
			return this;
		}

		Look rz(int value) {
			rz = value;
			return this;
		}

		Look h(int value) {
			h = value;
			return this;
		}

		Look shape(String value) {
			shape = value;
			return this;
		}

		Look dome() {
			ceiling = "dome";
			return this;
		}

		Look tag(String value) {
			tag = value;
			return this;
		}
	}

	final Rng rng;
	final int bossRadius;
	public final List<Room> rooms = new ArrayList<>();
	public List<Link> links = new ArrayList<>();
	final List<Hollow> hollows = new ArrayList<>();
	public int entrance;
	public int boss;
	public String sky = "closed";
	double winding;
	int deadEnds;
	int margin = 14, below = 12, above = 12;
	public boolean wild;
	public List<Integer> seals = List.of();

	Plan(Rng rng, int bossRadius) {
		this.rng = rng;
		this.bossRadius = bossRadius;
	}

	static Look look() {
		return new Look();
	}

	int room(double x, double y, double z, char size) {
		return room(x, y, z, size, look());
	}

	int room(double x, double y, double z, char size, Look look) {
		int min = size == 'S' ? 5 : size == 'M' ? 7 : size == 'L' ? 9 : bossRadius;
		int max = size == 'B' ? bossRadius : min + 1;
		Room room = new Room();
		room.rx = look.rx != null ? look.rx : rng.range(min, max);
		room.rz = look.rz != null ? look.rz : look.shape != null && !look.shape.equals("rect") ? room.rx : rng.range(min, max);
		room.x = Num.round(x);
		room.y = Num.round(y);
		room.z = Num.round(z);
		room.size = size;
		room.h = look.h != null ? look.h : size == 'S' ? 5 : size == 'M' ? 6 : size == 'L' ? 8 : 11;
		room.shape = look.shape != null ? look.shape : "rect";
		room.ceiling = look.ceiling != null ? look.ceiling : "flat";
		room.tag = look.tag != null ? look.tag : "";
		rooms.add(room);
		return rooms.size() - 1;
	}

	private Link add(int a, int b, boolean required) {
		if (a == b || a < 0 || b < 0 || linked(a, b)) {
			return null;
		}
		Link link = new Link(a, b);
		link.required = required;
		links.add(link);
		return link;
	}

	boolean linked(int a, int b) {
		return links.stream().anyMatch(link -> link.joins(a, b));
	}

	void link(int a, int b) {
		add(a, b, true);
	}

	void loop(int a, int b) {
		add(a, b, false);
	}

	void join(boolean loop, int a, int b) {
		add(a, b, !loop);
	}

	void bridge(boolean loop, int a, int b) {
		Link made = add(a, b, !loop);
		if (made != null) {
			made.bridge = true;
		}
	}

	void portal(int a, int b) {
		Link made = add(a, b, true);
		if (made != null) {
			made.portal = true;
		}
	}

	double distance(int a, int b) {
		Room p = rooms.get(a), q = rooms.get(b);
		return Num.hypot(p.x - q.x, (p.y - q.y) * 1.5, p.z - q.z);
	}

	/** Liga todas as salas com o menor caminho possível e acrescenta voltas curtas. */
	void connectNearest(int loops, double maxDistance) {
		int count = rooms.size();
		Set<Integer> joined = new LinkedHashSet<>();
		joined.add(0);
		while (joined.size() < count) {
			int from = -1, to = -1;
			double best = Double.POSITIVE_INFINITY;
			for (int a : joined) {
				for (int b = 0; b < count; b++) {
					if (joined.contains(b)) {
						continue;
					}
					double distance = distance(a, b);
					if (from < 0 || distance < best) {
						from = a;
						to = b;
						best = distance;
					}
				}
			}
			link(from, to);
			joined.add(to);
		}

		record Extra(int a, int b, double distance) {
		}
		List<Extra> extra = new ArrayList<>();
		for (int a = 0; a < count; a++) {
			for (int b = a + 1; b < count; b++) {
				double distance = distance(a, b);
				if (distance < maxDistance) {
					extra.add(new Extra(a, b, distance));
				}
			}
		}
		int added = 0;
		for (Extra entry : Num.sorted(extra, (p, q) -> p.distance - q.distance)) {
			if (added >= loops) {
				break;
			}
			if (linked(entry.a, entry.b)) {
				continue;
			}
			loop(entry.a, entry.b);
			added++;
		}
	}

	int farthestFrom(int start) {
		Map<Integer, Integer> seen = new LinkedHashMap<>();
		seen.put(start, 0);
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		queue.add(start);
		while (!queue.isEmpty()) {
			int node = queue.poll();
			for (Link link : links) {
				int other = link.a == node ? link.b : link.b == node ? link.a : -1;
				if (other >= 0 && !seen.containsKey(other)) {
					seen.put(other, seen.get(node) + 1);
					queue.add(other);
				}
			}
		}
		int best = start;
		for (Map.Entry<Integer, Integer> entry : seen.entrySet()) {
			if (entry.getValue() > seen.get(best)) {
				best = entry.getKey();
			}
		}
		return best;
	}

	/** Afasta salas que ficaram encostadas, sem desmanchar o desenho da forma. */
	void relax(int gap) {
		for (int pass = 0; pass < 40; pass++) {
			boolean moved = false;
			for (int i = 0; i < rooms.size(); i++) {
				for (int j = i + 1; j < rooms.size(); j++) {
					Room a = rooms.get(i), b = rooms.get(j);
					if (a.y - 7 > b.y + b.h || b.y - 7 > a.y + a.h) {
						continue;
					}
					int dx = b.x - a.x, dz = b.z - a.z;
					double push;
					if (a.shape.equals("rect") || b.shape.equals("rect")) {
						int ox = a.rx + b.rx + gap - Math.abs(dx), oz = a.rz + b.rz + gap - Math.abs(dz);
						if (ox <= 0 || oz <= 0) {
							continue;
						}
						if (ox < oz) {
							dz = 0;
						} else {
							dx = 0;
						}
						push = Math.min(ox, oz);
					} else {
						push = a.rx + b.rx + gap - Num.hypot(dx, dz);
						if (push <= 0) {
							continue;
						}
					}
					double length = Num.hypot(dx, dz);
					if (length == 0) {
						length = 1;
					}
					double share = a.size == 'B' ? 0 : b.size == 'B' ? 1 : 0.5;
					a.x -= Num.round(dx / length * push * share);
					a.z -= Num.round(dz / length * push * share);
					b.x += Num.ceil(Math.abs(dx) / length * push * (1 - share)) * Num.sign(dx);
					b.z += Num.ceil(Math.abs(dz) / length * push * (1 - share)) * Num.sign(dz);
					moved = true;
				}
			}
			if (!moved) {
				return;
			}
		}
	}

	/** Garante que tudo que é obrigatório forma um conjunto só. */
	void repair() {
		Groups groups = new Groups(rooms.size());
		for (Link link : links) {
			if (link.required) {
				groups.join(link.a, link.b);
			}
		}
		for (Link link : links) {
			if (!link.required && !groups.same(link.a, link.b)) {
				link.required = true;
				groups.join(link.a, link.b);
			}
		}
		for (;;) {
			int from = -1, to = -1;
			double best = Double.POSITIVE_INFINITY;
			for (int a = 0; a < rooms.size(); a++) {
				for (int b = a + 1; b < rooms.size(); b++) {
					if (groups.same(a, b) || a == boss || b == boss) {
						continue;
					}
					double distance = distance(a, b);
					if (from < 0 || distance < best) {
						from = a;
						to = b;
						best = distance;
					}
				}
			}
			if (from < 0) {
				return;
			}
			link(from, to);
			groups.join(from, to);
		}
	}

	static final class Groups {
		private final int[] parent;

		Groups(int count) {
			parent = new int[count];
			for (int i = 0; i < count; i++) {
				parent[i] = i;
			}
		}

		private int find(int i) {
			return parent[i] == i ? i : (parent[i] = find(parent[i]));
		}

		boolean same(int a, int b) {
			return find(a) == find(b);
		}

		void join(int a, int b) {
			parent[find(a)] = find(b);
		}
	}
}
