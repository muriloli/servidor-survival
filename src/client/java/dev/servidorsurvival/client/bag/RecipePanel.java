package dev.servidorsurvival.client.bag;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.bag.Bag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.gui.screens.recipebook.SearchRecipeBookCategory;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundRecipeBookChangeSettingsPacket;
import net.minecraft.recipebook.PlaceRecipeHelper;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.RecipeBookType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.ExtendedRecipeBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import org.jspecify.annotations.Nullable;

/** O livro de receitas aberto embaixo da fabricação. As receitas e o que dá para fazer vêm do jogo. */
final class RecipePanel {
	private static final int COLUMNS = 5;
	private static final int PER_PAGE = COLUMNS * 2;
	private static final int GRID = 2;
	private static final int CELL_GAP = 4;
	private static final int OPTION_MILLIS = 1000;
	private static final RecipeBookType TYPE = RecipeBookType.CRAFTING;
	private static final String[] PREVIOUS = {"...#", "..##", ".###", "####", ".###", "..##", "...#"};
	private static final String[] NEXT = {"#...", "##..", "###.", "####", "###.", "##..", "#..."};

	private record Tab(String name, ItemStack icon, ExtendedRecipeBookCategory category) {
	}

	private static final List<Tab> TABS = List.of(
			new Tab("all", new ItemStack(Items.CRAFTING_TABLE), SearchRecipeBookCategory.CRAFTING),
			new Tab("equipment", new ItemStack(Items.IRON_AXE), RecipeBookCategories.CRAFTING_EQUIPMENT),
			new Tab("building", new ItemStack(Items.BRICKS), RecipeBookCategories.CRAFTING_BUILDING_BLOCKS),
			new Tab("misc", new ItemStack(Items.APPLE), RecipeBookCategories.CRAFTING_MISC),
			new Tab("redstone", new ItemStack(Items.REDSTONE), RecipeBookCategories.CRAFTING_REDSTONE));

	private record Entry(RecipeCollection collection, RecipeDisplayEntry recipe, ItemStack result, boolean craftable, boolean variants) {
	}

	private final Minecraft client = Minecraft.getInstance();
	private final InventoryMenu menu;
	private final ClientRecipeBook book;
	private final List<List<ItemStack>> ghosts = new ArrayList<>();
	private List<ItemStack> ghostResult = List.of();
	private List<Entry> entries = List.of();
	private List<Entry> variants = List.of();
	private @Nullable Entry lastRecipe;
	private @Nullable EditBox search;
	private int tab;
	private int page;
	private int x;
	private int y;
	private int width;
	private BagLayout layout;

	RecipePanel(InventoryMenu menu) {
		this.menu = menu;
		book = client.player.getRecipeBook();
		clearGhost();
	}

	void place(BagLayout layout) {
		this.layout = layout;
		x = layout.midX;
		y = layout.craftY + layout.slot * 2 + layout.gap + layout.scaled(14);
		width = layout.midWidth;
		int size = layout.text;
		int boxX = layout.midX + layout.bookButton + layout.scaled(6);
		EditBox old = search;
		search = new EditBox(client.font, (boxX + layout.scaled(12)) / size, (layout.bookButtonY + (layout.bookButton - 8 * size) / 2) / size,
				(layout.midX + layout.midWidth - boxX - layout.scaled(20)) / size, 10, BagText.of("search"));
		search.setBordered(false);
		search.setMaxLength(50);
		search.setHint(BagText.of("search"));
		search.setTextColor(BagPainter.INK);

		if (old != null) {
			search.setValue(old.getValue());
		}

		search.setResponder(value -> {
			page = 0;
			refresh();
		});
	}

	EditBox search() {
		return search;
	}

	boolean isOpen() {
		return book.isOpen(TYPE);
	}

	void toggle() {
		book.setOpen(TYPE, !isOpen());
		variants = List.of();
		sendSettings();
		refresh();
	}

