package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.book.Ink;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Etiqueta colada na página. Com o mouse em cima, ela recebe folha de ouro. */
final class BookButton extends Button {
	static final int HEIGHT = 14;

	private static final int PAPER = 0xFFDCC08A;
	private static final int PAPER_LIGHT = 0xFFF0DDB0;
	private static final int PAPER_OFF = 0xFFD3B984;
	private static final int TEXT_OFF = 0xFF927650;
	private static final int SHADOW = 0xFFA88A57;

	BookButton(int x, int y, int width, Component label, Runnable action) {
		super(x, y, width, HEIGHT, label, pressed -> action.run(), DEFAULT_NARRATION);
	}

	/** O foco do teclado também destaca, mas o que sobra depois de um clique não. */
	static boolean isPicked(Button button) {
		return button.isHovered() || button.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int x = getX();
		int y = getY();
		int right = getRight();
		int bottom = getBottom();
		boolean lit = active && isPicked(this);
		int border = active ? Ink.SEPIA : Ink.FADED;
		graphics.fill(x + 1, y, right - 1, bottom, border);
		graphics.fill(x, y + 1, right, bottom - 1, border);
		graphics.fill(x + 1, y + 1, right - 1, bottom - 1, lit ? Ink.LIGHT : active ? PAPER : PAPER_OFF);

		if (active) {
			graphics.fill(x + 1, y + 1, right - 1, y + 2, lit ? 0xFFFFF0B8 : PAPER_LIGHT);
			graphics.fill(x + 2, bottom, right, bottom + 1, SHADOW);
		}

		Font font = Minecraft.getInstance().font;
		graphics.text(font, getMessage(), x + (width - font.width(getMessage()) + 1) / 2, y + 3, !active ? TEXT_OFF : lit ? Ink.RED : Ink.BLACK, false);
	}
}
