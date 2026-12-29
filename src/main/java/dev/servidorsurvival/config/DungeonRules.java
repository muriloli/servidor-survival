package dev.servidorsurvival.config;

import java.util.List;

/**
 * Masmorras. {@code moneyPerCoin} é quanto cada moeda ganha lá dentro vale fora. {@code maxRuns} e {@code maxVast} limitam
 * quantas partidas existem ao mesmo tempo, porque cada uma ocupa memória do servidor.
 */
public record DungeonRules(double moneyPerCoin, int maxRuns, int maxVast, int emptyMinutes, Portals portals, List<Tier> loot) {
	/**
	 * Um portal nasce a cada {@code everyMinutes}, entre {@code minDistance} e {@code maxDistance} blocos de um jogador, e fecha
	 * sozinho depois de {@code openMinutes} se ninguém entrar. {@code groups} é quantos grupos podem usar o mesmo portal.
	 */
	public record Portals(boolean enabled, int everyMinutes, int openMinutes, int maxOpen, int minDistance, int maxDistance, int groups) {
	}

	/** {@code enchant} maior que zero encanta o item com esse nível. */
	public record Prize(String item, int min, int max, int enchant) {
	}

	public record Tier(String id, double weight, List<Prize> prizes) {
		public Tier {
			prizes = Checks.copy(prizes);
			Checks.require(weight >= 0 && !prizes.isEmpty(), "dungeons.json: o grau " + id + " precisa de peso e de pelo menos um prêmio");
			for (Prize prize : prizes) {
				Checks.require(prize.item() != null && prize.min() > 0 && prize.max() >= prize.min(), "dungeons.json: quantidade inválida em " + prize.item());
			}
		}
	}

	public DungeonRules {
		loot = Checks.copy(loot);
		Checks.uniqueIds(loot, Tier::id, "dungeons.json");
		Checks.require(portals != null && !loot.isEmpty(), "dungeons.json: portals e loot são obrigatórios");
		Checks.require(moneyPerCoin >= 0 && maxRuns > 0 && maxVast >= 0 && emptyMinutes >= 0, "dungeons.json: limites inválidos");
		Checks.require(portals.everyMinutes() > 0 && portals.openMinutes() > 0 && portals.maxOpen() >= 0 && portals.groups() > 0, "dungeons.json: tempos de portal inválidos");
		Checks.require(portals.minDistance() >= 16 && portals.maxDistance() > portals.minDistance(), "dungeons.json: distâncias de portal inválidas");
	}
}
