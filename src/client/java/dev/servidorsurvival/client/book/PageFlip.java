package dev.servidorsurvival.client.book;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Folhas passando de um capítulo a outro. Quanto mais longe o capítulo, mais folhas, e as páginas do caminho aparecem de relance.
 * Ao abrir o livro, a capa gira primeiro. Fechar é a mesma passagem andando para trás.
 */
public final class PageFlip implements AutoCloseable {
	/** Antes do primeiro capítulo: o livro ainda está fechado. */
	public static final int CLOSED = -1;

	private static final int COVER_MILLIS = 520;
	private static final int SHEET_MILLIS = 340;
	private static final int FIRST_SHEET_MILLIS = 300;
	private static final int CLOSE_MILLIS = 420;
	private static final int FEWEST_SHEETS = 3;
	private static final int FEWEST_OPENING_SHEETS = 8;
	private static final int COLUMN_STEP = 4;
	private static final int COVER_COLUMNS = 24;
	private static final int FOLD = BookArt.COVER_WIDTH;
	/** Da borda da página até a borda da capa, onde a fita aparece. */
	private static final int RIBBON_START = 7;
	/** A folha que se levanta chega mais perto de quem olha e cresce esta parte da altura dela. */
	private static final float PERSPECTIVE = 0.045f;

	/** O dono do livro e o que está preso nele. */
	public record Book(BookLook look, String owner, ItemStack classIcon, List<ItemStack> ribbonIcons) {
	}

	private final Book book;
	private final int from;
	private final int to;
	private final int direction;
	private final int sheets;
	private final int gap;
	private final boolean opening;
	private final double duration;
	/** Dupla de páginas que cada folha mostra: a folha {@code i} tem a {@code i} na frente e a {@code i + 1} no verso. */
	private final Surface[] spreads;
	private final int[] ribbonOnSheet;
	private final Map<Integer, Integer> sheetOfRibbon = new HashMap<>();
	private final List<Print> prints = new ArrayList<>();
	private final Print target;
	private final Print ribbons;
	private final Print cover;
	private double startedAt;
	private double pace = 1;
	private long since = Util.getMillis();

	/**
	 * {@code pages} são as duplas de páginas do caminho, da que está aberta até a que vai abrir. As nulas viram folhas só escritas.
	 * Entre páginas do mesmo capítulo, {@code forward} diz para que lado a folha vira.
	 */
	public PageFlip(Book book, int from, int to, boolean forward, List<@Nullable Consumer<GuiGraphicsExtractor>> pages, float scale) {
		this.book = book;
		this.from = from;
		this.to = to;
		opening = from == CLOSED;
		direction = forward ? 1 : -1;
		int distance = pages.size() - 1;
		sheets = Math.max(1 + 2 * distance, opening ? FEWEST_OPENING_SHEETS : FEWEST_SHEETS);
		gap = Math.max(38, 66 - 2 * sheets);
		duration = firstSheet() + (sheets - 1) * gap + SHEET_MILLIS;

		spreads = new Surface[sheets + 1];
		Arrays.fill(spreads, OpenBook.written());

		for (int i = 0; i <= distance; i++) {
			if (pages.get(i) != null) {
				spreads[sheetAt(i, distance)] = print(BookArt.SPREAD_WIDTH, BookArt.PAGE_HEIGHT, scale, pages.get(i)).surface();
			}
		}

		target = prints.getLast();
		ribbons = print(2 * BookArt.RIBBON_LENGTH, OpenBook.RIBBONS * BookArt.RIBBON_HEIGHT, scale, graphics -> {
			graphics.pose().scale(scale);
			OpenBook.drawRibbonSheet(graphics, book.ribbonIcons());
		});
		cover = opening ? print(BookArt.COVER_WIDTH, BookArt.BOOK_HEIGHT, scale, graphics -> {
			graphics.pose().scale(scale);
			OpenBook.drawCover(graphics, book.look(), book.owner(), book.classIcon());
		}) : ribbons;

		ribbonOnSheet = new int[sheets];
		Arrays.fill(ribbonOnSheet, CLOSED);

		for (int i = 0; from != to && i <= distance; i++) {
			int ribbon = from + direction * i;

			if (ribbon != CLOSED && (direction > 0 ? i < distance : i > 0)) {
				int sheet = direction > 0 ? sheetAt(i, distance) : sheetAt(i, distance) - 1;
				ribbonOnSheet[sheet] = ribbon;
				sheetOfRibbon.put(ribbon, sheet);
			}
		}
	}

