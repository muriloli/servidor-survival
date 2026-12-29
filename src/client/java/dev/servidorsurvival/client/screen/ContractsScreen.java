package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/** Pedidos de itens entre jogadores, com o pagamento retido pelo servidor. */
public final class ContractsScreen extends ListingPage {
	private static final int ROWS_TOP = TOP + 26;
	private static final int REWARD_Y = TOP + 86;
	private static final int ACTION_Y = TOP + 97;
	private static final int FORM_TOP = TOP + 122;

	private String itemName = "";
	private String count = "";
	private String reward = "";
	private ItemStack wanted = ItemStack.EMPTY;
	private boolean onlyOwn;
	private int page;
	private Button publish;

	public ContractsScreen() {
		super(Chapter.QUESTS);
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

	private static List<ServerPayloads.ContractEntry> entries() {
		ServerPayloads.ContractPage contracts = ClientState.contracts();
		return contracts == null ? List.of() : contracts.entries();
	}

	private Optional<ServerPayloads.ContractEntry> opened() {
		return entries().stream().filter(entry -> isSelected(entry.id())).findFirst().or(() -> entries().stream().findFirst());
	}

	@Override
	protected void build(GameConfig config) {
		field(text("wanted_item"), RIGHT, FORM_TOP + 11, COLUMN, 50, itemName, value -> {
			itemName = value;
			wanted = ItemNames.best(value).map(ItemStack::new).orElse(ItemStack.EMPTY);
		});
		field(text("count"), RIGHT, FORM_TOP + 26, 62, 4, count, value -> count = value);
		field(text("reward"), RIGHT + 70, FORM_TOP + 26, 80, 13, reward, value -> reward = value);
		publish = button(text("contract_publish"), RIGHT, TOP + 179, 88, this::publish);
		button(text("back"), RIGHT + 92, TOP + 179, 48, () -> turnTo(new QuestsScreen(), false));
		ServerPayloads.ContractPage contracts = ClientState.contracts();

		if (contracts == null) {
			return;
		}

		page = contracts.page();
		Optional<ServerPayloads.ContractEntry> opened = opened();
		List<ServerPayloads.ContractEntry> entries = entries();

		for (int i = 0; i < entries.size(); i++) {
			ServerPayloads.ContractEntry entry = entries.get(i);
			row(item(entry).getHoverName(), LEFT, rowY(i), ROW_HEIGHT - 1, opened.filter(entry::equals).isPresent(), () -> select(entry.id()));
		}

		pager(LEFT, PAGER_Y, page, contracts.pageCount(), () -> reload(page - 1), () -> reload(page + 1));
		button(text(onlyOwn ? "own_listings" : "all_listings"), LEFT + COLUMN - 50, PAGER_Y, 50, () -> {
			onlyOwn = !onlyOwn;
			reload(0);
		});
		opened.ifPresent(entry -> button(text(confirming == entry.id() ? "confirm" : entry.own() ? "cancel" : "deliver"), RIGHT, ACTION_Y, COLUMN, () -> act(entry)));
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, text("contracts"), LEFT);
		paintHeading(page, text("contract"), RIGHT);
		PageArt.rule(page, RIGHT, FORM_TOP - 5, COLUMN);

		for (int i = 0; i < entries().size(); i++) {
			paintRowLine(page, rowY(i));
		}

		if (opened().isPresent()) {
			paintFrame(page);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		publish.active = !wanted.isEmpty() && parse(count) > 0 && parse(reward) > 0;
		write(graphics, text("contract_new"), RIGHT, FORM_TOP, Ink.RED);

		if (wanted.isEmpty()) {
			writeParagraph(graphics, text("contract_help", fee(config, config.contracts().feePercent(), Effect.PERK_CONTRACT_FEE)), RIGHT, FORM_TOP + 43, COLUMN, Ink.SEPIA);
		} else {
			drawItem(graphics, wanted, RIGHT, FORM_TOP + 40, 1, mouseX, mouseY);
			writeFitted(graphics, wanted.getHoverName().getString(), RIGHT + 22, FORM_TOP + 44, COLUMN - 22, Ink.BLACK);
		}

		ServerPayloads.ContractPage contracts = ClientState.contracts();

		if (contracts == null) {
			write(graphics, text("loading"), LEFT, ROWS_TOP + 4, Ink.SEPIA);
			return;
		}

		writePager(graphics, LEFT, PAGER_Y, contracts.page(), contracts.pageCount());

		if (contracts.entries().isEmpty()) {
			write(graphics, text("no_contracts"), LEFT, ROWS_TOP + 4, Ink.SEPIA);
			writeParagraph(graphics, text("contract_none"), RIGHT, TOP + 28, COLUMN, Ink.SEPIA);
		}

		for (int i = 0; i < contracts.entries().size(); i++) {
			ServerPayloads.ContractEntry entry = contracts.entries().get(i);
			int y = rowY(i);
			String name = text("item_count", entry.count(), item(entry).getHoverName()).getString();
			drawRow(graphics, item(entry), name, text("listing_details", entry.author(), timeLeft(entry.secondsLeft())), y,
					COLUMN - 36 - font.width(number(entry.reward())), mouseX, mouseY);
			writePrice(graphics, entry.reward(), LEFT + COLUMN, y + 5);
		}

		opened().ifPresent(entry -> {
			drawFramed(graphics, item(entry), entry.count(), entry.author(), entry.secondsLeft(), mouseX, mouseY);
			write(graphics, text("reward"), RIGHT, REWARD_Y, Ink.SEPIA);
			writePrice(graphics, entry.reward(), RIGHT + COLUMN, REWARD_Y);
		});
	}

	private static ItemStack item(ServerPayloads.ContractEntry entry) {
		return stack(entry.item().toString());
	}

	private void publish() {
		ClientState.send(new ClientPayloads.ContractCreate(BuiltInRegistries.ITEM.getKey(wanted.getItem()), (int) parse(count), parse(reward)));
	}

	private void act(ServerPayloads.ContractEntry entry) {
		if (confirm(entry.id())) {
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
