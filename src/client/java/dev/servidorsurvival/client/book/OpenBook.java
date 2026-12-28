package dev.servidorsurvival.client.book;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Partes do livro que não mudam de uma página para outra, já na placa de vídeo. */
public final class OpenBook {
	public static final int RIBBONS = 10;
	/** Esta fita leva um coração pintado, porque o coração do clã não é um item. */
	public static final int HEART_RIBBON = 7;

	private static final int RIBBON_CELL = 28;
	private static final int[] LENGTHS = {BookArt.RIBBON_LENGTH, BookArt.RIBBON_HOVERED, BookArt.RIBBON_CURRENT};
	private static final int RIBBON_TOP = 3;
	private static final int RIBBON_STEP = 22;
	private static final int SEAL_SIZE = 28;
	private static final int VEIL_RADIUS = SkillTreeArt.MASTER_RADIUS;

	private static final PaintedTexture BODY = new PaintedTexture("body", BookArt.BODY_WIDTH, BookArt.BODY_HEIGHT);
	private static final PaintedTexture RIBBON_SHEET = new PaintedTexture("ribbons", 2 * LENGTHS.length * RIBBON_CELL, RIBBONS * BookArt.RIBBON_HEIGHT);
	private static final PaintedTexture WRITTEN = new PaintedTexture("written", BookArt.SPREAD_WIDTH, BookArt.PAGE_HEIGHT);
	private static final PaintedTexture COVER = new PaintedTexture("cover", BookArt.COVER_WIDTH, BookArt.BOOK_HEIGHT);
	private static final PaintedTexture SEAL = new PaintedTexture("seal", SEAL_SIZE, SEAL_SIZE);
	private static final PaintedTexture COIN = new PaintedTexture("coin", 7, 7);
	private static final PaintedTexture VEIL = new PaintedTexture("veil", 2 * VEIL_RADIUS + 1, 2 * VEIL_RADIUS + 1);

	private static boolean painted;
	private static @Nullable BookLook bodyLook;
	private static int bodyStage;

	private OpenBook() {
	}

	private static void paintOnce() {
		if (painted) {
			return;
		}

		painted = true;
		Painting ribbons = new Painting(2 * LENGTHS.length * RIBBON_CELL, RIBBONS * BookArt.RIBBON_HEIGHT);

		for (int index = 0; index < RIBBONS; index++) {
			for (int i = 0; i < LENGTHS.length; i++) {
				paintRibbon(ribbons, index, 2 * i * RIBBON_CELL + RIBBON_CELL, -1, LENGTHS[i]);
				paintRibbon(ribbons, index, (2 * i + 1) * RIBBON_CELL, 1, LENGTHS[i]);
			}
		}

		RIBBON_SHEET.show(ribbons);
		WRITTEN.show(BookArt.writtenSpread());

		Painting seal = new Painting(SEAL_SIZE, SEAL_SIZE);
		PageArt.seal(seal, SEAL_SIZE / 2, SEAL_SIZE / 2);
		SEAL.show(seal);

		Painting coin = new Painting(7, 7);
		PageArt.coin(coin, 0, 0);
		COIN.show(coin);

		Painting veil = new Painting(2 * VEIL_RADIUS + 1, 2 * VEIL_RADIUS + 1);
		veil.disc(VEIL_RADIUS, VEIL_RADIUS, SkillTreeArt.RADIUS - 3, Ink.PARCHMENT[3] & 0xFFFFFF | 0x99000000);
		VEIL.show(veil);
	}

	private static void paintRibbon(Painting ribbons, int index, int edge, int side, int length) {
		int top = index * BookArt.RIBBON_HEIGHT;
		BookArt.ribbon(ribbons, index, edge, top, side, length);

		if (index == HEART_RIBBON) {
			PageArt.heart(ribbons, edge + iconX(side, length) + 3, top + 5, 1, 1, 0);
		}
	}

	private static int iconX(int side, int length) {
		int pulled = length - BookArt.RIBBON_LENGTH;
		return side < 0 ? -17 - pulled : 1 + pulled;
	}

