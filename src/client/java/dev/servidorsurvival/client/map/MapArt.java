package dev.servidorsurvival.client.map;

import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PaintedTexture;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.client.book.Quill;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;

/** O que fica por cima do terreno: etiquetas, rosa dos ventos, régua e quem está no mapa. */
public final class MapArt {
	public static final int COMPASS_WIDTH = 44;
	public static final int COMPASS_HEIGHT = 56;
	public static final int WRITING_HEIGHT = 18;

	public static final int ARROW = 17;
	private static final int FACE = 10;
	private static final int TITLE_BASELINE = 14;

	private static final PaintedTexture COMPASS = new PaintedTexture("compass", COMPASS_WIDTH, COMPASS_HEIGHT);
	private static final PaintedTexture ARROW_PAPER = new PaintedTexture("map_arrow", ARROW, ARROW);
	private static final Map<String, PaintedTexture> WRITINGS = new HashMap<>();
	private static boolean painted;

	private MapArt() {
	}

	private static void paintOnce() {
		if (painted) {
			return;
		}

		painted = true;
		COMPASS.show(compass());
		Painting arrow = new Painting(ARROW, ARROW);
		paintArrow(arrow, 0, Ink.parchment(6));
		paintArrow(arrow, 1, Ink.BLACK);
		paintArrow(arrow, 2, Ink.RED);
		ARROW_PAPER.show(arrow);
	}

	/** Uma camada da seta, cada uma menor que a de baixo: o contorno claro a separa dos desenhos do terreno. */
	private static void paintArrow(Painting arrow, int inset, int color) {
		int center = ARROW / 2;

		for (int row = 2 * inset; row < ARROW - inset; row++) {
			int half = row / 2 - inset;
			int notch = row - (ARROW - 5) + inset;

			for (int x = -half; x <= half; x++) {
				if (Math.abs(x) >= notch) {
					arrow.dot(center + x, row, color);
				}
			}
		}
	}

	/** Rosa dos ventos em um papel preso por um clipe de latão. */
	private static Painting compass() {
		Painting paper = new Painting(COMPASS_WIDTH, COMPASS_HEIGHT);

		for (int y = 6; y < COMPASS_HEIGHT - 2; y++) {
			int torn = (int) (Painting.random(0, y / 2, 71) * 2);
			int tornRight = (int) (Painting.random(1, y / 2, 71) * 2);
			paper.block(2 + torn, y + 2, COMPASS_WIDTH - 4 - torn - tornRight, 1, 0x50000000);
			paper.block(1 + torn, y, COMPASS_WIDTH - 3 - torn - tornRight, 1, Ink.SOFT);
			paper.block(2 + torn, y, COMPASS_WIDTH - 5 - torn - tornRight, 1, y == 6 || y == COMPASS_HEIGHT - 3 ? Ink.SOFT : Ink.parchment(Painting.random(y, 3, 72) > 0.8 ? 5 : 6));
		}

		int centerX = COMPASS_WIDTH / 2 - 1;
		int centerY = 35;

		for (int i = 0; i < 64; i++) {
			double angle = i / 64.0 * 2 * Math.PI;
			paper.dot((int) Math.round(centerX + Math.cos(angle) * 11), (int) Math.round(centerY + Math.sin(angle) * 11), i % 2 == 0 ? Ink.SEPIA : Ink.FADED);
		}

		for (int y = -15; y <= 15; y++) {
			for (int x = -15; x <= 15; x++) {
				double across = (x + y) * 0.7071;
				double down = (y - x) * 0.7071;
				boolean diagonal = Math.min(Math.abs(across) * 4 + Math.abs(down), Math.abs(down) * 4 + Math.abs(across)) <= 10;
				boolean upright = Math.abs(x) * 4 + Math.abs(y) <= 15;
				boolean level = Math.abs(y) * 4 + Math.abs(x) <= 15;

				if (upright || level) {
					boolean dark = upright && Math.abs(y) >= Math.abs(x) ? x > 0 == y < 0 : y > 0 == x > 0;
					boolean north = upright && y < -1;
					paper.dot(centerX + x, centerY + y, north ? dark ? 0xFF7C1710 : Ink.RED : dark ? Ink.BLACK : Ink.SEPIA);
				} else if (diagonal) {
					paper.dot(centerX + x, centerY + y, Ink.FADED);
				}
			}
		}

		paper.disc(centerX, centerY, 1, Ink.GOLD);
		Quill.write(paper, "N", centerX - 5, 18, 1, Ink.RED);

		for (int leg : new int[] {5, 11}) {
			paper.block(leg, 0, 2, leg == 5 ? 17 : 12, Ink.BRONZE);
			paper.block(leg, 0, 1, leg == 5 ? 17 : 12, Ink.GOLD);
		}

		paper.block(5, 0, 8, 2, Ink.BRONZE);
		paper.block(6, 0, 6, 1, Ink.LIGHT);
		return paper;
	}

