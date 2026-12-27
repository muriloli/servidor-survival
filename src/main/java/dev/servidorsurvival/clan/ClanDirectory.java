package dev.servidorsurvival.clan;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.network.ServerTasks;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** Cópia dos clãs na memória, para consultas que não podem esperar o banco, como a proteção de terrenos. */
public final class ClanDirectory {
	private static volatile Map<UUID, Clan> byMember = Map.of();

	private ClanDirectory() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server ->
				byMember = index(ServidorSurvival.database().transaction(ClanStore::all).join()));
	}

	/** Chamar depois de qualquer mudança em clã. */
	static void reload() {
		ServerTasks.transaction(ClanStore::all, (clans, error) -> {
			if (error == null) {
				byMember = index(clans);
			} else {
				ServidorSurvival.LOGGER.error("Falha ao atualizar a lista de clãs", error);
			}
		});
	}

	public static Optional<Clan> of(UUID player) {
		return Optional.ofNullable(byMember.get(player));
	}


	private static Map<UUID, Clan> index(List<Clan> clans) {
		return clans.stream()
				.flatMap(clan -> clan.members().stream().map(member -> Map.entry(member.uuid(), clan)))
				.collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
	}
}