	private void sendSettings() {
		if (client.getConnection() != null) {
			client.getConnection().send(new ServerboundRecipeBookChangeSettingsPacket(TYPE, isOpen(), book.isFiltering(TYPE)));
		}
	}

	int height() {
		return padding() * 2 + tabHeight() + layout.scaled(8) + cell() * 2 + CELL_GAP + layout.scaled(8) + buttonHeight();
	}

	private int padding() {
		return layout.scaled(12);
	}

	private int tabHeight() {
		return layout.scaled(36);
	}

	private int buttonHeight() {
		return layout.scaled(30);
	}

	private int cell() {
		return (width - padding() * 2 - CELL_GAP * (COLUMNS - 1)) / COLUMNS;
	}

	private int cellsY() {
		return y + padding() + tabHeight() + layout.scaled(8);
	}

	private int pagerY() {
		return cellsY() + cell() * 2 + CELL_GAP + layout.scaled(8);
	}

	/** Refaz a lista a partir do livro do jogador, que só tem as receitas já descobertas. */
	void refresh() {
		if (!isOpen()) {
			return;
		}

		StackedItemContents contents = new StackedItemContents();
		client.player.getInventory().fillStackedContents(contents);
		menu.fillCraftSlotsStackedContents(contents);
		ContextMap context = SlotDisplayContext.fromLevel(client.level);
		String wanted = search.getValue().strip().toLowerCase(Locale.ROOT);
		List<Entry> found = new ArrayList<>();

		for (RecipeCollection collection : book.getCollection(TABS.get(tab).category())) {
			collection.selectRecipes(contents, RecipePanel::fits);

			if (!collection.hasAnySelected() || book.isFiltering(TYPE) && !collection.hasCraftable()) {
				continue;
			}

			List<Entry> choices = choices(collection, context);

			if (!choices.isEmpty() && (wanted.isEmpty() || choices.stream().anyMatch(entry -> name(entry).contains(wanted)))) {
				found.add(choices.getFirst());
			}
		}

		entries = found;
		page = Mth.clamp(page, 0, pages() - 1);

		if (!variants.isEmpty()) {
			variants = choices(variants.getFirst().collection(), context);
		}
	}

	private static String name(Entry entry) {
		return entry.result().getHoverName().getString().toLowerCase(Locale.ROOT);
	}

	/** As que dá para fazer vêm primeiro. */
	private static List<Entry> choices(RecipeCollection collection, ContextMap context) {
		List<RecipeDisplayEntry> recipes = new ArrayList<>(collection.getSelectedRecipes(RecipeCollection.CraftableStatus.CRAFTABLE));
		recipes.addAll(collection.getSelectedRecipes(RecipeCollection.CraftableStatus.NOT_CRAFTABLE));
		List<Entry> choices = new ArrayList<>();

		for (RecipeDisplayEntry recipe : recipes) {
			List<ItemStack> results = recipe.resultItems(context);

			if (!results.isEmpty()) {
				choices.add(new Entry(collection, recipe, results.getFirst(), collection.isCraftable(recipe.id()), recipes.size() > 1));
			}
		}

		return choices;
	}

	private static boolean fits(RecipeDisplay display) {
		return switch (display) {
			case ShapedCraftingRecipeDisplay shaped -> shaped.width() <= GRID && shaped.height() <= GRID;
			case ShapelessCraftingRecipeDisplay shapeless -> shapeless.ingredients().size() <= GRID * GRID;
			default -> false;
		};
	}

	private int pages() {
		return Math.max(1, Mth.positiveCeilDiv(entries.size(), PER_PAGE));
	}

	private List<Entry> visible() {
		return variants.isEmpty() ? entries.subList(Math.min(entries.size(), page * PER_PAGE), Math.min(entries.size(), (page + 1) * PER_PAGE))
				: variants.subList(0, Math.min(variants.size(), PER_PAGE));
	}

	private @Nullable Entry entryAt(float mouseX, float mouseY) {
		List<Entry> visible = visible();

		for (int i = 0; i < visible.size(); i++) {
			if (inside(mouseX, mouseY, cellX(i % COLUMNS), cellsY() + i / COLUMNS * (cell() + CELL_GAP), cell(), cell())) {
				return visible.get(i);
			}
		}

		return null;
	}

