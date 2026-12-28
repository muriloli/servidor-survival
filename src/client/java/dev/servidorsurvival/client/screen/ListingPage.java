package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Lista à esquerda e o item escolhido em um quadro à direita, como no mercado e nos contratos. */
abstract class ListingPage extends BookScreen {
	protected static final int ROW_HEIGHT = 19;
	protected static final int PAGER_Y = TOP + 179;

	private static final int FRAME_SIZE = 54;
	private static final int FRAME_Y = TOP + 26;
	private static final int DETAILS_X = RIGHT + FRAME_SIZE + 6;
	private static final int DETAILS_WIDTH = COLUMN - FRAME_SIZE - 6;

	/** A escolha espera um segundo clique antes de valer. */
	protected long confirming;
	private long selected;

	protected ListingPage(Chapter chapter) {
		super(chapter);
	}

	protected boolean isSelected(long id) {
		return selected == id;
	}

	protected void select(long id) {
		selected = id;
		confirming = 0;
		rebuildWidgets();
	}

	/** Verdadeiro no segundo clique. */
	protected boolean confirm(long id) {
		boolean confirmed = confirming == id;
		confirming = confirmed ? 0 : id;
		return confirmed;
	}

	protected static void paintRowLine(Painting page, int y) {
		page.block(LEFT, y + ROW_HEIGHT - 1, COLUMN, 1, Ink.ROW_LINE);
	}

	protected static void paintFrame(Painting page) {
		PageArt.frame(page, RIGHT, FRAME_Y, FRAME_SIZE);
	}

	protected void drawRow(GuiGraphicsExtractor graphics, ItemStack item, String name, Component details, int y, int nameWidth, int mouseX, int mouseY) {
		drawItem(graphics, item, LEFT + 1, y + 1, 1, mouseX, mouseY);
		writeFitted(graphics, name, LEFT + 22, y + 1, nameWidth, Ink.BLACK);
		writeFitted(graphics, details.getString(), LEFT + 22, y + 10, nameWidth, Ink.SOFT);
	}

	protected void drawFramed(GuiGraphicsExtractor graphics, ItemStack item, int count, String owner, long secondsLeft, int mouseX, int mouseY) {
		drawItem(graphics, item, RIGHT + 3, FRAME_Y + 3, 3, mouseX, mouseY);
		font.split(item.getHoverName(), DETAILS_WIDTH).stream().limit(2).reduce(FRAME_Y + 1, (y, line) -> {
			graphics.text(font, line, left + DETAILS_X, top + y, Ink.BLACK, false);
			return y + 10;
		}, Integer::max);
		write(graphics, text("listing_count", count), DETAILS_X, FRAME_Y + 23, Ink.SEPIA);
		writeFitted(graphics, text("listing_owner", owner).getString(), DETAILS_X, FRAME_Y + 34, DETAILS_WIDTH, Ink.SEPIA);
		write(graphics, text("listing_ends", timeLeft(secondsLeft)), DETAILS_X, FRAME_Y + 45, Ink.SEPIA);
	}
}
