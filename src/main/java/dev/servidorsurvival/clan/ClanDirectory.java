package dev.servidorsurvival.clan;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.network.ServerTasks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;

/** Cópia dos clãs na memória, para consultas que não podem esperar o banco, como a proteção de terrenos. */
public final class ClanDirectory {
	private static final List<Consumer<Set<UUID>>> LISTENERS = new ArrayList<>();
	private static volatile Map<UUID, Clan> byMember = Map.of();

	private ClanDirectory() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			byMember = Map.of();
			replace(ServidorSurvival.database().transaction(ClanStore::all).join());
		});
	}

	/** Recebe todos que estão ou estavam em um clã, a cada atualização. */
	public static void onChange(Consumer<Set<UUID>> listener) {
		LISTENERS.add(listener);
	}

	/** Chamar depois de qualquer mudança em clã. */
	public static void reload() {
		ServerTasks.transaction(ClanStore::all, (clans, error) -> {
			if (error == null) {
				replace(clans);
			} else {
				ServidorSurvival.LOGGER.error("Falha ao atualizar a lista de clãs", error);
			}
		});
	}

	public static Optional<Clan> of(UUID player) {
		return Optional.ofNullable(byMember.get(player));
	}

	public static boolean hasHeartNear(String dimension, BlockPos at, int distance) {
		return byMember.values().stream().map(Clan::heart).anyMatch(heart -> heart != null && heart.dimension().equals(dimension)
				&& at.closerThan(new BlockPos(heart.x(), at.getY(), heart.z()), distance));
	}

	private static void replace(List<Clan> clans) {
		Set<UUID> affected = new HashSet<>(byMember.keySet());
		byMember = index(clans);
		affected.addAll(byMember.keySet());
		LISTENERS.forEach(listener -> listener.accept(affected));
	}

	private static Map<UUID, Clan> index(List<Clan> clans) {
		return clans.stream()
				.flatMap(clan -> clan.members().stream().map(member -> Map.entry(member.uuid(), clan)))
				.collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
	}
}
