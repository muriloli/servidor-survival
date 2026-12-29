package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.DungeonType;
import dev.servidorsurvival.dungeon.gen.Link;
import dev.servidorsurvival.network.DungeonPayloads;
import dev.servidorsurvival.network.Requests;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** O que cada jogador vê: objetivo, medidor, mapa, perguntas, zonas no chão e a barra do chefe. */
final class Board {
	private static final int STATUS_TICKS = 4;
	private static final double REACH = 4.5;

	private final Run run;
	private final Map<Place, ServerBossEvent> bars = new HashMap<>();
	private final Map<UUID, DungeonPayloads.Status> sent = new HashMap<>();
	private int questions;
	private boolean mapDirty;

	Board(Run run) {
		this.run = run;
	}

	private void all(CustomPacketPayload payload) {
		run.members().forEach(hunter -> Requests.send(hunter.player(), payload));
	}

	void open(Hunter hunter) {
		DungeonType type = run.dungeon.type();
		List<String> rules = run.catalog.affixes().stream().filter(affix -> run.has(affix.id())).map(Catalog.Affix::name).toList();
		Requests.send(hunter.player(), new DungeonPayloads.Enter(type.name, run.dungeon.rarity().name(), color(run.dungeon.rarity().color()), run.dungeon.level(), run.floor, rules, look(type)));
		sent.remove(hunter.id);
		run.zones().forEach(zone -> Requests.send(hunter.player(), view(zone)));
		if (hunter.choice != null) {
			send(hunter);
		}
		mapDirty = true;
	}

	private DungeonPayloads.Look look(DungeonType type) {
		DungeonType.Theme theme = type.theme;
		return new DungeonPayloads.Look(color(theme.fog), color(theme.sky), color(theme.tint.get("grass")), color(theme.tint.get("leaves")), color(theme.tint.get("water")), theme.ambient, run.has("penumbra"), theme.flooded, type.vast());
	}

	private static int color(@Nullable String hex) {
		return hex == null ? -1 : Integer.parseInt(hex.substring(1, 7), 16);
	}

	void leave(Hunter hunter, boolean finished) {
		dropBars(hunter);
		if (!hunter.present()) {
			return;
		}
		Prizes.Medal medal = finished ? run.medal() : null;
		long money = Math.round(hunter.coins * ServidorSurvival.config().dungeons().moneyPerCoin());
		Requests.send(hunter.player(), new DungeonPayloads.Leave(finished, medal == null ? "" : medal.id(), run.time / 20, hunter.kills, hunter.falls, money,
				hunter.loot.stream().limit(256).map(ItemStack::copy).toList()));
	}

	void message(Hunter hunter, Component title, Component text) {
		if (hunter.present()) {
			Requests.send(hunter.player(), new DungeonPayloads.Message(title, text));
		}
	}

	void found(Hunter hunter, List<ItemStack> items) {
		if (hunter.present() && !items.isEmpty()) {
			Requests.send(hunter.player(), new DungeonPayloads.Found(items));
		}
	}

	void mood(String kind, double strength, double x, double y, double z) {
		all(new DungeonPayloads.Mood(kind, (float) strength, x, y, z));
	}

	// Perguntas

	void ask(Hunter hunter, Component title, Component note, List<Choice.Option> options, boolean firm) {
		hunter.choice = new Choice(++questions, title, note, options, firm);
		send(hunter);
	}

	private void send(Hunter hunter) {
		Choice choice = hunter.choice;
		Requests.send(hunter.player(), new DungeonPayloads.Question(choice.id(), choice.title(), choice.note(),
				choice.options().stream().map(option -> new DungeonPayloads.Option(option.name(), option.text(), option.icon())).toList(), choice.firm()));
	}

	static void answer(Hunter hunter, int id, int index) {
		Choice choice = hunter.choice;
		if (choice != null && choice.id() == id && index >= 0 && index < choice.options().size()) {
			hunter.choice = null;
			choice.options().get(index).action().run();
		}
	}

	// Zonas

	private static DungeonPayloads.Zone view(Zone zone) {
		int life = zone.shape == Zone.Shape.RING ? (int) Math.min(zone.life, (zone.max - zone.r) / Math.max(0.01, zone.speed) * 20) : zone.life;
		return new DungeonPayloads.Zone(zone.id, zone.shape.ordinal(), zone.x, zone.y, zone.z, (float) zone.r, (float) zone.length, (float) zone.width, (float) zone.angle, (float) zone.arc,
				(float) zone.speed, Math.max(0, zone.warn), Math.max(1, life - zone.age), zone.tone.color, zone.look);
	}

	void show(Zone zone) {
		all(view(zone));
	}

	void move(Zone zone) {
		all(new DungeonPayloads.ZoneMove(zone.id, zone.x, zone.z, (float) zone.angle));
	}

	void hide(Zone zone) {
		all(new DungeonPayloads.ZoneGone(zone.id));
	}

	// Passo

