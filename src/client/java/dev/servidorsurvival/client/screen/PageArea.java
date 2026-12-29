package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.book.Ink;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Parte da página que se clica: uma linha de lista, um escudo, uma habilidade. Quem desenha o conteúdo é a página. */
final class PageArea extends Button {
	private final boolean row;
	private final boolean selected;

	private PageArea(int x, int y, int width, int height, Component label, boolean row, boolean selected, Runnable action) {
		super(x, y, width, height, label, pressed -> action.run(), DEFAULT_NARRATION);
		this.row = row;
		this.selected = selected;
	}

	/** Linha de lista, pintada ao passar o mouse e marcada em vermelho quando escolhida. */
	static PageArea row(int x, int y, int width, int height, Component label, boolean selected, Runnable action) {
		return new PageArea(x, y, width, height, label, true, selected, action);
	}

	static PageArea plain(int x, int y, int width, int height, Component label, Runnable action) {
		return new PageArea(x, y, width, height, label, false, false, action);
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (row && (selected || BookButton.isPicked(this))) {
			graphics.fill(getX(), getY(), getRight(), getBottom(), selected ? Ink.ROW_SELECTED : Ink.ROW_HOVERED);
		} else if (!row && BookButton.isPicked(this) && !isHovered()) {
			graphics.outline(getX(), getY(), width, height, Ink.RED);
		}

		if (selected) {
			graphics.fill(getX(), getY(), getX() + 2, getBottom(), Ink.RED);
		}
	}
}
