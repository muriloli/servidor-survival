package dev.servidorsurvival.config;

import java.util.List;
import java.util.Map;

public record Progression(int maxLevel, long baseXp, long xpPerLevel, long skillResetCost, Map<String, Integer> unlocks, List<StatusTier> statusTiers) {
	public static final String MARKET_SELL = "market_sell";
	public static final String CLASS = "class";
	public static final String CLAN_CREATE = "clan_create";

	public record StatusTier(int level, int maxStatusLevel) {
	}

	public Progression {
		Checks.require(maxLevel >= 1 && maxLevel <= 1000, "maxLevel deve ficar entre 1 e 1000");
		Checks.require(baseXp > 0 && xpPerLevel >= 0, "baseXp deve ser maior que zero e xpPerLevel não pode ser negativo");
		Checks.require(skillResetCost >= 0, "skillResetCost não pode ser negativo");
		unlocks = unlocks == null ? Map.of() : Map.copyOf(unlocks);
		statusTiers = Checks.copy(statusTiers);
	}

	public long xpToNext(int level) {
		return baseXp + xpPerLevel * level;
	}

	/** XP somado para sair do nível 1 e chegar em {@code level}. */
	public long xpToReach(int level) {
		long steps = level - 1L;
		return steps * baseXp + xpPerLevel * steps * level / 2;
	}

	public int levelFor(long seasonXp) {
		int level = 1;

		while (level < maxLevel && seasonXp >= xpToReach(level + 1)) {
			level++;
		}

		return level;
	}

	public int unlockLevel(String feature) {
		return unlocks.getOrDefault(feature, 1);
	}

	public int maxStatusLevel(int playerLevel) {
		return statusTiers.stream()
				.filter(tier -> playerLevel >= tier.level())
				.mapToInt(StatusTier::maxStatusLevel)
				.max()
				.orElse(0);
	}

	public int skillPoints(int playerLevel) {
		return playerLevel - 1;
	}
}
