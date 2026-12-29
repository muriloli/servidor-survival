package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Catalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** O desafio de cada tipo de sala: como começa, o que conta como vencer e o que mostra na tela. */
final class Rooms {
	private static final Set<String> OPEN = Set.of("armadilhas", "sequencia", "tochas", "blocos");
	private static final Set<String> RULED = Set.of("horda", "selo", "elite", "minichefe", "sobreviver", "totens", "defesa", "fenda", "ritual", "almas", "armadilhas", "sequencia", "tochas", "blocos",
			"final", "chefe");
	private static final Set<String> REBUILT = Set.of("totem", "nucleo", "lanterna", "coracao", "cristal", "esporo");
	private static final int NOTE_TICKS = 14;

	private Rooms() {
	}

	static void start(Run run, Place place, Hunter first) {
		if (!RULED.contains(place.room.kind)) {
			place.state = Place.State.DONE;
			return;
		}
		place.state = Place.State.ACTIVE;
		place.timer = 20;
		if (!OPEN.contains(place.room.kind)) {
			run.gather(place, first);
			run.gates.bar(place, true);
		}
		begin(run, place);
		run.mechanic.onRoom(place);
		if (!place.is("chefe") && !place.is("minichefe")) {
			run.message(Say.of("room." + place.room.kind), Say.of("goal." + place.room.kind));
		}
	}

	private static void begin(Run run, Place place) {
		Hordes hordes = run.hordes;
		double budget = hordes.budget(place.room);
		switch (place.room.kind) {
			case "horda", "selo" -> firstWave(run, place, waves(run, place), budget);
			case "final" -> firstWave(run, place, run.dungeon.rarity().waves() + 1, budget);
			case "elite" -> {
				place.queue.addAll(hordes.compose(place.room, place.room.size, budget * 0.75, Hordes.formation("comitiva"), 3));
				place.wave = 1;
			}
			case "minichefe" -> veteran(run, place);
			case "sobreviver" -> {
				place.clock = place.length = 20 * (24 + run.rank() * 4);
				send(run, place, budget * 0.35, null);
			}
			case "totens" -> {
				List<Fixture> totems = run.fittings.of(place, "totem");
				for (Fixture totem : totems) {
					totem.hp = totem.maxHp = 42 * run.scale.health();
					totem.next = run.tick + run.rng.range(5, 40);
				}
				place.total = totems.size();
				place.wave = 1;
			}
			case "defesa" -> {
				place.core = run.fittings.of(place, "nucleo").getFirst();
				place.core.maxHp = place.core.hp = 60 * run.scale.damage();
				firstWave(run, place, 3, budget);
			}
			case "fenda" -> {
				place.clock = place.length = 20 * 18;
				send(run, place, budget * 0.4, Hordes.formation("enxame"));
			}
			case "ritual" -> {
				place.risen = new ArrayList<>();
				place.circle = Math.max(3.5, Math.min(place.room.rx, place.room.rz) - 1.5);
				firstWave(run, place, 2, budget);
			}
			case "almas" -> {
				place.need = 8 + run.rank() * 2 + 4 * (run.groupSize() - 1);
				send(run, place, budget * 0.4, null);
			}
			case "sequencia" -> {
				int bells = run.fittings.of(place, "sino").size();
				place.song = IntStream.range(0, Math.min(6, 3 + run.rank() / 2)).mapToObj(k -> run.rng.range(0, bells - 1)).toList();
			}
			case "chefe" -> BossFight.start(run, place);
			default -> {
			}
		}
	}