	/** Entre dois capítulos sobra uma folha escrita, e as folhas a mais ficam logo depois da primeira. */
	private int sheetAt(int page, int distance) {
		return page == 0 ? 0 : sheets - 2 * (distance - page);
	}

	private Print print(int width, int height, float scale, Consumer<GuiGraphicsExtractor> drawing) {
		Print print = new Print(width, height, scale);
		prints.add(print);
		PagePress.add(print, drawing);
		return print;
	}

	/** Imprime de novo a página de chegada, quando os dados dela mudam no meio do caminho. */
	public void reprint(Consumer<GuiGraphicsExtractor> page) {
		PagePress.cancel(target);
		PagePress.add(target, page);
	}

	/** Começa com o livro já aberto. */
	public PageFlip fromTheEnd() {
		startedAt = duration;
		return this;
	}

	/** Volta pelo mesmo caminho, a partir de onde está. */
	public void startClosing() {
		turnAround(-duration / CLOSE_MILLIS);
	}

	/** Desiste de fechar e volta a abrir de onde estava. */
	public void openAgain() {
		turnAround(1);
	}

	private void turnAround(double newPace) {
		startedAt = time();
		since = Util.getMillis();
		pace = newPace;
	}

	public boolean isOpening() {
		return opening;
	}

	public boolean finished() {
		return pace > 0 ? time() >= duration : time() <= 0;
	}

	/** 0 com o livro fechado e 1 com a capa assentada. */
	public float openness() {
		return opening ? (float) Math.min(1, time() / COVER_MILLIS) : 1;
	}

	private double time() {
		return Math.clamp(startedAt + (Util.getMillis() - since) * pace, 0, duration);
	}

	private int firstSheet() {
		return opening ? FIRST_SHEET_MILLIS : 0;
	}

	/** {@code x} e {@code y} são o canto da capa do livro aberto. */
	public void draw(GuiGraphicsExtractor graphics, int x, int y) {
		double time = time();
		double[] turned = IntStream.range(0, sheets).mapToDouble(sheet -> Math.clamp((time - firstSheet() - sheet * gap) / SHEET_MILLIS, 0, 1)).toArray();
		double open = Painting.smooth(openness());
		graphics.pose().pushMatrix();

		if (open < 1) {
			graphics.pose().translate((float) -(1 - open) * BookArt.BOOK_WIDTH / 4, 0);
			graphics.enableScissor(x + FOLD, y - BookArt.BODY_TOP, x + BookArt.BOOK_WIDTH + 40, y + BookArt.BODY_HEIGHT);
			drawStill(graphics, x, y, turned, true);
			graphics.disableScissor();
			drawCover(graphics, x, y, open);
		} else {
			drawStill(graphics, x, y, turned, false);
		}

		for (int sheet = sheets - 1; sheet >= 0; sheet--) {
			if (turned[sheet] > 0 && turned[sheet] < 0.5) {
				drawSheet(graphics, x, y, sheet, turned[sheet]);
			}
		}

		for (int sheet = 0; sheet < sheets; sheet++) {
			if (turned[sheet] >= 0.5 && turned[sheet] < 1) {
				drawSheet(graphics, x, y, sheet, turned[sheet]);
			}
		}

		graphics.pose().popMatrix();
	}

