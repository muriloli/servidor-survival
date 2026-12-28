package dev.servidorsurvival.client;

import dev.servidorsurvival.player.HolySpells;
import eu.pb4.trinkets.api.TrinketsApi;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.spell_engine.api.spell.SpellDataComponents;
import net.spell_engine.api.spell.container.SpellContainer;

/** Livros de magia que abrem a árvore de uma classe. Só decide o que a tela mostra: o servidor continua validando tudo. */
public final class ClassBooks {
	/** {@code pool} identifica o livro, {@code branch} é o ramo em skills.json e {@code key} dá o nome nas telas. */
	public record ClassBook(String pool, String branch, String key) {
	}

	private static final List<ClassBook> BOOKS = List.of(
			new ClassBook(HolySpells.PRIEST_BOOK, "curandeiro", "clergy"),
			new ClassBook(HolySpells.HEITER_BOOK, "heiter", "clergy"));

	// Sem os mods de magia (testes automáticos e ambiente de desenvolvimento) não existe livro, e as classes deles não podem ser tocadas.
	private static final boolean AVAILABLE = FabricLoader.getInstance().isModLoaded("spell_engine") && FabricLoader.getInstance().isModLoaded("trinkets");

	private ClassBooks() {
	}

	/** O livro colocado no espaço de livro de magia. */
	public static Optional<ClassBook> equipped(Player player) {
		return books().filter(book -> TrinketsApi.getAttachment(player).isEquipped(stack -> matches(stack, book))).findFirst();
	}

	/** O livro equipado ou guardado no inventário. */
	public static Optional<ClassBook> carried(Player player) {
		return equipped(player).or(() -> books().filter(book -> inInventory(player, book)).findFirst());
	}

	private static Stream<ClassBook> books() {
		return AVAILABLE ? BOOKS.stream() : Stream.empty();
	}

	private static boolean inInventory(Player player, ClassBook book) {
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			if (matches(player.getInventory().getItem(slot), book)) {
				return true;
			}
		}

		return false;
	}

	private static boolean matches(ItemStack stack, ClassBook book) {
		SpellContainer container = stack.get(SpellDataComponents.SPELL_CONTAINER);
		return container != null && book.pool().equals(container.pool());
	}
}
