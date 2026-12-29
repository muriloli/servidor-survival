package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.Dungeon;
import dev.servidorsurvival.dungeon.gen.Grid;
import dev.servidorsurvival.dungeon.gen.Link;
import dev.servidorsurvival.dungeon.gen.Num;
import dev.servidorsurvival.dungeon.gen.Rng;
import dev.servidorsurvival.dungeon.gen.Trap;
import dev.servidorsurvival.dungeon.world.Site;
import dev.servidorsurvival.quest.QuestTracker;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ObjIntConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Uma partida: um grupo, uma masmorra e tudo o que está acontecendo lá dentro. */
public final class Run {
	private static final int DEATH_TICKS = 20 * 15;
	private static final int MAX_FOES = 40;
	/** Marca dos mobs da masmorra, guardada com eles. */
	private static final String OURS = "servidorsurvival.masmorra";
	private static final double PULL_GRACE = 50;

	private record Later(int at, Runnable action) {
	}

	private static final class Pack {
		final int[] at;
		List<Foe> foes;

		Pack(int[] at) {
			this.at = at;
		}
	}

	public final Site site;
	public final Dungeon dungeon;
	public final ServerLevel level;
	public final Catalog catalog;
	public final Rng rng;
	public final int floor;
	public final List<Place> places;
	final List<Door> doors;
	public final List<Fixture> fixtures = new ArrayList<>();
	final Set<String> affixes;
	final Gates gates;
	final Fittings fittings;
	final Hordes hordes;
	final Pools pools;
	final Mechanic mechanic;
	final Board board;
	private final Map<UUID, Hunter> hunters = new HashMap<>();
	private final Map<Mob, Foe> foes = new HashMap<>();
	private final List<Zone> zones = new ArrayList<>();
	private final List<Drop> drops = new ArrayList<>();
	private final List<Later> later = new ArrayList<>();
	private final List<Pack> packs = new ArrayList<>();
	private final int lowest;

	public int tick;
	int time;
	Scaling scale;
	double speedRate = 1;
	double countRate = 1;
	double bossRate = 1;
	double eliteRate = 1;
	double stress;
	public int bonus;
	int seals;
	boolean bossKey;
	boolean won;
	boolean descending;
	private int zoneIds;
	private boolean spawning;
	private @Nullable Vec3 shadow;
	/** Posição da criatura gigante, quando a masmorra tem uma. */
	public @Nullable Titan titan;

	Run(Site site, ServerLevel level, Catalog catalog, List<Hunter> group, int floor) {
		this.site = site;
		this.level = level;
		this.catalog = catalog;
		this.floor = floor;
		dungeon = site.dungeon;
		rng = new Rng(dungeon.seed() + "/partida/" + floor);
		places = dungeon.plan().rooms.stream().map(Place::new).toList();
		doors = dungeon.plan().links.stream().map(Door::new).toList();
		affixes = new HashSet<>(dungeon.affixes());
		scale = Scaling.of(dungeon.level(), group.size());
		lowest = places.stream().mapToInt(place -> place.room.y).min().orElse(0) - 9;
		if (dungeon.vast() != null) {
			dungeon.vast().packs().forEach(pack -> packs.add(new Pack(pack)));
			titan = new Titan(dungeon.vast().giant(), site.originX);
		}
		board = new Board(this);
		gates = new Gates(this);
		fittings = new Fittings(this);
		hordes = new Hordes(this);
		pools = new Pools(this);
		mechanic = Mechanics.of(dungeon.type().mechanic.id());
		mechanic.join(this);
		group.forEach(this::add);
	}

	// Grupo

	void add(Hunter hunter) {
		hunters.put(hunter.id, hunter);
		scale = Scaling.of(dungeon.level(), hunters.size());
		hunter.place = places.get(dungeon.plan().entrance);
		Fixture portal = fixtures.stream().filter(fixture -> fixture.is("portal")).findFirst().orElseThrow();
		Vec3 spot = beside(portal.pos);
		double yaw = look(spot, portal.center(), hunter.place.center());
		hunter.checkpoint = spot;
		hunter.safe = spot;
		hunter.lastStep = spot;
		hunter.guardedUntil = tick + 60;
		hunter.restoreBody();
		hunter.player().teleport(new TeleportTransition(level, spot, Vec3.ZERO, (float) -Math.toDegrees(yaw), 0, TeleportTransition.PLAY_PORTAL_SOUND));
		board.open(hunter);
		mechanic.onJoin(hunter);
		tell(hunter, Say.plain(dungeon.type().name), Say.plain(dungeon.type().pitch));
	}

	/** Para o meio da sala, ou de costas para o portal quando ele está no caminho. */
	private static double look(Vec3 spot, Vec3 portal, Vec3 center) {
		double yaw = Math.atan2(center.x - spot.x, center.z - spot.z), back = Math.atan2(spot.x - portal.x, spot.z - portal.z);
		return Math.cos(yaw - back) < 0.3 ? back : yaw;
	}

	@Nullable Hunter hunter(UUID id) {
		return hunters.get(id);
	}

	/** Todos os que fazem parte do grupo e estão conectados, caídos ou não. */
	List<Hunter> members() {
		return hunters.values().stream().filter(Hunter::present).toList();
	}

	List<Hunter> everyone() {
		return List.copyOf(hunters.values());
	}

	/** Quem está de pé e pode lutar agora. */
	public List<Hunter> hunters() {
		return hunters.values().stream().filter(Hunter::up).toList();
	}

