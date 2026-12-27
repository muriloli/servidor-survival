package dev.servidorsurvival.config;

public record StatusDefinition(String id, String name, String description, int maxLevel, long baseCost, double costMultiplier, Effect effect) {
	public StatusDefinition {
		Checks.require(maxLevel > 0 && baseCost > 0 && costMultiplier >= 1, "Status " + id + ": maxLevel, baseCost e costMultiplier inválidos");
		Checks.require(effect != null && effect.attribute() != null, "Status " + id + ": precisa de um atributo");
	}

	/** Preço para comprar {@code level}, contando do 1. */
	public long cost(int level) {
		return Math.round(baseCost * Math.pow(costMultiplier, level - 1));
	}
}
