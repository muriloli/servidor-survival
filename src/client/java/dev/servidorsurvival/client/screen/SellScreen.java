package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Escolha do item no inventário e do que pedir em troca dele. */
public final class SellScreen extends ModScreen {
	private static final int SLOT = 18;
	private static final int COLUMNS = 9;
	private static final int GRID_TOP = CONTENT_TOP + 14;
	private static final int FORM_X = 180;

	private int selected = -1;
	private String count = "";
	private String price = "";
	private boolean trade;
	private String wantedName = "";
	private String wantedCount = "1";
	private ItemStack wanted = ItemStack.EMPTY;
	private Button publish;

	public SellScreen() {
		super(Tab.MARKET);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	// Refazer os campos a cada mensagem do servidor tiraria o cursor de quem está digitando.
	@Override
	public void dataChanged() {
	}

	@Override
	public void showNotice(ServerPayloads.Notice notice) {
		super.showNotice(notice);

		if (notice.success()) {
			selected = -1;
			rebuildWidgets();
		}
	}

	@Override
	protected void build(GameConfig config) {
		int formWidth = PANEL_WIDTH - PADDING - FORM_X;
		button(text(trade ? "ask_item" : "ask_money"), FORM_X, CONTENT_TOP, formWidth, () -> {
			trade = !trade;
			rebuildWidgets();
		});
		field(text("count"), FORM_X, CONTENT_TOP + 34, formWidth, 2, count, value -> count = value);

		if (trade) {
			field(text("wanted_item"), FORM_X, CONTENT_TOP + 66, formWidth, 50, wantedName, value -> {
				wantedName = value;
				wanted = ItemNames.best(value).map(ItemStack::new).orElse(ItemStack.EMPTY);
			});
			field(text("count"), FORM_X, CONTENT_TOP + 98, formWidth, 2, wantedCount, value -> wantedCount = value);
		} else {
			field(text("price"), FORM_X, CONTENT_TOP + 66, formWidth, 13, price, value -> price = value);
		}

		publish = button(text("publish"), FORM_X, CONTENT_TOP + 140, formWidth, this::publish);
		button(text("back"), PADDING, CONTENT_TOP + 140, 60, () -> minecraft.gui.setScreen(new MarketScreen()));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		publish.active = isReady();
		write(graphics, text("pick_item"), PADDING, CONTENT_TOP + 2, GRAY);
		Inventory inventory = minecraft.player.getInventory();

		for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); slot++) {
			drawSlot(graphics, inventory.getItem(slot), slot, mouseX, mouseY);
		}

		write(graphics, text("count"), FORM_X, CONTENT_TOP + 24, GRAY);
		write(graphics, text(trade ? "wanted_item" : "price"), FORM_X, CONTENT_TOP + 56, GRAY);

		if (trade) {
			write(graphics, text("wanted_count"), FORM_X, CONTENT_TOP + 88, GRAY);

			if (!wanted.isEmpty()) {
				graphics.item(wanted, left + FORM_X, top + CONTENT_TOP + 118);
				writeFitted(graphics, wanted.getHoverName().getString(), FORM_X + 20, CONTENT_TOP + 122, PANEL_WIDTH - PADDING - FORM_X - 20, WHITE);
			}
		} else {
			write(graphics, text("fee", fee(config, config.economy().marketFeePercent(), Effect.PERK_MARKET_FEE)), FORM_X, CONTENT_TOP + 88, GRAY);
		}

		ServerPayloads.Profile profile = ClientState.profile();
		int required = config.progression().unlockLevel(Progression.MARKET_SELL);

		if (profile != null && profile.level() < required) {
			write(graphics, text("sell_locked", required), PADDING, CONTENT_TOP + 100, RED);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int column = (int) Math.floor((event.x() - left - PADDING) / SLOT);
		int row = (int) Math.floor((event.y() - top - GRID_TOP) / SLOT);
		Inventory inventory = minecraft.player.getInventory();

		if (column >= 0 && column < COLUMNS && row >= 0 && row < 4) {
			int slot = slotAt(row, column);

			if (!inventory.getItem(slot).isEmpty()) {
				selected = slot;
				count = String.valueOf(inventory.getItem(slot).getCount());
				rebuildWidgets();
			}

			return true;
		}

		return super.mouseClicked(event, doubleClick);
	}

	private void drawSlot(GuiGraphicsExtractor graphics, ItemStack stack, int slot, int mouseX, int mouseY) {
		int row = slot < COLUMNS ? 3 : slot / COLUMNS - 1;
		int x = left + PADDING + slot % COLUMNS * SLOT;
		int y = top + GRID_TOP + row * SLOT;
		graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0xFF30343E);

		if (slot == selected) {
			graphics.outline(x, y, SLOT - 1, SLOT - 1, GOLD);
		}

		graphics.item(stack, x, y);
		graphics.itemDecorations(font, stack, x, y);

		if (!stack.isEmpty() && mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT) {
			graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY);
		}
	}

	/** As três linhas da mochila em cima e a barra rápida embaixo, como no inventário do jogo. */
	private static int slotAt(int row, int column) {
		return row == 3 ? column : (row + 1) * COLUMNS + column;
	}

	private boolean isReady() {
		if (selected < 0 || minecraft.player.getInventory().getItem(selected).isEmpty() || parse(count) < 1) {
			return false;
		}

		return trade ? !wanted.isEmpty() && parse(wantedCount) > 0 : parse(price) > 0;
	}

	private void publish() {
		Identifier item = BuiltInRegistries.ITEM.getKey(minecraft.player.getInventory().getItem(selected).getItem());

		if (trade) {
			ClientState.send(new ClientPayloads.MarketOffer(selected, item, (int) parse(count),
					BuiltInRegistries.ITEM.getKey(wanted.getItem()), (int) parse(wantedCount)));
		} else {
			ClientState.send(new ClientPayloads.MarketSell(selected, item, (int) parse(count), parse(price)));
		}
	}
}
