package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.sorted;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/** Tranca portas, esconde chaves e escolhe o tipo de cada sala, sem nunca criar um beco impossível. */
final class Mission {
	static final List<String> KEYS = List.of("cobre", "ferro", "ouro", "esmeralda");
	static final List<String> REWARDS = List.of("blessing", "coins", "potion", "blessing", "loot");
	private static final List<String> CHALLENGES = List.of("horda", "sobreviver", "totens", "defesa", "fenda", "ritual", "almas", "armadilhas");
	private static final List<String> PUZZLES = List.of("sequencia", "tochas", "blocos");
	private static final int[] LOCKS = {1, 1, 2, 2, 3, 4};

	private record Lock(Link link, List<Integer> far, int depth) {
	}

	private final Plan plan;
	private final List<Room> rooms;
	private final List<Link> links;
	private final Rng rng;

	private Mission(Plan plan, Rng rng) {
		this.plan = plan;
		this.rooms = plan.rooms;
		this.links = plan.links;
		this.rng = rng;
	}

	static void build(Plan plan, DungeonType type, Rarity rarity, int rarityIndex, Rng rng) {
		new Mission(plan, rng).build(type, rarity, rarityIndex);
	}

	private static boolean open(Link link) {
		return !"secret".equals(link.lock) && !"shortcut".equals(link.lock);
	}

	/** Distância em salas a partir de uma delas, passando só pelas ligações permitidas. Menos um é fora de alcance. */
	private int[] reach(int start, Predicate<Link> allowed) {
		int[] distance = new int[rooms.size()];
		Arrays.fill(distance, -1);
		distance[start] = 0;
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		queue.add(start);
		while (!queue.isEmpty()) {
			int node = queue.poll();
			for (Link link : links) {
				int other = link.a == node ? link.b : link.b == node ? link.a : -1;
				if (other >= 0 && distance[other] < 0 && allowed.test(link)) {
					distance[other] = distance[node] + 1;
					queue.add(other);
				}
			}
		}
		return distance;
	}

	private boolean leaf(int room) {
		return links.stream().filter(l -> (l.a == room || l.b == room) && !l.secret).count() == 1;
	}

	private List<Integer> which(IntPredicate test) {
		return IntStream.range(0, rooms.size()).filter(test).boxed().toList();
	}

	private void build(DungeonType type, Rarity rarity, int rarityIndex) {
		int entrance = plan.entrance, boss = plan.boss;
		for (Link link : links) {
			link.lock = link.secret ? "secret" : null;
		}
		int[] depth = reach(entrance, Mission::open);
		List<Link> bossLinks = links.stream().filter(l -> l.a == boss || l.b == boss).toList();
		bossLinks.forEach(link -> link.lock = "boss");
		openShortcuts(depth, rarityIndex);

		int[] base = reach(entrance, Mission::open);
		Map<Integer, String> keys = new LinkedHashMap<>();
		placeKeys(base, keys, rarityIndex);

		List<Integer> inPlay = which(i -> i != entrance && i != boss && !rooms.get(i).secret);
		List<Integer> seals = new ArrayList<>();
		int bossKey = placeSeals(base, keys, inPlay, seals, rarity);
		bossLinks.forEach(link -> link.seals = seals.size());

		int deepest = 0;
		for (int i = 0; i < rooms.size(); i++) {
			Room room = rooms.get(i);
			room.kind = null;
			room.reward = null;
			room.depth = Math.max(0, base[i]);
			deepest = Math.max(deepest, room.depth);
		}
		rooms.get(entrance).kind = "entrada";
		rooms.get(boss).kind = "final";
		rooms.get(boss).depth = deepest + 1;
		rooms.stream().filter(room -> room.secret).forEach(room -> room.kind = "segredo");
		for (int i : seals) {
			rooms.get(i).kind = "selo";
			rooms.get(i).reward = "seal";
		}
		chooseKinds(type, rarityIndex, inPlay, i -> keys.containsKey(i) || i == bossKey, bossLinks.getFirst().other(boss));

		keys.forEach((i, key) -> hold(rooms.get(i), key));
		if (bossKey >= 0) {
			hold(rooms.get(bossKey), null);
		}
		List<Integer> rewarded = sorted(inPlay.stream().filter(i -> rooms.get(i).reward == null && RoomKind.of(rooms.get(i).kind).heat() >= 0 && !rooms.get(i).kind.equals("tesouro")).toList(),
				(a, b) -> rooms.get(a).depth - rooms.get(b).depth);
		giveRewards(rewarded.stream().map(rooms::get).toList(), rng);
		plan.seals = seals;
	}

