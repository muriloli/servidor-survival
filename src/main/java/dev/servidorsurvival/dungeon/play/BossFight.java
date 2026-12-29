package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.DungeonType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A luta final das masmorras épicas ou maiores. Os chefes de outros mods lutam com os ataques deles; nos demais, o corpo é
 * do jogo e os ataques são daqui. Todo ataque avisa antes e tem uma resposta.
 */
final class BossFight {
	static final String ORB = "dungeon_orb";
	/** Um tiro de chefe vale essa parte do golpe dele. */
	static final double ORB_SHARE = 0.5;

	/** Com o chefe de outro mod, só entram os ataques que não mexem no corpo dele. */
	private static final List<String> SCENERY = List.of("shock", "rain", "summon", "wall", "puddles");
	private static final int SHIELD_TICKS = 260;
	private static final Map<String, Integer> OPENINGS = Map.of("charge", 44, "leap", 26, "cleave", 50, "whirl", 36);

	/** O ataque em andamento: `wait` é o preparo e `time` o que falta. */
	private static final class Act {
		final String name;
		int wait;
		int time;
		final int total;
		Vec3 from = Vec3.ZERO;
		Vec3 to = Vec3.ZERO;
		boolean hit;

		Act(String name, int time) {
			this.name = name;
			this.time = time;
			total = time;
		}
	}

	/** O Wroughtnaut só sofre um golpe a cada vez que o machado prende, e pelas costas. São umas oito aberturas por luta. */
	private static final Map<String, Double> ARMORED = Map.of("wroughtnaut", 0.08);

	private final Run run;
	private final Foe foe;
	private final Place home;
	private final DungeonType.Boss data;
	private final int phases;
	/** O corpo é de outro mod e já sabe lutar. */
	private final boolean official;
	private int phase = 1;
	private int wait = 60;
	private int phasing;
	private int stun;
	private int guardUntil;
	private double lane;
	private String last = "";
	private @Nullable Act act;

	private BossFight(Run run, Foe foe, Place home, DungeonType.Boss data) {
		this.run = run;
		this.foe = foe;
		this.home = home;
		this.data = data;
		phases = Math.max(1, run.dungeon.rarity().phases());
		official = !EntityType.getKey(foe.body.getType()).getNamespace().equals("minecraft");
	}

	static void start(Run run, Place place) {
		DungeonType.Boss data = run.dungeon.type().boss;
		int rank = run.rank();
		double base = run.mob(data.mob()).damage(), cruel = run.has("tiranica") ? 1.15 : 1;
		boolean official = !EntityType.getKey(Foe.kind(data.mob())).getNamespace().equals("minecraft");
		double scale = official ? 1 : Math.min(data.scale(), Math.min((place.room.h - 2.5) / run.heightOf(data.mob()), 5.5 / run.widthOf(data.mob())));
		Foe foe = run.spawn(Spawn.of(data.mob()).at(place.center()).scale(scale).damage((0.8 + rank * 0.08) / Math.sqrt(base / 4) * cruel).boss(), place);
		double hp = (380 + rank * 160) * run.scale.health() * run.scale.boss() * run.bossRate * (run.has("tiranica") ? 1.3 : 1);
		if (official) {
			hp *= ARMORED.getOrDefault(data.mob(), 1.0);
		}
		foe.scaleHealth(hp / foe.maxHp());
		foe.body.setHealth((float) (foe.maxHp() * (1 - Math.min(0.4, place.tries * 0.08))));
		foe.body.setCustomName(Say.plain(data.name()));
		foe.body.setInvisible(data.mob().equals("fire_dragon") && !official);
		foe.fight = new BossFight(run, foe, place, data);
		place.boss = foe;
		run.message(Say.plain(data.name()), Say.plain(data.text()));
		run.sound("roar", foe.at());
	}

	/** Quanto cada golpe dessa raridade e dessa fase vale. */
	private double mean() {
		return (0.62 + run.rank() * 0.1) * (1 + (phase - 1) * 0.1);
	}

	private @Nullable Hunter prey() {
		return run.huntersIn(home).stream().min((a, b) -> Double.compare(a.at().distanceToSqr(foe.at()), b.at().distanceToSqr(foe.at()))).orElse(run.nearest(foe.at(), 60));
	}

	private double toward(Hunter hunter) {
		return Math.atan2(hunter.x() - foe.x(), hunter.z() - foe.z());
	}

	private Vec3 ground() {
		return new Vec3(foe.x(), home.room.y, foe.z());
	}

