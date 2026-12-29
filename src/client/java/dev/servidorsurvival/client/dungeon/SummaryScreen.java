package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.dungeon.play.Say;
import dev.servidorsurvival.network.DungeonPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Resumo depois da vitória: medalha, tempo, moedas e os itens ganhos. */
final class SummaryScreen extends DungeonScreen {
	private static final int WIDTH = 220;
	private static final int PER_ROW = 9;
	private static final int SLOT = 20;

	private record Line(Component name, Component value) {
	}

	private final List<Line> lines = new ArrayList<>();
	private final List<ItemStack> loot;

	SummaryScreen(DungeonPayloads.Enter entered, DungeonPayloads.Leave leave) {
		super(Say.plain(entered.name()).withColor(entered.color()));
		loot = leave.loot();
		if (!leave.medal().isEmpty()) {
			lines.add(new Line(Say.of("summary.medal"), Say.of("medal." + leave.medal())));
		}
		lines.add(new Line(Say.of("summary.time"), Component.literal(clock(leave.seconds()))));
		lines.add(new Line(Say.of("summary.kills"), Component.literal(String.valueOf(leave.kills()))));
		lines.add(new Line(Say.of("summary.falls"), Component.literal(String.valueOf(leave.falls()))));
		lines.add(new Line(Say.of("summary.money"), Component.literal(String.valueOf(leave.money()))));
		if (entered.floor() > 1) {
			lines.add(new Line(Say.of("summary.floor"), Component.literal(String.valueOf(entered.floor()))));
		}
	}

	private int lootTop() {
		return 28 + lines.size() * 12 + 6;
	}

	@Override
	protected void init() {
		int rows = (loot.size() + PER_ROW - 1) / PER_ROW;
		panel(WIDTH, lootTop() + rows * SLOT + 34);
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, pressed -> onClose()).bounds(left + panelWidth / 2 - 50, top + panelHeight - 28, 100, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		int y = top + 28;
		for (Line line : lines) {
			graphics.text(font, line.name, left + 14, y, GRAY);
			graphics.text(font, line.value, left + panelWidth - 14 - font.width(line.value), y, WHITE);
			y += 12;
		}
		for (int i = 0; i < loot.size(); i++) {
			int row = i / PER_ROW, inRow = Math.min(PER_ROW, loot.size() - row * PER_ROW);
			int x = left + (panelWidth - inRow * SLOT) / 2 + i % PER_ROW * SLOT, slotY = top + lootTop() + row * SLOT;
			graphics.item(loot.get(i), x, slotY);
			graphics.itemDecorations(font, loot.get(i), x, slotY);
			if (mouseX >= x && mouseX < x + 16 && mouseY >= slotY && mouseY < slotY + 16) {
				graphics.setTooltipForNextFrame(font, loot.get(i), mouseX, mouseY);
			}
		}
	}
}
