package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Num;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Joga uma masmorra sozinho pelo mesmo caminho de um jogador: abre portas, resolve as salas, luta e pega os prêmios. */
public final class AutoPlayer {
	private static final Set<String> BREAKABLE = Set.of("totem", "lanterna", "coracao", "cristal", "escudo");
	private static final int PATIENCE = 3;
	private static final Set<String> LAST = Set.of("portal", "descida", "passagem", "fonte", "banca");
	private static final int ROOM_LIMIT = 20 * 240;

	private final ServerPlayer player;
	private final Map<String, Integer> kinds = new LinkedHashMap<>();
	private int inRoom;
	private String stuck = "";

	private final Map<Fixture, Integer> used = new HashMap<>();

	public AutoPlayer(ServerPlayer player) {
		this.player = player;
	}

	public static boolean inside(ServerPlayer player) {
		return Runs.of(player) != null;
	}

	/** Põe o jogador voando na frente da criatura gigante, olhando para ela. */
	public static void face(ServerPlayer player, double distance, double height) {
		Titan titan = Runs.of(player).titan;
		double x = titan.x + Math.sin(titan.yaw) * distance, y = titan.y + height, z = titan.z + Math.cos(titan.yaw) * distance;
		player.setGameMode(GameType.SPECTATOR);
		player.teleportTo(player.level(), x, y, z, Set.of(), (float) Math.toDegrees(Math.PI - titan.yaw), 0, true);
	}

	/** Uma área de perigo de cada aparência em volta do jogador, vista de cima. */
	public static void showDangers(ServerPlayer player, int warn) {
		Run run = Runs.of(player);
		Vec3 at = run.hunter(player.getUUID()).checkpoint;
		List<Zone> zones = List.of(Zone.circle(at.add(-8, 0, -6), 2).tone(Zone.Tone.STONE).look("fall"), Zone.circle(at.add(-3, 0, -6), 2).tone(Zone.Tone.STORM).look("bolt"),
				Zone.circle(at.add(2, 0, -6), 1.4).tone(Zone.Tone.STEAM).look("column"), Zone.circle(at.add(7, 0, -6), 2.4).tone(Zone.Tone.POISON).look("mist"),
				Zone.circle(at.add(-8, 0, 0), 2).tone(Zone.Tone.HONEY).look("honey"), Zone.circle(at.add(-4, 0, 0), 1).tone(Zone.Tone.DANGER).look("cart"),
				Zone.line(at.add(-1, 0, -3), 0, 6, 1).tone(Zone.Tone.MAGIC).look("beam"), Zone.line(at.add(1, 0, -3), 0, 6, 1).tone(Zone.Tone.MAGIC).look("wall"),
				Zone.line(at.add(3, 0, -3), 0, 6, 1.6).tone(Zone.Tone.WATER).look("wave"), Zone.line(at.add(5, 0, -3), 0, 6, 0.9).tone(Zone.Tone.DANGER).look("dart"),
				Zone.line(at.add(8, 0, -3), 0, 6, 0.7).tone(Zone.Tone.COPPER).look("hand"), Zone.cone(at.add(-6, 0, 4), 0, 1.2, 6).tone(Zone.Tone.FIRE).look("breath"),
				Zone.circle(at.add(4, 0, 7), 3.5).tone(Zone.Tone.FIRE).look("drape"));
		zones.forEach(zone -> run.add(zone.warn(warn).life(200).damage(0).silent()));
		player.setGameMode(GameType.SPECTATOR);
		player.teleportTo(player.level(), at.x, at.y + 11, at.z + 13, Set.of(), 180, 48, true);
	}

