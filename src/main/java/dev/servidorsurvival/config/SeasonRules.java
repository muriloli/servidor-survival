package dev.servidorsurvival.config;

import java.time.ZoneId;
import java.util.List;

public record SeasonRules(String timeZone, List<Week> weeks) {
	public record Week(int week, List<String> opens, int mobHealthPercent, int mobDamagePercent) {
		public Week {
			opens = Checks.copy(opens);
			Checks.require(mobHealthPercent >= 0 && mobDamagePercent >= 0, "season.json: dificuldade não pode ser negativa");
		}
	}

	public SeasonRules {
		weeks = Checks.copy(weeks);
		Checks.require(!weeks.isEmpty(), "season.json: precisa de pelo menos uma semana");

		for (int i = 0; i < weeks.size(); i++) {
			Checks.require(weeks.get(i).week() == i + 1, "season.json: as semanas devem ir de 1 em diante, em ordem");
		}

		ZoneId.of(timeZone);
	}

	public ZoneId zone() {
		return ZoneId.of(timeZone);
	}

	/** Depois da última semana, valem as regras dela. */
	public Week rules(int week) {
		return weeks.get(Math.clamp(week, 1, weeks.size()) - 1);
	}

	/** Semana em que a dimensão abre, ou 0 se a temporada não a controla. */
	public int opensInWeek(String dimension) {
		return weeks.stream().filter(week -> week.opens().contains(dimension)).mapToInt(Week::week).findFirst().orElse(0);
	}
}
