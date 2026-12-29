package dev.servidorsurvival.dungeon.portal;

import java.util.Arrays;
import net.minecraft.util.StringRepresentable;

/**
 * Os dez portais. Começam a acordar a {@code wake} blocos e estão abertos a {@code open}; {@code radius} é o espaço que ocupam
 * e {@code door} é a distância do centro até onde se entra, com {@code reach} de folga.
 */
public enum PortalKind implements StringRepresentable {
	COMUM("comum", "comum", 38, 9, 14, 1, 3, 0, new Sound(0.05F, "block.bell.use", 0.7F), new Sound(0.45F, "block.iron_door.open", 0.5F)),
	INCOMUM("incomum", "incomum", 44, 13, 20, 4, 4, 0.15F, new Sound(0.12F, "item.firecharge.use", 0.6F), new Sound(0.25F, "entity.ravager.roar", 0.6F)),
	RARA("rara", "rara", 54, 20, 26, 5, 5, 0.35F, new Sound(0.12F, "block.bell.use", 0.45F), new Sound(0.35F, "block.anvil.land", 0.4F), new Sound(0.9F, "entity.generic.explode", 0.6F)),
	EPICA("epica", "epica", 64, 24, 30, 5, 5, 0.6F, new Sound(0.2F, "block.piston.extend", 0.5F), new Sound(0.3F, "entity.ender_dragon.growl", 0.55F), new Sound(0.7F, "entity.generic.explode", 0.6F)),
	ARVORE("arvore", "epica", 58, 22, 30, 5, 5, 0.5F, new Sound(0.15F, "block.azalea_leaves.break", 0.5F), new Sound(0.3F, "block.wood.break", 0.4F), new Sound(0.55F, "entity.warden.roar", 0.5F)),
	MONTANHA("montanha", "epica", 70, 26, 34, 10, 6, 0.6F, new Sound(0.1F, "item.elytra.flying", 0.5F), new Sound(0.3F, "block.powder_snow.break", 0.4F), new Sound(0.6F, "entity.polar_bear.warning", 0.4F)),
	LENDARIA("lendaria", "lendaria", 78, 30, 34, 28, 6, 0.8F, new Sound(0.2F, "block.piston.extend", 0.4F), new Sound(0.3F, "block.portal.trigger", 0.5F), new Sound(0.75F, "entity.lightning_bolt.thunder", 0.8F)),
	DRAGAO("dragao", "lendaria", 80, 30, 36, 4, 6, 0.7F, new Sound(0.15F, "block.chain.break", 0.5F), new Sound(0.3F, "entity.ender_dragon.growl", 0.5F), new Sound(0.65F, "entity.ender_dragon.shoot", 0.6F)),
	MITICA("mitica", "mitica", 92, 36, 42, 2, 7, 1, new Sound(0.12F, "item.firecharge.use", 0.5F), new Sound(0.25F, "entity.ender_dragon.growl", 0.5F), new Sound(0.5F, "entity.lightning_bolt.thunder", 0.8F), new Sound(0.6F, "block.iron_door.open", 0.5F)),
	ABISSAL("abissal", "mitica", 90, 34, 42, 4, 7, 0.9F, new Sound(0.12F, "ambient.underwater.enter", 0.5F), new Sound(0.3F, "entity.elder_guardian.curse", 0.5F), new Sound(0.6F, "entity.lightning_bolt.thunder", 0.8F));

	/** Toca quando o portal passa daquele ponto do despertar. */
	public record Sound(float at, String id, float pitch) {
	}

	public static final StringRepresentable.EnumCodec<PortalKind> CODEC = StringRepresentable.fromEnum(PortalKind::values);

	public final String id;
	public final String rarity;
	public final int wake;
	public final int open;
	public final int radius;
	public final int door;
	public final int reach;
	/** Quanto o céu fecha em volta, de 0 a 1. */
	public final float storm;
	public final Sound[] sounds;

	PortalKind(String id, String rarity, int wake, int open, int radius, int door, int reach, float storm, Sound... sounds) {
		this.id = id;
		this.rarity = rarity;
		this.wake = wake;
		this.open = open;
		this.radius = radius;
		this.door = door;
		this.reach = reach;
		this.storm = storm;
		this.sounds = sounds;
	}

	@Override
	public String getSerializedName() {
		return id;
	}

	public static PortalKind of(String id) {
		return Arrays.stream(values()).filter(kind -> kind.id.equals(id)).findFirst().orElse(COMUM);
	}
}
