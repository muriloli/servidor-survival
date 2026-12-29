package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.Room;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/** Monta as ondas: quantos mobs a sala vale, em que formação chegam e onde aparecem. */
final class Hordes {
	record Formation(String id, double weight, Map<String, Integer> mix) {
	}

	private static final Map<Character, Integer> SIZE_BUDGET = Map.of('S', 11, 'M', 17, 'L', 25, 'B', 30);
	private static final Map<String, String> POOLS = Map.of("corpo", "melee", "distancia", "ranged", "enxame", "swarm", "bruto", "brute", "especial", "special");
	private static final List<Formation> FORMATIONS = List.of(
			new Formation("cerco", 4, ordered("corpo", 5, "distancia", 2, "enxame", 2, "especial", 1)),
			new Formation("emboscada", 3, ordered("corpo", 4, "enxame", 4, "especial", 1)),
			new Formation("falange", 3, ordered("bruto", 3, "distancia", 5, "corpo", 2)),
			new Formation("enxame", 2, ordered("enxame", 9, "corpo", 1)),
			new Formation("gotejo", 2, ordered("corpo", 4, "distancia", 2, "enxame", 2, "especial", 1)),
			new Formation("comitiva", 2, ordered("corpo", 4, "distancia", 3)));

	private final Run run;
	private String last = "";

	Hordes(Run run) {
		this.run = run;
	}

	private static Map<String, Integer> ordered(Object... pairs) {
		Map<String, Integer> made = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			made.put((String) pairs[i], (Integer) pairs[i + 1]);
		}
		return made;
	}

	static Formation formation(String id) {
		return FORMATIONS.stream().filter(formation -> formation.id.equals(id)).findFirst().orElseThrow();
	}

	double budget(Room room) {
		return budget(room, room.size);
	}

	/** Quantos pontos de mobs a sala inteira vale. */
	double budget(Room room, char size) {
		double depth = (double) room.depth / Math.max(1, run.places.get(run.dungeon.plan().boss).room.depth);
		return SIZE_BUDGET.get(size) * run.dungeon.rarity().budget() * (0.8 + depth * 0.5) * run.scale.count() * run.countRate * (run.has("tesouro") ? 1.3 : 1);
	}

	/** Nunca repete a formação anterior e respeita o que a sala permite. */
	Formation pick(Room room) {
		List<Formation> options = FORMATIONS.stream().filter(f -> !f.id.equals(last) && !(f.id.equals("comitiva") && run.dungeon.rarity().affixes() == 0) && !(f.id.equals("falange") && room.size == 'S')).toList();
		Formation chosen = run.rng.weighted(options, Formation::weight);
		last = chosen.id;
		return chosen;
	}

	/** Gasta os pontos conforme a formação, com limite para os papéis perigosos. */
	List<Place.Ticket> compose(Room room, char size, double budget, Formation formation, int index) {
		Map<String, List<String>> pools = run.dungeon.type().mobs;
		Map<String, Integer> counts = new HashMap<>();
		Map<String, Integer> limits = Map.of("especial", 1 + index / 2, "bruto", size == 'S' ? 1 : 2, "distancia", 3 + run.groupSize());
		List<String> chosen = new ArrayList<>();
		List<String> roles = List.copyOf(formation.mix.keySet());
		double left = budget;
		for (int tries = 0; tries < 60 && left > 0; tries++) {
			String role = run.rng.weighted(roles, formation.mix::get);
			if (counts.getOrDefault(role, 0) >= limits.getOrDefault(role, 99)) {
				continue;
			}
			String id = run.rng.pick(pools.get(POOLS.get(role)));
			Catalog.Mob mob = run.mob(id);
			if (mob.cost() > left * 1.6 && tries < 40 || run.heightOf(id) > room.h - 1 || run.widthOf(id) > 2.5 && size == 'S') {
				continue;
			}
			counts.merge(role, 1, Integer::sum);
			left -= mob.cost();
			chosen.add(id);
		}
		if (chosen.isEmpty()) {
			chosen.add(pools.get("melee").getFirst());
		}
		int crowned = -1;
		double chance = run.dungeon.rarity().elites() * run.eliteRate * (run.has("elites") ? 1.8 : 1);
		if (formation.id.equals("comitiva") || run.rng.chance(chance)) {
			for (int i = 0; i < chosen.size(); i++) {
				if (crowned < 0 || run.mob(chosen.get(i)).cost() > run.mob(chosen.get(crowned)).cost()) {
					crowned = i;
				}
			}
		}
		List<Place.Ticket> tickets = new ArrayList<>();
		for (int i = 0; i < chosen.size(); i++) {
			List<String> traits = i != crowned ? List.of() : run.rng.shuffle(run.catalog.traits()).stream().limit(run.dungeon.rarity().phases() > 2 ? 2 : 1).map(Catalog.Trait::id).toList();
			tickets.add(new Place.Ticket(chosen.get(i), formation.id, traits));
		}
		return tickets;
	}

	/** Longe dos jogadores, no chão, e às costas deles quando é emboscada. */
	Vec3 spot(Place place, String formation, Catalog.Mob mob) {
		Room room = place.room;
		boolean ranged = mob.role().equals("distancia");
		Hunter prey = run.nearest(place.center(), 80);
		Vec3 best = null;
		double bestScore = 0;
		for (int k = 0; k < 26; k++) {
			int dx = run.rng.range(-room.rx + 1, room.rx - 1), dz = run.rng.range(-room.rz + 1, room.rz - 1);
			if (!room.contains(dx, dz)) {
				continue;
			}
			int x = room.x + dx, z = room.z + dz, y = run.floorAt(x, room.y, z, 3);
			if (y < 0) {
				continue;
			}
			Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
			if (prey == null) {
				return at;
			}
			if (run.hunters().stream().anyMatch(hunter -> Math.hypot(hunter.x() - at.x, hunter.z() - at.z) < 4)) {
				continue;
			}
			double px = at.x - prey.x(), pz = at.z - prey.z(), distance = Math.hypot(px, pz);
			double score = -Math.abs(distance - Math.min(8, room.rx)) + run.rng.between(0, 3);
			if (formation.equals("emboscada") && run.rng.chance(0.75)) {
				score -= Run.facing(prey.yaw(), px, pz) * 6;
			}
			if (formation.equals("falange")) {
				score += (ranged ? distance : -distance) * 0.6;
			}
			if (ranged && room.perch != null && run.rng.chance(0.4)) {
				return new Vec3(room.perch[0] + 0.5, room.perch[1], room.perch[2] + 0.5);
			}
			if (best == null || score > bestScore) {
				best = at;
				bestScore = score;
			}
		}
		return best != null ? best : new Vec3(place.x(), room.y, place.z());
	}
}
