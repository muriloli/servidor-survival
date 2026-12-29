package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.market.MarketSort;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class MarketScreen extends ListingPage {
	private static final int ROWS_TOP = TOP + 42;
	private static final int PRICE_Y = TOP + 92;
	private static final int ACTION_Y = TOP + 105;
	private static final int SEARCH_DELAY_TICKS = 6;

	private String search = "";
	private MarketSort sort = MarketSort.NEWEST;
	private boolean onlyOwn;
	private int page;
	private int searchDelay;
	private boolean nothingMatches;
	private EditBox searchBox;

	public MarketScreen() {
		super(Chapter.MARKET);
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

	private List<ServerPayloads.MarketEntry> entries() {
		ServerPayloads.MarketPage market = ClientState.market();
		return market == null || nothingMatches ? List.of() : market.entries();
	}

	/** O anúncio aberto à direita. Se ele saiu da lista, abre o primeiro. */
	private Optional<ServerPayloads.MarketEntry> opened() {
		List<ServerPayloads.MarketEntry> entries = entries();
		return entries.stream().filter(entry -> isSelected(entry.id())).findFirst().or(() -> entries.stream().findFirst());
	}

	@Override
	protected void build(GameConfig config) {
		searchBox = field(text("search"), LEFT, TOP + 24, 76, 50, search, value -> {
			search = value;
			searchDelay = SEARCH_DELAY_TICKS;
		});
		button(text("sort." + sort.name().toLowerCase(Locale.ROOT)), LEFT + 80, TOP + 24, 70, () -> {
			sort = MarketSort.values()[(sort.ordinal() + 1) % MarketSort.values().length];
			reload(0);
		});
		button(text("sell"), RIGHT, TOP + 158, 72, () -> turnTo(new SellScreen(), true));
		ServerPayloads.MarketPage market = ClientState.market();

		if (market == null) {
			return;
		}

		page = market.page();
		Optional<ServerPayloads.MarketEntry> opened = opened();
		List<ServerPayloads.MarketEntry> entries = entries();

		for (int i = 0; i < entries.size(); i++) {
			ServerPayloads.MarketEntry entry = entries.get(i);
			row(entry.item().getHoverName(), LEFT, rowY(i), ROW_HEIGHT - 1, opened.filter(entry::equals).isPresent(), () -> select(entry.id()));
		}

		pager(LEFT, PAGER_Y, page, market.pageCount(), () -> reload(page - 1), () -> reload(page + 1));
		button(text(onlyOwn ? "own_listings" : "all_listings"), LEFT + COLUMN - 50, PAGER_Y, 50, () -> {
			onlyOwn = !onlyOwn;
			reload(0);
		});
		button(text("mailbox", market.mailboxCount()), RIGHT + 76, TOP + 158, 74,
				() -> ClientState.request(ClientPayloads.Simple.CLAIM_MAILBOX)).active = market.mailboxCount() > 0;
		opened.ifPresent(this::addAction);
	}

	private void addAction(ServerPayloads.MarketEntry entry) {
		ServerPayloads.Profile profile = ClientState.profile();
		boolean affordable = entry.own() || !entry.wanted().isEmpty() || profile == null || profile.balance() >= entry.price();
		String action = entry.own() ? "cancel" : entry.wanted().isEmpty() ? "buy" : "trade";
		button(text(!affordable ? "missing_coins" : confirming == entry.id() ? "confirm" : action), RIGHT, ACTION_Y, COLUMN, () -> act(entry)).active = affordable;
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		paintHeading(page, text("listing"), RIGHT);
		PageArt.rule(page, RIGHT, TOP + 131, COLUMN);

		for (int i = 0; i < entries().size(); i++) {
			paintRowLine(page, rowY(i));
		}

		if (opened().isPresent()) {
			paintFrame(page);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile != null) {
			write(graphics, text("your_coins"), RIGHT, TOP + 139, Ink.SEPIA);
			writePrice(graphics, profile.balance(), RIGHT + COLUMN, TOP + 139);
		}

		ServerPayloads.MarketPage market = ClientState.market();

		if (market == null) {
			write(graphics, text("loading"), LEFT, ROWS_TOP + 4, Ink.SEPIA);
			return;
		}

		writePager(graphics, LEFT, PAGER_Y, market.page(), market.pageCount());
		List<ServerPayloads.MarketEntry> entries = entries();

		if (entries.isEmpty()) {
			write(graphics, text("no_listings"), LEFT, ROWS_TOP + 6, Ink.SEPIA);
			writeParagraph(graphics, text("listing_none"), RIGHT, TOP + 28, COLUMN, Ink.SEPIA);
		}

		for (int i = 0; i < entries.size(); i++) {
			drawEntry(graphics, entries.get(i), rowY(i), mouseX, mouseY);
		}

		opened().ifPresent(entry -> drawOpened(graphics, entry, mouseX, mouseY));
	}

	private void drawEntry(GuiGraphicsExtractor graphics, ServerPayloads.MarketEntry entry, int y, int mouseX, int mouseY) {
		Component details = text("listing_details", entry.seller(), timeLeft(entry.secondsLeft()));
		int priceWidth = entry.wanted().isEmpty() ? font.width(number(entry.price())) + 12 : 20;
		drawRow(graphics, entry.item(), entry.item().getHoverName().getString(), details, y, COLUMN - 24 - priceWidth, mouseX, mouseY);

		if (entry.wanted().isEmpty()) {
			writePrice(graphics, entry.price(), LEFT + COLUMN, y + 5);
		} else {
			drawItem(graphics, entry.wanted(), LEFT + COLUMN - 17, y + 1, 1, mouseX, mouseY);
		}
	}

	private void drawOpened(GuiGraphicsExtractor graphics, ServerPayloads.MarketEntry entry, int mouseX, int mouseY) {
		drawFramed(graphics, entry.item(), entry.item().getCount(), entry.seller(), entry.secondsLeft(), mouseX, mouseY);

		if (entry.wanted().isEmpty()) {
			write(graphics, text("listing_price"), RIGHT, PRICE_Y, Ink.SEPIA);
			writePrice(graphics, entry.price(), RIGHT + COLUMN, PRICE_Y);
		} else {
			write(graphics, text("listing_wants"), RIGHT, PRICE_Y, Ink.SEPIA);
			int labelWidth = font.width(text("listing_wants")) + 4;
			String wanted = text("item_count", entry.wanted().getCount(), entry.wanted().getHoverName()).getString();
			int wantedWidth = Math.min(font.width(wanted), COLUMN - labelWidth);
			writeFitted(graphics, wanted, RIGHT + COLUMN - wantedWidth, PRICE_Y, COLUMN - labelWidth, Ink.BRONZE);
		}
	}

	private void act(ServerPayloads.MarketEntry entry) {
		if (confirm(entry.id())) {
			ClientState.send(entry.own() ? new ClientPayloads.MarketCancel(entry.id()) : new ClientPayloads.MarketBuy(entry.id()));
		}

		rebuildWidgets();
	}

	private void reload(int newPage) {
		page = Math.max(0, newPage);
		confirming = 0;
		requestData();
		dataChanged();
	}

	private static int rowY(int index) {
		return ROWS_TOP + index * ROW_HEIGHT;
	}
}