	/** Os chefes de outro mod já mostram a própria barra. */
	boolean ownBar() {
		return !official;
	}

	void tick() {
		if (foe.rising()) {
			return;
		}
		Hunter prey = prey();
		guard();
		if (stun > 0) {
			hold(true);
			if (--stun == 0) {
				foe.vulnerable = 1;
			}
			if (run.tick % 5 == 0) {
				run.level.sendParticles(ParticleTypes.CRIT, foe.x(), foe.y() + foe.body.getBbHeight() + 0.3, foe.z(), 4, 0.5, 0.1, 0.5, 0.05);
			}
			return;
		}
		if (phasing > 0) {
			hold(true);
			phasing--;
			return;
		}
		if (phase < phases && foe.share() < 1 - (double) phase / phases) {
			nextPhase();
			return;
		}
		if (prey == null) {
			hold(false);
			return;
		}
		if (act != null) {
			hold(!official);
			go(act, prey);
			return;
		}
		hold(false);
		if (wait-- > 0) {
			return;
		}
		List<String> options = new ArrayList<>(data.attacks().subList(0, Math.min(data.attacks().size(), 1 + phase + (phases == 1 ? 2 : 1))));
		options.removeIf(name -> name.equals(last) || official && !SCENERY.contains(name));
		if (options.isEmpty()) {
			wait = 60;
			return;
		}
		last = run.rng.pick(options);
		attack(last, prey);
		wait = Math.max(18, (official ? 160 : 46) - phase * 6);
	}

	private void hold(boolean still) {
		if (foe.body.isNoAi() != still) {
			foe.body.setNoAi(still);
		}
	}

	private void guard() {
		List<Fixture> shields = run.fittings.of(home, "escudo");
		foe.immune = phasing > 0 || guardUntil > run.tick && !shields.isEmpty();
		if (guardUntil == 0 || guardUntil > run.tick && !shields.isEmpty()) {
			return;
		}
		boolean broken = guardUntil > run.tick;
		guardUntil = 0;
		shields.forEach(run.fittings::remove);
		if (broken) {
			stagger(60);
		}
	}

	void onBroken(Fixture fixture) {
		if (fixture.is("escudo")) {
			run.streak(fixture.center(), foe.at().add(0, 1.5, 0), 0xb088ea);
		}
	}

	private void nextPhase() {
		phase++;
		phasing = 40;
		act = null;
		run.add(Zone.ring(ground(), 1, 17, 9).warn(20).damage(4).tone(Zone.Tone.DANGER).sound("roar"));
		run.drop(Drop.Kind.HEART, foe.at(), 5);
		run.message(Say.of("phase", phase), Component.empty());
	}

	/** Depois de um golpe pesado ele fica aberto. É a hora de bater. */
	private void stagger(int ticks) {
		stun = official ? 0 : ticks;
		foe.vulnerable = official ? 1 : 1.6;
		act = null;
	}

	private void act(String name, int time) {
		act = new Act(name, time);
	}