	ScreenPosition cellCenter(int index) {
		return new ScreenPosition(cellX(index % COLUMNS) + cell() / 2, cellsY() + index / COLUMNS * (cell() + CELL_GAP) + cell() / 2);
	}

	private int cellX(int column) {
		return x + padding() + column * (cell() + CELL_GAP);
	}

	private static boolean inside(float mouseX, float mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	boolean contains(float mouseX, float mouseY) {
		return isOpen() && inside(mouseX, mouseY, x, y, width, height());
	}

	void draw(BagPainter painter, float mouseX, float mouseY, float partialTick) {
		int size = layout.text;
		int boxX = layout.midX + layout.bookButton + layout.scaled(6);
		painter.fill(boxX, layout.bookButtonY, layout.midX + layout.midWidth - boxX, layout.bookButton, 0xFF061716);
		painter.graphics.pose().pushMatrix();
		painter.graphics.pose().scale(size);
		search.extractRenderState(painter.graphics, Math.round(mouseX / size), Math.round(mouseY / size), partialTick);
		painter.graphics.pose().popMatrix();

		painter.panel(x, y, width, height(), BagPainter.GLASS);
		int tabWidth = (width - padding() * 2) / TABS.size();

		for (int i = 0; i < TABS.size(); i++) {
			int tabX = x + padding() + i * tabWidth;
			int icon = 16 * size;

			if (inside(mouseX, mouseY, tabX, y + padding(), tabWidth, tabHeight()) && i != tab) {
				painter.fill(tabX, y + padding(), tabWidth, tabHeight(), BagPainter.SLOT_BRIGHT);
			}

			painter.item(TABS.get(i).icon(), tabX + (tabWidth - icon) / 2, y + padding() + (tabHeight() - icon) / 2 - 1, icon);

			if (i == tab) {
				painter.fill(tabX, y + padding() + tabHeight() - 2, tabWidth, 2, BagPainter.WHITE);
			}
		}

		drawCells(painter, mouseX, mouseY);
		drawPager(painter, mouseX, mouseY);
	}

	private void drawCells(BagPainter painter, float mouseX, float mouseY) {
		List<Entry> visible = visible();
		Entry hovered = entryAt(mouseX, mouseY);

		if (visible.isEmpty()) {
			int lineY = cellsY() + 4;

			for (var line : client.font.split(BagText.of("no_recipes"), (width - padding() * 2) / layout.text)) {
				painter.text(line, x + padding(), lineY, layout.text, BagPainter.INK);
				lineY += 9 * layout.text;
			}
		}

		for (int i = 0; i < visible.size(); i++) {
			Entry entry = visible.get(i);
			int cellX = cellX(i % COLUMNS);
			int cellY = cellsY() + i / COLUMNS * (cell() + CELL_GAP);
			painter.slot(cellX, cellY, cell(), cell(), isLast(entry) ? BagPainter.SLOT_BRIGHT : BagPainter.SLOT);

			if (entry.craftable()) {
				painter.stack(entry.result(), cellX, cellY, cell(), BagPainter.count(entry.result()));
			} else {
				painter.ghost(entry.result(), cellX, cellY, cell());
			}

			if (entry.variants() && variants.isEmpty()) {
				painter.fill(cellX + cell() - 9, cellY + 4, 5, 5, BagPainter.INK);
			}

			if (entry == hovered) {
				painter.selection(cellX, cellY, cell(), cell());
			}
		}
	}

	private boolean isLast(Entry entry) {
		return lastRecipe != null && lastRecipe.recipe().id().equals(entry.recipe().id());
	}

	private void drawPager(BagPainter painter, float mouseX, float mouseY) {
		int arrow = buttonHeight();
		int textY = pagerY() + (arrow - 7 * layout.text) / 2;
		Component position = variants.isEmpty() ? BagText.of("page", page + 1, pages()) : BagText.of("variants");
		drawArrow(painter, PREVIOUS, x + padding(), page > 0 || !variants.isEmpty(), mouseX, mouseY);
		painter.text(position, x + padding() + arrow + 6, textY, layout.text, BagPainter.INK);

		if (variants.isEmpty()) {
			drawArrow(painter, NEXT, nextX(), page < pages() - 1, mouseX, mouseY);
			boolean active = book.isFiltering(TYPE);
			boolean over = inside(mouseX, mouseY, filterX(), pagerY(), arrow, arrow);
			painter.slot(filterX(), pagerY(), arrow, arrow, active ? BagPainter.INK : over ? BagPainter.SLOT_BRIGHT : BagPainter.SLOT);
			String[] check = {"......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."};
			int dot = Math.max(1, arrow / 14);
			drawCheck(painter, check, filterX() + (arrow - 7 * dot) / 2, pagerY() + (arrow - 6 * dot) / 2, dot, active ? BagPainter.SOLID : BagPainter.INK);
		}
	}

	private static void drawCheck(BagPainter painter, String[] rows, int x, int y, int size, int color) {
		for (int row = 0; row < rows.length; row++) {
			for (int column = 0; column < rows[row].length(); column++) {
				if (rows[row].charAt(column) == '#') {
					painter.fill(x + column * size, y + row * size, size, size, color);
				}
			}
		}
	}

	private int filterX() {
		return x + width - padding() - buttonHeight();
	}

	private int nextX() {
		return x + padding() + buttonHeight() + 12 + client.font.width(BagText.of("page", page + 1, pages())) * layout.text;
	}

	private void drawArrow(BagPainter painter, String[] rows, int arrowX, boolean active, float mouseX, float mouseY) {
		int size = buttonHeight();
		int dot = Math.max(1, size / 14);
		boolean over = active && inside(mouseX, mouseY, arrowX, pagerY(), size, size);
		painter.slot(arrowX, pagerY(), size, size, over ? BagPainter.SLOT_BRIGHT : BagPainter.SLOT);
		painter.pixels(rows, arrowX + (size - 4 * dot) / 2, pagerY() + (size - 7 * dot) / 2, dot, active ? BagPainter.INK : 0x55F8F2E0);
	}

	/** O nome do que está sob o mouse e não tem texto próprio na tela. */
	@Nullable Component hint(float mouseX, float mouseY) {
		int tabWidth = (width - padding() * 2) / TABS.size();

		for (int i = 0; i < TABS.size(); i++) {
			if (inside(mouseX, mouseY, x + padding() + i * tabWidth, y + padding(), tabWidth, tabHeight())) {
				return BagText.of("recipes_" + TABS.get(i).name());
			}
		}

		return variants.isEmpty() && inside(mouseX, mouseY, filterX(), pagerY(), buttonHeight(), buttonHeight()) ? BagText.of("only_craftable") : null;
	}

	boolean clicked(MouseButtonEvent event, float mouseX, float mouseY) {
		if (!contains(mouseX, mouseY)) {
			return false;
		}

		int tabWidth = (width - padding() * 2) / TABS.size();
		Entry entry = entryAt(mouseX, mouseY);

		if (entry != null) {
			if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && entry.variants() && variants.isEmpty()) {
				variants = choices(entry.collection(), SlotDisplayContext.fromLevel(client.level));
			} else if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				craft(entry, event.hasShiftDown());
			}
		} else if (inside(mouseX, mouseY, x + padding(), y + padding(), tabWidth * TABS.size(), tabHeight())) {
			tab = Mth.clamp((int) ((mouseX - x - padding()) / tabWidth), 0, TABS.size() - 1);
			page = 0;
			variants = List.of();
			refresh();
		} else if (inside(mouseX, mouseY, x + padding(), pagerY(), buttonHeight(), buttonHeight())) {
			turn(-1);
		} else if (variants.isEmpty() && inside(mouseX, mouseY, nextX(), pagerY(), buttonHeight(), buttonHeight())) {
			turn(1);
		} else if (variants.isEmpty() && inside(mouseX, mouseY, filterX(), pagerY(), buttonHeight(), buttonHeight())) {
			book.setFiltering(TYPE, !book.isFiltering(TYPE));
			page = 0;
			sendSettings();
			refresh();
		}

