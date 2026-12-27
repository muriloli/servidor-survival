package dev.servidorsurvival.config;

public record TeleportRules(int standStillSeconds, int cooldownMinutes, int combatSeconds) {
	public TeleportRules {
		Checks.require(standStillSeconds >= 0 && cooldownMinutes >= 0 && combatSeconds >= 0, "teleport.json: os tempos não podem ser negativos");
	}
}