	private void drawStill(GuiGraphicsExtractor graphics, int x, int y, double[] turned, boolean onlyRight) {
		int lifted = (int) Arrays.stream(turned).filter(turn -> turn > 0).count();
		int landed = (int) Arrays.stream(turned).filter(turn -> turn == 1).count();

		for (int ribbon = 0; ribbon < book.ribbonIcons().size(); ribbon++) {
			int side = ribbonSide(ribbon, turned);

			if (side != 0) {
				OpenBook.drawRibbon(graphics, x, y, ribbon, side, OpenBook.Pull.REST, book.ribbonIcons().get(ribbon));
			}
		}

		OpenBook.drawBody(graphics, x, y, book.look(), Math.max(0, from + (to - from) * landed / sheets));

		if (!onlyRight) {
			drawPage(graphics, x, y, spreads[direction > 0 ? landed : lifted], -1);
		}

		drawPage(graphics, x, y, spreads[direction > 0 ? lifted : landed], 1);
	}

	/** -1 na esquerda, 1 na direita e 0 enquanto a fita está presa em uma folha no ar. */
	private int ribbonSide(int ribbon, double[] turned) {
		Integer sheet = sheetOfRibbon.get(ribbon);

		if (sheet == null) {
			return ribbon < Math.min(from, to) ? -1 : 1;
		}

		return turned[sheet] == 0 ? direction : turned[sheet] == 1 ? -direction : 0;
	}

	private static void drawPage(GuiGraphicsExtractor graphics, int x, int y, Surface spread, int side) {
		int left = x + BookArt.SPREAD_X + (side < 0 ? 0 : BookArt.PAGE_WIDTH);
		int source = side < 0 ? 0 : BookArt.PAGE_WIDTH;
		int top = y + BookArt.SPREAD_Y;
		new Strip(spread)
				.column(left, top, top + BookArt.PAGE_HEIGHT, source, 0, BookArt.PAGE_HEIGHT, 0)
				.column(left + BookArt.PAGE_WIDTH, top, top + BookArt.PAGE_HEIGHT, source + BookArt.PAGE_WIDTH, 0, BookArt.PAGE_HEIGHT, 0)
				.draw(graphics);
	}

	/** Uma folha no ar, da dobra até a ponta. A ponta atrasa em relação à dobra, e cada trecho mostra a face que está para cima. */
	private void drawSheet(GuiGraphicsExtractor graphics, int x, int y, int sheet, double turn) {
		double fold = Painting.smooth(turn) * Math.PI;
		double lag = Math.sin(turn * Math.PI) * 0.75;
		int top = y + BookArt.SPREAD_Y;
		double across = 0;
		double height = 0;
		boolean frontUp = Math.cos(fold) >= 0;
		Strip strip = new Strip(spreads[frontUp ? sheet : sheet + 1]);

		for (int distance = 0; distance <= BookArt.PAGE_WIDTH; distance++) {
			double angle = Math.max(0, fold - lag * distance / BookArt.PAGE_WIDTH);
			boolean nowFrontUp = Math.cos(angle) >= 0;
			boolean edge = distance >= BookArt.PAGE_WIDTH - 1;

			if (distance % COLUMN_STEP == 0 || edge || nowFrontUp != frontUp) {
				float columnX = x + FOLD + (float) across * direction;
				float rise = (float) height * PERSPECTIVE;
				float shadow = (float) (1 - Math.abs(Math.cos(angle))) * 0.42f + (edge ? 0.2f : 0);
				addPageColumn(strip, columnX, top, rise, distance, frontUp, shadow);

				if (nowFrontUp != frontUp) {
					strip.draw(graphics);
					frontUp = nowFrontUp;
					strip = new Strip(spreads[frontUp ? sheet : sheet + 1]);
					addPageColumn(strip, columnX, top, rise, distance, frontUp, shadow);
				}
			}

			across += Math.cos(angle);
			height += Math.sin(angle);
		}

		strip.draw(graphics);

		if (ribbonOnSheet[sheet] != CLOSED) {
			drawFlyingRibbon(graphics, x, y, ribbonOnSheet[sheet], Math.max(0, fold - lag), across, height);
		}
	}

