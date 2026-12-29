package dev.servidorsurvival.client.bag;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.util.Mth;

/** Medidas da tela em pixels de verdade, divididos por {@code zoom} nas telas de alta resolução. */
final class BagLayout {
	static final int COLUMNS = 7;
	static final int ROWS = 4;
	static final int SHEET = COLUMNS * ROWS;
	static final int HOTBAR = 9;

	private static final int ATLAS_ITEM = 16;

	final int width;
	final int height;
	final int zoom;
	final int guiScale;
	/** Pixels por ponto da fonte. */
	final int text;
	final int slot;
	final int gap;
	final int bar;
	final int edge;
	final int peek;
	final int head;
	final int packX;
	final int packWidth;
	final int packHeight;
	final int top;
	final int gridY;
	final int hotbarSlot;
	final int hotbarY;
	final int midX;
	final int midWidth;
	final int bookButton;
	final int bookButtonY;
	final int craftY;
	final int cardWidth;
	final int equipSlot;
	final int equipX;
	final int equipY;
	final int heroX;

	private final float shrink;

	BagLayout(Window window) {
		zoom = Math.max(1, Math.min(window.getWidth() / 1280, window.getHeight() / 720));
		width = window.getWidth() / zoom;
		height = window.getHeight() / zoom;
		shrink = Mth.clamp(Math.min(width / 1240f, height / 640f), 0.5f, 1);
		text = shrink > 0.85f ? 2 : 1;
		slot = (int) Mth.clamp(Math.min(width * 0.051f - 8 * shrink, (height - 330 * shrink) / 5.4f), 22, 88);
		gap = Math.round(slot * 0.16f);
		bar = scaled(60);
		edge = Math.round(width * 0.036f);
		peek = Math.round(width * 0.026f);
		head = Math.round(slot * 0.95f) + scaled(18);
		packX = edge;
		packWidth = slot * COLUMNS + gap * (COLUMNS - 1);
		hotbarSlot = (packWidth - gap * (HOTBAR - 1)) / HOTBAR;
		packHeight = head + scaled(32) + slot * ROWS + gap * (ROWS - 1) + hotbarSlot;
		top = bar + (height - bar - packHeight) / 2;
		gridY = top + head + scaled(14);
		hotbarY = top + packHeight - hotbarSlot;
		midX = packX + packWidth + edge;
		midWidth = Math.max(scaled(236), slot * 3 + gap + scaled(52));
		bookButton = scaled(44);
		boolean low = height <= 720;
		bookButtonY = low ? bar + scaled(14) : top + head - bookButton;
		craftY = bookButtonY + bookButton + scaled(14);
		cardWidth = Math.max(midWidth, Math.round(width * 0.772f + height * 0.12f) - midX);
		equipSlot = Math.round(slot * 0.8f);
		equipX = width - edge - equipSlot;
		equipY = (height + bar - equipSlot * 5 - gap * 4) / 2;
		heroX = (midX + midWidth + equipX - gap - equipSlot) / 2;
		guiScale = Math.max(1, itemSize(slot) * zoom / ATLAS_ITEM);
	}

	int scaled(int size) {
		return Math.round(size * shrink);
	}

	/** Só múltiplos do desenho de 16 pontos, para nenhum pixel do item sair maior que o outro. */
	int itemSize(int slotSize) {
		return Math.max(1, Math.round(slotSize * 0.78f * zoom / ATLAS_ITEM)) * ATLAS_ITEM / zoom;
	}

	int cardY(boolean bookOpen, int bookHeight) {
		int y = craftY + slot * 2 + gap + scaled(14);
		return bookOpen ? y + bookHeight + scaled(10) : Math.max(y, top + head + scaled(28) + slot * 2 + gap);
	}

	float toLayout(double guiPosition) {
		return (float) (guiPosition * guiScale / zoom);
	}
}
