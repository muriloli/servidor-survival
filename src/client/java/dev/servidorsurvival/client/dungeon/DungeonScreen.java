package dev.servidorsurvival.client.dungeon;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Painel no centro da tela com título. O jogo continua por trás. */
abstract class DungeonScreen extends Screen {
	static final int WHITE = 0xFFFFFFFF, GRAY = 0xFFB0B0B0, GOLD = 0xFFFFC94D;
	private static final int PANEL_COLOR = 0xE0181A20;
	private static final int PANEL_BORDER = 0xFF4A4F5C;

	int left, top, panelWidth, panelHeight;

	DungeonScreen(Component title) {
		super(title);
	}

	void panel(int wide, int high) {
		panelWidth = Math.min(wide, width - 8);
		panelHeight = Math.min(high, height - 8);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		extractTransparentBackground(graphics);
		graphics.fill(left, top, left + panelWidth, top + panelHeight, PANEL_COLOR);
		graphics.outline(left, top, panelWidth, panelHeight, PANEL_BORDER);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(font, title, left + panelWidth / 2, top + 9, WHITE);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	static String clock(int seconds) {
		return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
	}
}