	static void giveRewards(List<Room> rewarded, Rng rng) {
		List<String> cycle = rng.shuffle(REWARDS);
		for (int k = 0; k < rewarded.size(); k++) {
			Room room = rewarded.get(k);
			room.reward = room.kind.equals("elite") ? k % 2 == 1 ? "loot" : "blessing" : k == 0 ? "blessing" : cycle.get(k % cycle.size());
		}
	}

	private static void hold(Room room, String key) {
		room.holdsKey = key;
		room.holdsBossKey = key == null;
		room.reward = key == null ? "bossKey" : "key";
		if (List.of("tesouro", "fonte", "mercador", "altar").contains(room.kind)) {
			room.kind = "horda";
		}
	}

	/** Atalhos: portas que só abrem pelo lado mais fundo e encurtam a volta. */
	private void openShortcuts(int[] depth, int rarityIndex) {
		List<Link> found = sorted(links.stream().filter(l -> l.lock == null && !l.portal && Math.abs(depth[l.a] - depth[l.b]) >= 2).toList(),
				(p, q) -> Math.abs(depth[q.a] - depth[q.b]) - Math.abs(depth[p.a] - depth[p.b]));
		int made = 0;
		for (Link link : found) {
			if (made >= 1 + rarityIndex / 2) {
				break;
			}
			link.lock = "shortcut";
			int[] reach = reach(plan.entrance, Mission::open);
			if (IntStream.range(0, reach.length).anyMatch(i -> reach[i] < 0 && !rooms.get(i).secret)) {
				link.lock = null;
				continue;
			}
			link.openFrom = depth[link.a] > depth[link.b] ? link.a : link.b;
			made++;
		}
	}

	/** Portas com chave: só onde não há outro caminho em volta. */
	private void placeKeys(int[] base, Map<Integer, String> keys, int rarityIndex) {
		List<Lock> candidates = new ArrayList<>();
		for (Link link : links) {
			if (link.lock != null || link.portal) {
				continue;
			}
			int[] without = reach(plan.entrance, l -> open(l) && l != link && !"boss".equals(l.lock));
			List<Integer> far = which(i -> without[i] < 0 && base[i] >= 0 && i != plan.boss && !rooms.get(i).secret);
			if (!far.isEmpty() && Arrays.stream(without).filter(d -> d >= 0).count() >= 3) {
				candidates.add(new Lock(link, far, Math.min(base[link.a], base[link.b])));
			}
		}
		record Weighed(Lock lock, double weight) {
		}
		List<Weighed> weighed = rng.shuffle(candidates).stream().map(lock -> new Weighed(lock, lock.far.size() + rng.between(-1.4, 1.4))).toList();
		List<Lock> locks = new ArrayList<>();
		for (Weighed entry : sorted(weighed, (p, q) -> q.weight - p.weight)) {
			if (locks.size() >= LOCKS[rarityIndex]) {
				break;
			}
			List<Integer> far = entry.lock.far;
			if (locks.stream().noneMatch(l -> Math.abs(l.far.size() - far.size()) < 2 && l.far.stream().anyMatch(far::contains))) {
				locks.add(entry.lock);
			}
		}
		locks = sorted(locks, (p, q) -> p.depth - q.depth);
		locks.forEach(lock -> lock.link.lock = "key");
		Set<Link> opened = new HashSet<>();
		for (Lock lock : locks) {
			int[] reach = reach(plan.entrance, l -> open(l) && !"boss".equals(l.lock) && (!"key".equals(l.lock) || opened.contains(l)));
			List<Integer> options = which(i -> reach[i] > 0 && !keys.containsKey(i));
			if (options.isEmpty()) {
				lock.link.lock = null;
				continue;
			}
			int holder = -1;
			double best = Double.NEGATIVE_INFINITY;
			for (int i : options) {
				double score = reach[i] + (leaf(i) ? 2.5 : 0) + rng.between(0, 1.5);
				if (score > best) {
					holder = i;
					best = score;
				}
			}
			lock.link.key = KEYS.get(opened.size() % KEYS.size());
			keys.put(holder, lock.link.key);
			opened.add(lock.link);
			placedLocks.add(lock);
		}
	}

