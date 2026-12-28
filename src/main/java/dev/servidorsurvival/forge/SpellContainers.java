package dev.servidorsurvival.forge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Põe magias na arma pelo componente do Spell Engine. Usa só o formato de dados dele, sem depender do código. */
final class SpellContainers {
	private static final Identifier COMPONENT = Identifier.fromNamespaceAndPath("spell_engine", "spell_container");
	private static final String SPELLS = "spell_ids";

	private SpellContainers() {
	}

	/** Parte sempre do que o item traz de fábrica, para um cajado manter a magia própria e nada se acumular. */
	static void refresh(ItemStack stack, List<String> spells) {
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(COMPONENT);

		if (type != null) {
			refresh(stack, type, spells);
		}
	}

	private static <T> void refresh(ItemStack stack, DataComponentType<T> type, List<String> spells) {
		T original = stack.getPrototype().get(type);
		JsonObject container = original == null ? empty() : type.codecOrThrow().encodeStart(JsonOps.INSTANCE, original).getOrThrow().getAsJsonObject();
		JsonArray ids = container.has(SPELLS) ? container.getAsJsonArray(SPELLS) : new JsonArray();
		spells.forEach(ids::add);
		container.add(SPELLS, ids);

		T wanted = spells.isEmpty() ? original : type.codecOrThrow().parse(JsonOps.INSTANCE, (JsonElement) container).getOrThrow();

		if (wanted == null) {
			stack.remove(type);
		} else if (!wanted.equals(stack.get(type))) {
			stack.set(type, wanted);
		}
	}

	private static JsonObject empty() {
		JsonObject container = new JsonObject();
		container.addProperty("access", "CONTAINED");
		return container;
	}
}
