package dev.servidorsurvival.dungeon.play;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Regras das masmorras de água, das cavernas, do Nether e do End. */
final class DeepMechanics {
	private DeepMechanics() {
	}

	static void addTo(Map<String, Supplier<Mechanic>> all) {
		all.put("breath", Breath::new);
		all.put("current", Current::new);
		all.put("sluice", Sluice::new);
		all.put("lighthouse", Lighthouse::new);
		all.put("dripleaf", Dripleaf::new);
		all.put("stalactite", Stalactite::new);
		all.put("geyser", Geyser::new);
		all.put("noise", Noises::new);
		all.put("fireballs", Fireballs::new);
		all.put("greed", Greed::new);
		all.put("twin", Twin::new);
		all.put("souls", Souls::new);
		all.put("risingLava", RisingLava::new);
		all.put("crystals", Crystals::new);
		all.put("levitation", Levitation::new);
		all.put("gravity", Gravity::new);
		all.put("clock", Clock::new);
	}

	/** O ar acaba durante a luta; as colunas de bolhas o devolvem. Os outros momentos dão para respirar. */
	private static final class Breath extends Mechanic {
		@Override
		protected void tick(Hunter hunter) {
			boolean bubbles = run.fixtures.stream().anyMatch(fixture -> fixture.is("bolhas") && !fixture.gone && Math.hypot(hunter.x() - fixture.x(), hunter.z() - fixture.z()) < 1.4
					&& hunter.y() > fixture.pos.getY() - 1.6 && hunter.y() < fixture.pos.getY() + 6);
			if (bubbles) {
				hunter.air = Math.min(100, hunter.air + 6);
				hunter.launch(4);
			} else {
				hunter.air = Math.clamp(hunter.air + (hunter.place.fighting() ? -0.2 : 0.6), 0, 100);
			}
			hunter.player().setAirSupply((int) (hunter.air / 100 * hunter.player().getMaxAirSupply()));
			if (hunter.air <= 0 && run.tick % 20 == 0) {
				run.hurt(hunter, 1.6, true);
			}
		}

		@Override
		protected void tick(Place place) {
			if (run.tick % 4 == 0) {
				run.fixturesIn(place, "bolhas").forEach(fixture -> run.level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, fixture.x(), fixture.pos.getY() + 2, fixture.z(), 10, 0.4, 2, 0.4, 0.1));
			}
		}