	private final List<Lock> placedLocks = new ArrayList<>();

	/** Porta final: uma chave na dificuldade menor, vários selos nas outras. Devolve a sala da chave, se houver. */
	private int placeSeals(int[] base, Map<Integer, String> keys, List<Integer> inPlay, List<Integer> seals, Rarity rarity) {
		int count = Math.min(rarity.seals(), inPlay.size() - keys.size() - 1);
		List<Integer> chosen = new ArrayList<>();
		for (int s = 0; s < Math.max(1, count); s++) {
			int found = -1;
			double best = Double.NEGATIVE_INFINITY;
			for (int i : inPlay) {
				if (keys.containsKey(i) || chosen.contains(i)) {
					continue;
				}
				int spread = chosen.stream().mapToInt(c -> reach(c, Mission::open)[i]).min().orElse(0);
				double value = base[i] + spread * 1.6 + (leaf(i) ? 2 : 0) + rng.between(0, 1.5);
				if (value > best) {
					found = i;
					best = value;
				}
			}
			if (found < 0) {
				break;
			}
			chosen.add(found);
			if (count <= 0) {
				return found;
			}
			seals.add(found);
		}
		return -1;
	}

	/** Tipos de sala, do começo para o fim, alternando esforço e descanso. */
	private void chooseKinds(DungeonType type, int rarityIndex, List<Integer> inPlay, IntPredicate holder, int bossDoor) {
		int last = rooms.get(plan.boss).depth, n = inPlay.size();
		if (plain(bossDoor, holder)) {
			rooms.get(bossDoor).kind = "fonte";
		}
		if (n >= 11) {
			sorted(free(inPlay).stream().filter(i -> rooms.get(i).size != 'S').toList(), (a, b) -> Math.abs(rooms.get(a).depth - last * 0.6) - Math.abs(rooms.get(b).depth - last * 0.6))
					.stream().findFirst().ifPresent(i -> rooms.get(i).kind = "elite");
		}
		for (Lock lock : placedLocks) {
			Integer leaf = lock.far.stream().filter(i -> plain(i, holder) && leaf(i)).findFirst().orElse(null);
			if (leaf != null && rng.chance(0.8)) {
				rooms.get(leaf).kind = "tesouro";
			}
		}
		if (n >= 9 && middle(inPlay, holder).size() > 3) {
			rooms.get(middle(inPlay, holder).getFirst()).kind = "mercador";
		}
		if (n >= 8 && free(inPlay).size() > 3) {
			List<Integer> early = sorted(free(inPlay).stream().filter(i -> plain(i, holder)).toList(), (a, b) -> rooms.get(a).depth - rooms.get(b).depth);
			if (!early.isEmpty()) {
				rooms.get(early.get(Math.min(1, early.size() - 1))).kind = "altar";
			}
		}
		if (n >= 16 && !middle(inPlay, holder).isEmpty()) {
			List<Integer> middle = middle(inPlay, holder);
			rooms.get(middle.get(middle.size() / 2)).kind = "fonte";
		}
		if (rooms.stream().noneMatch(room -> "tesouro".equals(room.kind))) {
			Integer leaf = free(inPlay).stream().filter(i -> plain(i, holder) && leaf(i)).findFirst().orElse(null);
			if (leaf != null && free(inPlay).size() > 3) {
				rooms.get(leaf).kind = "tesouro";
			}
		}
		fillChallenges(type, rarityIndex, inPlay, Math.max(1, Num.round(n / 7.0)));
	}

