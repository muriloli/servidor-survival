package dev.servidorsurvival.config;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;

public record ClanRules(long createCost, int maxMembers, int xpSharePercent, int xpActiveHours, int xpWaitHours, Heart heart, War war) {
	public record Heart(int baseHealth, int healthPerLevel, int maxLevel, long upgradeBaseCost, int lootPercent, int damagePerHit, int claimsPerLevel) {
		public Heart {
			Checks.require(baseHealth > 0 && healthPerLevel >= 0 && maxLevel > 0 && damagePerHit > 0, "clans.json: valores do coração inválidos");
			Checks.require(lootPercent >= 0 && lootPercent <= 100, "clans.json: lootPercent deve ficar entre 0 e 100");
			Checks.require(claimsPerLevel >= 0, "clans.json: claimsPerLevel não pode ser negativo");
		}

		public int maxHealth(int level) {
			return baseHealth + healthPerLevel * (level - 1);
		}

		public long upgradeCost(int currentLevel) {
			return upgradeBaseCost * currentLevel;
		}

		/** Áreas de terreno a mais para cada membro, enquanto o coração estiver no mundo. */
		public int claimBonus(int level) {
			return claimsPerLevel * level;
		}
	}

	/** Horário no fuso da temporada. {@code endHour} não entra: 19 a 22 vai das 19h00 às 21h59. */
	public record War(List<DayOfWeek> days, int startHour, int endHour, int minWeek) {
		private static final int MAX_DAYS_AHEAD = 60;

		public War {
			days = Checks.copy(days);
			Checks.require(startHour >= 0 && startHour < endHour && endHour <= 24, "clans.json: horário de guerra inválido");
		}

		/** Início da próxima guerra. {@code weekAt} diz a semana da temporada em cada momento. */
		public Optional<ZonedDateTime> nextStart(ZonedDateTime now, ToIntFunction<Instant> weekAt) {
			return Stream.iterate(now.toLocalDate(), day -> day.plusDays(1)).limit(MAX_DAYS_AHEAD)
					.map(day -> day.atTime(startHour, 0).atZone(now.getZone()))
					.filter(start -> start.isAfter(now) && isOpen(start, weekAt.applyAsInt(start.toInstant())))
					.findFirst();
		}

		public boolean isOpen(ZonedDateTime now, int week) {
			return week >= minWeek && days.contains(now.getDayOfWeek()) && now.getHour() >= startHour && now.getHour() < endHour;
		}
	}

	public ClanRules {
		Checks.require(createCost >= 0 && maxMembers > 0, "clans.json: createCost e maxMembers inválidos");
		Checks.require(xpSharePercent >= 0 && xpSharePercent <= 100, "clans.json: xpSharePercent deve ficar entre 0 e 100");
		Checks.require(heart != null && war != null, "clans.json: heart e war são obrigatórios");
	}
}
