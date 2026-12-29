package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Room;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Regras das masmorras da superfície. */
final class LandMechanics {
	/** Tempo de vida de uma zona que só some quando a sala acaba. */
	static final int FOREVER = 1 << 20;

	private LandMechanics() {
	}

	static void addTo(Map<String, Supplier<Mechanic>> all) {
		all.put("rise", Rise::new);
		all.put("sap", Sap::new);
		all.put("livingWalls", LivingWalls::new);
		all.put("honey", Honey::new);
		all.put("illusion", Illusion::new);
		all.put("gaze", Gaze::new);
		all.put("wind", Wind::new);
		all.put("pack", Wolves::new);
		all.put("pursuit", Pursuit::new);
		all.put("ice", Ice::new);
		all.put("cold", Cold::new);
		all.put("tide", Tide::new);
		all.put("darts", Darts::new);
		all.put("focus", Focus::new);
		all.put("sandfill", Sandfill::new);
		all.put("carts", Carts::new);
		all.put("crumble", Crumble::new);
		all.put("wager", Wager::new);
		all.put("heartbeat", Heartbeat::new);
		all.put("brew", Brew::new);
		all.put("waterLevel", WaterLevel::new);
		all.put("alarm", Alarm::new);
		all.put("spores", Spores::new);
	}

	static boolean near(double x, double y, double z, Fixture fixture, double reach) {
		return Math.hypot(x - fixture.x(), z - fixture.z()) < reach && Math.abs(y - fixture.pos.getY()) < 1.6;
	}

	/** Enquanto houver lanterna acesa na sala, os mortos levantam uma vez. */
	private static final class Rise extends Mechanic {
		@Override
		protected boolean onDeath(Foe foe) {
			if (foe.risenOnce || foe.boss || foe.illusion || run.fixturesIn(foe.home, "lanterna").isEmpty()) {
				return false;
			}
			foe.risenOnce = true;
			run.sound("rise", foe.at());
			return true;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.count(Say.of("meter.lanterns"), run.fixturesIn(hunter.place, "lanterna").size());
		}
	}

	/** Poças de seiva jogam para cima; cair batendo dói mais. */
	private static final class Sap extends Mechanic {
		@Override
		protected void tick(Place place) {
			for (Fixture sap : run.fixturesIn(place, "seiva")) {
				for (Hunter hunter : run.huntersIn(place)) {
					if (hunter.player().onGround() && near(hunter.x(), hunter.y(), hunter.z(), sap, 1.3)) {
						hunter.launch(15);
						run.sound("slime", sap.center());
					}
				}
				run.foesNear(sap.center(), 1.3).filter(foe -> foe.body.onGround()).forEach(foe -> foe.launch(11));
			}
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return melee && hunter.falling() ? 1.4 : 1;
		}
	}

	/** As cercas vivas mudam de lugar no meio da luta. */
	private static final class LivingWalls extends Mechanic {
		private static final int TURN = 150;
		private final Map<int[][], Boolean> raised = new HashMap<>();

		@Override
		protected void tick(Place place) {
			List<int[][]> hedges = place.room.hedges;
			if (hedges == null || hedges.isEmpty() || run.tick % TURN != 0) {
				return;
			}
			for (int k = 0; k < hedges.size(); k++) {
				boolean up = !raised.getOrDefault(hedges.get(k), false) && (run.tick / TURN + k) % 2 == 0;
				set(hedges.get(k), up);
			}
			run.sound("leaves", place.center());
		}

		@Override
		protected void onClear(Place place) {
			if (place.room.hedges != null) {
				place.room.hedges.forEach(hedge -> set(hedge, false));
			}
		}

		private void set(int[][] hedge, boolean up) {
			raised.put(hedge, up);
			for (int[] cell : hedge) {
				Vec3 at = new Vec3(cell[0] + 0.5, cell[1], cell[2] + 0.5);
				if (up && (!run.near(at, 1.3).isEmpty() || run.foesNear(at, 1.1).findAny().isPresent())) {
					continue;
				}
				for (int h = 0; h < 2; h++) {
					BlockPos pos = new BlockPos(cell[0], cell[1] + h, cell[2]);
					if (up) {
						run.site.set(run.level, pos, Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState());
					} else {
						run.site.restore(run.level, pos);
					}
				}
			}
		}
	}

