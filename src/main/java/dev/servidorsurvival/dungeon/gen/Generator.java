package dev.servidorsurvival.dungeon.gen;

import java.util.ArrayList;
import java.util.List;

/** Uma masmorra inteira a partir de tipo, raridade e semente. A mesma semente dá sempre a mesma masmorra. */
public final class Generator {
	private static final int ATTEMPTS = 30;

	private record Made(Plan plan, Grid grid, Vast.Extras extras) {
	}

	private Generator() {
	}

	public static Dungeon generate(Catalog catalog, DungeonType type, Rarity rarity, int level, String seed) {
		Rng root = new Rng(type.id + "/" + rarity.id() + "/" + seed);
		int count = root.range(rarity.rooms()[0], rarity.rooms()[1]);
		List<String> problems = new ArrayList<>();
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			Rng rng = root.fork("tentativa" + attempt);
			Made made = type.vast() ? vast(type, rarity, rng, problems) : rooms(catalog, type, rarity, rng, count, attempt, problems);
			if (made == null) {
				continue;
			}
			made.grid.freeHelpers();
			List<String> affixes = root.fork("afixos").shuffle(catalog.affixes().stream().filter(a -> type.boss != null || !a.boss()).map(Catalog.Affix::id).toList());
			return new Dungeon(type, rarity, level, seed, made.plan, made.grid, List.copyOf(affixes.subList(0, rarity.affixes())), made.extras);
		}
		throw new IllegalStateException("Masmorra " + type.id + "/" + rarity.id() + "/" + seed + " não coube: " + problems);
	}

	private static Made vast(DungeonType type, Rarity rarity, Rng rng, List<String> problems) {
		Vast vast = new Vast(type, rng);
		String problem = vast.build(rarity);
		if (problem != null) {
			problems.add(problem);
			return null;
		}
		return new Made(vast.plan, vast.grid, vast.extras());
	}

	/** Salas ligadas por corredores, sem espaço aberto entre elas. */
	private static Made rooms(Catalog catalog, DungeonType type, Rarity rarity, Rng rng, int count, int attempt, List<String> problems) {
		Plan plan = Forms.build(type, count, rarity.bossRadius(), rng.fork("forma"), 1 + Math.max(0, attempt - 3) * 0.05);
		Rng carving = rng.fork("mundo");
		Grid grid = new Grid(plan, type, carving.range(1, 1 << 30));
		Link failed = grid.carve();
		if (failed != null) {
			problems.add("rota " + plan.rooms.get(failed.a).tag + ">" + plan.rooms.get(failed.b).tag);
			return null;
		}
		if (plan.deadEnds > 0) {
			grid.addDeadEnds(plan.deadEnds, rng.fork("becos"));
		}
		for (int k = 0; k < rarity.secrets(); k++) {
			grid.addSecret(rng.fork("segredo" + k));
		}
		Mission.build(plan, type, rarity, catalog.rarities().indexOf(rarity), rng.fork("missao"));
		if (!Mission.solvable(plan)) {
			problems.add("missão sem solução");
			return null;
		}
		if (type.mechanic.id().equals("crumble")) {
			grid.digPit(plan.rooms.get(plan.boss));
		}
		grid.buildShell();
		Dressing.dress(grid, rng.fork("enfeite"));
		String problem = Walker.problem(grid);
		if (problem != null) {
			problems.add(problem);
			return null;
		}
		return new Made(plan, grid, null);
	}
}
