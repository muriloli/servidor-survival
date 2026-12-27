package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.market.MarketSort;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class MarketScreen extends ModScreen {
	private static final int ROWS_TOP = CONTENT_TOP + 20;
	private static final int ROW_HEIGHT = 18;
	private static final int FOOTER_Y = PANEL_HEIGHT - 32;
	private static final int SEARCH_DELAY_TICKS = 6;

	private String search = "";
	private MarketSort sort = MarketSort.NEWEST;
	private boolean onlyOwn;
	private int page;
	private int searchDelay;
	private boolean nothingMatches;
	private long confirming;
	private EditBox searchBox;

	public MarketScreen() {
		super(Tab.MARKET);
	}

	@Override
	protected void requestData() {
		List<Identifier> items = search.isBlank() ? List.of() : ItemNames.search(search, ClientPayloads.MAX_SEARCH_ITEMS);
		nothingMatches = items.isEmpty() && !search.isBlank();

		if (!nothingMatches) {
			ClientState.send(new ClientPayloads.MarketSearch(items, onlyOwn, sort, page));
		}
	}

	@Override
	public void tick() {
		if (searchDelay > 0 && --searchDelay == 0) {
			reload(0);
		}
	}

	@Override
	public void showNotice(ServerPayloads.Notice notice) {
		super.showNotice(notice);
		requestData();
	}

	@Override
	public void dataChanged() {
		boolean typing = searchBox != null && searchBox.isFocused();
		super.dataChanged();

		if (typing) {
			setFocused(searchBox);
		}
	}

	@Override
	protected void build(GameConfig config) {
		searchBox = field(text("search"), PADDING, CONTENT_TOP, 122, 50, search, value -> {
			search = value;
			searchDelay = SEARCH_DELAY_TICKS;
		});
		button(text("sort." + sort.name().toLowerCase(Locale.ROOT)), 134, CONTENT_TOP, 76, () -> {
			sort = MarketSort.values()[(sort.ordinal() + 1) % MarketSort.values().length];
			reload(0);
		});
		button(text(onlyOwn ? "own_listings" : "all_listings"), 212, CONTENT_TOP, 50, () -> {
			onlyOwn = !onlyOwn;
			reload(0);
		});
		button(text("sell"), 264, CONTENT_TOP, 48, () -> minecraft.gui.setScreen(new SellScreen()));

		ServerPayloads.MarketPage market = ClientState.market();

		if (market == null) {
			return;
		}

		page = market.page();

		if (!nothingMatches) {
			for (int i = 0; i < market.entries().size(); i++) {
				addAction(market.entries().get(i), i);
			}
		}

		button(Component.literal("<"), PADDING, FOOTER_Y, 16, () -> reload(page - 1)).active = page > 0;
		button(Component.literal(">"), PADDING + 74, FOOTER_Y, 16, () -> reload(page + 1)).active = page + 1 < market.pageCount();
		button(text("mailbox", market.mailboxCount()), PANEL_WIDTH - PADDING - 110, FOOTER_Y, 110,
				() -> ClientState.request(ClientPayloads.Simple.CLAIM_MAILBOX)).active = market.mailboxCount() > 0;
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.MarketPage market = ClientState.market();

		if (market == null) {
			write(graphics, text("loading"), PADDING, ROWS_TOP + 4, GRAY);
			return;
		}

		graphics.centeredText(font, text("page", market.page() + 1, Math.max(1, market.pageCount())), left + PADDING + 45, top + FOOTER_Y + 4, GRAY);

		if (nothingMatches || market.entries().isEmpty()) {
			write(graphics, text("no_listings"), PADDING, ROWS_TOP + 6, GRAY);
			return;
		}

		for (int i = 0; i < market.entries().size(); i++) {
			drawEntry(graphics, market.entries().get(i), rowY(i), mouseX, mouseY);
		}
	}

	private void drawEntry(GuiGraphicsExtractor graphics, ServerPayloads.MarketEntry entry, int y, int mouseX, int mouseY) {
		drawItem(graphics, entry.item(), PADDING, y, mouseX, mouseY);
		writeFitted(graphics, entry.item().getHoverName().getString(), PADDING + 20, y, 118, WHITE);
		writeFitted(graphics, text("listing_details", entry.seller(), timeLeft(entry.secondsLeft())).getString(), PADDING + 20, y + 9, 118, GRAY);

		if (entry.wanted().isEmpty()) {
			writeRight(graphics, money(entry.price()), 250, y + 4, GOLD);
		} else {
			write(graphics, text("wants"), 180, y + 4, GRAY);
			drawItem(graphics, entry.wanted(), 232, y, mouseX, mouseY);
		}
	}

	private void drawItem(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int mouseX, int mouseY) {
		graphics.item(stack, left + x, top + y);
		graphics.itemDecorations(font, stack, left + x, top + y);

		if (mouseX >= left + x && mouseX < left + x + 16 && mouseY >= top + y && mouseY < top + y + 16) {
			graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY);
		}
	}

	private void addAction(ServerPayloads.MarketEntry entry, int row) {
		String action = entry.own() ? "cancel" : entry.wanted().isEmpty() ? "buy" : "trade";
		Button button = button(text(confirming == entry.id() ? "confirm" : action), 256, rowY(row), 56, () -> act(entry));
		ServerPayloads.Profile profile = ClientState.profile();
		button.active = entry.own() || !entry.wanted().isEmpty() || profile == null || profile.balance() >= entry.price();
	}

	private void act(ServerPayloads.MarketEntry entry) {
		if (confirming != entry.id()) {
			confirming = entry.id();
			rebuildWidgets();
			return;
		}

		confirming = 0;
		ClientState.send(entry.own() ? new ClientPayloads.MarketCancel(entry.id()) : new ClientPayloads.MarketBuy(entry.id()));
		rebuildWidgets();
	}

	private void reload(int newPage) {
		page = Math.max(0, newPage);
		confirming = 0;
		requestData();
		dataChanged();
	}

	private static Component timeLeft(long seconds) {
		return seconds >= 3600 ? text("hours", seconds / 3600) : text("minutes", Math.max(1, seconds / 60));
	}

	private static int rowY(int index) {
		return ROWS_TOP + index * ROW_HEIGHT;
	}
}
