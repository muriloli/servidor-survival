package dev.servidorsurvival.dungeon.play;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Regras das masmorras gigantes: a criatura do portal está lá dentro e age sobre o terreno inteiro. */
final class GiantMechanics {
	private GiantMechanics() {
	}

	static void addTo(Map<String, Supplier<Mechanic>> all) {
		all.put("slam", Slam::new);
		all.put("dark", Dark::new);
		all.put("exhale", Exhale::new);
		all.put("watched", Watched::new);
		all.put("dragonfire", Dragonfire::new);
		all.put("beat", Beat::new);
		all.put("tentacles", Tentacles::new);
	}

	private abstract static class Giant extends Mechanic {
		protected Titan titan;

		@Override
		protected void setup() {
			titan = run.titan;
		}

		protected final boolean fighting() {
			return run.finalPlace().active();
		}

		protected final boolean outside(Hunter hunter) {
			return hunter.place.room.wild || hunter.place == run.finalPlace() && fighting();
		}

		/** Alguém que a criatura consegue ver agora. */
		protected final @Nullable Hunter prey() {
			List<Hunter> seen = run.hunters().stream().filter(this::outside).toList();
			return seen.isEmpty() ? null : run.rng.pick(seen);
		}

		protected final int lamp(Hunter hunter) {
			return run.level.getBrightness(LightLayer.BLOCK, BlockPos.containing(hunter.x(), hunter.y() + 1, hunter.z()));
		}
	}

	/** A mão desce sobre alguém e fica um instante no chão. */
	private static final class Slam extends Giant {
		private int wait = 420;
		private int step = -1;
		private Vec3 target = Vec3.ZERO;

		@Override
		protected void tick() {
			if (step < 0) {
				titan.x = Titan.ease(titan.x, titan.home.x, 0.03);
				titan.z = Titan.ease(titan.z, titan.home.z, 0.03);
				titan.y = Titan.ease(titan.y, titan.home.y + Math.sin(run.tick * 0.02) * 2, 0.05);
				titan.awake = Titan.ease(titan.awake, 0.25, 0.05);
				Hunter prey = prey();
				if (prey != null && --wait <= 0) {
					step = 0;
					target = prey.at();
					run.sound("push", target);
				}
				return;
			}
			step++;
			if (step <= 46) {
				titan.x = Titan.ease(titan.x, target.x, 0.12);
				titan.z = Titan.ease(titan.z, target.z, 0.12);
				titan.y = Titan.ease(titan.y, target.y + 26, 0.1);
				titan.yaw = Titan.ease(titan.yaw, Math.atan2(target.x - titan.home.x, target.z - titan.home.z), 0.12);
				titan.awake = Titan.ease(titan.awake, 1, 0.08);
				if (step == 8) {
					run.add(Zone.circle(target, 6.5).warn(48).life(2).damage(9).all(3).tall(8).tone(Zone.Tone.MAGIC).look("drape").sound("slam"));
				}
			} else if (step <= 56) {
				titan.y = Titan.ease(titan.y, target.y - 1, (step - 46) / 10.0);
				titan.awake = Titan.ease(titan.awake, 0.45, 0.3);
			} else if (step > 92) {
				step = -1;
				wait = fighting() ? 210 : 330;
			}
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			return step > 0 && step <= 56 ? Meter.threat(Say.of("meter.hand"), step / 56.0) : null;
		}
	}

	/** Fora da luz a mata percebe você e manda rangentes. */
	private static final class Dark extends Giant {
		private final Map<Hunter, Double> gloom = new HashMap<>();

		@Override
		protected void tick() {
			titan.awake = Titan.ease(titan.awake, fighting() ? 1 : 0, 0.03);
		}

		@Override
		protected void tick(Hunter hunter) {
			double now = gloom.getOrDefault(hunter, 0.0);
			now = !outside(hunter) ? Math.max(0, now - 0.01) : Math.clamp(now + (lamp(hunter) >= 4 ? -0.02 : 1.0 / (fighting() ? 800 : 520)), 0, 1);
			if (now >= 1) {
				now = 0.25;
				hunted(hunter);
			}
			gloom.put(hunter, now);
		}

