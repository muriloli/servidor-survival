package dev.servidorsurvival.firearm;

import dev.servidorsurvival.ServidorSurvival;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

/** Armaduras do atirador. Protegem como as do arqueiro e trocam parte do dano por recarga mais rápida. Só o traje mecânico protege mais, como ferro. */
public enum FirearmArmor {
	SHOOTER(15, ArmorMaterials.makeDefense(2, 3, 3, 2, 3), 10, SoundEvents.ARMOR_EQUIP_LEATHER, ItemTags.REPAIRS_LEATHER_ARMOR, 0.03, 0.025),
	HUNTER(25, ArmorMaterials.makeDefense(2, 3, 3, 2, 3), 12, SoundEvents.ARMOR_EQUIP_IRON, ItemTags.REPAIRS_IRON_ARMOR, 0.05, 0.05),
	BRASS(37, ArmorMaterials.makeDefense(2, 3, 3, 2, 3), 15, SoundEvents.ARMOR_EQUIP_NETHERITE, ItemTags.REPAIRS_NETHERITE_ARMOR, 0.06, 0.06),
	EXO(42, ArmorMaterials.makeDefense(2, 5, 6, 2, 5), 15, SoundEvents.ARMOR_EQUIP_NETHERITE, ItemTags.REPAIRS_NETHERITE_ARMOR, 0.07, 0.07);

	public static final List<ArmorType> PIECES = List.of(ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS);

	private final ArmorMaterial material;
	private final double damage;
	private final double haste;

	/** Os bônus são de cada peça. */
	FirearmArmor(int durability, Map<ArmorType, Integer> defense, int enchantability, Holder<SoundEvent> sound, TagKey<Item> repair, double damage, double haste) {
		this.material = new ArmorMaterial(durability, defense, enchantability, sound, 0, 0, repair,
				ResourceKey.create(EquipmentAssets.ROOT_ID, ServidorSurvival.id(key())));
		this.damage = damage;
		this.haste = haste;
	}

	public String key() {
		return name().toLowerCase(Locale.ROOT) + "_armor";
	}

	String key(ArmorType piece) {
		return key() + "_" + piece.getSlot().getName();
	}

	Item.Properties properties(Item.Properties properties, ArmorType piece) {
		ItemAttributeModifiers modifiers = add(add(material.createAttributes(piece), "damage", damage, piece), "haste", haste, piece);
		properties.humanoidArmor(material, piece).attributes(modifiers);
		return this == BRASS || this == EXO ? properties.fireResistant() : properties;
	}

	private static ItemAttributeModifiers add(ItemAttributeModifiers modifiers, String attribute, double amount, ArmorType piece) {
		AttributeModifier modifier = new AttributeModifier(ServidorSurvival.id("armor." + piece.getSlot().getName()), amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		return FirearmItem.rangedAttribute(attribute).map(found -> modifiers.withModifierAdded(found, modifier, EquipmentSlotGroup.bySlot(piece.getSlot()))).orElse(modifiers);
	}
}