	/** Verdadeiro quando o desafio foi vencido. */
	static boolean tick(Run run, Place place) {
		double budget = run.hordes.budget(place.room);
		List<Foe> alive = run.foesOf(place);
		return switch (place.room.kind) {
			case "horda", "selo" -> fight(run, place, waves(run, place), budget, null);
			case "final" -> fight(run, place, run.dungeon.rarity().waves() + 1, budget, Hordes.formation("comitiva"));
			case "elite" -> {
				drain(run, place);
				Foe elite = alive.stream().filter(foe -> foe.elite).findFirst().orElse(null);
				place.hud = elite == null ? new Place.Hud(Say.of("hud.escort"), 0) : new Place.Hud(elite.name(), elite.share());
				yield place.queue.isEmpty() && alive.isEmpty();
			}
			case "minichefe" -> {
				place.hud = new Place.Hud(place.boss.name(), place.boss.dead() ? 0 : place.boss.share());
				yield place.boss.dead() && alive.isEmpty();
			}
			case "sobreviver" -> {
				drain(run, place);
				place.clock--;
				if (place.clock % 110 == 0 && place.clock > 60) {
					send(run, place, budget * 0.24, null);
				}
				place.hud = new Place.Hud(Say.of("hud.survive", seconds(place.clock)), (double) place.clock / place.length);
				yield place.clock <= 0;
			}
			case "totens" -> totems(run, place, alive);
			case "defesa" -> defend(run, place, budget);
			case "fenda" -> {
				drain(run, place);
				if (place.killed > place.counted) {
					place.clock = Math.min(place.length, place.clock + (place.killed - place.counted) * 9);
					place.counted = place.killed;
				}
				place.clock--;
				place.rift = Math.min(1, place.rift + 0.004);
				if (alive.size() + place.queue.size() < 4 && place.clock > 60 && place.wave < 8) {
					send(run, place, budget * 0.28, null);
				}
				place.hud = new Place.Hud(Say.of("hud.rift", place.killed), (double) place.clock / place.length);
				if (place.clock > 0 && !(place.wave >= 8 && place.queue.isEmpty() && alive.isEmpty())) {
					yield false;
				}
				run.members().forEach(hunter -> hunter.coins += place.killed * 2);
				yield true;
			}
			case "ritual" -> ritual(run, place, alive);
			case "almas" -> {
				drain(run, place);
				if (alive.size() + place.queue.size() < 3 && run.tick % 40 == 0) {
					send(run, place, budget * 0.25, null);
				}
				place.hud = new Place.Hud(Say.of("hud.souls", place.given, place.need), (double) place.given / place.need);
				yield place.given >= place.need;
			}
			case "armadilhas" -> {
				place.hud = new Place.Hud(Say.of("hud.lever"), -1);
				yield place.pulled;
			}
			case "sequencia" -> bells(run, place);
			case "tochas" -> {
				List<Fixture> all = run.fittings.of(place, "braseiro");
				for (Fixture torch : all) {
					if (torch.lit > 0 && --torch.lit == 0) {
						run.fittings.refresh(torch);
					}
				}
				long lit = all.stream().filter(torch -> torch.lit > 0).count();
				place.hud = new Place.Hud(Say.of("hud.torches", lit, all.size()), (double) lit / all.size());
				yield lit == all.size();
			}
			case "blocos" -> {
				List<Fixture> plates = run.fittings.of(place, "placa"), stones = run.fittings.of(place, "bloco");
				long done = plates.stream().filter(plate -> stones.stream().anyMatch(stone -> stone.pos.equals(plate.pos))).count();
				place.hud = new Place.Hud(Say.of("hud.plates", done, plates.size()), (double) done / Math.max(1, plates.size()));
				yield done == plates.size();
			}
			case "chefe" -> place.boss.dead();
			default -> true;
		};
	}

	private static int waves(Run run, Place place) {
		return Math.max(2, run.dungeon.rarity().waves() + (place.room.size == 'S' ? -1 : 0));
	}

	private static int seconds(int ticks) {
		return Math.max(0, Math.ceilDiv(ticks, 20));
	}

	/** Põe na fila uma onda nova. Os mobs saem aos poucos, até o limite de uma vez só. */
	static void send(Run run, Place place, double budget, Hordes.Formation formation) {
		place.wave++;
		place.queue.addAll(run.hordes.compose(place.room, place.room.size, budget, formation == null ? run.hordes.pick(place.room) : formation, place.wave));
		run.mechanic.onWave(place);
	}

	private static void drain(Run run, Place place) {
		if (place.queue.isEmpty() || run.tick % 4 != 0) {
			return;
		}
		char size = place.room.size;
		int limit = run.scale.atOnce() + (size == 'L' || size == 'B' ? 3 : size == 'S' ? -1 : 0);
		if (run.foesOf(place).size() >= limit) {
			return;
		}
		Place.Ticket ticket = place.queue.poll();
		run.spawn(Spawn.of(ticket.mob()).formation(ticket.formation()).traits(ticket.traits()), place);
	}

	/** Quanto mais o grupo apanhou, mais longa a pausa até a próxima onda. */
	private static int pause(Run run) {
		return (int) Math.round(24 + run.stress * 70);
	}

	private static void firstWave(Run run, Place place, int total, double budget) {
		send(run, place, budget / total * 0.8, null);
		place.sent = place.queue.size();
		place.timer = pause(run);
	}