	private void attack(String name, Hunter prey) {
		double mean = mean();
		Vec3 ground = ground();
		switch (name) {
			case "charge" -> {
				lane = toward(prey);
				run.add(Zone.line(ground, lane, 17, Math.min(4, foe.body.getBbWidth() + 0.6)).warn(24).life(1).damage(0).tone(Zone.Tone.DANGER).onlyFoes().silent().owner(foe));
				act = new Act("charge", 24);
				act.wait = 24;
			}
			case "leap" -> {
				act = new Act("leap", 26);
				act.from = foe.at();
				act.to = new Vec3(prey.x(), home.room.y, prey.z());
				run.add(Zone.circle(act.to, 3).warn(26).life(2).damage(7 * mean).tone(Zone.Tone.DANGER).launch(8).sound("thud"));
			}
			case "shock" -> {
				for (int k = 0; k < Math.min(3, phase); k++) {
					run.add(Zone.ring(ground, 1, 17, 8.5).warn(22 + k * 16).damage(5 * mean).tone(Zone.Tone.STONE).sound("thud"));
				}
				act("hold", 22 + phase * 10);
			}
			case "rain" -> {
				for (int k = 0; k < 7 + phase * 2; k++) {
					boolean aimed = k % 3 == 0;
					run.after(k * 6, () -> {
						Hunter target = foe.dead() ? null : prey();
						if (target != null) {
							double dx = aimed ? 0 : run.rng.between(-5, 5), dz = aimed ? 0 : run.rng.between(-5, 5);
							run.add(Zone.circle(target.x() + dx, home.room.y, target.z() + dz, 1.7).warn(24).life(2).damage(4 * mean).tone(Zone.Tone.FIRE).look("fall"));
						}
					});
				}
				act("hold", 40);
			}
			case "summon" -> {
				Map<String, List<String>> pool = run.dungeon.type().mobs;
				int crowd = (int) run.foesOf(home).stream().filter(other -> !other.boss).count();
				for (int k = 0; k < 3 + phase - crowd; k++) {
					run.spawn(Spawn.of(run.rng.pick(pool.get(k % 2 == 1 ? "melee" : "swarm"))).health(0.7), home);
				}
				act("hold", 22);
			}
			case "beam" -> {
				double angle = toward(prey) - 0.9;
				for (int k = 0; k < (phase > 2 ? 2 : 1); k++) {
					run.add(Zone.line(ground, angle + k * Math.PI, 17, 0.9).follow(foe::at).warn(26).life(80).every(10).damage(2.5 * mean).turn(0.85).tone(Zone.Tone.MAGIC).look("beam").tall(3).sound("boom"));
				}
				act("hold", 104);
			}
			case "blink" -> {
				blink(prey.at().add(-Math.sin(prey.yaw()) * 2.6, 0, -Math.cos(prey.yaw()) * 2.6));
				run.add(Zone.circle(ground(), 3.2).follow(foe::at).warn(15).life(2).damage(6 * mean).tone(Zone.Tone.MAGIC));
				act("hold", 20);
			}
			case "pull" -> {
				run.add(Zone.circle(ground, 4).follow(foe::at).warn(46).life(2).damage(8 * mean).tone(Zone.Tone.DANGER).sound("thud"));
				act("pull", 44);
			}
			case "wall" -> walls(mean);
			case "shield" -> {
				for (int k = 0; k < Math.min(3, 1 + phase); k++) {
					run.fittings.add(home, "escudo", 14 * run.scale.health());
				}
				guardUntil = run.tick + SHIELD_TICKS;
				run.message(Say.of("shield.title"), Say.of("shield.text"));
				act("hold", 24);
			}
			case "puddles" -> {
				for (int k = 0; k < 4 + phase; k++) {
					Vec3 at = k == 0 ? prey.at() : run.randomSpot(home, 0.85);
					Zone zone = Zone.circle(at.x, home.room.y, at.z, 2.1).warn(26).life(130).every(18).damage(1.5 * mean).effect("slow").tone(Zone.Tone.POISON);
					run.add(k == 0 ? zone.sound("splash") : zone.silent());
				}
				act("hold", 20);
			}
			case "clones" -> {
				for (int k = 0; k < 2 + Math.min(2, phase); k++) {
					Foe copy = run.spawn(Spawn.of(foe.id).at(run.randomSpot(home, 0.7)).scale(foe.body.getScale()).damage(0.35).boss(), home);
					copy.boss = false;
					copy.illusion = true;
					copy.scaleHealth(1 / copy.maxHp());
					copy.body.setCustomName(foe.body.getCustomName());
				}
				blink(run.randomSpot(home, 0.7));
				act("hold", 26);
			}
			case "cleave" -> {
				lane = toward(prey);
				run.add(Zone.line(ground, lane, 9, 3.2).warn(22).life(2).damage(8 * mean).tone(Zone.Tone.DANGER));
				act("cleave", 25);
			}
			case "whirl" -> {
				run.add(Zone.circle(ground, 4.2).follow(foe::at).warn(20).life(60).every(12).damage(3 * mean).tone(Zone.Tone.DANGER).sound("wind"));
				act("whirl", 80);
			}
			case "frost" -> {
				lane = toward(prey);
				run.add(Zone.cone(ground, lane, 1.2, 12).warn(26).life(34).every(9).damage(2.2 * mean).effect("slow").tone(Zone.Tone.WATER).look("breath").tall(4).sound("wind"));
				act("breath", 62);
			}
			case "firestream" -> {
				lane = toward(prey);
				run.add(Zone.cone(ground, lane, 0.85, 18).warn(26).life(40).every(10).damage(3 * mean).tone(Zone.Tone.FIRE).look("breath").tall(5).sound("dragon"));
				act("breath", 68);
			}
			case "wingblast" -> {
				run.add(Zone.circle(ground, 6).warn(20).life(2).damage(7 * mean).tone(Zone.Tone.DANGER).launch(8).sound("wings"));
				act("wingblast", 44);
			}
			case "flyby" -> {
				lane = toward(prey);
				double reach = Math.max(home.room.rx, home.room.rz);
				Vec3 from = new Vec3(prey.x() - Math.sin(lane) * reach, home.room.y, prey.z() - Math.cos(lane) * reach);
				run.add(Zone.line(from, lane, reach * 2, 6).warn(48).life(56).every(12).damage(4 * mean).tone(Zone.Tone.FIRE).look("drape").tall(6).sound("fire"));
				run.sound("dragon", foe.at());
				act = new Act("flyby", 126);
				act.from = foe.at();
				act.to = prey.at();
			}
			case "fan" -> {
				int rounds = 1 + Math.min(2, phase);
				for (int r = 0; r < rounds; r++) {
					int round = r;
					run.after(16 + r * 13, () -> fan(round));
				}
				act("hold", 18 + rounds * 13);
			}
			case "spiral" -> {
				double start = run.rng.between(0, 6);
				int arms = phase > 2 ? 3 : 2;
				for (int k = 0; k < 26; k++) {
					double angle = start + k * 0.24;
					run.after(14 + k * 3, () -> {
						for (int a = 0; a < arms; a++) {
							orb(angle + a * Math.PI * 2 / arms, 7);
						}
					});
				}
				act("hold", 94);
			}
			default -> act("hold", 20);
		}
	}

