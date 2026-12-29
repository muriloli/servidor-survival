package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ServerPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Sistema que não cabe em uma página e usa a tela inteira, com a volta para o livro em cima. */
public abstract class WideScreen extends ModScreen {
	protected static final int PADDING = 8;
	protected static final int BAR_HEIGHT = 26;

	private static final int BACK_WIDTH = 90;

	private final Chapter chapter;

	protected WideScreen(Chapter chapter) {
		super(chapter.title());
		this.chapter = chapter;
	}

	@Override
	protected void init() {
		button(text("back_to_book"), PADDING, 5, BACK_WIDTH, () -> minecraft.gui.setScreen(chapter.open()));
		super.init();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(font, title, width / 2, 9, GOLD);
		GameConfig config = ClientState.config();

		if (config == null) {
			graphics.centeredText(font, text("loading"), width / 2, height / 2, GRAY);
			return;
		}

		draw(graphics, config, mouseX, mouseY);
		ServerPayloads.Notice notice = visibleNotice();

		if (notice != null) {
			graphics.centeredText(font, notice.message(), width / 2, height - 12, notice.success() ? GREEN : RED);
		}
	}

	protected Button button(Component label, int x, int y, int buttonWidth, Runnable action) {
		return addRenderableWidget(Button.builder(label, pressed -> action.run()).bounds(x, y, buttonWidth, 16).build());
	}

	protected Button button(Component label, int x, int y, int buttonWidth, Component tooltip, Runnable action) {
		Button button = button(label, x, y, buttonWidth, action);
		button.setTooltip(Tooltip.create(tooltip));
		return button;
	}

	/** Corta com reticências o que não cabe na largura. */
	protected void writeFitted(GuiGraphicsExtractor graphics, String text, int x, int y, int maxWidth, int color) {
		String shown = font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
		graphics.text(font, shown, x, y, color);
	}
}