		@Override
		protected void onRespawn(Hunter hunter) {
			hunter.air = 100;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.bar(Say.of("meter.breath"), hunter.air / 100);
		}
	}

	/** Correnteza em volta do centro, que inverte de tempos em tempos. A favor dela o golpe pesa mais. */
	private static final class Current extends Mechanic {
		private double x, z;
		private int side = 1;
		private final Map<Hunter, Double> flow = new HashMap<>();

		@Override
		protected void setup() {
			x = run.places.stream().mapToDouble(place -> place.room.x).average().orElse(0);
			z = run.places.stream().mapToDouble(place -> place.room.z).average().orElse(0);
		}

		private double angleAt(Vec3 at) {
			return Math.atan2(at.x - x, at.z - z) + Math.PI / 2 * side;
		}

		@Override
		protected void tick() {
			if (run.tick % 240 == 0) {
				side = -side;
			}
			run.foes().stream().filter(foe -> !foe.boss).forEach(foe -> foe.push(angleAt(foe.at()), 0.35));
		}

		@Override
		protected void tick(Hunter hunter) {
			double angle = angleAt(hunter.at());
			flow.put(hunter, angle);
			if (run.tick % 10 == 0) {
				hunter.drift(new Vec3(Math.sin(angle), 0, Math.cos(angle)).scale(0.02));
			}
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			Vec3 way = hunter.heading;
			return melee && hunter.pace > 3 && Run.facing(flow.getOrDefault(hunter, 0.0), way.x, way.z) > 0.5 ? 1.35 : 1;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.toward(Say.of("meter.current"), flow.getOrDefault(hunter, 0.0));
		}
	}

	/** Muralha de água que varre a sala de um lado ao outro. */
	static void sweep(Run run, Place place, double angle, boolean hitsHunters, double push, int warn, double damage) {
		double reach = Math.max(place.room.rx, place.room.rz) + 1, width = reach * 2;
		Vec3 from = place.center().add(-Math.sin(angle) * reach - Math.cos(angle) * reach, 0, -Math.cos(angle) * reach + Math.sin(angle) * reach);
		Zone wave = Zone.line(from, angle + Math.PI / 2, width, 1.6).warn(warn).life((int) Math.ceil(width / 9 * 20)).damage(damage).tone(Zone.Tone.WATER).all().tall(1.6).look("wave").sound("wave").pushTo(angle, push).onTick(zone -> {
			zone.x += Math.sin(angle) * 0.45;
			zone.z += Math.cos(angle) * 0.45;
		});
		run.add(hitsHunters ? wave : wave.onlyFoes());
	}

	/** As comportas abrem sozinhas; a alavanca solta a água só nos inimigos. */
	private static final class Sluice extends Mechanic {
		@Override
		protected void tick(Place place) {
			if (run.tick % 280 == 0) {
				sweep(run, place, run.rng.range(0, 3) * Math.PI / 2, true, 8, 24, 3);
			}
		}

		@Override
		protected @Nullable Component label(Fixture fixture, Place place) {
			return place.fighting() ? super.label(fixture, place) : null;
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			run.rest(fixture, 160);
			double away = Math.atan2(place.x() - fixture.x(), place.z() - fixture.z());
			sweep(run, place, Math.round(away / (Math.PI / 2)) * Math.PI / 2, false, 11, 6, 4);
		}
	}

	/** O farol gira. Quem está na luz apanha mais; no escuro, quase nada. */
	private static final class Lighthouse extends Mechanic {
		private static final double ARC = 0.75;
		private final Map<Place, Zone> beams = new HashMap<>();

		@Override
		protected void tick(Place place) {
			beams.computeIfAbsent(place, key -> run.add(Zone.cone(key.center(), 0, ARC, Math.max(key.room.rx, key.room.rz) + 1).warn(1).life(LandMechanics.FOREVER).damage(0).turn(0.7)
					.tone(Zone.Tone.STORM).look("light").silent().in(key)));
		}

		@Override
		protected void onClear(Place place) {
			beams.remove(place);
			run.clearZones(place);
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			Zone beam = beams.get(foe.home);
			if (beam == null) {
				return 1;
			}
			double dx = foe.x() - beam.x, dz = foe.z() - beam.z;
			return Math.hypot(dx, dz) < 2 || Run.facing(beam.angle, dx, dz) > Math.cos(ARC / 2) ? 1.8 : 0.65;
		}
	}

	/** As folhas grandes viram com o peso e jogam quem está em cima. */
	private static final class Dripleaf extends Mechanic {
		private final Map<Fixture, Integer> bend = new HashMap<>();

		@Override
		protected void tick(Place place) {
			for (Fixture leaf : run.fixturesIn(place, "folha")) {
				boolean on = run.huntersIn(place).stream().anyMatch(hunter -> hunter.player().onGround() && LandMechanics.near(hunter.x(), hunter.y(), hunter.z(), leaf, 1.4))
						|| run.foesNear(leaf.center(), 1.4).anyMatch(foe -> foe.body.onGround());
				int now = on ? bend.getOrDefault(leaf, 0) + 1 : Math.max(0, bend.getOrDefault(leaf, 0) - 2);
				if (now >= 16) {
					now = -30;
					run.add(Zone.circle(leaf.x(), leaf.pos.getY(), leaf.z(), 1.6).warn(6).life(3).damage(3).tone(Zone.Tone.DANGER).all().sound("leaves"));
				}
				bend.put(leaf, now);
			}
		}

		@Override
		protected void onKill(Foe foe) {
			if (run.rng.chance(0.08)) {
				run.drop(Drop.Kind.HEART, foe.at(), 2);
			}
		}
	}

	/** O teto cai perto de quem luta; o terceiro golpe seguido derruba uma pedra nos inimigos. */
	private static final class Stalactite extends Mechanic {
		private void rock(Place place, double x, double z, boolean hitsHunters) {
			if (place.holds(x, z)) {
				Zone rock = Zone.circle(x, place.room.y, z, 1.2).warn(24).life(2).damage(4).tone(Zone.Tone.STONE).all().look("fall").sound("thud");
				run.add(hitsHunters ? rock : rock.onlyFoes());
			}
		}

		@Override
		protected void tick(Place place) {
			List<Hunter> hunters = run.huntersIn(place);
			if (run.tick % 42 == 0 && !hunters.isEmpty()) {
				Hunter prey = run.rng.pick(hunters);
				rock(place, prey.x() + run.rng.between(-3, 3), prey.z() + run.rng.between(-3, 3), true);
			}
		}

		@Override
		protected void onSwing(Hunter hunter, int hits) {
			if (hits > 0 && hunter.combo == 0 && hunter.place.fighting()) {
				rock(hunter.place, hunter.x() + Math.sin(hunter.yaw()) * 2.4, hunter.z() + Math.cos(hunter.yaw()) * 2.4, false);
			}
		}
	}

	/** Gêiseres em ordem fixa, que servem de trampolim. */
	private static final class Geyser extends Mechanic {
		@Override
		protected void tick(Place place) {
			List<Fixture> vents = run.tick % 26 == 0 ? run.fixturesIn(place, "geiser") : List.of();
			if (!vents.isEmpty()) {
				Fixture vent = vents.get(run.tick / 26 % vents.size());
				run.add(Zone.circle(vent.x(), vent.pos.getY(), vent.z(), 1.4).warn(24).life(14).damage(2).launch(15).tone(Zone.Tone.STEAM).all().look("column").sound("steam"));
			}
		}
	}

	/** Correr e bater faz barulho. Barulho demais acorda o que mora ali. */
	private static final class Noises extends Mechanic {
		@Override
		protected void tick(Hunter hunter) {
			boolean quiet = hunter.player().isShiftKeyDown();
			hunter.noise = Math.clamp(hunter.noise + (hunter.pace > 5 ? 0.28 : 0) - (quiet ? 0.5 : 0.17), 0, 100);
			if (hunter.noise < 100 || !hunter.place.fighting() || run.foes().stream().anyMatch(foe -> foe.hunter)) {
				return;
			}
			hunter.noise = 0;
			Foe warden = run.spawn(Spawn.of("warden").health(3).damage(0.8), hunter.place);
			warden.immune = true;
			warden.minion = true;
			warden.hunter = true;
			warden.silent = true;
			warden.expires = run.tick + 260;
			run.message(Say.of("woke"), Component.empty());
			run.sound("roar", warden.at());
		}

		@Override
		protected void onSwing(Hunter hunter, int hits) {
			hunter.noise = Math.min(100, hunter.noise + 1.6);
		}

		@Override
		protected Component label(Fixture fixture, Place place) {
			return Say.of("use.lure");
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			run.hunters().forEach(member -> member.noise = 0);
			run.rest(fixture, 300);
			run.sound("bell", fixture.center());
			run.foes().stream().filter(foe -> foe.hunter).forEach(foe -> foe.expires = run.tick + 20);
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.threat(Say.of("meter.noise"), hunter.noise / 100);
		}
	}

	/** Bolas de fogo vêm de longe e podem ser rebatidas. */
	private static final class Fireballs extends Mechanic {
		@Override
		protected void tick() {
			List<Hunter> hunters = run.hunters();
			if (run.tick % 130 != 0 || hunters.isEmpty()) {
				return;
			}
			Hunter prey = run.rng.pick(hunters);
			if (prey.place.is("entrada") || prey.place.state == Place.State.DONE) {
				return;
			}
			double angle = run.rng.between(0, Math.PI * 2);
			Vec3 from = prey.at().add(Math.sin(angle) * 17, 8, Math.cos(angle) * 17);
			Vec3 way = prey.at().add(0, 0.8, 0).subtract(from).normalize().scale(0.45);
			LargeFireball ball = new LargeFireball(EntityTypes.FIREBALL, run.level);
			ball.snapTo(from.x, from.y, from.z, 0, 0);
			ball.setDeltaMovement(way);
			ball.accelerationPower = 0.45 * 0.05;
			run.level.addFreshEntity(ball);
			run.sound("ghast", from);
		}
	}

	/** Cada pilha de ouro roubada enfurece os piglins e aumenta o prêmio. */
	private static final class Greed extends Mechanic {
		private int fury;

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			Vec3 at = fixture.center();
			fixture.used = true;
			run.fittings.remove(fixture);
			fury++;
			run.bonus += 8;
			for (int k = 0; k < 6; k++) {
				run.drop(Drop.Kind.COIN, at, 3);
			}
			run.message(Say.of("gold.title"), Say.of("gold.text", fury));
		}

		@Override
		protected double foeSpeed(Foe foe) {
			return 1 + Math.min(0.5, fury * 0.05);
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.threat(Say.of("meter.fury"), Math.min(1, fury / 10.0));
		}
	}

	/** Do outro lado do avesso eles batem mais forte, mas atravessar cura. */
	private static final class Twin extends Mechanic {
		@Override
		protected void onSpawn(Foe foe) {
			if (foe.home.room.depth > run.finalPlace().room.depth / 2) {
				foe.strengthen(1.15);
			}
		}

		@Override
		protected void onPassage(Hunter hunter) {
			hunter.heal(hunter.player().getMaxHealth() * 0.15);
		}
	}

	/** Almas soltas voltam como fantasmas se ninguém as recolher. Dez delas soltam um golpe. */
	private static final class Souls extends Mechanic {
		private static final int FULL = 10;

		@Override
		protected void onKill(Foe foe) {
			if (foe.ghost || foe.split) {
				return;
			}
			Vec3 at = foe.at();
			Drop soul = run.drop(Drop.Kind.SPIRIT, at.add(0, 0.4, 0), 1);
			run.after(170, () -> {
				if (soul.gone()) {
					return;
				}
				soul.remove();
				if (foe.home.active() && !foe.home.is("ritual")) {
					run.spawn(Spawn.of(foe.id).at(at).health(0.5), foe.home).ghost = true;
				}
			});
		}

		@Override
		protected void onSpirit(Hunter hunter) {
			hunter.spirits = Math.min(FULL, hunter.spirits + 1);
		}

		@Override
		protected void onSwing(Hunter hunter, int hits) {
			if (hunter.spirits < FULL) {
				return;
			}
			hunter.spirits = 0;
			run.add(Zone.line(hunter.at(), hunter.yaw(), 15, 3).warn(1).life(5).damage(11).tone(Zone.Tone.SOUL).onlyFoes().sound("boom"));
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.bar(Say.of("meter.souls"), hunter.spirits / (double) FULL);
		}
	}

	/** A lava invade pelas bordas e recua. */
	private static final class RisingLava extends Mechanic {
		private static final int CYCLE = 260, WARN = 120, FLOOD = 165;
		private static final double SHARE = 0.7;

		@Override
		protected void onRoom(Place place) {
			place.extra = run.tick;
		}

		@Override
		protected void tick(Place place) {
			if (!(place.extra instanceof Integer start)) {
				return;
			}
			int phase = (run.tick - start) % CYCLE;
			if (phase >= WARN && phase < FLOOD && phase % 5 == 0) {
				run.pools.cells(place).stream().filter(pos -> place.edge(pos.getX() + 0.5, pos.getZ() + 0.5) >= SHARE && run.rng.chance(0.2))
						.forEach(pos -> run.level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 1, 0.3, 0, 0.3, 0));
			}
			if (phase == FLOOD) {
				run.pools.edge(place, SHARE, true);
				run.sound("fire", place.center());
			}
			if (phase == 0 && run.tick != start) {
				run.pools.edge(place, SHARE, false);
			}
			if (phase > FLOOD && run.tick % 10 == 0) {
				run.foesOf(place).stream().filter(foe -> !foe.boss && !foe.flying() && foe.y() < place.room.y + 0.8 && place.edge(foe.x(), foe.z()) >= SHARE).forEach(foe -> run.hurt(foe, 6 * run.scale.health()));
			}
		}

		@Override
		protected void onClear(Place place) {
			run.pools.edge(place, SHARE, false);
		}
	}

	/** Cristais curam a sala inteira até serem quebrados. */
	private static final class Crystals extends Mechanic {
		@Override
		protected void tick(Place place) {
			List<Fixture> crystals = run.tick % 20 == 0 ? run.fixturesIn(place, "cristal") : List.of();
			if (crystals.isEmpty()) {
				return;
			}
			for (Foe foe : run.foesOf(place)) {
				if (foe.share() < 1) {
					foe.heal(foe.maxHp() * (foe.boss ? 0.006 : 0.05));
					run.streak(crystals.getFirst().center(), foe.at().add(0, 1, 0), 0xd48aff);
				}
			}
		}

		@Override
		protected void onBroken(Fixture fixture, Place place) {
			if (fixture.is("cristal")) {
				run.add(Zone.circle(fixture.x(), place.room.y, fixture.z(), 4).warn(1).life(2).damage(6).tone(Zone.Tone.MAGIC).onlyFoes().tall(4));
			}
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.count(Say.of("meter.crystals"), run.fixturesIn(hunter.place, "cristal").size());
		}
	}

	/** Golpear flutuando ou caindo dói mais. */
	private static final class Levitation extends Mechanic {
		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return melee && (hunter.player().hasEffect(MobEffects.LEVITATION) || hunter.falling()) ? 1.5 : 1;
		}
	}

	/** A gravidade enfraquece de tempos em tempos. */
	private static final class Gravity extends Mechanic {
		private static final int CYCLE = 260, WEAK = 150;

		private boolean weak() {
			return run.tick % CYCLE > WEAK;
		}

		@Override
		protected void tick() {
			if (run.tick % CYCLE == WEAK) {
				run.hunters().forEach(hunter -> run.sound("warp", hunter.at()));
			}
		}

		@Override
		protected double gravity(Hunter hunter) {
			return weak() ? 0.32 : 1;
		}

		@Override
		protected void onHit(Hunter hunter, Foe foe, boolean melee) {
			if (weak() && melee) {
				foe.launch(8);
				foe.push(hunter.yaw(), 9);
			}
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.bar(Say.of(weak() ? "meter.gravity_weak" : "meter.gravity"), weak() ? 1 - (double) (run.tick % CYCLE - WEAK) / (CYCLE - WEAK) : 0);
		}
	}

	/** Os ponteiros varrem a sala. A alavanca para o tempo por um instante. */
	private static final class Clock extends Mechanic {
		private static final int FREEZE = 80;
		private int frozen;

		@Override
		protected void onRoom(Place place) {
			if (!place.fighting()) {
				return;
			}
			double reach = Math.min(place.room.rx, place.room.rz) - 0.5;
			hand(place, reach, 0.55, 0);
			hand(place, reach * 0.65, -0.3, 2);
		}

		private void hand(Place place, double length, double turn, double start) {
			run.add(Zone.line(place.center(), start, length, 0.7).warn(40).life(LandMechanics.FOREVER).every(20).damage(3).tone(Zone.Tone.COPPER).all(1.5).tall(1.2).look("hand").silent().in(place).onTick(zone -> {
				if (frozen <= run.tick) {
					zone.angle += turn / 20;
				}
			}));
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			frozen = run.tick + FREEZE;
			run.rest(fixture, 300);
			run.foes().forEach(foe -> foe.frozenUntil = frozen);
			run.sound("warp", fixture.center());
		}

		@Override
		protected void onClear(Place place) {
			run.clearZones(place);
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			return frozen > run.tick ? Meter.bar(Say.of("meter.frozen"), (double) (frozen - run.tick) / FREEZE) : null;
		}
	}
}