	private void walls(double mean) {
		double angle = run.rng.range(0, 3) * Math.PI / 2, reach = Math.max(home.room.rx, home.room.rz) + 1;
		double sx = Math.cos(angle), sz = -Math.sin(angle);
		for (int k = 0; k < Math.min(3, 1 + phase); k++) {
			double gap = run.rng.between(-reach * 0.5, reach * 0.5);
			for (int half = 0; half < 2; half++) {
				double from = half == 0 ? -reach : gap + 1.8, to = half == 0 ? gap - 1.8 : reach;
				Vec3 at = home.center().add(-Math.sin(angle) * reach + sx * from, 0, -Math.cos(angle) * reach + sz * from);
				Zone wall = Zone.line(at, angle + Math.PI / 2, to - from, 1).warn(26 + k * 34).life((int) Math.ceil(reach * 2 / 0.32)).damage(5 * mean).tone(Zone.Tone.MAGIC).look("wall").tall(4).onTick(zone -> {
					zone.x += Math.sin(angle) * 0.32;
					zone.z += Math.cos(angle) * 0.32;
				});
				run.add(half == 0 ? wall.sound("wave") : wall.silent());
			}
		}
		act("hold", 40);
	}

	private void fan(int round) {
		Hunter target = foe.dead() ? null : prey();
		if (target == null) {
			return;
		}
		double base = toward(target);
		int count = 5 + phase;
		for (int k = 0; k < count; k++) {
			orb(base + (k - (count - 1) / 2.0) * 0.2 + round % 2 * 0.1, 10);
		}
		run.sound("cast", foe.at());
	}

	private void orb(double angle, double speed) {
		if (foe.dead()) {
			return;
		}
		Vec3 way = new Vec3(Math.sin(angle), 0, Math.cos(angle)).scale(speed / 20);
		SmallFireball ball = new SmallFireball(run.level, foe.body, way);
		double y = Math.min(foe.y() + foe.body.getBbHeight() * 0.5, home.room.y + 1.1);
		ball.snapTo(foe.x() + Math.sin(angle) * foe.body.getBbWidth() * 0.6, y, foe.z() + Math.cos(angle) * foe.body.getBbWidth() * 0.6, 0, 0);
		ball.accelerationPower = speed / 20 * 0.05;
		ball.setDeltaMovement(way);
		ball.addTag(ORB);
		run.level.addFreshEntity(ball);
	}

	/** Some e aparece perto do ponto, se houver chão. */
	private void blink(Vec3 to) {
		run.level.sendParticles(ParticleTypes.PORTAL, foe.x(), foe.y() + 1.5, foe.z(), 60, 0.8, 1.5, 0.8, 0.4);
		for (int reach = 0; reach < 3; reach++) {
			for (int k = 0; k < 4; k++) {
				BlockPos pos = BlockPos.containing(to.x + (k == 0 ? reach : k == 1 ? -reach : 0), home.room.y, to.z + (k == 2 ? reach : k == 3 ? -reach : 0));
				int y = run.floorAt(pos.getX(), pos.getY(), pos.getZ(), 2);
				if (y < 0 || !home.holds(pos.getX(), pos.getZ())) {
					continue;
				}
				foe.body.teleportTo(pos.getX() + 0.5, y, pos.getZ() + 0.5);
				run.sound("warp", foe.at());
				return;
			}
		}
	}