		private void hunted(Hunter hunter) {
			run.sound("roar", hunter.at());
			double start = run.rng.between(0, Math.PI * 2);
			for (int k = 0; k < 3; k++) {
				for (int reach = 9; reach > 3; reach--) {
					int x = (int) Math.floor(hunter.x() + Math.sin(start + k * 2.1) * reach), z = (int) Math.floor(hunter.z() + Math.cos(start + k * 2.1) * reach);
					int y = run.floorAt(x, (int) Math.floor(hunter.y()), z, 3);
					if (y >= 0) {
						run.spawn(Spawn.of("creaking").at(new Vec3(x + 0.5, y, z + 0.5)).health(0.7), hunter.place).minion = true;
						break;
					}
				}
			}
		}

		@Override
		protected void onRespawn(Hunter hunter) {
			gloom.remove(hunter);
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			double now = gloom.getOrDefault(hunter, 0.0);
			return now > 0.15 ? Meter.threat(Say.of("meter.woods"), now) : null;
		}
	}

	/** A montanha puxa o ar e sopra. Só teto ou fogo salvam; quem congela precisa golpear para sair. */
	private static final class Exhale extends Giant {
		private static final int INHALE = 84, GUST = 7, ICED = 50, HIT = 14;
		private final Map<Hunter, Integer> iced = new HashMap<>();
		private int wait = 360;
		private int blow;
		private double front;
		private List<Hunter> met = List.of();

		private boolean sheltered(Hunter hunter) {
			return run.covered(hunter.player()) || lamp(hunter) >= 10;
		}

		private double far(double x, double z) {
			return Math.hypot(x - titan.home.x, z - titan.home.z);
		}

		@Override
		protected void tick() {
			iced.replaceAll((hunter, left) -> left - 1);
			iced.values().removeIf(left -> left <= 0);
			iced.keySet().forEach(hunter -> hunter.player().setTicksFrozen(200));
			if (blow == 0) {
				titan.awake = Titan.ease(titan.awake, 0, 0.04);
				if (prey() != null && --wait <= 0) {
					blow = 1;
					met = new ArrayList<>();
				}
				return;
			}
			int step = blow++ - INHALE;
			titan.awake = Titan.ease(titan.awake, step < 0 ? 0.6 : 1, 0.06);
			if (step < 0) {
				inhale(step);
				return;
			}
			if (step == 0) {
				run.hunters().forEach(hunter -> run.sound("dragon", hunter.at()));
			}
			double before = front;
			front = step * GUST;
			if (step % 2 == 0) {
				run.board.mood("blizzard", front, titan.home.x, titan.home.y, titan.home.z);
			}
			for (Hunter hunter : run.hunters()) {
				if (outside(hunter) && !met.contains(hunter) && far(hunter.x(), hunter.z()) <= front) {
					met.add(hunter);
					if (!sheltered(hunter)) {
						iced.put(hunter, ICED);
						run.hurt(hunter, 4, true);
						run.sound("ice", hunter.at());
					}
				}
			}
			for (Foe foe : run.foes()) {
				double away = far(foe.x(), foe.z());
				if (!foe.boss && (foe.home.room.wild || fighting()) && away > before && away <= front && !run.covered(foe.body)) {
					foe.frozenUntil = run.tick + 100;
				}
			}
			if (front > 280) {
				blow = 0;
				front = 0;
				wait = fighting() ? 240 : 360;
			}
		}

		private void inhale(int step) {
			Hunter prey = prey();
			if (prey != null) {
				double off = Math.atan2(prey.x() - titan.home.x, prey.z() - titan.home.z) - titan.yaw;
				titan.yaw += Math.atan2(Math.sin(off), Math.cos(off)) * 0.05;
				// O corpo fica atrás da boca: gira em volta do próprio meio, não da garganta.
				titan.x = titan.home.x + Math.sin(titan.yaw) * 20;
				titan.z = titan.home.z + Math.cos(titan.yaw) * 20;
			}
			if (step % 24 == 0) {
				run.hunters().forEach(hunter -> run.sound("wind", hunter.at()));
			}
		}