	private static boolean fight(Run run, Place place, int total, double budget, Hordes.Formation last) {
		drain(run, place);
		int left = run.foesOf(place).size(), waiting = place.queue.size();
		place.hud = new Place.Hud(Say.of("hud.wave", Math.max(1, place.wave), total), (Math.max(1, place.wave) - 1 + (1 - (double) (left + waiting) / Math.max(1, place.sent))) / total);
		if (waiting > 0 || left > (place.wave < total ? 1 : 0)) {
			return false;
		}
		if (place.wave >= total) {
			return left == 0;
		}
		if (place.timer-- > 0) {
			return false;
		}
		send(run, place, budget / total * (0.75 + place.wave * 0.25), place.wave == total - 1 ? last : null);
		place.sent = place.queue.size() + left;
		place.timer = pause(run);
		return false;
	}

	private static void veteran(Run run, Place place) {
		List<String> pool = run.dungeon.type().mobs.get("brute").stream().filter(id -> run.heightOf(id) * 1.4 < place.room.h).toList();
		String id = pool.isEmpty() ? run.dungeon.type().mobs.get("melee").getFirst() : run.rng.pick(pool);
		Catalog.Mob mob = run.mob(id);
		Foe foe = run.spawn(Spawn.of(id).at(run.hordes.spot(place, "cerco", mob)).scale(1.35).health(7 / Math.max(1, mob.hp() / 40) * (run.has("tiranica") ? 1.3 : 1)).damage(1.1).boss(), place);
		foe.mini = true;
		foe.body.setCustomName(Say.of("veteran", foe.body.getType().getDescription()));
		place.boss = foe;
		run.message(foe.name(), Component.empty());
	}

	private static boolean totems(Run run, Place place, List<Foe> alive) {
		List<Fixture> totems = run.fittings.of(place, "totem");
		for (Fixture totem : totems) {
			if (run.tick < totem.next || alive.size() >= run.scale.atOnce()) {
				continue;
			}
			totem.next = run.tick + 85;
			Map<String, List<String>> pools = run.dungeon.type().mobs;
			run.spawn(Spawn.of(run.rng.pick(pools.get(run.rng.chance(0.7) ? "melee" : "swarm"))).at(run.beside(totem.pos)), place);
		}
		place.hud = new Place.Hud(Say.of("hud.totems", totems.size()), totems.stream().mapToDouble(totem -> totem.hp / totem.maxHp).sum() / Math.max(1, place.total));
		return totems.isEmpty() && alive.isEmpty();
	}

	private static boolean defend(Run run, Place place, double budget) {
		boolean done = fight(run, place, 3, budget, null);
		Fixture core = place.core;
		// No jogo os mobs só atacam jogadores, então quem encosta no núcleo o desgasta.
		if (run.tick % 20 == 0) {
			for (Foe foe : run.foesOf(place)) {
				if (Math.hypot(foe.x() - core.x(), foe.z() - core.z()) < 3 + foe.body.getBbWidth() / 2) {
					core.hp -= foe.damage;
					run.sound("hit", core.x(), core.pos.getY(), core.z());
				}
			}
		}
		if (run.tick % 40 == 0) {
			run.foesOf(place).stream().filter(foe -> foe.body.getId() % 2 == 0).forEach(foe -> foe.body.getNavigation().moveTo(core.x(), core.pos.getY(), core.z(), 1.1));
		}
		place.hud = new Place.Hud(Say.of("hud.core", place.wave), Math.max(0, core.hp / core.maxHp));
		if (core.hp > 0) {
			return done;
		}
		place.failed = true;
		run.fittings.remove(core);
		run.sound("break", core.x(), core.pos.getY(), core.z());
		run.message(Say.of("core_broken.title"), Say.of("core_broken.text"));
		return true;
	}

	private static boolean ritual(Run run, Place place, List<Foe> alive) {
		for (Hunter hunter : run.hunters()) {
			if (hunter.place == place && Math.hypot(hunter.x() - place.x(), hunter.z() - place.z()) > place.circle + 0.5 && run.tick % 20 == 0) {
				run.hurt(hunter, 1.5, true);
			}
		}
		for (Foe foe : alive) {
			double dx = place.x() - foe.x(), dz = place.z() - foe.z();
			if (Math.hypot(dx, dz) > place.circle - 0.5) {
				foe.push(Math.atan2(dx, dz), 1.6);
			}
		}
		if (run.tick % 8 == 0) {
			run.ringOfDust(place.center(), place.circle, 0xc03a44);
		}
		drain(run, place);
		place.hud = new Place.Hud(Say.of(place.second ? "hud.returned" : "hud.circle"), place.second ? 0.5 : 1);
		if (!place.queue.isEmpty() || !alive.isEmpty()) {
			return false;
		}
		if (place.second) {
			return true;
		}
		if (place.timer-- > 0) {
			return false;
		}
		place.second = true;
		List<Place.Body> bodies = place.risen.subList(Math.max(0, place.risen.size() - 12), place.risen.size());
		place.risen = null;
		for (Place.Body body : bodies) {
			Foe foe = run.spawn(Spawn.of(body.mob()).at(body.at()).health(0.6), place);
			foe.split = true;
			foe.ghost = true;
		}
		return bodies.isEmpty();
	}

