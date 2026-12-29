package dev.servidorsurvival.config;

/**
 * {@code target} é um id ({@code minecraft:zombie}), uma tag ({@code #minecraft:logs}) ou {@code #monsters}. Nas masmorras é o tipo
 * ({@code cripta}), a raridade ({@code #epica}) ou {@code #dungeons}.
 */
public record QuestDefinition(String id, Kind kind, String name, Objective objective, String target, int count, long xp, long money, int level) {
	public static final String ANY_MONSTER = "#monsters";
	public static final String ANY_DUNGEON = "#dungeons";

	public enum Kind {
		DAILY, WEEKLY, CLAN, STORY
	}

	public enum Objective {
		KILL, MINE, DELIVER, DUNGEON
	}

	public QuestDefinition {
		Checks.require(kind != null && objective != null && target != null, "Quest " + id + ": kind, objective e target são obrigatórios");
		Checks.require(count > 0 && xp >= 0 && money >= 0, "Quest " + id + ": count, xp e money inválidos");
		Checks.require(objective != Objective.DELIVER || !target.startsWith("#"), "Quest " + id + ": entrega precisa de um item, não de uma tag");
	}
}
