package dev.servidorsurvival.dungeon.portal;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.DungeonRules;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.DungeonType;
import dev.servidorsurvival.dungeon.gen.Rarity;
import dev.servidorsurvival.dungeon.play.Run;
import dev.servidorsurvival.dungeon.play.Runs;
import dev.servidorsurvival.dungeon.play.Say;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.network.DungeonPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerTasks;
import dev.servidorsurvival.player.PlayerRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * Portais do mundo: nascem perto de quem está jogando, longe de casas, e somem depois de usados ou do prazo.
 * Quem desenha o portal é o cliente. Nenhum bloco do mundo muda.
 */
public final class Portals {
	private static final int PERIOD = 10;
	private static final int TRIES = 12;
	private static final int SEEN_FROM = 320;
	private static final int HEARD_FROM = 400;
	private static final int LEVEL_SPREAD = 3;

	/** O que cada jogador já tem na tela, para só enviar quando muda. */
	private static final Map<UUID, List<DungeonPayloads.PortalView>> SENT = new HashMap<>();
	private static final RandomSource RANDOM = RandomSource.create();

	private Portals() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> SENT.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				tick(server);
			}
		});
		Requests.on(DungeonPayloads.Answer.TYPE, (player, payload) -> {
			if (payload.id() >= 0) {
				Runs.answer(player, payload.id(), payload.option());
			} else if (payload.option() == 0) {
				PortalStore.of(player.level().getServer()).portals.stream().filter(portal -> portal.id == -payload.id()).findFirst().ifPresent(portal -> enter(portal, player));
			}
		});
	}

	private static long now() {
		return Instant.now().getEpochSecond();
	}

	private static void tick(MinecraftServer server) {
		PortalStore store = PortalStore.of(server);
		List<Portal> over = store.portals.stream().filter(portal -> !portal.opening && (portal.run == null || !Runs.isOpen(portal.run)) && (portal.groups <= 0 || now() >= portal.closesAt)).toList();
		if (!over.isEmpty()) {
			store.portals.removeAll(over);
			store.setDirty();
		}
		spawn(server, store);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			show(store, player);
			ask(store, player);
		}
	}

	private static void spawn(MinecraftServer server, PortalStore store) {
		DungeonRules.Portals rules = ServidorSurvival.config().dungeons().portals();
		if (store.spawnAt == 0) {
			store.spawnAt = now() + rules.everyMinutes() * 60L;
			store.setDirty();
		}
		if (!rules.enabled() || store.portals.size() >= rules.maxOpen() || now() < store.spawnAt) {
			return;
		}
		List<ServerPlayer> outside = server.getPlayerList().getPlayers().stream().filter(player -> player.isAlive() && !player.isSpectator() && !DungeonDimension.is(player.level())).toList();
		if (outside.isEmpty()) {
			return;
		}
		ServerPlayer near = outside.get(RANDOM.nextInt(outside.size()));
		for (int left = TRIES; left > 0; left--) {
			PortalSpot spot = PortalSpot.search(near.level(), near.blockPosition(), RANDOM);
			if (spot != null) {
				store.spawnAt = now() + rules.everyMinutes() * 60L;
				store.setDirty();
				open(near, spot);
				return;
			}
		}
	}

	/** O nível da masmorra acompanha o de quem está mais perto, dentro da faixa da raridade. */
	static void open(ServerPlayer near, PortalSpot spot) {
		MinecraftServer server = near.level().getServer();
		ServerLevel level = near.level();
		UUID uuid = near.getUUID();
		ServerTasks.transaction(connection -> PlayerRepository.get(connection, uuid).level(), (playerLevel, error) -> {
			DungeonRules.Portals rules = ServidorSurvival.config().dungeons().portals();
			int[] range = spot.rarity().levels();
			int chosen = Math.clamp((error == null ? playerLevel : range[0]) + RANDOM.nextInt(LEVEL_SPREAD * 2 + 1) - LEVEL_SPREAD, range[0], range[1]);
			PortalStore store = PortalStore.of(server);
			Portal portal = new Portal(store.next++, spot.kind(), spot.type().id, spot.rarity().id(), chosen, level.dimension(), spot.at(), spot.turns(), now() + rules.openMinutes() * 60L, rules.groups());
			store.portals.add(portal);
			store.setDirty();
			ServidorSurvival.LOGGER.info("Portal {} aberto em {} {} para {} nível {}", portal.kind.id, portal.dimension.identifier(), portal.at.toShortString(), portal.type, portal.level);
			announce(server, portal);
		});
	}

	/** Quem está por perto sabe a direção. Da épica para cima, todos ficam sabendo onde é. */
	private static void announce(MinecraftServer server, Portal portal) {
		Catalog catalog = Runs.catalog();
		boolean great = catalog.type(portal.type).vast();
		Rarity rarity = catalog.rarity(portal.rarity);
		Component name = Say.of("portal." + portal.kind.id).withColor(color(rarity));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean here = player.level().dimension().equals(portal.dimension);
			double distance = Math.sqrt(player.blockPosition().distSqr(portal.at));
			if (here && distance < HEARD_FROM) {
				int side = Mth.positiveModulo((int) Math.round(Math.atan2(portal.at.getX() - player.getX(), portal.at.getZ() - player.getZ()) / (Math.PI / 4)), 8);
				player.sendSystemMessage(Say.of("portal.near", name, (int) distance / 10 * 10, Say.of("side." + side)));
			} else if (great) {
				player.sendSystemMessage(Say.of("portal.far", name, portal.at.getX(), portal.at.getZ(), Component.translatableWithFallback("servidorsurvival.dimension." + portal.dimension.identifier().toString().replace(':', '.'), portal.dimension.identifier().getPath())));
			}
		}
	}

	private static int color(Rarity rarity) {
		return Integer.parseInt(rarity.color().substring(1), 16);
	}

	private static void show(PortalStore store, ServerPlayer player) {
		List<DungeonPayloads.PortalView> near = store.portals.stream()
				.filter(portal -> portal.dimension.equals(player.level().dimension()) && portal.at.distSqr(player.blockPosition()) < SEEN_FROM * SEEN_FROM)
				.map(portal -> new DungeonPayloads.PortalView(portal.id, portal.kind.id, portal.at, portal.turns, color(Runs.catalog().rarity(portal.rarity)))).toList();
		if (!near.equals(SENT.getOrDefault(player.getUUID(), List.of()))) {
			SENT.put(player.getUUID(), near);
			Requests.send(player, new DungeonPayloads.Portals(near));
		}
	}

	private static void ask(PortalStore store, ServerPlayer player) {
		for (Portal portal : store.portals) {
			if (!portal.dimension.equals(player.level().dimension()) || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			if (!portal.atDoor(player.position(), 3)) {
				portal.asked.remove(player.getUUID());
			} else if (portal.atDoor(player.position(), 0) && !portal.waiting.contains(player.getUUID()) && portal.asked.add(player.getUUID())) {
				Catalog catalog = Runs.catalog();
				DungeonType type = catalog.type(portal.type);
				Rarity rarity = catalog.rarity(portal.rarity);
				boolean inside = portal.run != null && Runs.isOpen(portal.run);
				Requests.send(player, new DungeonPayloads.Question(-portal.id, Say.plain(type.name).withColor(color(rarity)),
						Say.of("portal.note", rarity.name(), portal.level, (int) (type.minutes > 0 ? type.minutes : rarity.minutes())),
						List.of(new DungeonPayloads.Option(Say.of(inside ? "portal.join" : "portal.enter"), Say.of("portal.kind." + portal.kind.id), ""),
								new DungeonPayloads.Option(Say.of("portal.later"), Component.empty(), "")), false));
			}
		}
	}

	private static void enter(Portal portal, ServerPlayer player) {
		if (!portal.dimension.equals(player.level().dimension()) || !portal.atDoor(player.position(), 6) || !player.isAlive() || Runs.of(player) != null) {
			return;
		}
		if (portal.run != null && Runs.isOpen(portal.run)) {
			Runs.join(portal.run, player);
			return;
		}
		if (portal.opening) {
			portal.waiting.add(player.getUUID());
			player.sendOverlayMessage(Say.of("portal.opening"));
			return;
		}
		Catalog catalog = Runs.catalog();
		DungeonType type = catalog.type(portal.type);
		if (portal.groups <= 0 || !Runs.hasRoom(type)) {
			player.sendOverlayMessage(Say.of("portal.full").withStyle(ChatFormatting.RED));
			return;
		}
		MinecraftServer server = player.level().getServer();
		portal.opening = true;
		portal.waiting.add(player.getUUID());
		player.sendOverlayMessage(Say.of("portal.opening"));
		Runs.start(player, type, catalog.rarity(portal.rarity), portal.level, portal.id + "/" + portal.groups + "/" + portal.closesAt, run -> opened(server, portal, run));
	}

	private static void opened(MinecraftServer server, Portal portal, @Nullable Run run) {
		List<UUID> waiting = List.copyOf(portal.waiting);
		portal.waiting.clear();
		portal.opening = false;
		if (run == null) {
			return;
		}
		portal.run = run;
		portal.groups--;
		PortalStore.of(server).setDirty();
		for (UUID uuid : waiting) {
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (player != null && player.isAlive() && player.level().dimension().equals(portal.dimension) && portal.atDoor(player.position(), 16)) {
				Runs.join(run, player);
			}
		}
	}

	/** Abre um portal na frente do administrador, sem olhar o terreno. */
	public static void place(ServerPlayer player, PortalKind kind, DungeonType type, Rarity rarity) {
		int turns = Math.floorMod(Math.round(-player.getYRot() / 90) + 2, 4);
		double yaw = turns * Math.PI / 2;
		int away = kind.wake + 6;
		int x = player.getBlockX() - (int) Math.round(Math.sin(yaw) * away), z = player.getBlockZ() - (int) Math.round(Math.cos(yaw) * away);
		open(player, new PortalSpot(kind, type, rarity, new BlockPos(x, player.getBlockY(), z), turns));
	}

	public static int closeAll(MinecraftServer server) {
		PortalStore store = PortalStore.of(server);
		int count = store.portals.size();
		store.portals.clear();
		store.setDirty();
		return count;
	}
}