	/** Poças de mel prendem todo mundo; a fogueira solta fumaça e acalma as abelhas. */
	private static final class Honey extends Mechanic {
		private static final int SMOKE = 220;
		private int smoke;

		@Override
		protected void onRoom(Place place) {
			if (!place.fighting()) {
				return;
			}
			for (int k = 0; k < (place.room.size == 'S' ? 2 : 4); k++) {
				Vec3 at = run.randomSpot(place, 0.7);
				run.add(Zone.circle(at, 1.9).warn(1).life(FOREVER).damage(0).tone(Zone.Tone.HONEY).look("honey").silent().in(place));
			}
		}

		private boolean stuck(LivingEntity body) {
			return run.zones().stream().anyMatch(zone -> zone.look.equals("honey") && zone.touches(run, body));
		}

		@Override
		protected double hunterSpeed(Hunter hunter) {
			return stuck(hunter.player()) ? 0.5 : 1;
		}

		@Override
		protected double foeSpeed(Foe foe) {
			return foe.flying() ? smoke > run.tick ? 0.35 : 1 : stuck(foe.body) ? 0.55 : 1;
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return smoke > run.tick && foe.id.equals("bee") ? 1.5 : 1;
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			smoke = run.tick + SMOKE;
			run.rest(fixture, 500);
			run.message(Say.of("smoke.title"), Say.of("smoke.text"));
		}

		@Override
		protected void onClear(Place place) {
			run.clearZones(place);
		}

		@Override
		protected @Nullable Meter meter(Hunter hunter) {
			return smoke > run.tick ? Meter.bar(Say.of("meter.smoke"), (double) (smoke - run.tick) / SMOKE) : null;
		}
	}

	/** Alguns inimigos são reflexos que somem no primeiro golpe. */
	private static final class Illusion extends Mechanic {
		@Override
		protected void onSpawn(Foe foe) {
			if (foe.boss || foe.illusion || foe.minion || !run.rng.chance(0.28)) {
				return;
			}
			run.after(1, () -> {
				if (foe.dead()) {
					return;
				}
				Foe copy = run.spawn(Spawn.of(foe.id).at(foe.at().add(run.rng.between(-1, 1), 0, run.rng.between(-1, 1))).damage(0.35).boss(), foe.home);
				copy.boss = false;
				copy.illusion = true;
				copy.scaleHealth(1 / copy.maxHp());
			});
		}
	}

	/** O rangente não morre enquanto o coração dele bate. */
	private static final class Gaze extends Mechanic {
		@Override
		protected void tick(Place place) {
			boolean beating = !run.fixturesIn(place, "coracao").isEmpty();
			run.foesOf(place).stream().filter(foe -> foe.id.equals("creaking")).forEach(foe -> foe.immune = beating);
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.count(Say.of("meter.hearts"), run.fixturesIn(hunter.place, "coracao").size());
		}
	}

	/** Rajadas que empurram na mesma direção por alguns segundos. */
	private static final class Wind extends Mechanic {
		private double angle;
		private int phase;

		@Override
		protected void tick() {
			phase = run.tick % 220;
			if (phase == 0 || run.tick == 1) {
				angle = run.rng.between(0, Math.PI * 2);
			}
			if (phase == 40) {
				run.hunters().forEach(hunter -> run.sound("wind", hunter.at()));
			}
			if (blowing()) {
				run.foes().stream().filter(foe -> !foe.boss).forEach(foe -> foe.push(angle, 0.7));
				if (phase % 3 == 0) {
					for (Hunter hunter : run.hunters()) {
						run.level.sendParticles(ParticleTypes.CHERRY_LEAVES, hunter.x() - Math.sin(angle) * 6, hunter.y() + 2, hunter.z() - Math.cos(angle) * 6, 6, 5, 2, 5, 0);
					}
				}
			}
			Vec3 drift = blowing() ? new Vec3(Math.sin(angle), 0, Math.cos(angle)).scale(0.038) : Vec3.ZERO;
			run.hunters().forEach(hunter -> hunter.drift(drift));
		}

