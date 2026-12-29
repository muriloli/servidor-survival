package dev.servidorsurvival.firearm;

import com.mojang.serialization.Codec;
import dev.servidorsurvival.ServidorSurvival;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

public final class Firearms {
	/** Tiros prontos para sair. Sem isto a troca do número baixaria a arma da mão a cada tiro. */
	public static final DataComponentType<Integer> ROUNDS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ServidorSurvival.id("rounds"),
			DataComponentType.<Integer>builder().persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT).ignoreSwapAnimation().build());

	public static final ResourceKey<DamageType> BULLET_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ServidorSurvival.id("bullet"));
	public static final ResourceKey<DamageType> PELLET_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ServidorSurvival.id("pellet"));

	private static final Map<String, SoundEvent> SOUNDS = new HashMap<>();
	private static final Map<Ammo, Item> AMMO = new EnumMap<>(Ammo.class);
	private static final List<Item> GUNS = new ArrayList<>();
	private static final Map<FirearmArmor, List<Item>> ARMOR = new EnumMap<>(FirearmArmor.class);

	private static EntityType<Bullet> bullet;

	private Firearms() {
	}

	public static void register() {
		ResourceKey<EntityType<?>> bulletKey = ResourceKey.create(Registries.ENTITY_TYPE, ServidorSurvival.id("bullet"));
		bullet = Registry.register(BuiltInRegistries.ENTITY_TYPE, bulletKey, EntityType.Builder.<Bullet>of(Bullet::new, MobCategory.MISC)
				.noLootTable().sized(0.25f, 0.25f).eyeHeight(0.13f).clientTrackingRange(6).updateInterval(20).build(bulletKey));

		for (Ammo ammo : Ammo.values()) {
			AMMO.put(ammo, register(ammo.key(), Item::new));
		}

		for (Firearm firearm : Firearm.values()) {
			registerSound(firearm, "fire");
			firearm.cues().forEach(cue -> registerSound(firearm, cue.sound()));
			GUNS.add(register(firearm.key(), properties -> new FirearmItem(firearm, false, properties)));
			GUNS.add(register("netherite_" + firearm.key(), properties -> new FirearmItem(firearm, true, properties)));
		}

		for (FirearmArmor armor : FirearmArmor.values()) {
			ARMOR.put(armor, FirearmArmor.PIECES.stream().map(piece -> register(armor.key(piece), properties -> new Item(armor.properties(properties, piece)))).toList());
		}

		FirearmTrigger.register();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			GUNS.forEach(output::accept);
			AMMO.values().forEach(output::accept);
			ARMOR.values().forEach(pieces -> pieces.forEach(output::accept));
		});
	}

	private static Item register(String path, Function<Item.Properties, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ServidorSurvival.id(path));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
	}

	private static void registerSound(Firearm firearm, String name) {
		Identifier id = ServidorSurvival.id("firearm." + firearm.key() + "_" + name);
		SOUNDS.put(firearm.key() + "_" + name, Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id)));
	}

	public static EntityType<Bullet> bullet() {
		return bullet;
	}

	public static Item ammo(Ammo ammo) {
		return AMMO.get(ammo);
	}

	public static List<Item> armor(FirearmArmor armor) {
		return ARMOR.get(armor);
	}

	public static SoundEvent sound(Firearm firearm, String name) {
		return SOUNDS.get(firearm.key() + "_" + name);
	}
}