	public static void drawCompass(GuiGraphicsExtractor graphics, int x, int y) {
		paintOnce();
		COMPASS.draw(graphics, x, y);
	}

	/** Palavras escritas à pena, para as que não mudam. */
	public static void write(GuiGraphicsExtractor graphics, String text, int x, int y, int color) {
		WRITINGS.computeIfAbsent(text, words -> {
			PaintedTexture texture = new PaintedTexture("map_writing/" + WRITINGS.size(), writingWidth(words), WRITING_HEIGHT);
			Painting writing = new Painting(writingWidth(words), WRITING_HEIGHT);
			Quill.write(writing, words, 0, TITLE_BASELINE, 1, color);
			texture.show(writing);
			return texture;
		}).draw(graphics, x, y);
	}

	public static int writingWidth(String text) {
		return Quill.width(text, 1) + 2;
	}

	/** Etiqueta de pergaminho, com a primeira e a última linha mais curtas. */
	public static void drawTag(GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int top) {
		int half = font.width(text) / 2 + 4;
		graphics.fill(centerX - half + 1, top, centerX + half - 1, top + 11, 0xE6F2E2BD);
		graphics.fill(centerX - half, top + 1, centerX + half, top + 10, 0xE6F2E2BD);
		graphics.text(font, text, centerX - half + 4, top + 2, Ink.BLACK, false);
	}

	public static void drawPaper(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
		graphics.fill(x + 2, y + 2, x + width + 1, y + height + 2, 0x50000000);
		graphics.fill(x, y, x + width, y + height, Ink.SEPIA);
		graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, Ink.parchment(6));
	}

	public static void drawRuler(GuiGraphicsExtractor graphics, int x, int y, int length) {
		graphics.fill(x, y, x + length, y + 4, Ink.BLACK);

		for (int part = 0; part < 4; part++) {
			if (part % 2 == 1) {
				graphics.fill(x + 1 + part * length / 4, y + 1, x + (part + 1) * length / 4 - 1, y + 3, Ink.parchment(6));
			}
		}
	}

	/** A seta do jogador aponta para onde ele olha. */
	public static void drawPlayer(GuiGraphicsExtractor graphics, int x, int y, float yaw) {
		paintOnce();
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + 0.5f, y + 0.5f);
		graphics.pose().rotate((float) Math.toRadians(yaw + 180));
		graphics.pose().translate(-ARROW / 2f, -ARROW / 2f);
		ARROW_PAPER.draw(graphics, 0, 0);
		graphics.pose().popMatrix();
	}

	/** O rosto do colega em uma moldura azul. Sem a imagem dele, fica a primeira letra do nome. */
	public static void drawMember(GuiGraphicsExtractor graphics, Font font, @Nullable PlayerSkin skin, String name, int x, int y) {
		int left = x - FACE / 2;
		int top = y - FACE - 5;
		graphics.fill(left - 2, top - 2, left + FACE + 2, top + FACE + 2, Ink.BLACK);
		graphics.fill(left - 1, top - 1, left + FACE + 1, top + FACE + 1, Ink.BLUE);
		graphics.fill(x - 2, top + FACE + 2, x + 2, top + FACE + 3, Ink.BLACK);
		graphics.fill(x - 1, top + FACE + 3, x + 1, top + FACE + 5, Ink.BLACK);

		if (skin == null) {
			String letter = name.substring(0, name.offsetByCodePoints(0, 1));
			graphics.text(font, letter, x - font.width(letter) / 2, top + 1, Ink.LIGHT, false);
		} else {
			PlayerFaceExtractor.extractRenderState(graphics, skin, left, top, FACE);
		}
	}
}
