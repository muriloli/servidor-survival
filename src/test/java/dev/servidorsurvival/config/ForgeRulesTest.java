package dev.servidorsurvival.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ForgeRulesTest {
	@TempDir
	private Path directory;

	@Test
	void asteriskMatchesAnyPartOfTheId() {
		assertTrue(ForgeRules.Weapon.matches("wizards:staff*fire", "wizards:staff_netherite_fire"));
		assertTrue(ForgeRules.Weapon.matches("minecraft:mace", "minecraft:mace"));
		assertTrue(!ForgeRules.Weapon.matches("wizards:staff*fire", "wizards:staff_frost"));
		assertTrue(!ForgeRules.Weapon.matches("minecraft:mace", "paladins:mace"));
	}

	@Test
	void everyLevelIsHarderAndEveryPowerIsUsed() throws IOException {
		ForgeRules rules = ConfigFiles.load(directory).forge();

		for (int i = 1; i < rules.levels().size(); i++) {
			assertTrue(rules.levels().get(i).price() > rules.levels().get(i - 1).price());
			assertTrue(rules.levels().get(i).level() > rules.levels().get(i - 1).level());
		}

		List<String> used = rules.weapons().stream().flatMap(weapon -> weapon.choices().stream()).flatMap(List::stream).distinct().sorted().toList();
		assertEquals(rules.powers().stream().map(ForgeRules.Power::id).sorted().toList(), used);
	}

	@Test
	void unknownPowerNamesTheProblem() throws IOException {
		ConfigFiles.load(directory);
		Path file = directory.resolve("forge.json");
		Files.writeString(file, Files.readString(file).replace("[\"sede\", ", "[\"sedento\", "));
		assertTrue(assertThrows(IOException.class, () -> ConfigFiles.load(directory)).getMessage().contains("sedento"));
	}
}
