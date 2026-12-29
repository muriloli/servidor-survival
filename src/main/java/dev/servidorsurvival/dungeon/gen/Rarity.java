package dev.servidorsurvival.dungeon.gen;

/** A raridade define tamanho e quantidade de surpresas; o nível define só os números. */
public record Rarity(String id, String name, String color, double chance, int[] rooms, int[] levels, int affixes, int waves, double elites, int bossRadius,
		int phases, int secrets, double minutes, int seals, double budget) {
}