	public List<Hunter> huntersIn(Place place) {
		return hunters.values().stream().filter(hunter -> hunter.up() && hunter.place == place).toList();
	}

	int groupSize() {
		return Math.max(1, hunters.size());
	}

	public @Nullable Hunter nearest(Vec3 at, double reach) {
		return hunters().stream().filter(hunter -> hunter.at().distanceTo(at) <= reach).min(Comparator.comparingDouble(hunter -> hunter.at().distanceToSqr(at))).orElse(null);
	}

	public List<Hunter> near(Vec3 at, double reach) {
		return hunters().stream().filter(hunter -> hunter.at().distanceTo(at) <= reach).toList();
	}

	void rejoin(ServerPlayer player) {
		Hunter hunter = hunters.get(player.getUUID());
		hunter.rejoin(player);
		hunter.restoreBody();
		hunter.lastStep = player.position();
		board.open(hunter);
	}

	void leave(Hunter hunter, boolean finished) {
		hunters.remove(hunter.id);
		Runs.sendHome(this, hunter, finished);
	}

	/** Passa para outra partida sem voltar para casa. */
	void release(Hunter hunter) {
		hunters.remove(hunter.id);
		board.dropBars(hunter);
	}

	// Consultas

	public boolean has(String affix) {
		return affixes.contains(affix);
	}

	public int rank() {
		return catalog.rarities().indexOf(dungeon.rarity());
	}

	Catalog.Mob mob(String id) {
		return catalog.mobs().get(id);
	}

	private static EntityDimensions sizeOf(String id) {
		EntityType<?> type = Foe.kind(id);
		return type == null ? EntityTypes.ZOMBIE.getDimensions() : type.getDimensions();
	}

	double heightOf(String id) {
		return sizeOf(id).height();
	}

	double widthOf(String id) {
		return sizeOf(id).width();
	}

	public Place finalPlace() {
		return places.get(dungeon.plan().boss);
	}

	int sealsNeeded() {
		return doors.stream().mapToInt(door -> door.link.seals).max().orElse(0);
	}

	public @Nullable Place placeAt(double x, double y, double z) {
		int bx = (int) Math.floor(x), by = (int) Math.floor(y + 0.2), bz = (int) Math.floor(z);
		int area = site.has(bx, by, bz) ? site.areaAt(bx, by, bz) : 0;
		return area > 0 && area < Grid.VOID_AREA ? places.get(area - 1) : null;
	}

	public boolean overAbyss(double x, double y, double z) {
		int bx = (int) Math.floor(x), by = (int) Math.floor(y + 0.4), bz = (int) Math.floor(z);
		return site.has(bx, by, bz) && site.areaAt(bx, by, bz) == Grid.VOID_AREA;
	}

	/** Primeira altura onde dá para ficar de pé perto da pedida, ou -1. */
	public int floorAt(int x, int y, int z, int range) {
		for (int step = 0; step <= range; step++) {
			if (site.canStand(x, y + step, z)) {
				return y + step;
			}
			if (step > 0 && site.canStand(x, y - step, z)) {
				return y - step;
			}
		}
		return -1;
	}

	/** Há telhado, copa ou rocha logo acima? */
	public boolean covered(LivingEntity body) {
		int x = body.getBlockX(), z = body.getBlockZ(), from = (int) Math.floor(body.getY() + 2);
		for (int y = from; y < Math.min(dungeon.grid().ny - 4, from + 32); y++) {
			if (site.has(x, y, z) && site.solid(x, y, z)) {
				return true;
			}
		}
		return false;
	}

	public boolean sees(Vec3 from, LivingEntity target) {
		return level.clip(new ClipContext(from, target.getEyePosition(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS;
	}

	/** Quanto a direção pedida coincide com o ângulo: 1 na frente, -1 nas costas. */
	public static double facing(double angle, double dx, double dz) {
		double length = Math.hypot(dx, dz);
		return length == 0 ? 1 : (dx * Math.sin(angle) + dz * Math.cos(angle)) / length;
	}

	List<Fixture> fixturesIn(Place place, String type) {
		return fittings.of(place, type);
	}

	/** O objeto para de funcionar por um tempo. */
	void rest(Fixture fixture, int ticks) {
		fixture.used = true;
		after(ticks, () -> {
			fixture.used = false;
			fittings.refresh(fixture);
		});
	}

	/** Piso solto, que cai depois de pisado. */
	boolean isLoose(BlockPos pos) {
		return site.has(pos.getX(), pos.getY(), pos.getZ()) && site.areaAt(pos.getX(), pos.getY(), pos.getZ()) == Grid.VOID_AREA + 1;
	}

	void burst(BlockPos pos) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, site.state(pos)), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 14, 0.4, 0.3, 0.4, 0.05);
	}

	/** Distância a pé de cada bloco até a entrada, com todas as portas abertas. Zero é onde não se chega. */
	int[] distances(int x, int y, int z) {
		Grid grid = dungeon.grid();
		int[] cost = new int[grid.nx * grid.ny * grid.nz];
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		cost[site.index(x, y, z)] = 1;
		queue.add(new int[]{x, y, z});
		for (int[] at = queue.poll(); at != null; at = queue.poll()) {
			int here = cost[site.index(at[0], at[1], at[2])];
			for (int[] dir : Num.DIRS) {
				for (int dy = -1; dy <= 1; dy++) {
					int nx = at[0] + dir[0], ny = at[1] + dy, nz = at[2] + dir[1];
					if (site.walkable(nx, ny, nz) && cost[site.index(nx, ny, nz)] == 0) {
						cost[site.index(nx, ny, nz)] = here + 1;
						queue.add(new int[]{nx, ny, nz});
					}
				}
			}
		}
		return cost;
	}

