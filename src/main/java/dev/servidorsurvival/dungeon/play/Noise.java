package dev.servidorsurvival.dungeon.play;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Som de cada acontecimento da masmorra, sempre um som do próprio jogo. */
record Noise(SoundEvent sound, float volume, float pitch) {
	private static final Map<String, Noise> ALL = new HashMap<>();

	static {
		add("gate", SoundEvents.IRON_DOOR_CLOSE, 1.4f, 0.6f);
		add("unlock", SoundEvents.IRON_DOOR_OPEN, 1.4f, 0.7f);
		add("clear", SoundEvents.PLAYER_LEVELUP, 0.7f, 0.8f);
		add("drink", SoundEvents.GENERIC_DRINK, 1, 1);
		add("totem", SoundEvents.TOTEM_USE, 0.8f, 1);
		add("fall", SoundEvents.PLAYER_TELEPORT, 0.8f, 0.7f);
		add("break", SoundEvents.DEEPSLATE_BREAK, 1.6f, 0.7f);
		add("hit", SoundEvents.STONE_HIT, 1, 0.8f);
		add("blast", SoundEvents.GENERIC_EXPLODE, 0.8f, 1.2f);
		add("thunder", SoundEvents.LIGHTNING_BOLT_IMPACT, 1.6f, 1);
		add("coin", SoundEvents.EXPERIENCE_ORB_PICKUP, 0.5f, 1.4f);
		add("pickup", SoundEvents.ITEM_PICKUP, 0.6f, 1);
		add("bell", SoundEvents.BELL_BLOCK, 2, 1);
		add("chest", SoundEvents.CHEST_OPEN, 1, 0.9f);
		add("key", SoundEvents.TRIAL_SPAWNER_SPAWN_ITEM, 1.2f, 1);
		add("seal", SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.2f, 0.8f);
		add("lever", SoundEvents.LEVER_CLICK, 1, 0.7f);
		add("fire", SoundEvents.FIRECHARGE_USE, 0.8f, 1);
		add("push", SoundEvents.GRINDSTONE_USE, 0.8f, 0.6f);
		add("blocked", SoundEvents.SHIELD_BLOCK, 0.8f, 0.9f);
		add("portal", SoundEvents.PORTAL_TRAVEL, 0.25f, 1.4f);
		add("rise", SoundEvents.ZOMBIE_VILLAGER_CONVERTED, 0.5f, 0.6f);
		add("slime", SoundEvents.SLIME_JUMP, 1, 0.9f);
		add("leaves", SoundEvents.AZALEA_LEAVES_BREAK, 1.6f, 0.6f);
		add("wind", SoundEvents.BREEZE_WIND_CHARGE_BURST, 1.4f, 0.6f);
		add("whine", SoundEvents.RAVAGER_STUNNED, 0.8f, 1.5f);
		add("wave", SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.4f, 0.6f);
		add("dart", SoundEvents.DISPENSER_LAUNCH, 1, 1.3f);
		add("whistle", SoundEvents.MINECART_INSIDE, 1, 1.4f);
		add("cart", SoundEvents.MINECART_RIDING, 0.6f, 1.2f);
		add("heart", SoundEvents.WARDEN_HEARTBEAT, 2.4f, 0.8f);
		add("thud", SoundEvents.MACE_SMASH_GROUND_HEAVY, 1, 0.8f);
		add("cheer", SoundEvents.VILLAGER_CELEBRATE, 1.4f, 1);
		add("splash", SoundEvents.SPLASH_POTION_BREAK, 1, 1);
		add("steam", SoundEvents.FIRE_EXTINGUISH, 1, 0.6f);
		add("puff", SoundEvents.PUFFER_FISH_BLOW_UP, 1, 0.8f);
		add("roar", SoundEvents.WARDEN_ROAR, 1.4f, 1);
		add("ghast", SoundEvents.GHAST_WARN, 1.4f, 1);
		add("warp", SoundEvents.BEACON_POWER_SELECT, 1.2f, 0.7f);
		add("cast", SoundEvents.EVOKER_CAST_SPELL, 1, 1);
		add("step", SoundEvents.RAVAGER_STEP, 1.6f, 0.6f);
		add("ice", SoundEvents.GLASS_BREAK, 1, 0.8f);
		add("beam", SoundEvents.WARDEN_SONIC_CHARGE, 1.4f, 1);
		add("boom", SoundEvents.WARDEN_SONIC_BOOM, 1.4f, 1);
		add("wings", SoundEvents.ENDER_DRAGON_FLAP, 2.4f, 0.7f);
		add("dragon", SoundEvents.ENDER_DRAGON_GROWL, 2.4f, 0.8f);
		add("rumble", SoundEvents.WARDEN_DIG, 2.4f, 0.5f);
		add("tentacle", SoundEvents.ELDER_GUARDIAN_FLOP, 2, 0.5f);
		add("slam", SoundEvents.ANVIL_LAND, 1.4f, 0.4f);
	}

	private static void add(String id, SoundEvent sound, float volume, float pitch) {
		ALL.put(id, new Noise(sound, volume, pitch));
	}

	private static void add(String id, Holder<SoundEvent> sound, float volume, float pitch) {
		add(id, sound.value(), volume, pitch);
	}

	static Noise of(String id) {
		return ALL.getOrDefault(id, ALL.get("thud"));
	}
}