	private void fillChallenges(DungeonType type, int rarityIndex, List<Integer> inPlay, int puzzles) {
		record Option(String kind, double weight) {
		}
		Map<String, Integer> used = new HashMap<>();
		List<String> kinds = new ArrayList<>(CHALLENGES);
		kinds.add("elite");
		kinds.addAll(PUZZLES);
		for (int i : sorted(free(inPlay), (a, b) -> rooms.get(a).depth - rooms.get(b).depth)) {
			int depth = rooms.get(i).depth;
			List<String> near = links.stream().filter(l -> l.a == i || l.b == i).map(l -> rooms.get(l.other(i)).kind).filter(kind -> kind != null).toList();
			int heat = Math.max(0, near.stream().mapToInt(kind -> RoomKind.of(kind).heat()).max().orElse(0));
			List<Option> options = new ArrayList<>();
			for (String kind : kinds) {
				boolean puzzle = PUZZLES.contains(kind);
				if (puzzle && (puzzles <= 0 || depth < 2) || kind.equals("elite") && (rarityIndex == 0 || depth < 2) || !kind.equals("horda") && (depth <= 1 || near.contains(kind))) {
					continue;
				}
				double weight = RoomKind.of(kind).weight() / (1 + used.getOrDefault(kind, 0) * 1.4);
				if (heat >= 3 && RoomKind.of(kind).heat() >= 3) {
					weight *= 0.25;
				}
				if (heat >= 3 && puzzle) {
					weight *= 3;
				}
				options.add(new Option(kind, weight * type.rooms.getOrDefault(kind, 1.0)));
			}
			String kind = rng.weighted(options, Option::weight).kind;
			rooms.get(i).kind = kind;
			used.merge(kind, 1, Integer::sum);
			if (PUZZLES.contains(kind)) {
				puzzles--;
			}
		}
	}

	private boolean plain(int i, IntPredicate holder) {
		return rooms.get(i).kind == null && !holder.test(i);
	}

	private List<Integer> free(List<Integer> inPlay) {
		return inPlay.stream().filter(i -> rooms.get(i).kind == null).toList();
	}

	private List<Integer> middle(List<Integer> inPlay, IntPredicate holder) {
		double half = rooms.get(plan.boss).depth * 0.5;
		return sorted(free(inPlay).stream().filter(i -> plain(i, holder)).toList(), (a, b) -> Math.abs(rooms.get(a).depth - half) - Math.abs(rooms.get(b).depth - half));
	}

	/** Joga a missão no papel: entra, pega o que alcança, abre o que pode e repete até a última sala. */
	static boolean solvable(Plan plan) {
		Set<Integer> visited = new HashSet<>(Set.of(plan.entrance));
		Set<String> keys = new HashSet<>();
		boolean bossKey = false, moved = true;
		int seals = 0;
		while (moved) {
			moved = false;
			for (Link link : plan.links) {
				if (visited.contains(link.a) == visited.contains(link.b) || "secret".equals(link.lock)) {
					continue;
				}
				int from = visited.contains(link.a) ? link.a : link.b, to = link.other(from);
				if ("key".equals(link.lock) && !keys.contains(link.key) || "shortcut".equals(link.lock) && link.openFrom != from
						|| "boss".equals(link.lock) && !(link.seals > 0 ? seals >= link.seals : bossKey)) {
					continue;
				}
				visited.add(to);
				Room room = plan.rooms.get(to);
				if (room.holdsKey != null) {
					keys.add(room.holdsKey);
				}
				bossKey |= room.holdsBossKey;
				seals += room.kind.equals("selo") ? 1 : 0;
				moved = true;
			}
		}
		return IntStream.range(0, plan.rooms.size()).allMatch(i -> visited.contains(i) || plan.rooms.get(i).secret);
	}
}