	/** Um passo. Verdadeiro quando terminou, com sucesso ou não. */
	public boolean step() {
		Run run = Runs.of(player);
		Hunter hunter = run == null ? null : run.hunter(player.getUUID());
		if (hunter == null) {
			stuck = "saiu da masmorra";
			return true;
		}
		player.setHealth(player.getMaxHealth());
		player.getFoodData().setFoodLevel(20);
		if (hunter.choice != null) {
			Board.answer(hunter, hunter.choice.id(), 0);
		}
		if (!hunter.up()) {
			return false;
		}
		if (run.won) {
			return true;
		}
		if (hunter.place.active()) {
			if (++inRoom > ROOM_LIMIT) {
				stuck = "sala " + hunter.place.room.kind + " não terminou: onda " + hunter.place.wave + ", " + run.foesOf(hunter.place).stream()
						.map(foe -> foe.id + (foe.immune ? "*" : "") + " " + (int) foe.body.getHealth() + " em " + foe.body.blockPosition().toShortString()).toList() + " fila " + hunter.place.queue.size();
				return true;
			}
			play(run, hunter, hunter.place);
			return false;
		}
		Place left = run.places.stream().filter(place -> place.active() && !place.room.wild).findFirst().orElse(null);
		if (left != null) {
			run.moveTo(hunter, left.center());
			hunter.place = left;
			return false;
		}
		if (inRoom > 0) {
			kinds.merge(hunter.place.room.kind, 1, Integer::sum);
		}
		inRoom = 0;
		if (run.tick % 4 != 0) {
			return false;
		}
		return !explore(run, hunter);
	}

	private boolean explore(Run run, Hunter hunter) {
		Set<Place> reached = reached(run);
		for (Fixture fixture : List.copyOf(run.fixtures)) {
			Place place = run.places.get(fixture.room);
			if (!fixture.gone && reached.contains(place) && !LAST.contains(fixture.type) && place.state == Place.State.DONE && run.fittings.label(fixture, hunter) != null && used.merge(fixture, 1, Integer::sum) <= PATIENCE) {
				run.moveTo(hunter, run.beside(fixture.pos));
				hunter.place = place;
				run.fittings.use(fixture, hunter);
				return true;
			}
		}
		for (Door door : run.doors) {
			Place near = run.places.get(door.link.a), far = run.places.get(door.link.b);
			if (door.open || !reached.contains(near) && !reached.contains(far)) {
				continue;
			}
			hunter.place = reached.contains(near) ? near : far;
			if (door.link.secret) {
				run.gates.hit(door);
				return true;
			}
			Gates.Lock lock = run.gates.read(door, hunter);
			if (lock != null && lock.opens()) {
				run.gates.use(door, hunter);
				return true;
			}
		}
		Place next = reached.stream().filter(place -> place.state == Place.State.IDLE).min(Comparator.comparing(Place::last).thenComparing(place -> place.room.depth)).orElse(null);
		if (next == null) {
			stuck = "sem sala para entrar; " + reached.size() + " de " + run.places.size() + " alcançadas, chaves " + run.gates.keys() + ", selos " + run.seals + "/" + run.sealsNeeded() + ", chave final " + run.bossKey;
			return false;
		}
		run.moveTo(hunter, next.room.wild ? next.center() : run.randomSpot(next, 0.4));
		return true;
	}

	private static Set<Place> reached(Run run) {
		Set<Place> seen = new HashSet<>();
		ArrayDeque<Place> queue = new ArrayDeque<>(List.of(run.places.get(run.dungeon.plan().entrance)));
		for (Place at = queue.poll(); at != null; at = queue.poll()) {
			if (!seen.add(at)) {
				continue;
			}
			for (int index : at.room.links) {
				Door door = run.doors.get(index);
				if (door.open) {
					queue.add(run.places.get(door.link.other(at.id)));
				}
			}
		}
		return seen;
	}

