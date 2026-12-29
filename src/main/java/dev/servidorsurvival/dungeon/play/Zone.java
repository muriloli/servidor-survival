package dev.servidorsurvival.dungeon.play;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Zona de perigo no chão, sempre com aviso antes. O servidor decide quem foi atingido; o cliente só recebe a forma e desenha.
 * O ângulo segue a planta: 0 olha para o sul e cresce para o leste.
 */
public final class Zone {
	public enum Shape {
		CIRCLE, RING, LINE, CONE
	}

	public enum Tone {
		DANGER(0xe8503c), FIRE(0xff8a3c), POISON(0x7ac43a), MAGIC(0xb088ea), WATER(0x4a94e8), STONE(0xd4bd94), BLOOD(0xc03a44), HONEY(0xf0a828), SPORE(0x9ad870), STORM(0xf0ea70),
		SOUL(0x62dce0), STEAM(0xdfe8e8), COPPER(0xe08a60);

		public final int color;

		Tone(int color) {
			this.color = color;
		}
	}

	final Shape shape;
	public double x, y, z;
	public double r;
	public double length;
	public double width;
	public double angle;
	public double arc = 1;
	double speed;
	double max = Double.MAX_VALUE;
	double turn;
	public int warn = 20;
	int total;
	public int life = 2;
	double damage = 4;
	int every;
	Tone tone = Tone.FIRE;
	public String look = "";
	boolean hitsHunters = true;
	boolean hitsFoes;
	double foeDamage = 2.5;
	double healFoes;
	double tall = 2.6;
	boolean underSky;
	@Nullable String effect;
	double launch;
	double push;
	double pushAngle = Double.NaN;
	int room = -1;
	boolean keep;
	@Nullable String sound;
	@Nullable Foe owner;
	@Nullable Supplier<Vec3> follow;
	@Nullable Consumer<Zone> onStart;
	@Nullable Consumer<Zone> onTick;

	int id;
	public int age;
	final Set<LivingEntity> hit = new HashSet<>();

	private Zone(Shape shape, double x, double y, double z) {
		this.shape = shape;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public static Zone circle(double x, double y, double z, double r) {
		Zone zone = new Zone(Shape.CIRCLE, x, y, z);
		zone.r = r;
		return zone;
	}

	public static Zone circle(Vec3 at, double r) {
		return circle(at.x, at.y, at.z, r);
	}

	/** Onda que cresce de `from` até `max` blocos. Dá para pular por cima. */
	public static Zone ring(Vec3 at, double from, double max, double speed) {
		Zone zone = new Zone(Shape.RING, at.x, at.y, at.z);
		zone.r = from;
		zone.max = max;
		zone.speed = speed;
		zone.life = 400;
		return zone;
	}

	public static Zone line(Vec3 at, double angle, double length, double width) {
		Zone zone = new Zone(Shape.LINE, at.x, at.y, at.z);
		zone.angle = angle;
		zone.length = length;
		zone.width = width;
		return zone;
	}

	public static Zone cone(Vec3 at, double angle, double arc, double r) {
		Zone zone = new Zone(Shape.CONE, at.x, at.y, at.z);
		zone.angle = angle;
		zone.arc = arc;
		zone.r = r;
		return zone;
	}

	public Zone warn(int ticks) {
		warn = ticks;
		return this;
	}

	public Zone life(int ticks) {
		life = ticks;
		return this;
	}

	public Zone damage(double amount) {
		damage = amount;
		return this;
	}

	/** Repete o dano a cada tantos ticks enquanto durar. */
	public Zone every(int ticks) {
		every = ticks;
		return this;
	}

	public Zone tone(Tone value) {
		tone = value;
		return this;
	}

	/** Desenho especial no cliente: raio, coluna, parede, carrinho. */
	public Zone look(String value) {
		look = value;
		return this;
	}

	/** Também acerta os mobs. */
	public Zone all() {
		hitsFoes = true;
		return this;
	}

	public Zone all(double strength) {
		hitsFoes = true;
		foeDamage = strength;
		return this;
	}

	public Zone onlyFoes() {
		hitsFoes = true;
		hitsHunters = false;
		return this;
	}

	public Zone onlyFoes(double strength) {
		foeDamage = strength;
		return onlyFoes();
	}

	public Zone healFoes(double amount) {
		healFoes = amount;
		return this;
	}

	public Zone tall(double blocks) {
		tall = blocks;
		return this;
	}

	/** Só pega quem está a céu aberto. */
	public Zone underSky() {
		underSky = true;
		return this;
	}

	public Zone effect(String name) {
		effect = name;
		return this;
	}

	public Zone launch(double strength) {
		launch = strength;
		return this;
	}

	public Zone push(double strength) {
		push = strength;
		return this;
	}

	/** Empurra sempre para o mesmo lado, qualquer que seja o ângulo da forma. */
	public Zone pushTo(double direction, double strength) {
		pushAngle = direction;
		push = strength;
		return this;
	}

	public Zone facing(double direction) {
		angle = direction;
		return this;
	}

	/** Some quando a sala termina. */
	public Zone in(Place place) {
		room = place.id;
		return this;
	}

	public Zone turn(double perSecond) {
		turn = perSecond;
		return this;
	}

	/** Continua valendo mesmo depois que o grupo cai. */
	public Zone keep() {
		keep = true;
		return this;
	}

	public Zone sound(String name) {
		sound = name;
		return this;
	}

	public Zone silent() {
		sound = "";
		return this;
	}

	public Zone owner(Foe foe) {
		owner = foe;
		return this;
	}

	public Zone follow(Supplier<Vec3> target) {
		follow = target;
		return this;
	}

	public Zone onStart(Consumer<Zone> action) {
		onStart = action;
		return this;
	}

	public Zone onTick(Consumer<Zone> action) {
		onTick = action;
		return this;
	}

	public Vec3 at() {
		return new Vec3(x, y, z);
	}

	boolean live() {
		return warn <= 0;
	}

	boolean over() {
		return live() && (age >= life || shape == Shape.RING && r > max);
	}

	boolean touches(Run run, LivingEntity body) {
		double dx = body.getX() - x, dz = body.getZ() - z;
		if (Math.abs(body.getY() - y) > tall || underSky && run.covered(body)) {
			return false;
		}
		double distance = Math.hypot(dx, dz), pad = body.getBbWidth() * 0.3;
		return switch (shape) {
			case RING -> Math.abs(distance - r) < 0.55 + pad && body.getY() < y + 0.75;
			case LINE -> {
				double along = dx * Math.sin(angle) + dz * Math.cos(angle), side = dx * Math.cos(angle) - dz * Math.sin(angle);
				yield along > -0.5 && along < length && Math.abs(side) < width / 2 + pad;
			}
			case CONE -> distance < r + pad && Run.facing(angle, dx, dz) > Math.cos(arc / 2);
			case CIRCLE -> distance < r + pad;
		};
	}
}
