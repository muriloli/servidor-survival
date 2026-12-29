package dev.servidorsurvival.dungeon.portal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.servidorsurvival.dungeon.play.Run;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Um portal aberto no mundo. {@code turns} são quartos de volta: a frente aponta para o sul com 0 e para o leste com 1. */
final class Portal {
	static final Codec<Portal> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.fieldOf("id").forGetter(portal -> portal.id),
			PortalKind.CODEC.fieldOf("kind").forGetter(portal -> portal.kind),
			Codec.STRING.fieldOf("type").forGetter(portal -> portal.type),
			Codec.STRING.fieldOf("rarity").forGetter(portal -> portal.rarity),
			Codec.INT.fieldOf("level").forGetter(portal -> portal.level),
			Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(portal -> portal.dimension),
			BlockPos.CODEC.fieldOf("at").forGetter(portal -> portal.at),
			Codec.INT.fieldOf("turns").forGetter(portal -> portal.turns),
			Codec.LONG.fieldOf("closes_at").forGetter(portal -> portal.closesAt),
			Codec.INT.fieldOf("groups").forGetter(portal -> portal.groups)).apply(instance, Portal::new));

	final int id;
	final PortalKind kind;
	final String type;
	final String rarity;
	final int level;
	final ResourceKey<Level> dimension;
	final BlockPos at;
	final int turns;
	/** Segundos do relógio, para o tempo correr também com o servidor desligado. */
	final long closesAt;
	int groups;

	@Nullable Run run;
	/** Quem aceitou entrar enquanto a masmorra ainda está sendo gerada. */
	final Set<UUID> waiting = new HashSet<>();
	boolean opening;
	/** Quem já viu a pergunta e ainda não se afastou da entrada. */
	final Set<UUID> asked = new HashSet<>();

	Portal(int id, PortalKind kind, String type, String rarity, int level, ResourceKey<Level> dimension, BlockPos at, int turns, long closesAt, int groups) {
		this.id = id;
		this.kind = kind;
		this.type = type;
		this.rarity = rarity;
		this.level = level;
		this.dimension = dimension;
		this.at = at;
		this.turns = turns;
		this.closesAt = closesAt;
		this.groups = groups;
	}

	double yaw() {
		return turns * Math.PI / 2;
	}

	Vec3 door() {
		return Vec3.atBottomCenterOf(at).add(Math.sin(yaw()) * kind.door, 0, Math.cos(yaw()) * kind.door);
	}

	boolean atDoor(Vec3 spot, double slack) {
		Vec3 door = door();
		double dx = spot.x - door.x, dz = spot.z - door.z, reach = kind.reach + slack;
		return dx * dx + dz * dz < reach * reach && Math.abs(spot.y - door.y) < 12 + slack;
	}
}
