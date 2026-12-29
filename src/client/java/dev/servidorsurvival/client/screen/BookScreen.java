package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.ServidorSurvivalClient;
import dev.servidorsurvival.client.book.BookArt;
import dev.servidorsurvival.client.book.BookLook;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.OpenBook;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.PageFlip;
import dev.servidorsurvival.client.book.PaintedTexture;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Uma dupla de páginas do livro. A arte é pintada uma vez, quando os dados mudam, e os textos, itens e botões são os do jogo.
 * As posições usadas pelas páginas contam a partir do canto da página da esquerda.
 */
public abstract class BookScreen extends ModScreen {
	/** Onde começa o texto da página da esquerda, o da direita e a primeira linha das duas. */
	protected static final int LEFT = 19;
	protected static final int RIGHT = BookArt.PAGE_WIDTH + 13;
	protected static final int TOP = 11;
	protected static final int COLUMN = 150;

	private static final int NEEDED_WIDTH = 427;
	private static final int NEEDED_HEIGHT = 240;
	private static final int RIBBON_CLICK_WIDTH = 27;
	private static final int RIBBON_CLICK_HEIGHT = 21;
	private static final int VEIL_COLOR = 0x0D0A08;
	private static final float VEIL_ALPHA = 0.66f;
	private static final int TOOLTIP_WIDTH = 170;
	private static final String[] PAGE_NUMBERS = {"i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii", "xiii", "xiv", "xv", "xvi", "xvii", "xviii", "xix", "xx"};

	private static final Map<Class<?>, PaintedTexture> PAGES = new HashMap<>();
	private static Chapter lastChapter = Chapter.PROFILE;

	protected int left;
	protected int top;

	private final Chapter chapter;
	private final List<PageArea> ribbons = new ArrayList<>();
	private final List<Component> tip = new ArrayList<>();
	private ItemStack itemTip = ItemStack.EMPTY;
	private @Nullable PageFlip flip;
	private float scale = 1;

	protected BookScreen(Chapter chapter) {
		super(chapter.title());
		this.chapter = chapter;
	}

	/** Abre no capítulo em que o jogador estava da última vez. */
	public static void openBook(Minecraft client) {
		open(client, ClosingBook.takeBack().orElseGet(lastChapter::open));
	}

	public static void openMap(Minecraft client) {
		open(client, ClosingBook.takeBack().filter(MapScreen.class::isInstance).orElseGet(Chapter.MAP::open));
	}

	private static void open(Minecraft client, BookScreen screen) {
		client.gui.setScreen(screen);

		if (screen.flip == null) {
			screen.play(screen.openingFlip(screen.pagesBetween(PageFlip.CLOSED, screen.chapter.ordinal())));
		}

		playPageSound(0.8f);
	}

	/** Pinta os títulos, molduras e desenhos da página sobre o papel. Só é chamado depois que a configuração chegou. */
	protected abstract void paint(Painting page, GameConfig config);

	/* ---- Montagem ---- */

	/** O mapa tem a própria tecla, então a do livro volta ao capítulo de antes dele. */
	@Override
	public void added() {
		if (chapter != Chapter.MAP) {
			lastChapter = chapter;
		}

		super.added();
	}

	@Override
	protected void init() {
		scale = Math.min(1, Math.min(width / (float) NEEDED_WIDTH, height / (float) NEEDED_HEIGHT));
		left = Math.round(width / scale - BookArt.BOOK_WIDTH) / 2 + BookArt.SPREAD_X;
		top = Math.round(height / scale - BookArt.BOOK_HEIGHT) / 2 + BookArt.SPREAD_Y;
		super.init();
		addRibbons();
		paintPage();

		if (flip != null) {
			flip.reprint(this::print);
		}
	}

	/** Quem abre com a tecla estaria com um campo de texto já em foco, e a mesma tecla não fecharia o livro. */
	@Override
	protected void setInitialFocus() {
	}

	@Override
	public void resize(int width, int height) {
		stopFlip();
		super.resize(width, height);
	}

	@Override
	public void removed() {
		stopFlip();
	}

