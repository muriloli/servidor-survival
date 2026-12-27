package dev.servidorsurvival.client.screen;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Procura itens pelo nome no idioma do jogador, sem diferenciar acentos nem maiúsculas. */
final class ItemNames {
	private ItemNames() {
	}

	static List<Identifier> search(String text, int limit) {
		return matching(text).limit(limit).map(BuiltInRegistries.ITEM::getKey).toList();
	}

	/** O nome exato vem primeiro; depois, o mais curto que contém o texto. */
	static Optional<Item> best(String text) {
		return text.isBlank() ? Optional.empty() : matching(text).findFirst();
	}

	private static Stream<Item> matching(String text) {
		String wanted = normalize(text);
		return BuiltInRegistries.ITEM.stream()
				.filter(item -> item != Items.AIR && name(item).contains(wanted))
				.sorted(Comparator.comparingInt(item -> name(item).length()));
	}

	private static String name(Item item) {
		return normalize(new ItemStack(item).getHoverName().getString());
	}

	private static String normalize(String text) {
		return Normalizer.normalize(text.strip(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
	}
}