	private void face(double angle) {
		float yaw = (float) -Math.toDegrees(angle);
		foe.body.setYRot(yaw);
		foe.body.setYBodyRot(yaw);
		foe.body.setYHeadRot(yaw);
	}

	private void slide(double angle, double perSecond) {
		foe.body.move(MoverType.SELF, new Vec3(Math.sin(angle) * perSecond / 20, -0.2, Math.cos(angle) * perSecond / 20));
	}

	private void go(Act now, Hunter prey) {
		if (now.wait > 0) {
			now.wait--;
			face(lane);
			return;
		}
		now.time--;
		switch (now.name) {
			case "charge" -> {
				face(lane);
				slide(lane, 15);
				for (Hunter hunter : run.huntersIn(home)) {
					if (!now.hit && Math.hypot(hunter.x() - foe.x(), hunter.z() - foe.z()) < foe.body.getBbWidth() / 2 + 0.9 && Math.abs(hunter.y() - foe.y()) < 2) {
						now.hit = true;
						run.hurt(hunter, 7 * mean(), false);
						hunter.launch(8);
					}
				}
				if (foe.body.horizontalCollision || home.edge(foe.x(), foe.z()) > 0.92 || now.time <= 0) {
					run.sound("thud", foe.at());
					stagger(OPENINGS.get("charge"));
				}
			}
			case "leap" -> {
				double t = 1 - (double) now.time / now.total;
				double high = Math.sin(t * Math.PI) * Math.max(0, Math.min(5, home.room.h - foe.body.getBbHeight() - 1));
				Vec3 at = now.from.lerp(now.to, t).add(0, high, 0);
				foe.body.setPos(at.x, at.y, at.z);
				if (now.time <= 0) {
					foe.body.setPos(now.to.x, now.to.y, now.to.z);
					stagger(OPENINGS.get("leap"));
				}
			}
			case "pull" -> {
				face(toward(prey));
				for (Hunter hunter : run.huntersIn(home)) {
					if (hunter.at().distanceTo(foe.at()) > 1.5) {
						hunter.push(Math.atan2(foe.x() - hunter.x(), foe.z() - hunter.z()), 1.7);
					}
				}
			}
			case "cleave" -> {
				face(lane);
				if (now.time <= 0) {
					stagger(OPENINGS.get("cleave"));
				}
			}
			case "whirl" -> {
				if (now.time < 60) {
					face(now.time * 0.55);
					slide(toward(prey), 4.4);
				}
				if (now.time <= 0) {
					stagger(OPENINGS.get("whirl"));
				}
			}
			case "breath" -> face(lane);
			case "wingblast" -> {
				face(toward(prey));
				if (now.time < 26 && now.time > 8) {
					run.huntersIn(home).stream().filter(hunter -> hunter.at().distanceTo(foe.at()) < 16)
							.forEach(hunter -> hunter.push(Math.atan2(hunter.x() - foe.x(), hunter.z() - foe.z()), 1.8));
				}
			}
			case "flyby" -> flyby(now);
			default -> face(toward(prey));
		}
		if (act == now && now.time <= 0) {
			act = null;
		}
	}

	/** Sobe, cruza a arena cuspindo fogo por cima da faixa marcada e pousa cansado no meio. */
	private void flyby(Act now) {
		int t = now.total - now.time;
		double high = home.room.y + Math.min(10, home.room.h - foe.body.getBbHeight() - 1) + 3, reach = Math.max(home.room.rx, home.room.rz) + 8;
		Vec3 side = new Vec3(Math.sin(lane) * reach, 0, Math.cos(lane) * reach);
		Vec3 start = new Vec3(now.to.x, high, now.to.z).subtract(side), end = new Vec3(now.to.x, high, now.to.z).add(side);
		Vec3 at = t < 42 ? now.from.lerp(start, soft(t / 42.0)) : t < 92 ? start.lerp(end, (t - 42) / 50.0) : end.lerp(home.center(), soft((t - 92) / 34.0));
		double dx = at.x - foe.x(), dz = at.z - foe.z();
		if (Math.hypot(dx, dz) > 0.05) {
			face(Math.atan2(dx, dz));
		}
		foe.body.setPos(at.x, at.y, at.z);
		if (now.time <= 0) {
			stagger(50);
		}
	}

	boolean breathing() {
		return act != null && (act.name.equals("breath") && act.time < 42 || act.name.equals("flyby") && act.time < 78 && act.time > 38);
	}

	private static double soft(double t) {
		double k = Math.clamp(t, 0, 1);
		return k * k * (3 - 2 * k);
	}
}
