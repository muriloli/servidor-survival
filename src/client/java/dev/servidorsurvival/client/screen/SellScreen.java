package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Escolha do item no inventário e do que pedir em troca dele. */
public final class SellScreen extends BookScreen {
	private static final int SLOT = 17;
	private static final int COLUMNS = 9;
	private static final int GRID_X = LEFT - 2;
	private static final int GRID_TOP = TOP + 40;
	private static final int FORM_TOP = TOP + 26;

	private int selected = -1;
	private String count = "";
	private String price = "";
	private boolean trade;
	private String wantedName = "";
	private String wantedCount = "1";
	private ItemStack wanted = ItemStack.EMPTY;
	private Button publish;

	public SellScreen() {
		super(Chapter.MARKET);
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
	protected boolean showsFieldHints() {
		return false;
	}

	@Override
	protected void build(GameConfig config) {
		button(text(trade ? "ask_item" : "ask_money"), RIGHT, FORM_TOP, COLUMN, () -> {
			trade = !trade;
			rebuildWidgets();
		});
		field(text("count"), RIGHT, FORM_TOP + 31, COLUMN, 2, count, value -> count = value);

		if (trade) {
			field(text("wanted_item"), RIGHT, FORM_TOP + 60, COLUMN, 50, wantedName, value -> {
				wantedName = value;
				wanted = ItemNames.best(value).map(ItemStack::new).orElse(ItemStack.EMPTY);
			});
			field(text("count"), RIGHT, FORM_TOP + 89, COLUMN, 2, wantedCount, value -> wantedCount = value);
		} else {
			field(text("price"), RIGHT, FORM_TOP + 60, COLUMN, 13, price, value -> price = value);
		}

		publish = button(text("publish"), RIGHT, TOP + 158, 92, this::publish);
		button(text("back"), RIGHT + 96, TOP + 158, 54, () -> turnTo(new MarketScreen(), false));
		Inventory inventory = minecraft.player.getInventory();

		for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); slot++) {
			int picked = slot;
			area(inventory.getItem(slot).getHoverName(), slotX(slot), slotY(slot), SLOT, SLOT, () -> pick(picked));
		}
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, text("sell"), LEFT);
		paintHeading(page, text("listing"), RIGHT);

		for (int slot = 0; slot < COLUMNS * 4; slot++) {
			page.outline(slotX(slot), slotY(slot), SLOT + 1, SLOT + 1, Ink.FADED);
		}

		if (selected >= 0) {
			page.outline(slotX(selected), slotY(selected), SLOT + 1, SLOT + 1, Ink.RED);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		publish.active = isReady();
		write(graphics, text("pick_item"), LEFT, TOP + 27, Ink.SEPIA);
		Inventory inventory = minecraft.player.getInventory();

		for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); slot++) {
			ItemStack stack = inventory.getItem(slot);

			if (!stack.isEmpty()) {
				drawItem(graphics, stack, slotX(slot) + 1, slotY(slot) + 1, 1, mouseX, mouseY);
			}
		}

		write(graphics, text("count"), RIGHT, FORM_TOP + 21, Ink.SOFT);
		write(graphics, text(trade ? "wanted_item" : "price"), RIGHT, FORM_TOP + 50, Ink.SOFT);

		if (trade) {
			write(graphics, text("wanted_count"), RIGHT, FORM_TOP + 79, Ink.SOFT);

			if (!wanted.isEmpty()) {
				drawItem(graphics, wanted, RIGHT, FORM_TOP + 108, 1, mouseX, mouseY);
				writeFitted(graphics, wanted.getHoverName().getString(), RIGHT + 22, FORM_TOP + 112, COLUMN - 22, Ink.BLACK);
			}
		} else {
			write(graphics, text("fee", fee(config, config.economy().marketFeePercent(), Effect.PERK_MARKET_FEE)), RIGHT, FORM_TOP + 81, Ink.SEPIA);
		}

		if (selected >= 0 && !inventory.getItem(selected).isEmpty()) {
			writeFitted(graphics, inventory.getItem(selected).getHoverName().getString(), LEFT, GRID_TOP + 4 * SLOT + 10, COLUMN, Ink.RED);
		}

		ServerPayloads.Profile profile = ClientState.profile();
		int required = config.progression().unlockLevel(Progression.MARKET_SELL);

		if (profile != null && profile.level() < required) {
			writeParagraph(graphics, text("sell_locked", required), LEFT, GRID_TOP + 4 * SLOT + 22, COLUMN, Ink.RED);
		}
	}

	private void pick(int slot) {
		ItemStack stack = minecraft.player.getInventory().getItem(slot);

		if (!stack.isEmpty()) {
			selected = slot;
			count = String.valueOf(stack.getCount());
			rebuildWidgets();
		}
	}

	/** Meio da casa de um item, em coordenadas da tela. */
	public ScreenPosition positionOf(int slot) {
		return new ScreenPosition(left + slotX(slot) + SLOT / 2, top + slotY(slot) + SLOT / 2);
	}

	private static int slotX(int slot) {
		return GRID_X + slot % COLUMNS * SLOT;
	}

	/** As três linhas da mochila em cima e a barra rápida embaixo, como no inventário do jogo. */
	private static int slotY(int slot) {
		return GRID_TOP + (slot < COLUMNS ? 3 * SLOT + 4 : (slot / COLUMNS - 1) * SLOT);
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
