package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Prop;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Um objeto da masmorra durante a partida: baú, alavanca, sino, totem. É sempre um bloco de verdade no mundo. */
public final class Fixture {
	public final String type;
	public final int room;
	public final Prop prop;
	public BlockPos pos;
	public double hp;
	public double maxHp;
	public boolean gone;
	/** Não serve mais para ninguém. */
	public boolean used;
	/** Quem já pegou a sua parte, nos objetos que valem uma vez para cada jogador. */
	final Set<UUID> taken = new HashSet<>();
	public int lit;
	public int next;
	/** Chave, bênção ou chave final, nos prêmios de sala. */
	String reward = "";
	String key = "";

	Fixture(Prop prop) {
		this(prop, prop.type, prop.room, new BlockPos(prop.x, prop.y, prop.z), prop.maxHp);
	}

	Fixture(Prop prop, String type, int room, BlockPos pos, double hp) {
		this.prop = prop;
		this.type = type;
		this.room = room;
		this.pos = pos;
		this.hp = hp;
		maxHp = hp;
	}

	public boolean is(String kind) {
		return type.equals(kind);
	}

	public Vec3 center() {
		return Vec3.atCenterOf(pos);
	}

	public double x() {
		return pos.getX() + 0.5;
	}

	public double z() {
		return pos.getZ() + 0.5;
	}
}