		private boolean blowing() {
			return phase > 40 && phase < 130;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.toward(Say.of(blowing() ? "meter.gust" : phase <= 40 ? "meter.wind_turns" : "meter.calm"), angle);
		}
	}

	/** Sem o líder a matilha se perde. */
	private static final class Wolves extends Mechanic {
		@Override
		protected void onSpawn(Foe foe) {
			if (foe.boss || foe.minion || led(foe.home)) {
				return;
			}
			foe.leader = true;
			foe.scaleHealth(1.5);
			foe.body.setGlowingTag(true);
		}

		private boolean led(Place place) {
			return run.foesOf(place).stream().anyMatch(foe -> foe.leader);
		}

		@Override
		protected double foeSpeed(Foe foe) {
			return !foe.leader && led(foe.home) ? 1.2 : 1;
		}

		@Override
		protected void onKill(Foe foe) {
			if (!foe.leader) {
				return;
			}
			run.foesOf(foe.home).stream().filter(other -> !other.boss).forEach(other -> {
				other.vulnerable = 1.5;
				other.slow(70);
			});
			run.sound("whine", foe.at());
		}
	}

	/** A nevasca avança pelo caminho desde a entrada. Fogueiras a fazem recuar. */
	private static final class Pursuit extends Mechanic {
		private static final Set<String> NORTHERN = Set.of("stray", "snow_golem", "polar_bear");
		private int[] path;
		private final List<List<BlockPos>> trail = new ArrayList<>();
		private double front = -45;
		private int hold;
		private final Map<Place, double[]> storms = new HashMap<>();
		private final Map<Hunter, Integer> depths = new HashMap<>();

		@Override
		protected void setup() {
			Room entrance = run.places.get(run.dungeon.plan().entrance).room;
			path = run.distances(entrance.x, entrance.y, entrance.z);
			run.eachReached(path, (pos, depth) -> {
				while (trail.size() <= depth) {
					trail.add(new ArrayList<>());
				}
				trail.get(depth).add(pos);
			});
		}

		private int depthOf(Hunter hunter) {
			int depth = depthAt(hunter.at());
			if (depth > 0) {
				depths.put(hunter, depth);
			}
			return depths.getOrDefault(hunter, 0);
		}

		private int depthAt(Vec3 at) {
			int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z), top = (int) Math.floor(at.y + 0.1);
			for (int y = top; y > top - 4 && y > 0; y--) {
				if (run.site.has(x, y, z) && path[run.site.index(x, y, z)] > 0) {
					return path[run.site.index(x, y, z)];
				}
			}
			return 0;
		}

		@Override
		protected void tick() {
			List<Hunter> hunters = run.hunters();
			if (hunters.isEmpty()) {
				return;
			}
			int last = hunters.stream().mapToInt(this::depthOf).min().orElse(0);
			Place place = hunters.stream().map(hunter -> hunter.place).filter(Place::fighting).findFirst().orElse(null);
			if (place != null) {
				chill(place);
				if (place.last()) {
					double[] range = storms.computeIfAbsent(place, this::range);
					front = Math.clamp(front + (hold > run.tick ? 0 : 0.035), range[0], range[1]);
				}
			} else if (hold <= run.tick) {
				front = Math.min(front + 0.09, Math.max(last + 6, front));
			}
			for (Hunter hunter : hunters) {
				if (front > depthOf(hunter) && run.tick % 25 == 0) {
					hunter.afflict("slow");
					run.hurt(hunter, 1.2, true);
				}
			}
			if (run.tick % 3 == 0) {
				snow(hunters);
			}
		}

