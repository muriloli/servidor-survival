package dev.servidorsurvival.dungeon.gen;

import java.util.BitSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Uma masmorra pronta para ser colocada no mundo. */
public record Dungeon(DungeonType type, Rarity rarity, int level, String seed, Plan plan, Grid grid, List<String> affixes, Vast.Extras vast) {
	/** Células onde dá para chegar a pé, na numeração da grade. */
	public BitSet walkable() {
		byte[] seen = Walker.walk(grid, plan.wild);
		BitSet found = new BitSet(seen.length);
		for (int i = 0; i < seen.length; i++) {
			if (seen[i] != 0) {
				found.set(i);
			}
		}
		return found;
	}

	/** Leva salas, portas e objetos para as coordenadas do mundo. Os blocos continuam na grade. */
	public void moveBy(int dx) {
		// A mesma célula aparece em mais de uma lista e só pode andar uma vez.
		Set<int[]> cells = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Room room : plan.rooms) {
			room.x += dx;
			room.moved = dx;
			if (room.perch != null) {
				cells.add(room.perch);
			}
			if (room.track != null) {
				Collections.addAll(cells, room.track.cells());
			}
			if (room.hedges != null) {
				room.hedges.forEach(hedge -> Collections.addAll(cells, hedge));
			}
		}
		for (Link link : plan.links) {
			if (link.path != null) {
				Collections.addAll(cells, link.path);
			}
			link.gates.forEach(gate -> Collections.addAll(cells, gate.cells()));
		}
		for (Prop prop : grid.props) {
			prop.x += dx;
			if (prop.home != null) {
				cells.add(prop.home);
			}
		}
		grid.traps.forEach(trap -> Collections.addAll(cells, trap.cells()));
		cells.forEach(cell -> cell[0] += dx);
		if (vast != null) {
			vast.packs().forEach(pack -> pack[1] += dx);
		}
	}
}