		@Override
		protected double hunterSpeed(Hunter hunter) {
			return iced.containsKey(hunter) ? 0 : 1;
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return foe.frozenUntil > run.tick ? 2 : 1;
		}

		@Override
		protected void onSwing(Hunter hunter, int hits) {
			if (iced.computeIfPresent(hunter, (key, left) -> left - HIT) instanceof Integer left && left <= 0) {
				iced.remove(hunter);
				run.sound("ice", hunter.at());
			}
		}

		@Override
		protected void onRespawn(Hunter hunter) {
			iced.remove(hunter);
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			if (iced.containsKey(hunter)) {
				return Meter.threat(Say.of("meter.iced"), (double) iced.get(hunter) / ICED);
			}
			return blow > 0 && !met.contains(hunter) && outside(hunter) ? Meter.threat(Say.of(sheltered(hunter) ? "meter.sheltered" : "meter.shelter"), Math.min(1, (double) blow / INHALE)) : null;
		}
	}

	/** O olho abre de tempos em tempos e queima quem ele enxerga. Durante a luta final ele muda de lado a cada vez que fecha. */
	private static final class Watched extends Giant {
		private static final double ORBIT = 62, PERCH = 38, LEAN = 0.4;
		private final Map<Hunter, Double> gazed = new HashMap<>();
		private int clock;
		private double side, toward;

		private Vec3 pupil() {
			return new Vec3(titan.x + Math.sin(titan.yaw) * Math.sin(titan.tilt) * 21, titan.y + Math.cos(titan.tilt) * 21, titan.z + Math.cos(titan.yaw) * Math.sin(titan.tilt) * 21);
		}

		@Override
		protected void tick() {
			if (fighting() != titan.hunt) {
				titan.hunt = !titan.hunt;
				clock = 0;
				Place arena = run.finalPlace();
				side = Math.atan2(titan.home.x - arena.x(), titan.home.z - arena.z());
				toward = side;
			}
			clock = (clock + 1) % 420;
			prowl();
			if (clock == 250) {
				run.hunters().forEach(hunter -> run.sound("push", hunter.at()));
			}
			titan.awake = clock < 250 ? Titan.ease(titan.awake, 0, 0.06) : Titan.ease(titan.awake, 1, 0.09);
		}

		private void prowl() {
			if (!titan.hunt) {
				titan.x = Titan.ease(titan.x, titan.home.x, 0.03);
				titan.y = Titan.ease(titan.y, titan.home.y, 0.03);
				titan.z = Titan.ease(titan.z, titan.home.z, 0.03);
				titan.yaw = Titan.ease(titan.yaw, titan.homeYaw, 0.03);
				titan.tilt = Titan.ease(titan.tilt, 0, 0.03);
				return;
			}
			Place arena = run.finalPlace();
			if (clock == 1) {
				toward += 1.7;
			}
			side = Math.min(side + 0.0085, toward);
			titan.x = Titan.ease(titan.x, arena.x() + Math.sin(side) * ORBIT, 0.05);
			titan.z = Titan.ease(titan.z, arena.z() + Math.cos(side) * ORBIT, 0.05);
			titan.y = Titan.ease(titan.y, arena.room.y + PERCH, 0.05);
			titan.tilt = Titan.ease(titan.tilt, LEAN, 0.05);
			titan.yaw = Math.atan2(arena.x() - titan.x, arena.z() - titan.z);
		}