		private void snow(List<Hunter> hunters) {
			for (int depth = Math.max(0, (int) front - 10); depth <= front && depth < trail.size(); depth += 2) {
				for (BlockPos pos : trail.get(depth)) {
					if (run.rng.chance(0.25) && hunters.stream().anyMatch(hunter -> pos.closerToCenterThan(hunter.at(), 34))) {
						run.level.sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5, 3, 0.4, 0.9, 0.4, 0.03);
					}
				}
			}
		}

		private void chill(Place place) {
			if (run.tick % 25 != 0) {
				return;
			}
			for (Foe foe : run.foesOf(place)) {
				if (!NORTHERN.contains(foe.id) && !foe.boss && depthAt(foe.at()) < front) {
					foe.slow(30);
					run.hurt(foe, foe.maxHp() * 0.06);
				}
			}
		}

		/** Na sala final ela entra pela porta e para pouco antes do fundo. */
		private double[] range(Place place) {
			int low = Integer.MAX_VALUE, high = 0;
			for (BlockPos pos : run.pools.cells(place)) {
				int depth = run.site.has(pos.getX(), pos.getY(), pos.getZ()) ? path[run.site.index(pos.getX(), pos.getY(), pos.getZ())] : 0;
				if (depth > 0) {
					low = Math.min(low, depth);
					high = Math.max(high, depth);
				}
			}
			return new double[]{low + 1, Math.max(low + 1, high - 7)};
		}

		@Override
		protected void onClear(Place place) {
			hold = run.tick + 20 * 14;
		}

		@Override
		protected void onRespawn(Hunter hunter) {
			front = Math.min(front, depthOf(hunter) - 40);
			hold = run.tick + 20 * 10;
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			front -= 30;
			hold = Math.max(hold, run.tick + 20 * 5);
			fixture.used = true;
			run.message(Say.of("campfire.title"), Say.of("campfire.text"));
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.threat(Say.of("meter.blizzard"), Math.clamp(1 - (depthOf(hunter) - front) / 60, 0, 1));
		}
	}

	/** O piso escorrega; bater deslizando dói mais. */
	private static final class Ice extends Mechanic {
		@Override
		protected double hunterSpeed(Hunter hunter) {
			return 1.15;
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return melee && hunter.pace > 6 ? 1.6 : 1;
		}

		@Override
		protected void onHit(Hunter hunter, Foe foe, boolean melee) {
			if (melee) {
				foe.push(hunter.yaw(), 7);
			}
		}
	}

	/** O frio sobe parado e desce lutando ou perto do fogo. */
	private static final class Cold extends Mechanic {
		@Override
		protected void tick(Hunter hunter) {
			boolean warm = hunter.place.is("fonte") || hunter.place.is("entrada")
					|| run.fixtures.stream().anyMatch(fixture -> fixture.is("fogueira") && !fixture.gone && near(hunter.x(), hunter.y(), hunter.z(), fixture, 3.4));
			hunter.cold = Math.clamp(hunter.cold + (warm ? -4 : hunter.pace > 1 ? 0.07 : 0.2), 0, 100);
			hunter.player().setTicksFrozen((int) (hunter.cold * 1.4));
			if (hunter.cold >= 100 && run.tick % 20 == 0) {
				run.hurt(hunter, 1.2, true);
			}
		}

		@Override
		protected void onSwing(Hunter hunter, int hits) {
			hunter.cold = Math.max(0, hunter.cold - hits * 4);
		}

		@Override
		protected @Nullable Component label(Fixture fixture, Place place) {
			return fixture.is("fogueira") ? Say.of("use.warm") : null;
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			hunter.cold = 0;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.threat(Say.of("meter.cold"), hunter.cold / 100);
		}
	}

	/** O mar entra e sai do casco. A bomba baixa o nível. */
	private static final class Tide extends Mechanic {
		private double shift;

		@Override
		protected void onRoom(Place place) {
			place.extra = run.tick;
		}

		@Override
		protected void tick(Place place) {
			if (run.tick % 5 != 0 || !(place.extra instanceof Integer start)) {
				return;
			}
			double level = Math.sin((run.tick - start) / 20.0 * Math.PI * 2 / 22 - Math.PI / 2);
			run.pools.fill(place, 0.2 + level * 1.7 + shift);
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			shift = shift == 0 ? -1.6 : 0;
			run.message(Say.of(shift == 0 ? "pump.off" : "pump.on"), Component.empty());
		}

		@Override
		protected @Nullable Component label(Fixture fixture, Place place) {
			return fixture.is("nivel") ? Say.of("use.pump") : null;
		}

		@Override
		protected void onClear(Place place) {
			run.pools.fill(place, 0);
		}
	}

	/** Dardos cruzam a sala na linha de quem está lutando. */
	private static final class Darts extends Mechanic {
		@Override
		protected void tick(Place place) {
			List<Hunter> hunters = run.huntersIn(place);
			if (run.tick % 48 != 0 || hunters.isEmpty()) {
				return;
			}
			Hunter prey = run.rng.pick(hunters);
			boolean across = run.rng.chance(0.5);
			int reach = across ? place.room.rx : place.room.rz;
			Vec3 from = across ? new Vec3(place.room.x - reach, place.room.y, prey.z()) : new Vec3(prey.x(), place.room.y, place.room.z - reach);
			run.add(Zone.line(from, across ? Math.PI / 2 : 0, reach * 2 + 1, 0.9).warn(22).life(3).damage(3).tone(Zone.Tone.DANGER).look("dart").all().sound("dart"));
		}
	}

	/** Acertar sem ser acertado aumenta o dano. */
	private static final class Focus extends Mechanic {
		@Override
		protected void onHit(Hunter hunter, Foe foe, boolean melee) {
			hunter.focus = Math.min(10, hunter.focus + 1);
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return 1 + hunter.focus * 0.1;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.bar(Say.of("meter.focus"), hunter.focus / 10.0);
		}
	}

	/** A areia toma o piso a partir das paredes e prende os pés. */
	private static final class Sandfill extends Mechanic {
		private static final int FULL = 20 * 36;

		private record Flow(int start, List<BlockPos> cells, int[] done) {
		}

		@Override
		protected void onRoom(Place place) {
			List<BlockPos> cells = new ArrayList<>(run.pools.cells(place).stream().map(BlockPos::below).filter(pos -> run.site.solid(pos.getX(), pos.getY(), pos.getZ())).toList());
			Map<BlockPos, Double> order = new HashMap<>();
			cells.forEach(pos -> order.put(pos, place.edge(pos.getX() + 0.5, pos.getZ() + 0.5) + run.rng.between(-0.25, 0.25)));
			cells.sort((a, b) -> Double.compare(order.get(b), order.get(a)));
			place.extra = new Flow(run.tick, cells, new int[1]);
		}

		@Override
		protected void tick(Place place) {
			if (run.tick % 5 != 0 || !(place.extra instanceof Flow flow)) {
				return;
			}
			int wanted = (int) (Math.min(1, (double) (run.tick - flow.start) / FULL) * 0.85 * flow.cells.size());
			for (; flow.done[0] < wanted; flow.done[0]++) {
				run.pools.paint(flow.cells.get(flow.done[0]), Blocks.SOUL_SAND.defaultBlockState());
			}
		}

		@Override
		protected void onClear(Place place) {
			if (place.extra instanceof Flow flow) {
				for (int k = 0; k < flow.done[0]; k++) {
					if (run.fittings.at(flow.cells.get(k)) == null) {
						run.site.restore(run.level, flow.cells.get(k));
					}
				}
				flow.done[0] = 0;
			}
		}

		@Override
		protected double foeSpeed(Foe foe) {
			BlockState floor = run.level.getBlockState(foe.body.blockPosition().below());
			return floor.is(Blocks.SOUL_SAND) ? 0.6 : 1;
		}
	}

	/** Vagonetes desgovernados passam pelos trilhos. */
	private static final class Carts extends Mechanic {
		@Override
		protected void tick(Place place) {
			if (place.room.track == null || place.room.track.cells().length < 2 || run.tick % 130 != 0) {
				return;
			}
			int[][] cells = place.room.track.cells();
			boolean flip = run.rng.chance(0.5);
			int[] a = cells[flip ? cells.length - 1 : 0], b = cells[flip ? 0 : cells.length - 1];
			double length = Math.max(1, Math.hypot(b[0] - a[0], b[2] - a[2])), angle = Math.atan2(b[0] - a[0], b[2] - a[2]);
			run.sound("whistle", a[0], a[1], a[2]);
			run.add(Zone.circle(a[0] + 0.5, a[1], a[2] + 0.5, 1).facing(angle).warn(32).life((int) Math.ceil(length / 0.75) + 2).damage(6).push(9).tone(Zone.Tone.DANGER).all(3).look("cart").sound("cart").onTick(zone -> {
				zone.x += Math.sin(angle) * 0.75;
				zone.z += Math.cos(angle) * 0.75;
			}));
		}
	}

	/** Os pisos soltos caem um instante depois de pisados e voltam mais tarde. */
	private static final class Crumble extends Mechanic {
		private final Map<BlockPos, Integer> falling = new HashMap<>();
		private final Map<BlockPos, Integer> fallen = new HashMap<>();

		private @Nullable BlockPos under(Vec3 at) {
			BlockPos pos = BlockPos.containing(at.x, at.y - 0.5, at.z);
			return run.isLoose(pos) ? pos : null;
		}

		@Override
		protected boolean shaky(Hunter hunter) {
			return under(hunter.at()) != null;
		}

		@Override
		protected void tick(Hunter hunter) {
			BlockPos pos = hunter.player().onGround() ? under(hunter.at()) : null;
			if (pos == null) {
				return;
			}
			int wide = hunter.place.room.pit != null ? 1 : 0;
			for (BlockPos near : BlockPos.betweenClosed(pos.offset(-wide, 0, -wide), pos.offset(wide, 0, wide))) {
				if (run.isLoose(near) && !fallen.containsKey(near)) {
					falling.putIfAbsent(near.immutable(), run.tick + (near.equals(pos) ? 14 : 24));
				}
			}
		}

		@Override
		protected void tick() {
			for (Foe foe : run.foes()) {
				if (!foe.dead() && !foe.flying() && foe.body.onGround() && run.overAbyss(foe.x(), foe.y(), foe.z())) {
					if (foe.elite || foe.boss) {
						run.hurt(foe, foe.maxHp() * (foe.boss ? 0.1 : 0.35));
						run.sendBack(foe);
					} else {
						run.kill(foe);
					}
				}
			}
			falling.entrySet().removeIf(tile -> {
				if (run.tick < tile.getValue()) {
					return false;
				}
				BlockPos pos = tile.getKey();
				run.burst(pos);
				run.site.set(run.level, pos, Blocks.AIR.defaultBlockState());
				fallen.put(pos, run.tick + 90);
				return true;
			});
			fallen.entrySet().removeIf(tile -> {
				if (run.tick < tile.getValue()) {
					return false;
				}
				run.site.restore(run.level, tile.getKey());
				return true;
			});
		}
	}

	/** A plateia premia quem ataca e castiga quem se esconde. */
	private static final class Wager extends Mechanic {
		private double hype = 40;

		@Override
		protected void onRoom(Place place) {
			hype = Math.max(hype, 40);
		}

		@Override
		protected void tick(Place place) {
			List<Hunter> hunters = run.huntersIn(place);
			if (hunters.isEmpty()) {
				return;
			}
			hype = Math.clamp(hype - 0.12, 0, 100);
			Hunter one = run.rng.pick(hunters);
			if (hype > 70 && run.tick % 110 == 0) {
				run.drop(run.rng.chance(0.2) ? Drop.Kind.FLASK : Drop.Kind.HEART, one.at().add(run.rng.between(-3, 3), 2, run.rng.between(-3, 3)), 3);
				run.sound("cheer", one.at());
			}
			if (hype < 18 && run.tick % 45 == 0) {
				run.add(Zone.circle(one.x(), place.room.y, one.z(), 1.2).warn(22).life(2).damage(2.5).tone(Zone.Tone.STONE).look("fall"));
			}
		}

		@Override
		protected void onSwing(Hunter hunter, int hits) {
			hype = Math.min(100, hype + hits * 4);
		}

		@Override
		protected void onHurt(Hunter hunter, double amount) {
			hype = Math.max(0, hype - 7);
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.bar(Say.of("meter.crowd"), hype / 100);
		}
	}

	/** O coração do titã bate: pular a onda na hora certa a devolve nos inimigos. */
	private static final class Heartbeat extends Mechanic {
		@Override
		protected void tick(Place place) {
			if (run.tick % 95 != 0) {
				return;
			}
			run.sound("heart", place.center());
			List<Hunter> returned = new ArrayList<>();
			run.add(Zone.ring(place.center(), 1, Math.max(place.room.rx, place.room.rz), 8).warn(14).damage(2.5).tone(Zone.Tone.BLOOD).sound("thud").onTick(zone -> {
				for (Hunter hunter : run.huntersIn(place)) {
					if (returned.contains(hunter) || hunter.player().onGround() || Math.abs(Math.hypot(hunter.x() - zone.x, hunter.z() - zone.z) - zone.r) > 0.8) {
						continue;
					}
					returned.add(hunter);
					run.add(Zone.circle(hunter.x(), place.room.y, hunter.z(), 5).warn(1).life(2).damage(3).tone(Zone.Tone.MAGIC).onlyFoes());
				}
			}));
		}
	}

	/** Névoa venenosa que só some quando alguém bebe do caldeirão. */
	private static final class Brew extends Mechanic {
		private static final List<String> POTIONS = List.of("strength", "healing", "haste");
		private String buff = "";
		private int until;

		private boolean has(String name) {
			return until > run.tick && buff.equals(name);
		}

		private void clearMist() {
			run.zones().stream().filter(zone -> zone.look.equals("mist")).toList().forEach(run::remove);
		}

		@Override
		protected void tick(Place place) {
			if (run.tick % 100 == 0) {
				run.add(Zone.circle(run.randomSpot(place, 0.85), 2.4).warn(20).life(420).every(25).damage(0.8).effect("poison").tone(Zone.Tone.POISON).look("mist").silent().in(place));
			}
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			clearMist();
			fixture.used = true;
			String potion = run.rng.pick(POTIONS);
			if (potion.equals("healing")) {
				run.hunters().forEach(member -> member.heal(member.player().getMaxHealth() * 0.5));
			} else {
				buff = potion;
				until = run.tick + 400;
			}
			run.message(Say.of("brew." + potion), Say.of("brew.text"));
		}

		@Override
		protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
			return melee && has("strength") ? 1.4 : 1;
		}

		@Override
		protected double hunterSpeed(Hunter hunter) {
			return has("haste") ? 1.3 : 1;
		}

		@Override
		protected void onClear(Place place) {
			clearMist();
		}
	}

	/** Três níveis de água, trocados por alavanca. */
	private static final class WaterLevel extends Mechanic {
		private static final double[] HEIGHTS = {0, 0.5, 1.75};
		private int level = 1;

		@Override
		protected void onRoom(Place place) {
			if (place.fighting()) {
				run.pools.fill(place, HEIGHTS[level]);
			}
		}

		@Override
		protected Component label(Fixture fixture, Place place) {
			return fixture.is("nivel") ? Say.of("use.water", Say.of("water." + level)) : null;
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			level = (level + 1) % 3;
			run.places.stream().filter(Place::fighting).forEach(active -> run.pools.fill(active, HEIGHTS[level]));
			run.message(Say.of("water.now", Say.of("water." + level)), Component.empty());
		}

		@Override
		protected void onClear(Place place) {
			run.pools.fill(place, 0);
		}

		@Override
		protected double foeSpeed(Foe foe) {
			return foe.id.equals("drowned") && foe.body.isInWater() ? 1.35 : 1;
		}

		@Override
		protected Meter meter(Hunter hunter) {
			return Meter.bar(Say.of("meter.water"), level / 2.0);
		}
	}

	/** Um sentinela corre para o sino. Se tocar, vem reforço; se você tocar antes, a guarda se confunde. */
	private static final class Alarm extends Mechanic {
		private static final class Bell {
			private @Nullable Foe guard;
			private boolean rung;
		}

		private static Bell bell(Place place) {
			if (!(place.extra instanceof Bell)) {
				place.extra = new Bell();
			}
			return (Bell) place.extra;
		}

		@Override
		protected void onSpawn(Foe foe) {
			Bell bell = bell(foe.home);
			if (bell.guard == null && !foe.boss && !foe.minion && foe.home.active() && foe.home.wave == 1) {
				bell.guard = foe;
				foe.sentinel = true;
				foe.body.setGlowingTag(true);
			}
		}

		@Override
		protected void tick(Place place) {
			Bell bell = bell(place);
			List<Fixture> alarms = run.fixturesIn(place, "alarme");
			if (bell.rung || alarms.isEmpty() || bell.guard == null || bell.guard.dead() || bell.guard.rising()) {
				return;
			}
			Fixture alarm = alarms.getFirst();
			Foe guard = bell.guard;
			if (run.tick % 6 == 0) {
				guard.body.setTarget(null);
				guard.body.getNavigation().moveTo(alarm.x(), alarm.pos.getY(), alarm.z(), 1.2);
			}
			if (!near(guard.x(), guard.y(), guard.z(), alarm, 2.2) || ++guard.ringing < 24) {
				return;
			}
			bell.rung = true;
			guard.sentinel = false;
			Rooms.send(run, place, run.hordes.budget(place.room) * 0.35, null);
			place.wave--;
			run.sound("bell", alarm.center());
			run.message(Say.of("alarm.title"), Say.of("alarm.text"));
		}

		@Override
		protected void use(Hunter hunter, Fixture fixture, Place place) {
			Bell bell = bell(place);
			bell.rung = true;
			if (bell.guard != null) {
				bell.guard.sentinel = false;
			}
			run.foesOf(place).stream().filter(foe -> !foe.boss).forEach(foe -> {
				foe.slow(160);
				foe.vulnerable = 1.3;
			});
			run.sound("bell", fixture.center());
			run.message(Say.of("false_alarm.title"), Say.of("false_alarm.text"));
		}

		@Override
		protected @Nullable Component label(Fixture fixture, Place place) {
			return !fixture.is("alarme") || !place.fighting() || bell(place).rung ? null : Say.of("use.alarme");
		}
	}

	/** Os bolsões de esporos curam quem está perto quando estouram: você ou eles. */
	private static final class Spores extends Mechanic {
		@Override
		protected void onBroken(Fixture fixture, Place place) {
			if (!fixture.is("esporo")) {
				return;
			}
			Vec3 at = Vec3.atBottomCenterOf(fixture.pos);
			boolean foes = run.foesNear(at, 5).findAny().isPresent();
			run.add(Zone.circle(at, 3.2).warn(1).life(90).every(12).damage(0).healFoes(foes ? 2 : 0).tone(Zone.Tone.SPORE).look("mist").sound("puff"));
			if (!foes) {
				run.near(at, 7).forEach(hunter -> hunter.heal(hunter.player().getMaxHealth() * 0.35));
			}
		}

		@Override
		protected void tick(Place place) {
			List<Fixture> pods = run.tick % 170 == 0 ? run.fixturesIn(place, "esporo") : List.of();
			if (!pods.isEmpty() && run.foesOf(place).stream().anyMatch(foe -> near(foe.x(), foe.y(), foe.z(), pods.getFirst(), 4))) {
				run.fittings.hurt(pods.getFirst(), 99);
			}
		}
	}
}