	void tick() {
		if (run.tick % STATUS_TICKS == 0) {
			run.members().forEach(this::sendStatus);
			refreshBars();
		}
		if (mapDirty && run.tick % 10 == 0) {
			mapDirty = false;
			all(map());
		}
		if (run.titan != null && run.tick % 2 == 0) {
			sendTitan(run.titan);
		}
	}

	void mapChanged() {
		mapDirty = true;
	}

	private void sendTitan(Titan titan) {
		if (titan.landed) {
			all(new DungeonPayloads.Titan("", 0, 0, 0, 1, 0, 0, 0, 0, 0, false, false, Optional.empty()));
			return;
		}
		Titan.Arm arm = titan.arm;
		all(new DungeonPayloads.Titan(titan.portal, titan.x, titan.y, titan.z, (float) titan.scale, (float) titan.yaw, (float) titan.tilt, (float) titan.awake, (float) titan.fire, (float) titan.beat, titan.hunt, titan.fly,
				arm == null ? Optional.empty() : Optional.of(new DungeonPayloads.Arm(arm.x, arm.y, arm.z, (float) arm.angle, (float) arm.raise))));
	}

	private void sendStatus(Hunter hunter) {
		Place.Hud hud = hunter.place.active() && !bars.containsKey(hunter.place) ? hunter.place.hud : null;
		Mechanic.Meter meter = run.mechanic.meter(hunter);
		DungeonPayloads.Pouch pouch = new DungeonPayloads.Pouch(hunter.coins, hunter.flasks, hunter.souls, run.gates.keys(), run.bossKey, run.seals, run.sealsNeeded(), run.time / 20, run.limit() / 20);
		DungeonPayloads.Status status = new DungeonPayloads.Status(
				Optional.ofNullable(hud).map(goal -> new DungeonPayloads.Meter(goal.text(), rounded(goal.value()), -1, -1000, false)),
				Optional.ofNullable(meter).map(view -> new DungeonPayloads.Meter(view.label(), rounded(view.value()), view.count(), rounded(view.angle()), view.danger())),
				Optional.ofNullable(prompt(hunter)), pouch);
		if (!status.equals(sent.put(hunter.id, status))) {
			Requests.send(hunter.player(), status);
		}
	}

	private static float rounded(double value) {
		return Math.round(value * 50) / 50f;
	}

	/** O texto do que está na mira: um objeto ou uma porta. */
	private @Nullable Component prompt(Hunter hunter) {
		if (!hunter.up() || !(hunter.player().pick(REACH, 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		Fixture fixture = run.fittings.at(hit.getBlockPos());
		if (fixture != null) {
			return run.fittings.label(fixture, hunter);
		}
		Door door = run.gates.at(hit.getBlockPos());
		Gates.Lock lock = door == null ? null : run.gates.read(door, hunter);
		return lock == null ? null : lock.text();
	}

	private DungeonPayloads.MapView map() {
		int shift = run.site.originX;
		List<DungeonPayloads.RoomView> rooms = run.places.stream().filter(place -> place.visited)
				.map(place -> new DungeonPayloads.RoomView(place.id, place.room.kind, place.room.x - shift, place.room.z, place.room.rx, place.room.rz, place.state.ordinal())).toList();
		List<DungeonPayloads.PathView> paths = new ArrayList<>();
		for (Door door : run.doors) {
			Link link = door.link;
			if (!door.seen || link.path == null || link.secret && !door.open) {
				continue;
			}
			int step = Math.max(1, link.path.length / 200);
			List<Integer> points = new ArrayList<>();
			for (int k = 0; k < link.path.length; k += step) {
				points.add(link.path[k][0] - shift);
				points.add(link.path[k][2]);
			}
			String lock = door.open ? "" : "key".equals(link.lock) ? link.key : link.lock;
			paths.add(new DungeonPayloads.PathView(lock, points));
		}
		return new DungeonPayloads.MapView(rooms, paths);
	}

	// Barra do chefe

	private void refreshBars() {
		for (Place place : run.places) {
			Foe boss = place.active() ? place.boss : null;
			if (boss == null || boss.dead() || boss.fight != null && !boss.fight.ownBar()) {
				dropBar(place);
				continue;
			}
			ServerBossEvent bar = bars.computeIfAbsent(place, key -> new ServerBossEvent(UUID.randomUUID(), boss.name(), BossEvent.BossBarColor.RED,
					boss.fight == null ? BossEvent.BossBarOverlay.PROGRESS : BossEvent.BossBarOverlay.NOTCHED_6));
			bar.setProgress((float) Math.clamp(boss.share(), 0, 1));
			bar.setColor(boss.immune ? BossEvent.BossBarColor.WHITE : BossEvent.BossBarColor.RED);
			run.members().forEach(hunter -> bar.addPlayer(hunter.player()));
		}
	}

	void dropBar(Place place) {
		ServerBossEvent bar = bars.remove(place);
		if (bar != null) {
			bar.removeAllPlayers();
		}
	}

	void dropBars(Hunter hunter) {
		bars.values().forEach(bar -> bar.removePlayer(hunter.player()));
	}

	void close() {
		bars.values().forEach(ServerBossEvent::removeAllPlayers);
		bars.clear();
	}
}