		@Override
		protected void tick(Hunter hunter) {
			Vec3 lens = pupil();
			boolean seen = clock > 295 && outside(hunter) && run.sees(lens, hunter.player());
			double now = Math.clamp(gazed.getOrDefault(hunter, 0.0) + (seen ? 0.045 : -0.05), 0, 1);
			gazed.put(hunter, now);
			if (now >= 1 && run.tick % 13 == 0) {
				run.add(Zone.circle(hunter.at(), 2.6).warn(15).life(2).damage(5).all().underSky().tall(5).tone(Zone.Tone.FIRE).look("drape").sound("thunder").onStart(zone -> run.streak(lens, zone.at(), 0xffb23c)));
			}
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			if (!outside(hunter) || clock < 250) {
				return null;
			}
			return clock < 295 ? Meter.threat(Say.of("meter.eye_opens"), (clock - 250) / 45.0) : Meter.threat(Say.of("meter.gaze"), gazed.getOrDefault(hunter, 0.0));
		}
	}

	/** O dragão cruza o céu e queima uma faixa do chão. Na arena ele desce para lutar: é o mesmo. */
	private static final class Dragonfire extends Giant {
		private static final double REACH = 86;
		private int wait = 360;
		private int at = -1;
		private double angle;
		private Vec3 pass = Vec3.ZERO;

		@Override
		protected void setup() {
			super.setup();
			titan.fly = true;
			titan.awake = 1;
		}

		@Override
		protected void tick() {
			Place arena = run.finalPlace();
			Foe boss = arena.boss;
			if (arena.active() && boss != null && !boss.dead()) {
				land(boss);
				return;
			}
			titan.landed = arena.state == Place.State.DONE;
			titan.scale = 1;
			titan.fly = true;
			if (titan.landed) {
				return;
			}
			if (at < 0) {
				circle();
				return;
			}
			double along = -150 + ++at * 3.4;
			titan.x = Titan.ease(titan.x, pass.x + Math.sin(angle) * along, at / 18.0);
			titan.z = Titan.ease(titan.z, pass.z + Math.cos(angle) * along, at / 18.0);
			titan.y = Titan.ease(titan.y, pass.y + 24, 0.12);
			titan.yaw = angle;
			titan.fire = Math.clamp((along + 60) / 30, 0, 1) - Math.clamp((along - 30) / 30, 0, 1);
			if (at > 92) {
				at = -1;
				wait = 380;
			}
		}

		/** Sem o mod do dragão, o corpo que luta é invisível e quem aparece é este mesmo dragão, menor. */
		private void land(Foe boss) {
			at = -1;
			titan.landed = !boss.body.isInvisible();
			titan.scale = 0.2;
			titan.x = boss.x();
			titan.y = boss.y() + 3.4;
			titan.z = boss.z();
			titan.yaw = -Math.toRadians(boss.body.yBodyRot);
			titan.fly = boss.y() > run.finalPlace().room.y + 2;
			titan.fire = Titan.ease(titan.fire, boss.fight != null && boss.fight.breathing() ? 1 : 0, 0.2);
		}

		private void circle() {
			double turn = run.tick * 0.008;
			titan.x = Titan.ease(titan.x, titan.home.x + Math.sin(turn) * REACH, 0.06);
			titan.z = Titan.ease(titan.z, titan.home.z + Math.cos(turn) * REACH, 0.06);
			titan.y = Titan.ease(titan.y, titan.home.y + Math.sin(run.tick * 0.03) * 4, 0.04);
			titan.yaw = turn + Math.PI / 2;
			titan.fire = 0;
			Hunter prey = prey();
			if (prey == null || --wait > 0) {
				return;
			}
			angle = run.rng.between(0, Math.PI * 2);
			pass = prey.at();
			at = 0;
			run.sound("dragon", pass);
			Vec3 from = pass.add(-Math.sin(angle) * 34, 0, -Math.cos(angle) * 34);
			run.add(Zone.line(from, angle, 68, 7).warn(50).life(70).every(16).damage(4.5).all(1.6).underSky().tall(9).tone(Zone.Tone.FIRE).look("drape").sound("fire"));
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			return at >= 0 && at < 50 ? Meter.threat(Say.of("meter.dragon"), at / 50.0) : null;
		}
	}

