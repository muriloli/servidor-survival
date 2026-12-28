package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.network.ServerPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Nível e moedas à direita da hotbar. Some e volta junto com ela. */
public final class ProfileHud {
	/** Metade da hotbar mais o espaço da segunda mão e do indicador de ataque. */
	private static final int OFFSET_FROM_CENTER = 91 + 32;
	private static final int MARGIN = 4;

	private static ServerPayloads.@Nullable Profile shown;
	private static Component level = Component.empty();
	private static Component balance = Component.empty();

	private ProfileHud() {
	}

	public static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, ServidorSurvival.id("profile"), HotbarHider.sliding(ProfileHud::draw));
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null || client.player == null || client.player.isSpectator() || client.gui.hud.isHidden()) {
			return;
		}

		if (profile != shown) {
			shown = profile;
			level = ModScreen.text("hud_level", profile.level());
			balance = ModScreen.money(profile.balance());
		}

		Font font = client.font;
		int textWidth = Math.max(font.width(level), font.width(balance));
		int x = Math.min(graphics.guiWidth() / 2 + OFFSET_FROM_CENTER, graphics.guiWidth() - textWidth - MARGIN);
		graphics.text(font, level, x, graphics.guiHeight() - 20, ModScreen.WHITE);
		graphics.text(font, balance, x, graphics.guiHeight() - 10, ModScreen.GOLD);
	}
}
