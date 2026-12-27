package dev.servidorsurvival.clan;

import dev.servidorsurvival.config.ClanRules;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record Clan(long id, String name, String tag, long vault, int heartLevel, Heart heart, List<Member> members) {
	public enum Role {
		LEADER, OFFICER, MEMBER;

		public boolean canManage() {
			return this != MEMBER;
		}
	}

	public record Member(UUID uuid, String name, Role role, long joinedAt) {
	}

	/** Nulo no clã enquanto o coração não foi colocado no mundo. */
	public record Heart(String dimension, int x, int y, int z, int health) {
	}

	public Optional<Member> member(UUID uuid) {
		return members.stream().filter(member -> member.uuid().equals(uuid)).findFirst();
	}

	public int claimBonus(ClanRules rules) {
		return heart == null ? 0 : rules.heart().claimBonus(heartLevel);
	}
}