	/** Dentro do corpo tudo segue o coração: eles correm com a batida e ficam sem fôlego logo depois. */
	private static final class Beat extends Giant {
		private static final int CYCLE = 190;

		private int phase() {
			return run.tick % CYCLE;
		}

		@Override
		protected void setup() {
			super.setup();
			titan.awake = 1;
		}

		@Override
		protected void tick() {
			int t = phase();
			titan.beat = t < 6 ? t / 6.0 : t < 14 ? 1 - (t - 6) / 10.0 : t < 20 ? 0.2 + (t - 14) / 8.0 : Math.max(0, 0.95 - (t - 20) / 18.0);
			if (t == 0 || t == 14) {
				run.hunters().forEach(hunter -> run.sound("heart", hunter.at()));
			}
		}

		@Override
		protected double foeSpeed(Foe foe) {
			return phase() < 60 ? 1.45 : phase() < 120 ? 0.55 : 1;
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return phase() >= 60 && phase() < 120 ? 1.7 : 1;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			int t = phase();
			return t < 60 ? Meter.threat(Say.of("meter.blood"), 1 - t / 60.0) : t < 120 ? Meter.bar(Say.of("meter.breathless"), 1 - (t - 60) / 60.0) : Meter.bar(Say.of("meter.next_beat"), (t - 120) / 70.0);
		}
	}

	/** O tentáculo cai e fica preso um tempo. Quatro golpes nele devolvem o estrago. */
	private static final class Tentacles extends Giant {
		private int wait = 300;

		@Override
		protected void setup() {
			super.setup();
			titan.awake = 1;
		}

		private boolean stuck() {
			return titan.arm != null && titan.arm.at >= 37 && titan.arm.at < 105;
		}

		@Override
		protected void tick() {
			Titan.Arm arm = titan.arm;
			if (arm == null) {
				Hunter prey = prey();
				if (prey != null && --wait <= 0) {
					reach(prey);
				}
				return;
			}
			arm.at++;
			arm.raise = arm.at < 28 ? Titan.ease(arm.raise, 1, 0.1) : arm.at < 37 ? Titan.ease(arm.raise, 0, 0.42) : arm.at > 105 ? Titan.ease(arm.raise, 1.35, 0.08) : 0;
			if (arm.at > 130) {
				titan.arm = null;
				wait = fighting() ? 150 : 270;
			}
		}

		private void reach(Hunter prey) {
			Titan.Arm arm = new Titan.Arm();
			arm.angle = run.rng.between(0, Math.PI * 2);
			arm.x = prey.x() - Math.sin(arm.angle) * 15;
			arm.y = prey.y();
			arm.z = prey.z() - Math.cos(arm.angle) * 15;
			titan.arm = arm;
			run.sound("wave", prey.at());
			run.add(Zone.line(new Vec3(arm.x, arm.y, arm.z), arm.angle, 30, 5).warn(36).life(2).damage(8).all(2.4).tall(7).tone(Zone.Tone.WATER).look("drape").sound("tentacle"));
		}

		@Override
		protected void onSwing(Hunter hunter, int hits) {
			Titan.Arm arm = titan.arm;
			if (!stuck()) {
				return;
			}
			double dx = hunter.x() - arm.x, dz = hunter.z() - arm.z;
			double along = dx * Math.sin(arm.angle) + dz * Math.cos(arm.angle), side = dx * Math.cos(arm.angle) - dz * Math.sin(arm.angle);
			if (along < -2 || along > 32 || Math.abs(side) > 5) {
				return;
			}
			run.sound("tentacle", hunter.at());
			if (++arm.hits < 4) {
				return;
			}
			arm.at = 105;
			run.add(Zone.circle(arm.x + Math.sin(arm.angle) * 15, arm.y, arm.z + Math.cos(arm.angle) * 15, 11).warn(1).life(2).damage(9).onlyFoes(3).tall(8).tone(Zone.Tone.WATER).look("drape"));
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			return stuck() ? Meter.bar(Say.of("meter.tentacle"), 1 - titan.arm.hits / 4.0) : null;
		}
	}
}