		return true;
	}

	void turn(int pagesForward) {
		if (!variants.isEmpty()) {
			variants = List.of();
		} else {
			page = Mth.clamp(page + pagesForward, 0, pages() - 1);
		}
	}

	private void craft(Entry entry, boolean all) {
		lastRecipe = entry;
		variants = List.of();
		clearGhost();
		RecipeDisplayId id = entry.recipe().id();
		client.gameMode.handlePlaceRecipe(menu.containerId, id, all);
	}

	/** Falso quando ainda não há receita para repetir. */
	boolean repeatLast(boolean all) {
		if (!isOpen() || lastRecipe == null) {
			return false;
		}

		craft(lastRecipe, all);
		return true;
	}

	void showGhost(RecipeDisplay recipe) {
		clearGhost();
		ContextMap context = SlotDisplayContext.fromLevel(client.level);
		ghostResult = recipe.result().resolveForStacks(context);

		switch (recipe) {
			case ShapedCraftingRecipeDisplay shaped -> PlaceRecipeHelper.placeRecipe(GRID, GRID, shaped.width(), shaped.height(), shaped.ingredients(),
					(ingredient, index, column, row) -> ghosts.set(index, ingredient.resolveForStacks(context)));
			case ShapelessCraftingRecipeDisplay shapeless -> {
				List<SlotDisplay> ingredients = shapeless.ingredients();

				for (int i = 0; i < Math.min(ingredients.size(), GRID * GRID); i++) {
					ghosts.set(i, ingredients.get(i).resolveForStacks(context));
				}
			}
			default -> {
			}
		}
	}

	void clearGhost() {
		ghosts.clear();
		ghosts.addAll(Arrays.asList(List.of(), List.of(), List.of(), List.of()));
		ghostResult = List.of();
	}

	/** O item apagado do espaço de fabricação, contando a partir do resultado. */
	ItemStack ghost(int menuSlot) {
		List<ItemStack> options = menuSlot == InventoryMenu.RESULT_SLOT ? ghostResult : ghosts.get(menuSlot - InventoryMenu.CRAFT_SLOT_START);
		return options.isEmpty() ? ItemStack.EMPTY : options.get((int) (Util.getMillis() / OPTION_MILLIS % options.size()));
	}

	/** Os ingredientes da receita sob o mouse e quanto o jogador tem de cada um. */
	@Nullable RecipeNeeds needsAt(float mouseX, float mouseY) {
		Entry entry = contains(mouseX, mouseY) ? entryAt(mouseX, mouseY) : null;

		if (entry == null) {
			return null;
		}

		List<Component> lines = new ArrayList<>();
		List<Ingredient> ingredients = entry.recipe().craftingRequirements().orElse(List.of());

		for (Ingredient ingredient : ingredients.stream().distinct().toList()) {
			int needed = (int) ingredients.stream().filter(ingredient::equals).count();
			lines.add(BagText.of("needs", firstName(ingredient), needed, owned(ingredient)));
		}

		return new RecipeNeeds(entry.result(), lines);
	}

	private Component firstName(Ingredient ingredient) {
		List<ItemStack> options = ingredient.display().resolveForStacks(SlotDisplayContext.fromLevel(client.level));
		return options.isEmpty() ? Component.empty()
				: options.stream().filter(option -> owned(stack -> ItemStack.isSameItem(stack, option)) > 0).findFirst().orElse(options.getFirst()).getHoverName();
	}

	private int owned(Predicate<ItemStack> wanted) {
		return Bag.allItems(client.player.getInventory()).stream().filter(wanted).mapToInt(ItemStack::getCount).sum();
	}

	record RecipeNeeds(ItemStack result, List<Component> lines) {
	}
}