	void eachReached(int[] cost, ObjIntConsumer<BlockPos> visitor) {
		Grid grid = dungeon.grid();
		for (int i = 0; i < cost.length; i++) {
			if (cost[i] > 0) {
				visitor.accept(new BlockPos(site.originX + i % grid.nx, i / (grid.nx * grid.nz), i % (grid.nx * grid.nz) / grid.nx), cost[i]);
			}
		}
	}

	public Vec3 randomSpot(Place place, double share) {
		for (int k = 0; k < 20; k++) {
			double dx = rng.between(-place.room.rx, place.room.rx) * share, dz = rng.between(-place.room.rz, place.room.rz) * share;
			if (place.room.contains((int) Math.round(dx), (int) Math.round(dz))) {
				return place.center().add(dx, 0, dz);
			}
		}
		return place.center();
	}

	/** Um ponto livre encostado naquele bloco. */
	Vec3 beside(BlockPos pos) {
		for (int reach = 1; reach < 4; reach++) {
			for (int dz = -reach; dz <= reach; dz++) {
				for (int dx = -reach; dx <= reach; dx++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) < reach) {
						continue;
					}
					int y = floorAt(pos.getX() + dx, pos.getY(), pos.getZ() + dz, 1);
					if (y >= 0) {
						return new Vec3(pos.getX() + dx + 0.5, y, pos.getZ() + dz + 0.5);
					}
				}
			}
		}
		return Vec3.atBottomCenterOf(pos.above());
	}

	// Avisos

	public void message(Component title, Component text) {
		members().forEach(hunter -> tell(hunter, title, text));
	}

	void tell(Hunter hunter, Component title, Component text) {
		board.message(hunter, title, text);
	}

	void ask(Hunter hunter, Component title, Component note, List<Choice.Option> options) {
		board.ask(hunter, title, note, options, false);
	}

	/** Para o que já foi gasto ao perguntar: a pergunta só fecha respondida. */
	void askFirmly(Hunter hunter, Component title, Component note, List<Choice.Option> options) {
		board.ask(hunter, title, note, options, true);
	}

	public void sound(String id, double x, double y, double z) {
		Noise noise = Noise.of(id);
		level.playSound(null, x, y, z, noise.sound(), SoundSource.HOSTILE, noise.volume(), noise.pitch());
	}

	public void sound(String id, Vec3 at) {
		sound(id, at.x, at.y, at.z);
	}

	void sound(String id, Vec3 at, float pitch) {
		Noise noise = Noise.of(id);
		level.playSound(null, at.x, at.y, at.z, noise.sound(), SoundSource.BLOCKS, noise.volume(), pitch);
	}

	public void streak(Vec3 from, Vec3 to, int color) {
		double length = from.distanceTo(to);
		DustParticleOptions dust = new DustParticleOptions(color, 1);
		for (double at = 0; at < length; at += 0.4) {
			Vec3 point = from.lerp(to, at / length);
			level.sendParticles(dust, point.x, point.y, point.z, 1, 0, 0, 0, 0);
		}
	}

	void ringOfDust(Vec3 center, double radius, int color) {
		DustParticleOptions dust = new DustParticleOptions(color, 1);
		int points = (int) (radius * 6);
		for (int k = 0; k < points; k++) {
			double angle = Math.PI * 2 * k / points;
			level.sendParticles(dust, center.x + Math.sin(angle) * radius, center.y + 0.15, center.z + Math.cos(angle) * radius, 1, 0, 0, 0, 0);
		}
	}

	public void after(int ticks, Runnable action) {
		later.add(new Later(tick + ticks, action));
	}

	// Passo da partida

	void tick() {
		tick++;
		time++;
		runLater();
		stress = Math.max(0, stress - 0.006);
		for (Hunter hunter : hunters()) {
			step(hunter);
		}
		for (Place place : places) {
			if (place.active() != place.held) {
				hold(place, place.active());
			}
			if (place.active()) {
				if (Rooms.tick(this, place)) {
					clear(place);
				} else if (place.fighting()) {
					mechanic.tick(place);
				}
			}
		}
		stirPacks();
		mechanic.tick();
		for (Hunter hunter : hunters()) {
			mechanic.tick(hunter);
			hunter.setPace(mechanic.hunterSpeed(hunter), mechanic.gravity(hunter));
		}
		stepAffixes();
		tickFoes();
		tickZones();
		drops.removeIf(drop -> drop.tick(this));
		revive();
		board.tick();
	}

	/** Um teleporte longo solta o mapa por um instante, e a luta não pode parar por isso. */
	private void hold(Place place, boolean on) {
		place.held = on;
		site.hold(level, BlockPos.containing(place.center()), Math.ceilDiv(Math.max(place.room.rx, place.room.rz), 16) + 2, on);
	}

	private void runLater() {
		List<Later> ready = later.stream().filter(entry -> entry.at <= tick).toList();
		later.removeAll(ready);
		ready.forEach(entry -> entry.action.run());
	}

	private void step(Hunter hunter) {
		ServerPlayer player = hunter.player();
		Vec3 at = hunter.at();
		hunter.pace = Math.hypot(at.x - hunter.lastStep.x, at.z - hunter.lastStep.z) * 20;
		hunter.heading = at.subtract(hunter.lastStep);
		hunter.lastStep = at;
		if (hunter.flaskWait > 0) {
			hunter.flaskWait--;
		}
		int x = player.getBlockX(), y = (int) Math.floor(at.y + 0.4), z = player.getBlockZ();
		boolean abyss = overAbyss(at.x, at.y, at.z);
		if (tick % 5 == 0 && player.onGround() && !abyss && !player.isInWater() && !mechanic.shaky(hunter) && site.canStand(x, y, z)) {
			hunter.safe = new Vec3(x + 0.5, at.y, z + 0.5);
		}
		hunter.lost = player.onGround() && abyss && !site.walkable(x, y, z) ? hunter.lost + 1 : 0;
		boolean outside = !site.has(x, y, z) || site.areaAt(x, y, z) == 0 && at.y < lowest;
		if (at.y < 1.5 || outside || hunter.lost > 12) {
			fall(hunter);
			return;
		}
		Place place = placeAt(at.x, at.y, at.z);
		if (place != null) {
			hunter.place = place;
			enter(hunter, place);
		}
	}

	private void enter(Hunter hunter, Place place) {
		if (!place.visited) {
			place.visited = true;
			board.mapChanged();
		}
		for (int index : place.room.links) {
			Door door = doors.get(index);
			Link link = door.link;
			if (!door.seen && link.path != null && (!place.room.wild || Math.hypot(link.path[0][0] - hunter.x(), link.path[0][2] - hunter.z()) < 34)) {
				door.seen = true;
				board.mapChanged();
			}
		}
		if (place.state == Place.State.IDLE && (place.room.wild || place.edge(hunter.x(), hunter.z()) < 1 && Math.abs(hunter.y() - place.room.y) < 4 && gates.clearOf(place, hunter))) {
			Rooms.start(this, place, hunter);
			board.mapChanged();
			if (place.room.wild) {
				hunter.checkpoint = hunter.safe;
			}
		}
	}

	private void fall(Hunter hunter) {
		hunter.lost = 0;
		hunter.falls++;
		moveTo(hunter, hunter.safe);
		sound("fall", hunter.safe);
		double share = hunter.place.room.pit != null ? 0.07 : 0.12;
		Blows.strike(this, hunter, hunter.player().getMaxHealth() * share);
	}

	void moveTo(Hunter hunter, Vec3 to) {
		ServerPlayer player = hunter.player();
		player.teleportTo(to.x, to.y, to.z);
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		hunter.lastStep = to;
	}

	private void clear(Place place) {
		place.state = Place.State.DONE;
		gates.bar(place, false);
		for (Foe foe : foesOf(place)) {
			dismiss(foe);
		}
		mechanic.onClear(place);
		sound("clear", place.center());
		Rooms.reward(this, place);
		board.mapChanged();
	}

	/** As portas fecham assim que a luta começa. Quem ficou para trás tem um instante e depois é trazido. */
	void gather(Place place, Hunter first) {
		after((int) PULL_GRACE, () -> {
			if (!place.active()) {
				return;
			}
			for (Hunter hunter : hunters()) {
				if (hunter.place != place && !hunter.place.active()) {
					bring(hunter, place);
				}
			}
		});
	}

	private void bring(Hunter hunter, Place place) {
		Hunter inside = huntersIn(place).stream().findFirst().orElse(null);
		moveTo(hunter, inside == null ? place.center() : inside.safe);
		hunter.place = place;
		hunter.guardedUntil = tick + 40;
		sound("portal", hunter.at());
	}

	/** Entrar por uma porta fechada no meio da luta. */
	void joinFight(Hunter hunter) {
		places.stream().filter(place -> place.active() && place != hunter.place && !huntersIn(place).isEmpty()).findFirst().ifPresent(place -> {
			hunter.returnsAt = -1;
			bring(hunter, place);
		});
	}

	// Terras abertas

	/** Bandos dormem espalhados pelo terreno. Acordam com alguém perto e desistem se todos forem longe. */
	private void stirPacks() {
		if (tick % 10 != 0 || packs.isEmpty()) {
			return;
		}
		packs.removeIf(pack -> {
			Vec3 at = new Vec3(pack.at[1] + 0.5, pack.at[2], pack.at[3] + 0.5);
			Hunter closest = nearest(at, 1000);
			double distance = closest == null ? 1000 : Math.hypot(closest.x() - at.x, closest.z() - at.z);
			if (pack.foes != null) {
				pack.foes.removeIf(Foe::dead);
				if (pack.foes.isEmpty()) {
					return true;
				}
				if (distance > 62 && pack.foes.stream().allMatch(foe -> nearest(foe.at(), 40) == null)) {
					pack.foes.forEach(this::dismiss);
					pack.foes = null;
				}
			} else if (distance < 25 && closest.place.room.wild && Math.abs(at.y - closest.y()) < 12 && foes.size() < 26) {
				wake(pack, at);
			}
			return false;
		});
	}

	private void wake(Pack pack, Vec3 at) {
		Place home = places.get(pack.at[0]);
		List<Place.Ticket> tickets = hordes.compose(home.room, 'S', hordes.budget(home.room, 'S') * 0.4, Hordes.formation("cerco"), 1).stream().limit(5).toList();
		pack.foes = new ArrayList<>();
		for (int k = 0; k < tickets.size(); k++) {
			double angle = (double) k / tickets.size() * Math.PI * 2;
			Vec3 spot = at;
			for (double reach = 2.5; reach >= 0; reach -= 0.5) {
				int x = (int) Math.floor(at.x + Math.sin(angle) * reach), z = (int) Math.floor(at.z + Math.cos(angle) * reach), y = floorAt(x, pack.at[2], z, 2);
				if (y >= 0) {
					spot = new Vec3(x + 0.5, y, z + 0.5);
					break;
				}
			}
			pack.foes.add(spawn(Spawn.of(tickets.get(k).mob()).at(spot).traits(tickets.get(k).traits()), home));
		}
	}

	// Mobs

	public Foe spawn(Spawn order, Place home) {
		Catalog.Mob base = mob(order.id);
		EntityType<?> type = Foe.kind(order.id);
		if (!(type != null && type.create(level, EntitySpawnReason.TRIGGERED) instanceof Mob body)) {
			throw new IllegalStateException("Mob desconhecido na masmorra: " + order.id);
		}
		Vec3 at = order.at != null ? order.at : hordes.spot(home, order.formation, base);
		body.snapTo(at.x, at.y, at.z, (float) rng.between(-180, 180), 0);
		body.finalizeSpawn(level, level.getCurrentDifficultyAt(body.blockPosition()), EntitySpawnReason.TRIGGERED, null);
		return enlist(body, order, home, base);
	}

	Foe enlist(Mob body, Spawn order, Place home, Catalog.Mob base) {
		body.setPersistenceRequired();
		body.addTag(OURS);
		if (body instanceof Zombie zombie) {
			zombie.setBaby(false);
		}
		if (body instanceof AbstractCubeMob cube) {
			cube.setSize(2, true);
		}
		if (body.isPassenger()) {
			body.stopRiding();
		}
		double hp = base.hp() * scale.health() * order.health;
		if (!order.boss && has("fortificada")) {
			hp *= 1.35;
		}
		if (!order.traits.isEmpty()) {
			hp *= 2.6;
		}
		double grown = order.traits.isEmpty() ? order.scale : order.scale * 1.15;
		double damage = base.damage() * scale.damage() * order.damage;
		Foe.base(body, Attributes.MAX_HEALTH, hp);
		Foe.base(body, Attributes.ATTACK_DAMAGE, damage);
		Foe.base(body, Attributes.FOLLOW_RANGE, 48);
		Foe.base(body, Attributes.SCALE, grown);
		body.setHealth(body.getMaxHealth());

		Foe foe = new Foe(this, body, order.id, base, home, damage);
		foe.boss = order.boss;
		foe.shield = has("escudos") && !order.boss ? 3 : 0;
		if (!order.traits.isEmpty()) {
			foe.crown(order.traits.stream().map(this::trait).toList());
		}
		foe.calm();
		foe.rise(order.instant ? 0 : 14);
		foes.put(body, foe);
		spawning = true;
		level.addFreshEntityWithPassengers(body);
		spawning = false;
		if (!order.instant) {
			level.sendParticles(ParticleTypes.POOF, at(body).x, at(body).y + 0.6, at(body).z, 14, 0.4, 0.6, 0.4, 0.02);
		}
		mechanic.onSpawn(foe);
		return foe;
	}

	private static Vec3 at(Entity body) {
		return body.position();
	}

	Catalog.Trait trait(String id) {
		return catalog.traits().stream().filter(trait -> trait.id().equals(id)).findFirst().orElseThrow();
	}

	/** Mob que apareceu sem ser chamado: pedaço de slime, vex de invocador. Entra na luta como ajudante. */
	void adopt(Mob body) {
		if (spawning || foes.containsKey(body)) {
			return;
		}
		if (body.entityTags().contains(OURS)) {
			comeBack(body);
			return;
		}
		String id = EntityType.getKey(body.getType()).getPath();
		Catalog.Mob base = catalog.mobs().getOrDefault(id, catalog.mobs().get("silverfish"));
		Place home = placeAt(body.getX(), body.getY(), body.getZ());
		if (foes.size() >= MAX_FOES) {
			body.discard();
			return;
		}
		if (home == null) {
			Hunter closest = nearest(body.position(), 40);
			home = closest == null ? places.get(dungeon.plan().entrance) : closest.place;
		}
		body.setPersistenceRequired();
		body.addTag(OURS);
		Foe foe = new Foe(this, body, id, base, home, base.damage() * scale.damage() * 0.6);
		Foe.base(body, Attributes.ATTACK_DAMAGE, foe.damage);
		foe.minion = true;
		foe.split = true;
		foe.rise(0);
		foes.put(body, foe);
	}

	/** O pedaço do mapa carregou de novo e o jogo criou outro corpo para o mesmo mob. */
	private void comeBack(Mob body) {
		Foe foe = foes.values().stream().filter(known -> known.away() && known.body.getUUID().equals(body.getUUID())).findFirst().orElse(null);
		if (foe == null) {
			body.discard();
			return;
		}
		foes.remove(foe.body);
		foe.body = body;
		foe.calm();
		foes.put(body, foe);
	}

	public @Nullable Foe foe(@Nullable Entity body) {
		return body instanceof Mob mob ? foes.get(mob) : null;
	}

	public List<Foe> foes() {
		return List.copyOf(foes.values());
	}

	public List<Foe> foesOf(Place place) {
		return foes.values().stream().filter(foe -> foe.home == place && !foe.dead()).toList();
	}

	public Stream<Foe> foesNear(Vec3 at, double reach) {
		return foes.values().stream().filter(foe -> !foe.dead() && Math.hypot(foe.x() - at.x, foe.z() - at.z) < reach);
	}

	/** Some sem contar como vitória nem deixar prêmio. */
	public void dismiss(Foe foe) {
		if (!foe.body.isRemoved()) {
			level.sendParticles(ParticleTypes.POOF, foe.x(), foe.y() + 0.6, foe.z(), 8, 0.3, 0.5, 0.3, 0.02);
			foe.body.discard();
		}
		foes.remove(foe.body);
	}

	private void tickFoes() {
		for (Foe foe : List.copyOf(foes.values())) {
			if (foe.away()) {
				continue;
			}
			if (foe.body.isRemoved()) {
				foes.remove(foe.body);
				if (foe.body.getHealth() > 0 && !foe.counted) {
					foe.home.killed++;
				}
				continue;
			}
			if (!foe.dead()) {
				if (foe.y() < lowest || foe.y() < 2) {
					plunge(foe);
					continue;
				}
				if (foe.fight != null) {
					foe.fight.tick();
				}
				foe.tick();
			}
		}
	}

	/** Quem caiu no abismo morre, menos o chefe e os elites, que voltam para a sala. */
	private void plunge(Foe foe) {
		if (foe.boss || foe.elite) {
			sendBack(foe);
		} else {
			kill(foe);
		}
	}

	public void sendBack(Foe foe) {
		Vec3 spot = hordes.spot(foe.home, "cerco", foe.base);
		foe.body.teleportTo(spot.x, spot.y, spot.z);
		foe.body.setDeltaMovement(Vec3.ZERO);
		foe.body.resetFallDistance();
	}

	public void kill(Foe foe) {
		Blows.finish(this, foe);
	}

	/** Dano de regra ou de cenário em um mob, sem passar pelas defesas dele. */
	public void hurt(Foe foe, double amount) {
		Blows.strike(this, foe, amount);
	}

	/** Prêmios e efeitos de um mob derrotado. */
	void fallen(Foe foe, @Nullable Hunter killer) {
		if (foe.counted) {
			return;
		}
		foe.counted = true;
		if (foe.illusion || foe.silent) {
			return;
		}
		Vec3 at = foe.at();
		if (killer != null) {
			killer.kills++;
			if (killer.leech > 0) {
				killer.heal(killer.leech);
			}
		}
		if (rng.chance(0.55) || foe.elite) {
			drop(Drop.Kind.COIN, at, Math.ceil(foe.base.cost() * (foe.elite ? 4 : 1) * (has("tesouro") ? 1.5 : 1)));
		}
		double need = hunters().stream().mapToDouble(hunter -> 1 - hunter.player().getHealth() / hunter.player().getMaxHealth()).max().orElse(0);
		if (rng.chance(0.05 + need * 0.18 * (has("fome") ? 2 : 1)) || foe.elite && rng.chance(0.5)) {
			drop(Drop.Kind.HEART, at, 3);
		}
		if (foe.elite && has("elites") || foe.mimic) {
			drop(Drop.Kind.PRIZE, at, 1);
		}
		if (foe.traits.contains("cascata")) {
			add(Zone.circle(at, 3.2).warn(24).life(2).damage(7).tone(Zone.Tone.FIRE).all());
		}
		if (foe.boss) {
			return;
		}
		if (has("estouro")) {
			add(Zone.circle(at, 2).warn(24).life(2).damage(4).tone(Zone.Tone.FIRE));
		}
		if (has("sangue")) {
			add(Zone.circle(at, 2.2).warn(2).life(130).every(20).damage(0).healFoes(2).tone(Zone.Tone.BLOOD).silent());
		}
		if (has("uniao")) {
			foesNear(at, 7).filter(other -> other != foe && !other.boss).forEach(Foe::embolden);
		}
		if (has("rancor") && rng.chance(0.18)) {
			Foe spirit = spawn(Spawn.of("vex").at(at.add(0, 1, 0)).health(0.6), foe.home);
			spirit.silent = true;
			spirit.minion = true;
		}
		if (foe.home.risen != null && !foe.minion) {
			foe.home.risen.add(new Place.Body(foe.id, at));
		}
		foe.home.killed++;
		if (foe.home.is("almas") && foe.home.active()) {
			drop(Drop.Kind.SOUL, at, 1);
		}
		mechanic.onKill(foe);
	}

	double foeSpeed(Foe foe) {
		double speed = speedRate * (has("veloz") ? 1.2 : 1) * (foe.traits.contains("veloz") ? 1.45 : 1) * (foe.led ? 1.15 : 1);
		if (has("furia") && foe.share() < 0.3) {
			speed *= 1.4;
		}
		return speed * mechanic.foeSpeed(foe);
	}

	// Zonas e itens

	public Zone add(Zone zone) {
		zone.id = ++zoneIds;
		zone.total = zone.warn;
		int x = (int) Math.floor(zone.x), z = (int) Math.floor(zone.z), y = (int) Math.floor(zone.y + 0.01);
		while (zone.y - y < 9 && y > 1 && site.has(x, y - 1, z) && !site.solid(x, y - 1, z)) {
			y--;
		}
		if (zone.y - y < 9 && y > 1 && y < Math.floor(zone.y + 0.01)) {
			zone.y = y;
		}
		zones.add(zone);
		board.show(zone);
		return zone;
	}

	public List<Zone> zones() {
		return zones;
	}

	public void remove(Zone zone) {
		if (zones.remove(zone)) {
			board.hide(zone);
		}
	}

	/** Tira as zonas presas a uma sala. */
	void clearZones(Place place) {
		zones.stream().filter(zone -> zone.room == place.id).toList().forEach(this::remove);
	}

	private void tickZones() {
		for (Zone zone : List.copyOf(zones)) {
			tick(zone);
			if (zone.over()) {
				zones.remove(zone);
				board.hide(zone);
			}
		}
	}

	private void tick(Zone zone) {
		double x = zone.x, z = zone.z, angle = zone.angle;
		if (zone.follow != null) {
			Vec3 at = zone.follow.get();
			zone.x = at.x;
			zone.z = at.z;
		}
		if (zone.warn > 0) {
			if (--zone.warn == 0) {
				if (zone.onStart != null) {
					zone.onStart.accept(zone);
				}
				if (!"".equals(zone.sound)) {
					sound(zone.sound == null ? "blast" : zone.sound, zone.x, zone.y, zone.z);
				}
			}
		} else {
			zone.age++;
			zone.r += zone.speed / 20;
			zone.angle += zone.turn / 20;
			if (zone.onTick != null) {
				zone.onTick.accept(zone);
			}
			if (zone.every > 0 && zone.age % zone.every == 1 % zone.every) {
				zone.hit.clear();
			}
			hit(zone);
		}
		if (tick % 2 == 0 && (x != zone.x || z != zone.z || angle != zone.angle)) {
			board.move(zone);
		}
	}

	private void hit(Zone zone) {
		if (zone.hitsHunters) {
			for (Hunter hunter : hunters()) {
				if (zone.hit.contains(hunter.player()) || !zone.touches(this, hunter.player())) {
					continue;
				}
				zone.hit.add(hunter.player());
				if (zone.damage > 0 && hurt(hunter, zone.damage, zone.every > 0) || zone.damage == 0) {
					hunter.afflict(zone.effect);
				}
				if (zone.launch > 0) {
					hunter.launch(zone.launch);
				}
				if (zone.push > 0) {
					hunter.push(Double.isNaN(zone.pushAngle) ? zone.angle : zone.pushAngle, zone.push);
				}
			}
		}
		if (!zone.hitsFoes && zone.healFoes == 0) {
			return;
		}
		for (Foe foe : foes()) {
			if (foe.dead() || foe == zone.owner || zone.hit.contains(foe.body) || !zone.touches(this, foe.body)) {
				continue;
			}
			zone.hit.add(foe.body);
			if (zone.healFoes > 0) {
				foe.heal(foe.maxHp() * (foe.boss ? 0.0015 : 0.02) * zone.healFoes);
			} else {
				hurt(foe, zone.damage * zone.foeDamage * scale.health());
			}
			if (zone.launch > 0) {
				foe.launch(zone.launch * 0.8);
			}
			if (zone.push > 0) {
				foe.push(Double.isNaN(zone.pushAngle) ? zone.angle : zone.pushAngle, zone.push);
			}
		}
	}

	/** Dano de cenário em um jogador. `ignore` vale mesmo logo depois de outro golpe. */
	public boolean hurt(Hunter hunter, double amount, boolean ignore) {
		return Blows.hazard(this, hunter, amount, ignore);
	}

	public Drop drop(Drop.Kind kind, Vec3 at, double value) {
		Drop drop = new Drop(this, kind, at, value);
		drops.add(drop);
		return drop;
	}

	// Regras extras

	private void stepAffixes() {
		for (Place place : places) {
			List<Hunter> inside = place.fighting() ? huntersIn(place) : List.of();
			if (inside.isEmpty()) {
				continue;
			}
			Hunter prey = rng.pick(inside);
			if (has("vulcanica") && tick % 70 == 0) {
				inside.forEach(hunter -> add(Zone.circle(hunter.x(), hunter.y(), hunter.z(), 1.4).warn(22).life(3).damage(4).tone(Zone.Tone.FIRE)));
			}
			if (has("tempestade") && tick % 90 == 0) {
				Vec3 spot = rng.chance(0.4) ? prey.at() : randomSpot(place, 0.8);
				add(Zone.circle(spot.x, place.room.y, spot.z, 2).warn(30).life(2).damage(5).tone(Zone.Tone.STORM).all().look("bolt").sound("thunder"));
			}
		}
		if (has("sombra") && tick > 400) {
			stalk();
		}
		if (tick % 4 == 0) {
			traps();
		}
	}

	/** Uma sombra que não morre: lenta, atravessa paredes e nunca para. */
	private void stalk() {
		Hunter prey = nearest(shadow == null ? Vec3.ZERO : shadow, Double.MAX_VALUE);
		if (prey == null) {
			return;
		}
		if (shadow == null) {
			shadow = prey.checkpoint;
		}
		Vec3 way = prey.at().subtract(shadow);
		double pace = (prey.place.active() ? 1.1 : 1.9) / 20;
		if (way.length() > 0.4) {
			shadow = shadow.add(way.normalize().scale(pace));
		}
		if (tick % 3 == 0) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, shadow.x, shadow.y + 0.9, shadow.z, 5, 0.25, 0.6, 0.25, 0);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, shadow.x, shadow.y + 1.6, shadow.z, 1, 0.12, 0.03, 0.12, 0);
		}
		if (way.length() < 1.1 && tick % 15 == 0) {
			hurt(prey, 2.5, true);
		}
	}

	/** Espinhos e chamas sobem em ondas, sempre no mesmo ritmo, para dar para aprender. */
	private void traps() {
		for (Trap trap : dungeon.grid().traps) {
			Place place = places.get(trap.room());
			List<Hunter> inside = huntersIn(place);
			if (inside.isEmpty()) {
				continue;
			}
			int beat = (tick + trap.phase()) % trap.period();
			if (beat >= 28) {
				continue;
			}
			boolean on = beat >= 12;
			for (int[] cell : trap.cells()) {
				if (on) {
					level.sendParticles(trap.flame() ? ParticleTypes.FLAME : ParticleTypes.CRIT, cell[0] + 0.5, cell[1] + 0.4, cell[2] + 0.5, trap.flame() ? 3 : 2, 0.25, 0.35, 0.25, 0.01);
				} else if (beat % 8 == 0) {
					level.sendParticles(ParticleTypes.SMOKE, cell[0] + 0.5, cell[1] + 0.05, cell[2] + 0.5, 1, 0.2, 0, 0.2, 0);
				}
			}
			if (!on) {
				continue;
			}
			for (Hunter hunter : inside) {
				if (hunter.y() <= place.room.y + 0.9 && Arrays.stream(trap.cells()).anyMatch(cell -> cell[0] == hunter.player().getBlockX() && cell[2] == hunter.player().getBlockZ())) {
					hurt(hunter, 4, false);
				}
			}
		}
	}

	// Frascos, quedas e fim

	void drink(Hunter hunter) {
		ServerPlayer player = hunter.player();
		if (!hunter.up() || hunter.flaskWait > 0 || hunter.flasks <= 0 || player.getHealth() >= player.getMaxHealth()) {
			return;
		}
		hunter.flasks--;
		hunter.flaskWait = 20;
		hunter.heal(player.getMaxHealth() * 0.45 * (has("fome") ? 0.5 : 1));
		sound("drink", hunter.at());
	}

	/** Cair não expulsa: volta ao último descanso e custa tempo. Nos andares extras, custa o prêmio acumulado. */
	void die(Hunter hunter) {
		ServerPlayer player = hunter.player();
		player.setHealth(player.getMaxHealth() * (hunter.revives > 0 ? 0.5f : 1));
		player.clearFire();
		hunter.guardedUntil = tick + 40;
		if (hunter.revives > 0) {
			hunter.revives--;
			sound("totem", hunter.at());
			level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, hunter.x(), hunter.y() + 1, hunter.z(), 40, 0.5, 0.8, 0.5, 0.3);
			return;
		}
		time += DEATH_TICKS;
		hunter.falls++;
		if (floor > 1) {
			hunter.loot.clear();
			hunter.coins = 0;
			after(1, () -> leave(hunter, false));
			return;
		}
		Place place = hunter.place;
		player.removeAllEffects();
		hunter.flasks = Math.max(hunter.flasks, 1);
		hunter.returnsAt = tick + DEATH_TICKS;
		moveTo(hunter, hunter.checkpoint);
		boolean alone = huntersIn(place).stream().allMatch(other -> other == hunter);
		hunter.place = placeOr(hunter.checkpoint, hunter.place);
		if (!place.active() || alone) {
			hunter.returnsAt = -1;
		}
		tell(hunter, Say.of("fell.title"), Say.of(hunter.returnsAt < 0 ? "fell.alone" : "fell.group"));
		places.stream().filter(other -> other.active() && huntersIn(other).isEmpty()).toList().forEach(this::abandon);
		mechanic.onRespawn(hunter);
	}

	private Place placeOr(Vec3 at, Place fallback) {
		Place found = placeAt(at.x, at.y, at.z);
		return found == null ? fallback : found;
	}

	/** Ninguém ficou de pé: a sala volta ao começo. */
	private void abandon(Place place) {
		foesOf(place).forEach(this::dismiss);
		zones.stream().filter(zone -> !zone.keep).toList().forEach(this::remove);
		place.tries++;
		mechanic.onClear(place);
		board.dropBar(place);
		Rooms.reset(this, place);
	}

	private void revive() {
		for (Hunter hunter : members()) {
			if (hunter.returnsAt >= 0 && tick >= hunter.returnsAt) {
				hunter.returnsAt = -1;
				joinFight(hunter);
			}
			if (hunter.returnsAt >= 0 && places.stream().noneMatch(Place::active)) {
				hunter.returnsAt = -1;
			}
		}
	}

	Prizes.@Nullable Medal medal() {
		return Prizes.medal((double) time / limit());
	}

	int limit() {
		double minutes = dungeon.type().minutes > 0 ? dungeon.type().minutes : dungeon.rarity().minutes();
		return (int) (minutes * 60 * 20);
	}

	void conquered(Place place) {
		won = true;
		board.dropBar(place);
		for (Hunter hunter : members()) {
			QuestTracker.dungeon(hunter.player(), dungeon.type().id, dungeon.rarity().id());
		}
		ServidorSurvival.LOGGER.info("Masmorra {} ({}, nível {}) vencida por {} em {} s", dungeon.type().id, dungeon.rarity().id(), dungeon.level(),
				members().stream().map(hunter -> hunter.player().getScoreboardName()).collect(Collectors.joining(", ")), time / 20);
	}

	/** Tira do mundo tudo o que é da partida. Os jogadores já precisam ter saído. */
	void close() {
		places.stream().filter(place -> place.held).forEach(place -> hold(place, false));
		foes().forEach(foe -> foe.body.discard());
		drops.forEach(Drop::remove);
		board.close();
		foes.clear();
		site.release();
	}
}
