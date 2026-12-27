package dev.servidorsurvival.progress;

import java.util.UUID;

public record XpGain(UUID player, long amount, int oldLevel, int newLevel) {
	public boolean leveledUp() {
		return newLevel > oldLevel;
	}
}
