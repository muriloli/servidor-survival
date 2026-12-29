package dev.servidorsurvival.dungeon.gen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** As plantas têm de sair iguais às do protótipo, bloco a bloco, para cada tipo e raridade. */
class GeneratorTest {
	private static final int PRIME = 0x01000193;

	@Test
	void matchesThePrototype() throws IOException {
		Catalog catalog = Catalog.load();
		List<String> lines;
		try (InputStream stream = GeneratorTest.class.getResourceAsStream("/masmorras-referencia.txt")) {
			lines = new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
		}
		assertEquals(47, catalog.types().size());
		Predicate<String> differs = line -> !line.equals(describe(catalog, line.split(" ", 4)));
		Map<Boolean, List<String>> bySize = lines.stream().collect(Collectors.partitioningBy(line -> catalog.type(line.substring(0, line.indexOf(' '))).vast()));
		// As gigantes ocupam centenas de megabytes cada uma, então vão uma por vez.
		List<String> wrong = Stream.concat(bySize.get(false).parallelStream().filter(differs), bySize.get(true).stream().filter(differs)).toList();
		assertTrue(wrong.isEmpty(), () -> wrong.size() + " plantas diferentes: " + wrong.subList(0, Math.min(5, wrong.size())));
	}

	private static String describe(Catalog catalog, String[] parts) {
		Dungeon made = Generator.generate(catalog, catalog.type(parts[0]), catalog.rarity(parts[1]), 1, parts[2]);
		Grid grid = made.grid();
		int[] names = new int[Palette.size()];
		for (int i = 0; i < names.length; i++) {
			names[i] = Noise.hash(Palette.name(i));
		}
		int hash = 0x811c9dc5;
		for (int i = 0; i < grid.block.length; i++) {
			hash = (hash ^ names[grid.block[i]]) * PRIME;
			hash = (hash ^ grid.meta[i] & 255) * PRIME;
		}
		String rooms = digest(made.plan().rooms, r -> join(r.x, r.y, r.z, r.rx, r.rz, r.h, r.shape, r.kind, r.depth, r.reward, r.holdsKey));
		String links = digest(made.plan().links, l -> join(l.a, l.b, l.lock, l.key, l.path == null ? 0 : l.path.length));
		String props = digest(grid.props, p -> join(p.type, p.x, p.y, p.z));
		String affixes = made.affixes().isEmpty() ? "-" : String.join("+", made.affixes());
		return String.join(" ", parts[0], parts[1], parts[2], "" + grid.nx, "" + grid.ny, "" + grid.nz, Integer.toUnsignedString(hash), rooms, links, props, affixes);
	}

	private static <T> String digest(List<T> list, Function<T, String> line) {
		return Integer.toUnsignedString(Noise.hash(list.stream().map(line).collect(Collectors.joining(";"))));
	}

	private static String join(Object... values) {
		return java.util.Arrays.stream(values).map(value -> value == null ? "-" : value.toString()).collect(Collectors.joining(","));
	}
}
