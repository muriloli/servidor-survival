package dev.servidorsurvival.quest;

import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.QuestDefinition;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** Sorteio das quests. A data é a semente, então todos recebem as mesmas e reiniciar o servidor não muda nada. */
public final class QuestRotation {
	public static final String STORY_PERIOD = "historia";

	private QuestRotation() {
	}

	/** Diárias dos últimos dias ainda guardadas, semanais e, para quem tem clã, as coletivas. */
	public static List<QuestOffer> offers(GameConfig.Quests quests, LocalDate today, UUID player, Long clanId) {
		List<QuestOffer> offers = new ArrayList<>();

		for (int daysAgo = 0; daysAgo < quests.dailyKeepDays(); daysAgo++) {
			LocalDate day = today.minusDays(daysAgo);
			add(offers, pick(quests, QuestDefinition.Kind.DAILY, quests.dailyCount(), day.toEpochDay()), day.toString(), player.toString());
		}

		int year = today.get(IsoFields.WEEK_BASED_YEAR);
		int week = today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
		String weekPeriod = "%d-S%02d".formatted(year, week);
		long weekSeed = year * 100L + week;
		add(offers, pick(quests, QuestDefinition.Kind.WEEKLY, quests.weeklyCount(), weekSeed), weekPeriod, player.toString());

		if (clanId != null) {
			add(offers, pick(quests, QuestDefinition.Kind.CLAN, quests.clanCount(), weekSeed), weekPeriod, "clan:" + clanId);
		}

		return offers;
	}

	private static void add(List<QuestOffer> offers, List<QuestDefinition> quests, String period, String owner) {
		quests.forEach(quest -> offers.add(new QuestOffer(quest, period, owner)));
	}

	private static List<QuestDefinition> pick(GameConfig.Quests quests, QuestDefinition.Kind kind, int count, long seed) {
		List<QuestDefinition> pool = new ArrayList<>(quests.ofKind(kind));
		Collections.shuffle(pool, new Random(seed * 31 + kind.ordinal()));
		return pool.subList(0, Math.min(count, pool.size()));
	}
}
