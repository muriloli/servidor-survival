package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClassBooks;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ServerPayloads;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** Moldura comum: abas em cima, conteúdo no meio e o resultado do último pedido embaixo. */
public abstract class ModScreen extends Screen {
	protected static final int PANEL_WIDTH = 320;
	protected static final int PANEL_HEIGHT = 216;
	protected static final int PADDING = 8;
	protected static final int CONTENT_TOP = 28;
	protected static final int WHITE = 0xFFFFFFFF;
	protected static final int GRAY = 0xFFB0B0B0;
	protected static final int GOLD = 0xFFFFC94D;
	protected static final int GREEN = 0xFF7CE07C;
	protected static final int RED = 0xFFFF7B7B;

	private static final int NOTICE_MILLIS = 6000;
	private static final int PANEL_COLOR = 0xE0181A20;
	private static final int PANEL_BORDER = 0xFF4A4F5C;

	protected enum Tab {
		PROFILE(ProfileScreen::new),
		STATUS(StatusScreen::new),
		SKILLS(SkillsScreen::new),
		CLASS(ClassScreen::new),
		MARKET(MarketScreen::new),
		QUESTS(QuestsScreen::new),
		CLAN(ClanScreen::new);

		private final Supplier<ModScreen> factory;

		Tab(Supplier<ModScreen> factory) {
			this.factory = factory;
		}
	}

	protected int left;
	protected int top;

	private final Tab tab;
	private ServerPayloads.@Nullable Notice notice;
	private long noticeUntil;

	protected ModScreen(Tab tab) {
		super(name(tab));
		this.tab = tab;
	}

	@Override
	public void added() {
		requestData();
	}

	/** Pede ao servidor o que a tela mostra. */
	protected abstract void requestData();

	/** Monta os botões. Só é chamado depois que a configuração chegou. */
	protected abstract void build(GameConfig config);

	protected abstract void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY);

	protected int panelHeight() {
		return PANEL_HEIGHT;
	}

	public void dataChanged() {
		rebuildWidgets();
	}

	public void showNotice(ServerPayloads.Notice notice) {
		this.notice = notice;
		noticeUntil = Util.getMillis() + NOTICE_MILLIS;
	}

	@Override
	protected void init() {
		left = (width - PANEL_WIDTH) / 2;
		top = Math.max(0, (height - panelHeight()) / 2);
		addTabs();
		GameConfig config = ClientState.config();

		if (config != null) {
			build(config);
		}
	}

	/** Livro da classe desta aba, quando a tela é a árvore de um livro. */
	protected ClassBooks.@Nullable ClassBook classTab() {
		return null;
	}

	private record TabButton(Component name, boolean current, Runnable open) {
	}

	/** O espaço que sobra é dividido por igual, para o nome mais longo caber. */
	private void addTabs() {
		List<TabButton> tabs = new ArrayList<>();

		for (Tab other : Tab.values()) {
			tabs.add(new TabButton(name(other), other == tab && classTab() == null, () -> minecraft.gui.setScreen(other.factory.get())));
		}

		ClassBooks.equipped(minecraft.player).ifPresent(book -> tabs.add(
				new TabButton(text("tab." + book.key()), book.equals(classTab()), () -> minecraft.gui.setScreen(new SkillsScreen(book)))));

		int namesWidth = tabs.stream().mapToInt(entry -> font.width(entry.name())).sum();
		int margin = (PANEL_WIDTH - 2 * PADDING - namesWidth) / tabs.size();
		int x = PADDING;

		for (TabButton entry : tabs) {
			int tabWidth = font.width(entry.name()) + margin;
			button(entry.name(), x, 6, tabWidth - 1, entry.open()).active = !entry.current();
			x += tabWidth;
		}
	}

	private static Component name(Tab tab) {
		return text("tab." + tab.name().toLowerCase(Locale.ROOT));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		extractTransparentBackground(graphics);
		graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, PANEL_COLOR);
		graphics.outline(left, top, PANEL_WIDTH, PANEL_HEIGHT, PANEL_BORDER);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		GameConfig config = ClientState.config();

		if (config == null) {
			graphics.centeredText(font, text("loading"), left + PANEL_WIDTH / 2, top + PANEL_HEIGHT / 2, GRAY);
			return;
		}

		draw(graphics, config, mouseX, mouseY);

		if (noticeVisible()) {
			graphics.centeredText(font, notice.message(), left + PANEL_WIDTH / 2, top + panelHeight() - 12, notice.success() ? GREEN : RED);
		}
	}

	protected boolean noticeVisible() {
		return notice != null && Util.getMillis() < noticeUntil;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Posições de botões, campos e textos são relativas ao painel. */
	protected Button button(Component label, int x, int y, int buttonWidth, Runnable action) {
		return addRenderableWidget(Button.builder(label, pressed -> action.run()).bounds(left + x, top + y, buttonWidth, 16).build());
	}

	protected Button button(Component label, int x, int y, int buttonWidth, Component tooltip, Runnable action) {
		Button button = button(label, x, y, buttonWidth, action);
		button.setTooltip(Tooltip.create(tooltip));
		return button;
	}

	protected EditBox field(Component hint, int x, int y, int fieldWidth, int maxLength, String value, Consumer<String> onChange) {
		EditBox box = new EditBox(font, left + x, top + y, fieldWidth, 16, hint);
		box.setMaxLength(maxLength);
		box.setHint(hint);
		box.setValue(value);
		box.setResponder(onChange);
		return addRenderableWidget(box);
	}

	protected void write(GuiGraphicsExtractor graphics, Component text, int x, int y, int color) {
		graphics.text(font, text, left + x, top + y, color);
	}

	protected void writeRight(GuiGraphicsExtractor graphics, Component text, int right, int y, int color) {
		graphics.text(font, text, left + right - font.width(text), top + y, color);
	}

	/** Corta com reticências o que não cabe na largura. */
	protected void writeFitted(GuiGraphicsExtractor graphics, String text, int x, int y, int maxWidth, int color) {
		String shown = font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
		graphics.text(font, shown, left + x, top + y, color);
	}

	protected void bar(GuiGraphicsExtractor graphics, int x, int y, int barWidth, double fraction, int color) {
		graphics.fill(left + x, top + y, left + x + barWidth, top + y + 6, 0xFF30343E);
		graphics.fill(left + x, top + y, left + x + (int) (barWidth * Math.clamp(fraction, 0, 1)), top + y + 6, color);
	}

	protected static Component text(String key, Object... arguments) {
		return Component.translatable("servidorsurvival.screen." + key, arguments);
	}

	protected static Component money(long amount) {
		return text("money", number(amount));
	}

	/** Taxa que o jogador paga, já com os descontos das habilidades e da classe. */
	protected static String fee(GameConfig config, int percent, String perk) {
		ServerPayloads.Profile profile = ClientState.profile();
		double discount = profile == null ? 0 : config.perk(profile.classId(), profile.skills(), perk);
		return BigDecimal.valueOf(Math.max(0, percent - discount)).stripTrailingZeros().toPlainString().replace('.', ',');
	}

	protected static Component timeLeft(long seconds) {
		return seconds >= 3600 ? text("hours", seconds / 3600) : text("minutes", Math.max(1, seconds / 60));
	}

	protected static String number(long amount) {
		return String.format(Locale.of("pt", "BR"), "%,d", amount);
	}

	/** 0 se não for um número positivo; o servidor confere de novo. */
	protected static long parse(String value) {
		try {
			return Math.max(0, Long.parseLong(value.strip().replace(".", "")));
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