	/** {@code x} e {@code y} são o canto da capa. {@code chapter} diz quantas folhas já estão do lado esquerdo. */
	public static void drawBody(GuiGraphicsExtractor graphics, int x, int y, BookLook look, int chapter) {
		int stage = Math.clamp(chapter / 2, 0, BookArt.EDGE_STAGES - 1);

		if (look != bodyLook || stage != bodyStage) {
			bodyLook = look;
			bodyStage = stage;
			BODY.show(BookArt.body(look, stage));
		}

		BODY.draw(graphics, x, y - BookArt.BODY_TOP);
	}

	public static int ribbonTop(int index) {
		return RIBBON_TOP + index * RIBBON_STEP;
	}

	public enum Pull {
		REST, HOVERED, CURRENT
	}

	public static void drawRibbon(GuiGraphicsExtractor graphics, int x, int y, int index, int side, Pull pull, ItemStack icon) {
		int edge = side < 0 ? x : x + BookArt.BOOK_WIDTH;
		drawRibbonAt(graphics, edge, y + ribbonTop(index), index, side, pull, icon);
	}

	private static void drawRibbonAt(GuiGraphicsExtractor graphics, int edge, int top, int index, int side, Pull pull, ItemStack icon) {
		paintOnce();
		int column = 2 * pull.ordinal() + (side < 0 ? 0 : 1);
		RIBBON_SHEET.draw(graphics, side < 0 ? edge - RIBBON_CELL : edge, top, column * RIBBON_CELL, index * BookArt.RIBBON_HEIGHT, RIBBON_CELL, BookArt.RIBBON_HEIGHT);
		graphics.item(icon, edge + iconX(side, LENGTHS[pull.ordinal()]), top + 3);
	}

	/** Todas as fitas para impressão: as da esquerda na primeira coluna, as da direita na segunda. */
	static void drawRibbonSheet(GuiGraphicsExtractor graphics, List<ItemStack> icons) {
		IntStream.range(0, icons.size()).forEach(index -> {
			int top = index * BookArt.RIBBON_HEIGHT;
			drawRibbonAt(graphics, BookArt.RIBBON_LENGTH, top, index, -1, Pull.REST, icons.get(index));
			drawRibbonAt(graphics, BookArt.RIBBON_LENGTH, top, index, 1, Pull.REST, icons.get(index));
		});
	}

	static void drawCover(GuiGraphicsExtractor graphics, BookLook look, String owner, ItemStack icon) {
		COVER.show(BookArt.cover(look, owner));
		COVER.draw(graphics, 0, 0);
		graphics.pose().pushMatrix();
		graphics.pose().translate(BookArt.COVER_WIDTH / 2f - 24, BookArt.BOOK_HEIGHT / 2f - 24);
		graphics.pose().scale(3);
		graphics.item(icon, 0, 0);
		graphics.pose().popMatrix();
	}

	public static void drawCoin(GuiGraphicsExtractor graphics, int x, int y) {
		paintOnce();
		COIN.draw(graphics, x, y);
	}

	/** {@code landing} vai de 0, com o lacre no ar, a 1, assentado na cera. */
	public static void drawSeal(GuiGraphicsExtractor graphics, int centerX, int centerY, float landing) {
		paintOnce();
		graphics.pose().pushMatrix();
		graphics.pose().translate(centerX, centerY);
		graphics.pose().scale(2 - landing);
		SEAL.draw(graphics, -SEAL_SIZE / 2, -SEAL_SIZE / 2);
		graphics.pose().popMatrix();
	}

	/** Apaga o item de uma habilidade que ainda não dá para aprender. */
	public static void drawVeil(GuiGraphicsExtractor graphics, int centerX, int centerY) {
		paintOnce();
		VEIL.draw(graphics, centerX - VEIL_RADIUS, centerY - VEIL_RADIUS);
	}

	static Surface written() {
		paintOnce();
		return WRITTEN.surface();
	}

	static Surface bodySurface() {
		return BODY.surface();
	}
}