	static boolean listening(Place place) {
		return place.play >= place.song.size() * NOTE_TICKS + 10;
	}

	private static boolean bells(Run run, Place place) {
		if (!listening(place)) {
			if (place.play >= 10 && (place.play - 10) % NOTE_TICKS == 0) {
				ring(run, run.fittings.of(place, "sino").get(place.song.get((place.play - 10) / NOTE_TICKS)));
			}
			place.play++;
			place.idle = 0;
			place.hud = new Place.Hud(Say.of("hud.listen"), -1);
		} else {
			if (++place.idle > 200) {
				place.play = 0;
				place.said = 0;
			}
			place.hud = new Place.Hud(Say.of("hud.repeat", place.said, place.song.size()), (double) place.said / place.song.size());
		}
		return place.said >= place.song.size();
	}

	private static void ring(Run run, Fixture bell) {
		float[] pitches = {0.7f, 0.9f, 1.15f, 1.45f};
		run.sound("bell", bell.center(), pitches[bell.prop.order & 3]);
		run.level.sendParticles(ParticleTypes.NOTE, bell.x(), bell.pos.getY() + 1.2, bell.z(), 4, 0.3, 0.2, 0.3, 0.1);
	}

	static void answer(Run run, Place place, Fixture bell) {
		ring(run, bell);
		place.idle = 0;
		if (place.song.get(place.said) == bell.prop.order) {
			place.said++;
			return;
		}
		place.said = 0;
		place.play = 0;
		for (int k = run.foesOf(place).size(); k < 2; k++) {
			run.spawn(Spawn.of(run.rng.pick(run.dungeon.type().mobs.get("swarm"))), place).minion = true;
		}
	}

	/** Depois que todos caem no meio de uma sala, ela recomeça do zero. */
	static void reset(Run run, Place place) {
		run.gates.bar(place, false);
		place.restart();
		for (Fixture fixture : List.copyOf(run.fixtures)) {
			if (fixture.room != place.id) {
				continue;
			}
			if (fixture.is("escudo")) {
				run.fittings.remove(fixture);
			} else if (REBUILT.contains(fixture.type)) {
				run.fittings.revive(fixture);
			}
		}
		run.gates.bar(place, false);
	}

	static void reward(Run run, Place place) {
		Vec3 center = place.center().add(0, 0.5, 0);
		if (place.last()) {
			Prizes.Medal medal = run.medal();
			for (int k = 0; k < 1 + (medal == null ? 0 : medal.chests()); k++) {
				run.fittings.add(place, "bau", 0).reward = "final";
			}
			run.fittings.add(place, "descida", 0);
			run.message(run.dungeon.type().boss != null ? Say.of("won.boss", run.dungeon.type().boss.name()) : Say.of("won.title"),
					medal == null ? Say.of("won.no_medal") : Say.of("won.medal", Say.of("medal." + medal.id())));
			run.conquered(place);
			return;
		}
		if (place.room.holdsKey != null || place.room.holdsBossKey) {
			Fixture prize = run.fittings.add(place, "premio", 0);
			prize.reward = place.room.holdsKey != null ? "key" : "bossKey";
			prize.key = place.room.holdsKey == null ? "" : place.room.holdsKey;
			return;
		}
		if (place.failed || place.room.reward == null) {
			return;
		}
		switch (place.room.reward) {
			case "seal" -> {
			}
			case "coins" -> {
				for (int k = 0; k < 8; k++) {
					run.drop(Drop.Kind.COIN, center, 3);
				}
			}
			case "potion" -> run.members().forEach(hunter -> run.drop(Drop.Kind.FLASK, center, 1));
			case "loot" -> run.fittings.add(place, "bau", 0).reward = "sala";
			default -> run.fittings.add(place, "premio", 0).reward = "blessing";
		}
	}
}
