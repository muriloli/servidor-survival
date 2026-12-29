package dev.servidorsurvival.dungeon.play;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Pedido de um mob novo: qual, onde e quão forte em relação ao normal dele. */
public final class Spawn {
	final String id;
	@Nullable Vec3 at;
	String formation = "cerco";
	List<String> traits = List.of();
	double scale = 1;
	double health = 1;
	double damage = 1;
	boolean boss;
	boolean instant;

	private Spawn(String id) {
		this.id = id;
	}

	public static Spawn of(String id) {
		return new Spawn(id);
	}

	public Spawn at(Vec3 position) {
		at = position;
		return this;
	}

	Spawn formation(String value) {
		formation = value;
		return this;
	}

	Spawn traits(List<String> value) {
		traits = value;
		return this;
	}

	public Spawn scale(double value) {
		scale = value;
		return this;
	}

	public Spawn health(double value) {
		health = value;
		return this;
	}

	public Spawn damage(double value) {
		damage = value;
		return this;
	}

	Spawn boss() {
		boss = true;
		return this;
	}

	Spawn instant() {
		instant = true;
		return this;
	}
}
