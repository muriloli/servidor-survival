package dev.servidorsurvival.forge;

import dev.servidorsurvival.ServidorSurvival;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class ForgeItems {
	public static final DataComponentType<ForgeData> DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ServidorSurvival.id("forge"),
			DataComponentType.<ForgeData>builder().persistent(ForgeData.CODEC).networkSynchronized(ForgeData.STREAM_CODEC).build());

	private static final Map<ForgeTier, Item> CORES = new EnumMap<>(ForgeTier.class);

	private ForgeItems() {
	}

	public static void register() {
		for (ForgeTier tier : ForgeTier.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ServidorSurvival.id(tier.key() + "_core"));
			CORES.put(tier, Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key))));
		}

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> CORES.values().forEach(output::accept));
	}

	public static Item core(ForgeTier tier) {
		return CORES.get(tier);
	}

	public static Optional<ForgeTier> tierOfCore(ItemStack stack) {
		return Arrays.stream(ForgeTier.values()).filter(tier -> stack.is(core(tier))).findFirst();
	}

	public static ForgeData data(ItemStack stack) {
		return stack.getOrDefault(DATA, ForgeData.EMPTY);
	}
}
