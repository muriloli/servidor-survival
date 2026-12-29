package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class TerritoryTest {
	private static final String WORLD = "minecraft:overworld";
	private static final Territory OWN = new Territory(Map.of(WORLD, Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0))));

	@Test
	void surroundingsGoTheSameDistanceToEverySide() {
		Set<ChunkPos> visible = OWN.withSurroundings(8, (dimension, chunk) -> false).in(WORLD);
		assertEquals(18 * 17, visible.size());
		assertTrue(visible.contains(new ChunkPos(-8, -8)) && visible.contains(new ChunkPos(9, 8)));
		assertFalse(visible.contains(new ChunkPos(-9, 0)));
	}

	@Test
	void landOfOthersStaysHiddenInTheSurroundings() {
		ChunkPos neighbor = new ChunkPos(2, 0);
		Set<ChunkPos> visible = OWN.withSurroundings(1, (dimension, chunk) -> dimension.equals(WORLD) && chunk.equals(neighbor)).in(WORLD);
		assertEquals(4 * 3 - 1, visible.size());
		assertFalse(visible.contains(neighbor));
	}

	@Test
	void ownLandIsNeverHidden() {
		assertEquals(OWN, OWN.withSurroundings(1, (dimension, chunk) -> true));
		assertEquals(OWN, OWN.withSurroundings(0, (dimension, chunk) -> true));
	}

	@Test
	void separateAreasBecomeSeparateBases() {
		Territory territory = new Territory(Map.of("minecraft:overworld", Set.of(new ChunkPos(9, 9), new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(2, 0)),
				"minecraft:the_nether", Set.of(new ChunkPos(5, 5), new ChunkPos(5, 6))));
		List<Territory.Base> bases = territory.bases();
		assertEquals(List.of(3, 2, 1), bases.stream().map(base -> base.chunks().size()).toList());
		assertEquals(new ChunkPos(1, 0), bases.getFirst().middle());
		assertEquals("minecraft:the_nether", bases.get(1).dimension());
	}
}
