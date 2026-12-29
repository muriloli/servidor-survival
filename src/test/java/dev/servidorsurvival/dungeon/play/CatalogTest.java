package dev.servidorsurvival.dungeon.play;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.Generator;
import dev.servidorsurvival.dungeon.gen.Grid;
import dev.servidorsurvival.dungeon.gen.Palette;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Tudo que o catálogo cita precisa existir no jogo e no código. */
class CatalogTest {
	private static final Catalog CATALOG = Catalog.load();

	@BeforeAll
	static void startGame() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void everyDungeonHasItsRule() {
		assertEquals(List.of(), CATALOG.types().stream().filter(type -> !Mechanics.known().contains(type.mechanic.id())).map(type -> type.id).toList());
	}

	@Test
	void everyMobHasABody() {
		assertEquals(List.of(), CATALOG.mobs().keySet().stream().filter(id -> Foe.kind(id) == null).toList());
	}

	@Test
	void everyBlockExists() {
		Set<String> missing = new TreeSet<>();
		CATALOG.types().stream().filter(type -> !type.vast()).forEach(type -> {
			Grid grid = Generator.generate(CATALOG, type, CATALOG.raritiesOf(type).getLast(), 1, "teste").grid();
			assertEquals(true, grid.block.length > 0);
		});
		for (int id = 0; id < Palette.size(); id++) {
			if (id != Palette.VOID && BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(Palette.name(id))).isEmpty()) {
				missing.add(Palette.name(id));
			}
		}
		assertEquals(Set.of(), missing);
	}
}
