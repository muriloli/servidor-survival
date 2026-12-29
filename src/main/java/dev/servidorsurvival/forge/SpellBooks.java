package dev.servidorsurvival.forge;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.network.Requests;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

/**
 * Fecha os caminhos do Spell Engine para magias fora da Forja. O pacote {@code no_spell_books} tira a receita da mesa, o espaço
 * do livro e as conquistas dele; aqui ficam os pergaminhos dos baús e as mesas que já estão no mundo.
 */
public final class SpellBooks {
	private static final Identifier PACK = ServidorSurvival.id("no_spell_books");
	private static final Identifier TABLE = Identifier.fromNamespaceAndPath("spell_engine", "spell_binding");
	private static final Set<Identifier> ITEMS = Set.of(Identifier.fromNamespaceAndPath("spell_engine", "spell_book"),
			Identifier.fromNamespaceAndPath("spell_engine", "spell_scroll"));

	private SpellBooks() {
	}

	static void register() {
		FabricLoader loader = FabricLoader.getInstance();

		if (!loader.isModLoaded("spell_engine")) {
			return;
		}

		ResourceLoader.registerBuiltinPack(PACK, loader.getModContainer(ServidorSurvival.MOD_ID).orElseThrow(),
				PackActivationType.ALWAYS_ENABLED);
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> drops.removeIf(SpellBooks::isBook));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(player instanceof ServerPlayer serverPlayer) || !BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock()).equals(TABLE)) {
				return InteractionResult.PASS;
			}

			if (hand == InteractionHand.MAIN_HAND) {
				Requests.refuse(serverPlayer, new Refusal("spell_books_removed"));
			}

			return InteractionResult.SUCCESS;
		});
	}

	/**
	 * Põe o pacote por cima de todos. Um pacote só tira arquivos dos que vêm antes dele, e a ordem do jogo muda entre um mundo
	 * novo e um que já existia.
	 */
	public static List<Pack> packLast(List<Pack> selected) {
		return Stream.concat(selected.stream().filter(pack -> !isOurs(pack)), selected.stream().filter(SpellBooks::isOurs)).toList();
	}

	private static boolean isOurs(Pack pack) {
		return pack.getId().equals(PACK.toString());
	}

	private static boolean isBook(ItemStack stack) {
		return ITEMS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}
}