	private void addRibbons() {
		ribbons.clear();

		for (Chapter other : Chapter.values()) {
			int x = ribbonSide(other) < 0 ? bookX() - RIBBON_CLICK_WIDTH + 1 : bookX() + BookArt.BOOK_WIDTH - 1;
			ribbons.add(addWidget(PageArea.plain(x, bookY() + OpenBook.ribbonTop(other.ordinal()), RIBBON_CLICK_WIDTH, RIBBON_CLICK_HEIGHT, other.title(),
					() -> turnTo(other))));
		}
	}

	private void paintPage() {
		Painting page = BookArt.blankSpread();
		GameConfig config = ClientState.config();

		if (config != null) {
			paint(page, config);
		}

		PAGES.computeIfAbsent(getClass(), type -> new PaintedTexture("page/" + type.getSimpleName().toLowerCase(Locale.ROOT), BookArt.SPREAD_WIDTH, BookArt.PAGE_HEIGHT))
				.show(page);
	}

	private int bookX() {
		return left - BookArt.SPREAD_X;
	}

	private int bookY() {
		return top - BookArt.SPREAD_Y;
	}

	/** As fitas dos capítulos já passados ficam do lado esquerdo, como em um livro de verdade. */
	private int ribbonSide(Chapter other) {
		return other.ordinal() < chapter.ordinal() ? -1 : 1;
	}

	/* ---- Folhas passando ---- */

	protected void turnTo(Chapter other) {
		if (other != chapter) {
			turnTo(other.open(), other.ordinal() > chapter.ordinal());
		}
	}

	/** Vai para outra página. {@code forward} só importa entre páginas do mesmo capítulo. */
	protected void turnTo(BookScreen next, boolean forward) {
		int from = chapter.ordinal();
		int to = next.chapter.ordinal();
		List<@Nullable Consumer<GuiGraphicsExtractor>> pages = new ArrayList<>();
		pages.add(this::print);
		pages.addAll(pagesBetween(from, to));
		pages.add(next::print);
		minecraft.gui.setScreen(next);
		next.play(new PageFlip(book(), from, to, forward, pages, scale));
		playPageSound(1);
	}

	private PageFlip openingFlip(List<@Nullable Consumer<GuiGraphicsExtractor>> pagesBefore) {
		List<@Nullable Consumer<GuiGraphicsExtractor>> pages = new ArrayList<>();
		pages.add(null);
		pages.addAll(pagesBefore);
		pages.add(this::print);
		return new PageFlip(book(), PageFlip.CLOSED, chapter.ordinal(), true, pages, scale);
	}

	/** Páginas do caminho, montadas com o que o cliente já sabe e só para aparecer de relance. */
	private List<@Nullable Consumer<GuiGraphicsExtractor>> pagesBetween(int from, int to) {
		int direction = Integer.signum(to - from);
		return IntStream.range(1, Math.abs(to - from)).mapToObj(i -> Chapter.values()[from + direction * i].open()).<@Nullable Consumer<GuiGraphicsExtractor>>map(page -> {
			page.width = width;
			page.height = height;
			page.init();
			return page::print;
		}).toList();
	}

	private PageFlip.Book book() {
		return new PageFlip.Book(look(), minecraft.player.getGameProfile().name(), classIcon(), Chapter.icons());
	}

	void play(PageFlip flip) {
		stopFlip();
		this.flip = flip;
	}

	private void stopFlip() {
		if (flip != null) {
			flip.close();
			flip = null;
		}
	}