	private void addPageColumn(Strip strip, float x, int top, float rise, int distance, boolean frontUp, float shadow) {
		int side = frontUp ? direction : -direction;
		strip.column(x, top - rise, top + BookArt.PAGE_HEIGHT + rise, BookArt.PAGE_WIDTH + side * distance, 0, BookArt.PAGE_HEIGHT, frontUp ? shadow : shadow + 0.04f);
	}

	private void drawFlyingRibbon(GuiGraphicsExtractor graphics, int x, int y, int ribbon, double angle, double across, double height) {
		int side = Math.cos(angle) >= 0 ? direction : -direction;
		float middle = y + BookArt.SPREAD_Y + BookArt.PAGE_HEIGHT / 2f;
		float top = y + OpenBook.ribbonTop(ribbon);
		float shadow = (float) (1 - Math.abs(Math.cos(angle))) * 0.42f;
		int source = ribbon * BookArt.RIBBON_HEIGHT;
		Strip strip = new Strip(ribbons.surface());

		for (int distance : new int[] {0, RIBBON_START, RIBBON_START + BookArt.RIBBON_LENGTH}) {
			float rise = (float) (height + Math.sin(angle) * distance) * PERSPECTIVE;
			float moved = (top + BookArt.RIBBON_HEIGHT / 2f - middle) / BookArt.PAGE_HEIGHT * 2 * rise;
			float columnX = x + FOLD + (float) (across + Math.cos(angle) * distance) * direction;
			float sourceX = BookArt.RIBBON_LENGTH + side * Math.max(0.5f, distance - RIBBON_START);
			strip.column(columnX, top + moved, top + BookArt.RIBBON_HEIGHT + moved, sourceX, source, source + BookArt.RIBBON_HEIGHT, shadow);
		}

		strip.draw(graphics);
	}

	/** {@code open} vai de 0, com a capa por cima das folhas, a 1, com ela deitada à esquerda. */
	private void drawCover(GuiGraphicsExtractor graphics, int x, int y, double open) {
		float across = (float) Math.cos(open * Math.PI);
		float lift = (float) Math.sin(open * Math.PI);
		int foldX = x + FOLD;

		if (across > 0) {
			bend(graphics, cover.surface(), foldX, across, lift, 0, BookArt.COVER_WIDTH, y);
			return;
		}

		bend(graphics, OpenBook.bodySurface(), foldX, across, lift, FOLD, -BookArt.COVER_WIDTH, y - BookArt.BODY_TOP);
		bend(graphics, spreads[0], foldX, across, lift, BookArt.PAGE_WIDTH, -BookArt.PAGE_WIDTH, y + BookArt.SPREAD_Y);
	}

	/** Gira a imagem em volta da dobra. {@code sourceWidth} negativo lê a imagem da dobra para a esquerda. */
	private static void bend(GuiGraphicsExtractor graphics, Surface surface, int foldX, float across, float lift, int sourceX, int sourceWidth, int top) {
		Strip strip = new Strip(surface);

		for (int i = 0; i <= COVER_COLUMNS; i++) {
			float part = i / (float) COVER_COLUMNS;
			float distance = Math.abs(sourceWidth) * part;
			float rise = lift * 9 * distance / BookArt.COVER_WIDTH;
			strip.column(foldX + across * distance, top - rise, top + surface.height() + rise, sourceX + sourceWidth * part, 0, surface.height(), lift * 0.4f);
		}

		strip.draw(graphics);
	}

	@Override
	public void close() {
		prints.forEach(PagePress::cancel);
		prints.forEach(Print::close);
	}
}
