package dev.servidorsurvival.client.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.player.LocalPlayer;
import net.spell_engine.internals.casting.SpellCaster;

public final class SpellCasting {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("spell_engine");

	private SpellCasting() {
	}

	public static boolean isCasting(LocalPlayer player) {
		return LOADED && Query.isCasting(player);
	}

	// Classe separada para a do outro mod só ser carregada quando ele existe.
	private static final class Query {
		private static boolean isCasting(LocalPlayer player) {
			return ((SpellCaster.Entity) player).isCastingSpell();
		}
	}
}
