package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.book.PageFlip;
import java.util.Optional;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/** O livro se fechando por cima do jogo. A tela já saiu, então o jogador volta a se mexer sem esperar. */
public final class ClosingBook {
	private static @Nullable BookScreen book;
	private static @Nullable PageFlip flip;

	private ClosingBook() {
	}

	public static void register() {
		HudElementRegistry.addLast(ServidorSurvival.id("closing_book"), ClosingBook::draw);
	}

	static void start(BookScreen closed, PageFlip closing) {
		stop();
		book = closed;
		flip = closing;
		flip.startClosing();
	}

	/** O livro que ainda não terminou de fechar, para abrir de novo a partir daí. */
	static Optional<BookScreen> takeBack() {
		if (flip == null || flip.finished()) {
			stop();
			return Optional.empty();
		}

		BookScreen returned = book;
		flip.openAgain();
		returned.play(flip);
		book = null;
		flip = null;
		return Optional.of(returned);
	}

	private static void stop() {
		if (flip != null) {
			flip.close();
		}

		book = null;
		flip = null;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (flip == null) {
			return;
		}

		if (flip.finished() || Minecraft.getInstance().gui.screen() != null) {
			stop();
			return;
		}

		book.drawFlip(graphics, flip);
	}
}
