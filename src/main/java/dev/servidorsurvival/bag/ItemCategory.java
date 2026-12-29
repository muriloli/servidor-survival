package dev.servidorsurvival.bag;

import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

/** A ordem é a das categorias na tela e a de organizar a mochila. */
public enum ItemCategory {
	WEAPON, TOOL, ARMOR, BLOCK, FOOD, MATERIAL;

	private static final String TRINKETS = "trinkets";
	private static final Set<Item> UTENSILS = Set.of(Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.POWDER_SNOW_BUCKET, Items.COMPASS,
			Items.RECOVERY_COMPASS, Items.CLOCK, Items.SPYGLASS, Items.LEAD, Items.MAP, Items.FILLED_MAP, Items.NAME_TAG);

	public static ItemCategory of(ItemStack stack) {
		boolean block = stack.getItem().getDescriptionId().startsWith("block.");

		if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
			return TOOL;
		} else if (!block && (isWorn(stack) || stack.tags().anyMatch(tag -> tag.location().getNamespace().equals(TRINKETS)))) {
			return ARMOR;
		} else if (stack.getItem() instanceof ProjectileWeaponItem || stack.is(ItemTags.ARROWS) || stack.has(DataComponents.BLOCKS_ATTACKS) || hasAttack(stack)) {
			return WEAPON;
		} else if (stack.has(DataComponents.FOOD) || stack.has(DataComponents.CONSUMABLE)) {
			return FOOD;
		} else if (stack.isDamageableItem() || stack.has(DataComponents.TOOL) || stack.has(DataComponents.BUNDLE_CONTENTS) || UTENSILS.contains(stack.getItem())) {
			return TOOL;
		}

		return block ? BLOCK : MATERIAL;
	}

	private static boolean isWorn(ItemStack stack) {
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
	}

	private static boolean hasAttack(ItemStack stack) {
		return stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers().stream()
				.anyMatch(entry -> entry.attribute().equals(Attributes.ATTACK_DAMAGE));
	}
}
