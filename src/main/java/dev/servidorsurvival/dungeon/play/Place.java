package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Room;
import dev.servidorsurvival.dungeon.gen.RoomKind;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Uma sala durante a partida: a planta dela e em que pé está o desafio. */
public final class Place {
	public enum State {
		IDLE, ACTIVE, DONE
	}

	/** O que a tela mostra do desafio. `value` negativo é sem barra. */
	public record Hud(Component text, double value) {
	}

	record Body(String mob, Vec3 at) {
	}

	record Ticket(String mob, String formation, List<String> traits) {
	}

	public final Room room;
	public final int id;
	public State state = State.IDLE;
	public boolean visited;
	public @Nullable Hud hud;

	final Deque<Ticket> queue = new ArrayDeque<>();
	public int wave;
	int sent;
	int timer;
	int clock;
	int length;
	double rift;
	int killed;
	int counted;
	boolean second;
	@Nullable List<Body> risen;
	int need;
	int given;
	boolean failed;
	List<Integer> song = List.of();
	int said;
	int play;
	int idle;
	boolean pulled;
	boolean held;
	int total;
	int tries;
	@Nullable Fixture core;
	public @Nullable Foe boss;
	public double circle;
	/** Espaço livre para a regra da masmorra guardar o que precisa sobre a sala. */
	public @Nullable Object extra;

	Place(Room room) {
		this.room = room;
		id = room.id;
	}

	public boolean active() {
		return state == State.ACTIVE;
	}

	public boolean fighting() {
		return active() && RoomKind.fight(room.kind);
	}

	public boolean last() {
		return RoomKind.of(room.kind).last();
	}

	public boolean is(String kind) {
		return room.kind.equals(kind);
	}

	public double x() {
		return room.x + 0.5;
	}

	public double z() {
		return room.z + 0.5;
	}

	public Vec3 center() {
		return new Vec3(x(), room.y, z());
	}

	/** De 0 no centro a 1 na parede. */
	public double edge(double x, double z) {
		return Math.max(Math.abs(x - x()) / (room.rx + 0.5), Math.abs(z - z()) / (room.rz + 0.5));
	}

	public boolean holds(double x, double z) {
		return room.contains((int) Math.floor(x) - room.x, (int) Math.floor(z) - room.z);
	}

	/** Depois que todos caem, a sala recomeça do zero. */
	void restart() {
		state = State.IDLE;
		hud = null;
		queue.clear();
		wave = 0;
		sent = 0;
		timer = 0;
		clock = 0;
		length = 0;
		rift = 0;
		killed = 0;
		counted = 0;
		second = false;
		risen = null;
		given = 0;
		failed = false;
		song = List.of();
		said = 0;
		play = 0;
		pulled = false;
		core = null;
		boss = null;
		circle = 0;
		extra = null;
	}
}
