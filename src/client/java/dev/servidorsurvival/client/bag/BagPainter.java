package dev.servidorsurvival.client.bag;

import dev.servidorsurvival.ServidorSurvival;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Desenha nas medidas de {@link BagLayout}. */
final class BagPainter {
	static final int INK = 0xFFF8F2E0;
	static final int SOFT = 0xFFC9D3C8;
	static final int COPPER = 0xFFF3A06A;
	static final int WHITE = 0xFFFFFFFF;
	static final int GLASS = 0xAD0A1614;
	static final int SOLID = 0xFF0C1816;
	static final int SLOT = 0xD9060D0B;
	static final int SLOT_BRIGHT = 0xD033433F;
	static final int LINE = 0x2BF8F2E0;

	private static final int RIM = 0x6607110F;
	private static final int GLOW = 8;
	private static final int ICON_TEXTURE = 64;
	private static final int ENCHANTED = 0xFFC79BF0;
	private static final int BACKDROP = 0xFF061716;

	final GuiGraphicsExtractor graphics;
	final BagLayout layout;
	private final Font font = Minecraft.getInstance().font;

	BagPainter(GuiGraphicsExtractor graphics, BagLayout layout) {
		this.graphics = graphics;
		this.layout = layout;
	}

	void begin() {
		graphics.pose().pushMatrix();
		graphics.pose().scale((float) layout.zoom / layout.guiScale);
	}

	void end() {
		graphics.pose().popMatrix();
	}

	void fill(int x, int y, int width, int height, int color) {
		graphics.fill(x, y, x + width, y + height, color);
	}

	void ring(int x, int y, int width, int height, int thickness, int color) {
		fill(x, y, width, thickness, color);
		fill(x, y + height - thickness, width, thickness, color);
		fill(x, y + thickness, thickness, height - thickness * 2, color);
		fill(x + width - thickness, y + thickness, thickness, height - thickness * 2, color);
	}

	void slot(int x, int y, int width, int height, int color) {
		fill(x, y, width, height, color);
		ring(x, y, width, height, 2, RIM);
		ring(x + 2, y + 2, width - 4, height - 4, 1, LINE);
	}

	void panel(int x, int y, int width, int height, int color) {
		fill(x, y, width, height, color);
		ring(x + 4, y + 4, width - 8, height - 8, 1, LINE);
	}

	void selection(int x, int y, int width, int height) {
		for (int i = 1; i < GLOW; i++) {
			float strength = 1 - (float) i / GLOW;
			ring(x - i, y - i, width + i * 2, height + i * 2, 1, ARGB.white(0.45f * strength * strength));
		}

		ring(x, y, width, height, 2, WHITE);
	}

	int width(Component text, int size) {
		return font.width(text) * size;
	}

	void text(Component text, int x, int y, int size, int color) {
		text(text.getVisualOrderText(), x, y, size, color);
	}

	void text(FormattedCharSequence text, int x, int y, int size, int color) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(size);
		graphics.text(font, text, 0, 0, color, true);
		graphics.pose().popMatrix();
	}

	/** O item com quantidade, durabilidade, recarga e o ponto de encantado. */
	void stack(ItemStack stack, int x, int y, int slotSize, String count) {
		if (stack.isEmpty()) {
			return;
		}

		int size = layout.itemSize(slotSize);
		item(stack, x + (slotSize - size) / 2, y + (slotSize - size) / 2, size);

		if (stack.isEnchanted()) {
			int dot = Math.max(3, slotSize / 9);
			fill(x + slotSize / 9, y + slotSize / 9, dot + 2, dot + 2, BACKDROP);
			fill(x + slotSize / 9 + 1, y + slotSize / 9 + 1, dot, dot, ENCHANTED);
		}

		if (stack.isBarVisible()) {
			int inset = Math.round(slotSize * 0.14f);
			int barWidth = slotSize - inset * 2;
			int barHeight = Math.max(2, slotSize / 13);
			int barY = y + slotSize - barHeight - Math.max(3, slotSize / 10);
			fill(x + inset - 1, barY - 1, barWidth + 2, barHeight + 2, BACKDROP);
			fill(x + inset, barY, Math.max(1, barWidth * stack.getBarWidth() / 13), barHeight, ARGB.opaque(stack.getBarColor()));
		}

		float cooldown = Minecraft.getInstance().player.getCooldowns().getCooldownPercent(stack, 0);

		if (cooldown > 0) {
			int covered = Mth.ceil(slotSize * cooldown);
			fill(x, y + slotSize - covered, slotSize, covered, 0x66FFFFFF);
		}

		if (count != null) {
			text(Component.literal(count), x + Math.max(3, slotSize / 12), y + slotSize - 8 * layout.text - 2, layout.text, WHITE);
		}
	}

	static String count(ItemStack stack) {
		return stack.getCount() > 1 ? "x" + stack.getCount() : null;
	}

	void item(ItemStack stack, int x, int y, int size) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(size / 16f);
		graphics.item(stack, 0, 0);
		graphics.pose().popMatrix();
	}

	void ghost(ItemStack stack, int x, int y, int slotSize) {
		int size = layout.itemSize(slotSize);
		int inset = (slotSize - size) / 2;
		item(stack, x + inset, y + inset, size);
		graphics.nextStratum();
		fill(x + inset, y + inset, size, size, 0x960A1412);
	}

	void icon(String name, int x, int y, int size, int color, boolean flipped) {
		Identifier texture = ServidorSurvival.id("textures/gui/bag/" + name + ".png");
		int start = flipped ? ICON_TEXTURE : 0;
		int span = flipped ? -ICON_TEXTURE : ICON_TEXTURE;
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y + 1, start, 0, size, size, span, ICON_TEXTURE, ICON_TEXTURE, ICON_TEXTURE, 0xA0000000);
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, start, 0, size, size, span, ICON_TEXTURE, ICON_TEXTURE, ICON_TEXTURE, color);
	}

	void sprite(Identifier sprite, int x, int y, int size) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, size, size);
	}

	/** Alguns mods desenham o espaço vazio para o fundo claro do jogo, que aqui ofuscaria. */
	void faded(Identifier sprite, int x, int y, int size) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, size, size, ARGB.white(0.45f));
	}

	void pixels(String[] rows, int x, int y, int size, int color) {
		for (int row = 0; row < rows.length; row++) {
			int start = rows[row].indexOf('#');
			fill(x + start * size, y + row * size, (rows[row].lastIndexOf('#') - start + 1) * size, size, color);
		}
	}
}