	private static void playPageSound(float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, pitch));
	}

	/** Fechar é rápido demais para ler as páginas do caminho, então elas vão só escritas. */
	@Override
	public void onClose() {
		boolean stillOpening = flip != null && flip.isOpening();
		PageFlip closing = stillOpening ? flip : openingFlip(Collections.nCopies(chapter.ordinal(), null)).fromTheEnd();
		flip = stillOpening ? null : flip;
		super.onClose();
		ClosingBook.start(this, closing);
		playPageSound(0.7f);
	}

	/* ---- Desenho ---- */

	/** As duas páginas sozinhas, a partir do canto da imagem. */
	private void print(GuiGraphicsExtractor graphics) {
		graphics.pose().scale(scale);
		graphics.pose().translate(-left, -top);
		drawPages(graphics, Integer.MIN_VALUE / 2, Integer.MIN_VALUE / 2, 0);
	}

	private void drawPages(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		PAGES.get(getClass()).draw(graphics, left, top);
		writeCentered(graphics, Component.literal(PAGE_NUMBERS[chapter.ordinal() * 2]), 9, BookArt.PAGE_HEIGHT - 11, Ink.SOFT);
		writeCentered(graphics, Component.literal(PAGE_NUMBERS[chapter.ordinal() * 2 + 1]), BookArt.SPREAD_WIDTH - 9, BookArt.PAGE_HEIGHT - 11, Ink.SOFT);
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).forEach(field -> drawFieldLine(graphics, field));
		GameConfig config = ClientState.config();

		if (config == null) {
			write(graphics, text("loading"), LEFT, TOP + 27, Ink.SEPIA);
		} else {
			draw(graphics, config, mouseX - left, mouseY - top);
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (flip != null && flip.finished()) {
			stopFlip();
		}

		if (flip != null) {
			drawFlip(graphics, flip);
			return;
		}

		drawVeil(graphics, 1);
		graphics.pose().pushMatrix();
		graphics.pose().scale(scale);
		List<ItemStack> icons = Chapter.icons();

		for (Chapter other : Chapter.values()) {
			PageArea ribbon = ribbons.get(other.ordinal());
			boolean hovered = ribbon.isMouseOver(mouseX / scale, mouseY / scale) || BookButton.isPicked(ribbon);
			OpenBook.Pull pull = other == chapter ? OpenBook.Pull.CURRENT : hovered ? OpenBook.Pull.HOVERED : OpenBook.Pull.REST;
			OpenBook.drawRibbon(graphics, bookX(), bookY(), other.ordinal(), ribbonSide(other), pull, icons.get(other.ordinal()));
		}

		OpenBook.drawBody(graphics, bookX(), bookY(), look(), chapter.ordinal());
		graphics.pose().popMatrix();
	}

	void drawFlip(GuiGraphicsExtractor graphics, PageFlip flip) {
		drawVeil(graphics, flip.openness());
		graphics.pose().pushMatrix();
		graphics.pose().scale(scale);
		flip.draw(graphics, bookX(), bookY());
		graphics.pose().popMatrix();
	}

	private void drawVeil(GuiGraphicsExtractor graphics, float strength) {
		graphics.fill(0, 0, width, height, ARGB.color(VEIL_ALPHA * strength, VEIL_COLOR));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (flip != null) {
			return;
		}

		tip.clear();
		itemTip = ItemStack.EMPTY;
		graphics.pose().pushMatrix();
		graphics.pose().scale(scale);
		drawPages(graphics, (int) (mouseX / scale), (int) (mouseY / scale), delta);
		drawNotice(graphics);
		graphics.pose().popMatrix();
		ribbons.stream().filter(ribbon -> ribbon.isMouseOver(mouseX / scale, mouseY / scale)).findFirst().ifPresent(ribbon -> tip.add(ribbon.getMessage()));

		if (!itemTip.isEmpty()) {
			graphics.setTooltipForNextFrame(font, itemTip, mouseX, mouseY);
		} else if (!tip.isEmpty()) {
			graphics.setTooltipForNextFrame(font, tip.stream().flatMap(line -> font.split(line, TOOLTIP_WIDTH).stream()).toList(), mouseX, mouseY);
		}
	}

	private void drawNotice(GuiGraphicsExtractor graphics) {
		ServerPayloads.Notice notice = visibleNotice();

		if (notice == null) {
			return;
		}

		int noticeWidth = font.width(notice.message()) + 16;
		int x = left + BookArt.PAGE_WIDTH - noticeWidth / 2;
		int y = top + BookArt.PAGE_HEIGHT - 4;
		graphics.fill(x - 1, y - 1, x + noticeWidth + 1, y + 16, Ink.BLACK);
		graphics.fill(x, y, x + noticeWidth, y + 15, Ink.parchment(6));
		graphics.text(font, notice.message(), x + 8, y + 4, notice.success() ? Ink.GREEN : Ink.RED, false);
	}

	/** Linha para escrever. A dica some quando o jogador começa a digitar. */
	private void drawFieldLine(GuiGraphicsExtractor graphics, EditBox field) {
		int lineY = field.getBottom();
		graphics.fill(field.getX() - 1, lineY, field.getRight(), lineY + 1, Ink.SEPIA);

		if (field.isFocused()) {
			graphics.fill(field.getX() - 1, lineY - 1, field.getRight(), lineY, Ink.RED);
		} else if (field.getValue().isEmpty() && showsFieldHints()) {
			graphics.text(font, fitted(field.getMessage().getString(), field.getWidth()), field.getX(), field.getY(), 0xFF8A6C42, false);
		}
	}

	/* ---- Mouse e teclado ---- */

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		MouseButtonEvent onBook = onBook(event);

		if (flip == null) {
			boolean clicked = super.mouseClicked(onBook, doubleClick);

			if (!clicked) {
				clearFocus();
			}

			return clicked;
		}

		stopFlip();
		return ribbons.stream().anyMatch(ribbon -> ribbon.mouseClicked(onBook, doubleClick));
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		return super.mouseReleased(onBook(event));
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double movedX, double movedY) {
		return super.mouseDragged(onBook(event), movedX / scale, movedY / scale);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrolledX, double scrolledY) {
		return flip == null && super.mouseScrolled(mouseX / scale, mouseY / scale, scrolledX, scrolledY);
	}

	private MouseButtonEvent onBook(MouseButtonEvent event) {
		return new MouseButtonEvent(event.x() / scale, event.y() / scale, event.buttonInfo());
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (getFocused() instanceof EditBox) {
			return super.keyPressed(event);
		}

		if (ServidorSurvivalClient.openKey().matches(event)) {
			onClose();
			return true;
		}

		if (ServidorSurvivalClient.mapKey().matches(event)) {
			if (chapter == Chapter.MAP) {
				onClose();
			} else {
				turnTo(Chapter.MAP);
			}

			return true;
		}

		int direction = event.key() == GLFW.GLFW_KEY_RIGHT ? 1 : event.key() == GLFW.GLFW_KEY_LEFT ? -1 : 0;
		int next = chapter.ordinal() + direction;

		if (direction != 0 && next >= 0 && next < Chapter.values().length) {
			turnTo(Chapter.values()[next]);
			return true;
		}

		if (flip != null && !event.isEscape()) {
			stopFlip();
			return true;
		}

		return super.keyPressed(event);
	}

	/* ---- Peças para as páginas ---- */

	protected Button button(Component label, int x, int y, int buttonWidth, Runnable action) {
		return addRenderableWidget(new BookButton(left + x, top + y, buttonWidth, label, action));
	}

	protected PageArea row(Component label, int x, int y, int height, boolean selected, Runnable action) {
		return addRenderableWidget(PageArea.row(left + x - 3, top + y, COLUMN + 6, height, label, selected, action));
	}

	protected PageArea area(Component label, int x, int y, int areaWidth, int areaHeight, Runnable action) {
		return addRenderableWidget(PageArea.plain(left + x, top + y, areaWidth, areaHeight, label, action));
	}

	protected EditBox field(Component hint, int x, int y, int fieldWidth, int maxLength, String value, Consumer<String> onChange) {
		EditBox box = new EditBox(font, left + x + 1, top + y + 2, fieldWidth - 1, 10, hint);
		box.setBordered(false);
		box.setTextColor(Ink.BLACK);
		box.setTextShadow(false);
		box.setMaxLength(maxLength);
		box.setValue(value);
		box.setResponder(onChange);
		return addRenderableWidget(box);
	}

	/** Falso quando a página já escreve o nome de cada campo em cima dele. */
	protected boolean showsFieldHints() {
		return true;
	}

	/** Setas de página com o número no meio. */
	protected void pager(int x, int y, int page, int pageCount, Runnable previous, Runnable next) {
		button(Component.literal("<"), x, y, 14, previous).active = page > 0;
		button(Component.literal(">"), x + 56, y, 14, next).active = page + 1 < pageCount;
	}

	protected void writePager(GuiGraphicsExtractor graphics, int x, int y, int page, int pageCount) {
		writeCentered(graphics, text("page", page + 1, Math.max(1, pageCount)), x + 35, y + 3, Ink.SOFT);
	}

	protected void write(GuiGraphicsExtractor graphics, Component text, int x, int y, int color) {
		graphics.text(font, text, left + x, top + y, color, false);
	}

	protected void writeRight(GuiGraphicsExtractor graphics, Component text, int right, int y, int color) {
		write(graphics, text, right - font.width(text) + 1, y, color);
	}

	protected void writeCentered(GuiGraphicsExtractor graphics, Component text, int center, int y, int color) {
		write(graphics, text, center - font.width(text) / 2, y, color);
	}

	protected void writeFitted(GuiGraphicsExtractor graphics, String text, int x, int y, int maxWidth, int color) {
		graphics.text(font, fitted(text, maxWidth), left + x, top + y, color, false);
	}

	private String fitted(String text, int maxWidth) {
		return font.width(text) <= maxWidth ? text : font.plainSubstrByWidth(text, maxWidth - font.width("...")).strip() + "...";
	}

	/** Quebra em linhas e devolve onde a próxima começa. */
	protected int writeParagraph(GuiGraphicsExtractor graphics, Component text, int x, int y, int maxWidth, int color) {
		int lineY = y;

		for (FormattedCharSequence line : font.split(text, maxWidth)) {
			graphics.text(font, line, left + x, top + lineY, color, false);
			lineY += 10;
		}

		return lineY;
	}

	protected void writeLine(GuiGraphicsExtractor graphics, Component label, Component value, int x, int y, int color) {
		write(graphics, label, x, y, Ink.SEPIA);
		writeRight(graphics, value, x + COLUMN, y, color);
	}

	protected void writePrice(GuiGraphicsExtractor graphics, long amount, int right, int y) {
		String price = number(amount);
		writeRight(graphics, Component.literal(price), right, y, Ink.BRONZE);
		OpenBook.drawCoin(graphics, left + right - font.width(price) - 8, top + y);
	}

	protected void drawItem(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, float itemScale, int mouseX, int mouseY) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(left + x, top + y);
		graphics.pose().scale(itemScale);
		graphics.item(stack, 0, 0);

		if (itemScale == 1) {
			graphics.itemDecorations(font, stack, 0, 0);
		}

		graphics.pose().popMatrix();

		if (isOver(x, y, (int) (16 * itemScale), (int) (16 * itemScale), mouseX, mouseY)) {
			itemTip = stack;
		}
	}

	protected static boolean isOver(int x, int y, int areaWidth, int areaHeight, int mouseX, int mouseY) {
		return mouseX >= x && mouseX < x + areaWidth && mouseY >= y && mouseY < y + areaHeight;
	}

	protected void showTip(List<Component> lines) {
		tip.addAll(lines);
	}

	protected static void paintHeading(Painting page, Component title, int x) {
		PageArt.title(page, title.getString(), x, TOP);
		PageArt.rule(page, x, TOP + 19, COLUMN);
	}

	protected static ItemStack stack(String item) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.parse(item)).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}

	protected static BookLook look() {
		ServerPayloads.Profile profile = ClientState.profile();
		return BookLook.of(profile == null ? "" : profile.classId());
	}

	/** Quem ainda não tem classe leva um livro comum na capa. */
	private static ItemStack classIcon() {
		GameConfig config = ClientState.config();
		ServerPayloads.Profile profile = ClientState.profile();
		return config == null || profile == null ? stack("minecraft:book")
				: config.classById(profile.classId()).map(ClassDefinition::icon).map(BookScreen::stack).orElseGet(() -> stack("minecraft:book"));
	}
}
