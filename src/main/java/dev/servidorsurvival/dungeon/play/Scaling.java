package dev.servidorsurvival.dungeon.play;

/**
 * Força da masmorra por nível e tamanho do grupo. Mais jogadores trazem mais mobs, não mobs mais duros.
 * O aumento da temporada não entra aqui, porque já vale para todo monstro do servidor.
 */
public record Scaling(double health, double damage, double count, int atOnce, double boss) {
	public static Scaling of(int level, int players) {
		int others = Math.max(0, players - 1);
		return new Scaling(1 + 0.045 * (level - 1), 1 + 0.025 * (level - 1), 1 + 0.45 * others, 5 + 2 * (others + 1), 1 + 0.75 * others);
	}
}
