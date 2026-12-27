package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Pedidos de itens entre jogadores, com o pagamento retido pelo servidor. */
public final class ContractsScreen extends ModScreen {
	private static final int ROWS_TOP = CONTENT_TOP + 38;
	private static final int ROW_HEIGHT = 19;
	private static final int FOOTER_Y = PANEL_HEIGHT - 32;

	private String itemName = "";
	private String count = "";
	private String reward = "";
	private ItemStack wanted = ItemStack.EMPTY;
	private boolean onlyOwn;
	private int page;
	private long confirming;
	private Button publish;

	public ContractsScreen() {
		super(Tab.QUESTS);
	}

	@Override
	protected void requestData() {
		ClientState.send(new ClientPayloads.ContractSearch(onlyOwn, page));
	}

	@Override
	public void showNotice(ServerPayloads.Notice notice) {
		super.showNotice(notice);
		requestData();
	}

	@Override
	protected void build(GameConfig config) {
		field(text("wanted_item"), PADDING, CONTENT_TOP, 108, 50, itemName, value -> {
			itemName = value;
			wanted = ItemNames.best(value).map(ItemStack::new).orElse(ItemStack.EMPTY);
		});
		field(text("count"), 120, CONTENT_TOP, 44, 4, count, value -> count = value);
		field(text("reward"), 168, CONTENT_TOP, 74, 13, reward, value -> reward = value);
		publish = button(text("contract_publish"), 246, CONTENT_TOP, 66, this::publish);

		ServerPayloads.ContractPage contracts = ClientState.contracts();

		if (contracts != null) {
			page = contracts.page();

			for (int i = 0; i < contracts.entries().size(); i++) {
				ServerPayloads.ContractEntry entry = contracts.entries().get(i);
				String action = confirming == entry.id() ? "confirm" : entry.own() ? "cancel" : "deliver";
				button(text(action), 256, rowY(i), 56, () -> act(entry));
			}

			button(Component.literal("<"), PADDING, FOOTER_Y, 16, () -> reload(page - 1)).active = page > 0;
			button(Component.literal(">"), PADDING + 74, FOOTER_Y, 16, () -> reload(page + 1)).active = page + 1 < contracts.pageCount();
		}

		button(text(onlyOwn ? "own_listings" : "all_listings"), 190, FOOTER_Y, 58, () -> {
			onlyOwn = !onlyOwn;
			reload(0);
		});
		button(text("back"), 252, FOOTER_Y, 60, () -> minecraft.gui.setScreen(new QuestsScreen()));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		publish.active = !wanted.isEmpty() && parse(count) > 0 && parse(reward) > 0;

		if (wanted.isEmpty()) {
			write(graphics, text("contract_help", fee(config, config.contracts().feePercent(), Effect.PERK_CONTRACT_FEE)), PADDING, CONTENT_TOP + 22, GRAY);
		} else {
			graphics.item(wanted, left + PADDING, top + CONTENT_TOP + 18);
			writeFitted(graphics, wanted.getHoverName().getString(), PADDING + 20, CONTENT_TOP + 22, 280, WHITE);
		}

		ServerPayloads.ContractPage contracts = ClientState.contracts();

		if (contracts == null) {
			write(graphics, text("loading"), PADDING, ROWS_TOP + 4, GRAY);
			return;
		}

		graphics.centeredText(font, text("page", contracts.page() + 1, contracts.pageCount()), left + PADDING + 45, top + FOOTER_Y + 4, GRAY);

		if (contracts.entries().isEmpty()) {
			write(graphics, text("no_contracts"), PADDING, ROWS_TOP + 6, GRAY);
		}

		for (int i = 0; i < contracts.entries().size(); i++) {
			ServerPayloads.ContractEntry entry = contracts.entries().get(i);
			ItemStack item = BuiltInRegistries.ITEM.getOptional(entry.item()).map(ItemStack::new).orElse(ItemStack.EMPTY);
			graphics.item(item, left + PADDING, top + rowY(i));
			writeFitted(graphics, entry.count() + "x " + item.getHoverName().getString(), PADDING + 20, rowY(i), 140, WHITE);
			writeFitted(graphics, text("listing_details", entry.author(), timeLeft(entry.secondsLeft())).getString(), PADDING + 20, rowY(i) + 9, 140, GRAY);
			writeRight(graphics, money(entry.reward()), 250, rowY(i) + 4, GOLD);
		}
	}

	private void publish() {
		ClientState.send(new ClientPayloads.ContractCreate(BuiltInRegistries.ITEM.getKey(wanted.getItem()), (int) parse(count), parse(reward)));
	}

	private void act(ServerPayloads.ContractEntry entry) {
		if (confirming != entry.id()) {
			confirming = entry.id();
		} else {
			confirming = 0;
			ClientState.send(entry.own() ? new ClientPayloads.ContractCancel(entry.id()) : new ClientPayloads.ContractFulfill(entry.id()));
		}

		rebuildWidgets();
	}

	private void reload(int newPage) {
		page = Math.max(0, newPage);
		confirming = 0;
		requestData();
		rebuildWidgets();
	}

	private static int rowY(int index) {
		return ROWS_TOP + index * ROW_HEIGHT;
	}
}