	private void play(Run run, Hunter hunter, Place place) {
		switch (place.room.kind) {
			case "armadilhas" -> run.fittings.of(place, "alavanca").stream().filter(lever -> !lever.prop.reset).findFirst().ifPresent(lever -> touch(run, hunter, lever));
			case "tochas" -> run.fittings.of(place, "braseiro").stream().filter(torch -> torch.lit <= 0).findFirst().ifPresent(torch -> touch(run, hunter, torch));
			case "sequencia" -> {
				if (Rooms.listening(place) && run.tick % 5 == 0) {
					run.fittings.of(place, "sino").stream().filter(bell -> bell.prop.order == place.song.get(place.said)).findFirst().ifPresent(bell -> touch(run, hunter, bell));
				}
			}
			case "blocos" -> push(run, hunter, place);
			case "almas" -> {
				if (hunter.souls > 0) {
					touch(run, hunter, run.fittings.of(place, "calice").getFirst());
				}
			}
			default -> {
			}
		}
		if (run.tick % 8 != 0) {
			return;
		}
		run.fixtures.stream().filter(fixture -> fixture.room == place.id && !fixture.gone && BREAKABLE.contains(fixture.type)).findFirst().ifPresent(fixture -> run.fittings.hurt(fixture, 25));
		Foe foe = run.foesOf(place).stream().filter(target -> !target.rising() && !target.immune).min(Comparator.comparingDouble(target -> target.at().distanceToSqr(hunter.at()))).orElse(null);
		if (foe != null) {
			boolean armored = foe.id.equals("wroughtnaut");
			Vec3 spot = armored ? around(run, foe) : run.beside(foe.body.blockPosition());
			if (place.holds(spot.x, spot.z) && (armored || hunter.at().distanceTo(foe.at()) > 3)) {
				run.moveTo(hunter, spot);
			}
			foe.body.invulnerableTime = 0;
			foe.body.hurtServer(run.level, player.damageSources().playerAttack(player), armored ? 9 : (float) Math.max(12, foe.maxHp() * (foe.boss ? 0.03 : 0.4)));
		}
	}

	/** Na frente dele até o machado prender, depois um lado das costas de cada vez: o mod recusa um dos dois conforme a direção. */
	private static Vec3 around(Run run, Foe foe) {
		boolean open = axeStuck(foe);
		float side = open ? run.tick % 16 < 8 ? 30 : -30 : 0;
		return foe.at().subtract(Vec3.directionFromRotation(0, foe.body.yBodyRot + side).scale(open ? 2 : -3));
	}

	/** O Wroughtnaut do Mowzie's Mobs só pode ser ferido nesse instante. O mod não faz parte da compilação. */
	private static boolean axeStuck(Foe foe) {
		try {
			return foe.body.getClass().getField("vulnerable").getBoolean(foe.body);
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	private static void push(Run run, Hunter hunter, Place place) {
		if (run.tick % 6 != 0) {
			return;
		}
		for (Fixture stone : run.fittings.of(place, "bloco")) {
			int[] way = Num.DIRS[stone.prop.solution[0]];
			int gone = Math.abs(stone.pos.getX() - stone.prop.home[0]) + Math.abs(stone.pos.getZ() - stone.prop.home[1]);
			if (gone < stone.prop.solution[1]) {
				run.moveTo(hunter, Vec3.atBottomCenterOf(stone.pos.offset(-way[0], 0, -way[1])));
				run.fittings.use(stone, hunter);
				return;
			}
		}
	}

	private static void touch(Run run, Hunter hunter, Fixture fixture) {
		run.moveTo(hunter, run.beside(fixture.pos));
		run.fittings.use(fixture, hunter);
	}

	public String report() {
		Run run = Runs.of(player);
		String rooms = kinds.entrySet().stream().map(entry -> entry.getKey() + (entry.getValue() > 1 ? "×" + entry.getValue() : "")).collect(Collectors.joining(" "));
		return (stuck.isEmpty() ? "ok" : "TRAVOU: " + stuck) + " | tempo " + (run == null ? 0 : run.time / 20) + " s | " + rooms;
	}

	public boolean won() {
		Run run = Runs.of(player);
		return stuck.isEmpty() && run != null && run.won;
	}

	public void leave() {
		Run run = Runs.of(player);
		if (run != null) {
			run.leave(run.hunter(player.getUUID()), run.won);
		}
	}
}
