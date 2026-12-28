package dev.servidorsurvival.player;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.GameConfig;
import eu.pb4.trinkets.api.TrinketsApi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.spell_engine.api.spell.SpellDataComponents;
import net.spell_engine.api.spell.container.SpellContainer;
import net.spell_engine.internals.container.SpellContainerSource;

/** As magias do Livro de Heiter entram no livro equipado conforme as habilidades aprendidas. */
public final class HolySpells {
	public static final String PRIEST_BOOK = "paladins:spell_book/priest";

	public static final String HEITER_BOOK = "servidorsurvival:spell_book/heiter";

	private static final String PERK_PREFIX = "spell:";
	private static final String OWN_SPELLS = ServidorSurvival.MOD_ID + ":";
	private static final int INTERVAL_TICKS = 10;

	/** Magias aprendidas por jogador. Só a thread do servidor usa. */
	private static final Map<UUID, List<String>> LEARNED = new HashMap<>();

	private HolySpells() {
	}

	public static void register() {
		// Sem os mods de magia (testes automáticos) não existe livro para escrever.
		if (!FabricLoader.getInstance().isModLoaded("spell_engine") || !FabricLoader.getInstance().isModLoaded("trinkets")) {
			return;
		}

		ServerLifecycleEvents.SERVER_STARTING.register(server -> LEARNED.clear());
		ServerTickEvents.END_SERVER_TICK.register(HolySpells::tick);
		HolyAbilities.register();
	}

	static void update(ServerPlayer player, PlayerProfile profile, GameConfig config) {
		// A ordem do arquivo define as teclas na barra de magias: Smite primeiro.
		LEARNED.put(player.getUUID(), config.skills().nodes().stream()
				.filter(node -> profile.skills().contains(node.id()))
				.flatMap(node -> node.effects().stream())
				.filter(effect -> effect.perk() != null && effect.perk().startsWith(PERK_PREFIX))
				.map(effect -> effect.perk().substring(PERK_PREFIX.length()))
				.toList());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % INTERVAL_TICKS != 0) {
			return;
		}

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<String> learned = LEARNED.get(player.getUUID());

			// Antes de o perfil chegar, o livro fica como está.
			if (learned != null) {
				TrinketsApi.getAttachment(player).forEach((slot, stack) -> {
					ItemStack written = write(stack, learned);

					if (written != stack) {
						// Trocar a pilha e avisar o Spell Engine: ele guarda as magias até algo mudar.
						slot.set(written);
						SpellContainerSource.setDirtyServerSide(player);
					}
				});
			}
		}
	}

	/** Devolve a mesma pilha quando não há nada a mudar. */
	private static ItemStack write(ItemStack stack, List<String> learned) {
		SpellContainer container = stack.get(SpellDataComponents.SPELL_CONTAINER);

		if (container == null || !HEITER_BOOK.equals(container.pool())) {
			return stack;
		}

		// As magias postas na mesa de encantamento continuam; só as nossas seguem a árvore de quem está com o livro.
		List<String> spells = new ArrayList<>(container.spell_ids().stream().filter(id -> !id.startsWith(OWN_SPELLS)).toList());
		spells.addAll(learned);

		if (spells.equals(container.spell_ids())) {
			return stack;
		}

		ItemStack written = stack.copy();
		written.set(SpellDataComponents.SPELL_CONTAINER, container.copyWith(spells));
		return written;
	}
}
