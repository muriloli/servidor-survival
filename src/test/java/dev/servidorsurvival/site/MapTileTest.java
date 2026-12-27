package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class MapTileTest {
	@Test
	void readsTheSamePathThatItWrites() {
		assertEquals(Optional.of(new MapTile(0, -12, 3)), MapTile.parse("0/x-1/2/z3.prbm"));
		assertEquals("0/x-1/2/z3.prbm.gz", new MapTile(0, -12, 3).file());
		assertEquals("2/x0/z-1/0/5.png", new MapTile(2, 0, -105).file());
	}

	@Test
	void refusesAnythingThatIsNotATile() {
		for (String path : List.of("0/x1/z1.png", "1/x1/z1.prbm", "4/x1/z1.png", "0/x12/z1.prbm", "0/x../z1.prbm", "../settings.json", "1/x1/z1.png/", "0/x1/2/3/4/5/6/7/8/z1.prbm")) {
			assertTrue(MapTile.parse(path).isEmpty(), path);
		}
	}

	@Test
	void knowsWhichChunksItCovers() {
		Set<ChunkPos> chunk = Set.of(new ChunkPos(-1, 0));
		assertTrue(new MapTile(0, -1, 0).touches(chunk));
		assertTrue(new MapTile(3, -1, 0).touches(chunk));
		assertFalse(new MapTile(0, 5, 0).touches(chunk));
		assertFalse(new MapTile(1, 1, 0).touches(chunk));
	}
}
