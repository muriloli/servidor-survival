package dev.servidorsurvival.client.bag;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.servidorsurvival.bag.Bag;
import dev.servidorsurvival.bag.BagSlot;
import dev.servidorsurvival.bag.ItemCategory;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.mixin.AbstractContainerScreenAccessor;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import org.jspecify.annotations.Nullable;

/** A mochila: ocupa a tela toda no lugar do inventário do jogo e usa o mesmo menu, então as regras continuam no servidor. */
public final class BagScreen extends AbstractContainerScreen<InventoryMenu> implements RecipeUpdateListener {
	private static final int SLIDE_MILLIS = 260;
	private static final int TAB_MILLIS = 170;
	private static final int TAB_SHIFT = 48;
	private static final int MESSAGE_MILLIS = 2600;
	private static final int PEEK_STRIPS = 6;
	private static final int HELP_LINES = 22;
	private static final int DIM = 0x73000000;
	private static final String[] CRAFT_ARROW = {".......#....", ".......##...", "##########..", "###########.", "##########..", ".......##...", ".......#...."};
	private static final String[] MORE = {"...#", "..##", ".###", "####", ".###", "..##", "...#"};
	private static final String[] LESS = {"#...", "##..", "###.", "####", "###.", "##..", "#..."};
	private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};
	private static final Item[] WORN_GHOSTS = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, Items.SHIELD};

	private enum Tab {
		ALL(null), WEAPON(ItemCategory.WEAPON), TOOL(ItemCategory.TOOL), ARMOR(ItemCategory.ARMOR), BLOCK(ItemCategory.BLOCK), FOOD(ItemCategory.FOOD),
		MATERIAL(ItemCategory.MATERIAL);

		private final @Nullable ItemCategory category;

		Tab(@Nullable ItemCategory category) {
			this.category = category;
		}

		String icon() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private record Tile(Slot slot, int x, int y, int size) {
		boolean contains(float mouseX, float mouseY) {
			return mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size;
		}
	}

	/** A última categoria fica aberta, como a página do livro. */
	private static Tab tab = Tab.ALL;

	private final Hero hero = new Hero();
	private final RecipePanel recipes;
	private final List<Tile> tiles = new ArrayList<>();
	private BagLayout layout;
	private List<Slot> view = List.of();
	private int sheet;
	private float slideFrom;
	private long slideStart;
	private int tabShift;
	private long tabStart;
	private @Nullable Slot selected;
	private float mouseX = -1;
	private float mouseY = -1;
	private boolean extrasOpen;
	private boolean helpOpen;
	private boolean turningHero;
	private ItemStack crafted = ItemStack.EMPTY;
	private ItemStack held = ItemStack.EMPTY;
	private @Nullable Component message;
	private long messageUntil;
	private int seenChanges = -1;
	/** A letra do atalho também chega como texto e não pode entrar na busca. */
	private boolean ignoreLetter;

	public BagScreen(LocalPlayer player) {
		super(player.inventoryMenu, player.getInventory(), BagText.of("title"));
		recipes = new RecipePanel(menu);
	}

	public static void register() {
		HeroStage.register();
		ResourcePackPose.register();
	}

	/** Troca só o inventário do próprio jogador, e só em servidor com este mod. */
	public static @Nullable Screen replace(@Nullable Screen opened) {
		LocalPlayer player = Minecraft.getInstance().player;
		return opened != null && opened.getClass() == InventoryScreen.class && player != null && !player.hasInfiniteMaterials()
				&& ClientPlayNetworking.canSend(ClientPayloads.SimpleRequest.TYPE) ? new BagScreen(player) : opened;
	}

	@Override
	public void added() {
		super.added();
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void init() {
		fitWindow();
		super.init();
		recipes.refresh();
	}

	@Override
	protected void repositionElements() {
		fitWindow();
		recipes.refresh();
	}

	/** O item só fica nítido no tamanho exato da escala do jogo, então a escala muda enquanto a tela está aberta. */
	private void fitWindow() {
		Window window = minecraft.getWindow();
		layout = new BagLayout(window);
		window.setGuiScale(layout.guiScale);
		width = window.getGuiScaledWidth();
		height = window.getGuiScaledHeight();
		recipes.place(layout);
		recipes.search().setFocused(false);
		setFocused(null);
		refreshView();
		placeTiles();
	}

	@Override
	public void removed() {
		super.removed();
		Window window = minecraft.getWindow();
		window.setGuiScale(window.calculateScale(minecraft.options.guiScale().get(), minecraft.isEnforceUnicode()));
	}

	@Override
	protected void containerTick() {
		if (minecraft.player.hasInfiniteMaterials()) {
			minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
			return;
		}

		int changes = minecraft.player.getInventory().getTimesChanged();

		if (changes != seenChanges || minecraft.player.tickCount % 20 == 0) {
			seenChanges = changes;
			recipes.refresh();
		}
	}

	@Override
	public void recipesUpdated() {
		recipes.refresh();
	}

	@Override
	public void fillGhostRecipe(RecipeDisplay display) {
		recipes.showGhost(display);
	}

	private Slot bagSlot(int position) {
		int slot = InventoryMenu.INV_SLOT_START + position;
		return menu.getSlot(slot < InventoryMenu.INV_SLOT_END ? slot : slot - InventoryMenu.INV_SLOT_END + Bag.MENU_START);
	}

	private Slot hotbarSlot(int position) {
		return menu.getSlot(InventoryMenu.USE_ROW_SLOT_START + position);
	}

	private Slot wornSlot(int position) {
		return menu.getSlot(position < 4 ? InventoryMenu.ARMOR_SLOT_START + position : InventoryMenu.SHIELD_SLOT);
	}

	/** Os espaços que outros mods puseram no inventário, como os do Trinkets. */
	private List<Slot> extraWornSlots() {
		return menu.slots.stream().skip(InventoryMenu.SHIELD_SLOT + 1).filter(slot -> !(slot instanceof BagSlot)).toList();
	}

	/** Com um item na mão a ordem não muda, para o espaço não fugir de baixo do mouse. */
	private void refreshView() {
		if (!view.isEmpty() && (!menu.getCarried().isEmpty() || isQuickCrafting)) {
			return;
		}

		List<Slot> bag = new ArrayList<>();

		for (int i = 0; i < Bag.BAG_SIZE; i++) {
			bag.add(bagSlot(i));
		}

		if (tab.category == null) {
			view = bag;
		} else {
			List<Slot> found = new ArrayList<>();

			for (int i = 0; i < BagLayout.HOTBAR; i++) {
				found.add(hotbarSlot(i));
			}

			found.addAll(bag);
			found.removeIf(slot -> !slot.hasItem() || ItemCategory.of(slot.getItem()) != tab.category);
			int size = BagLayout.SHEET * Math.max(1, Mth.positiveCeilDiv(found.size(), BagLayout.SHEET));
			bag.stream().filter(slot -> !slot.hasItem()).limit(size - found.size()).forEach(found::add);
			view = found;
		}

		sheet = Math.min(sheet, sheets() - 1);
	}

	private int sheets() {
		return Math.max(1, Mth.positiveCeilDiv(view.size(), BagLayout.SHEET));
	}

	private void placeTiles() {
		tiles.clear();

		for (int i = 0; i < BagLayout.SHEET && sheet * BagLayout.SHEET + i < view.size(); i++) {
			tiles.add(gridTile(view.get(sheet * BagLayout.SHEET + i), i, layout.packX));
		}

		for (int i = 0; i < BagLayout.HOTBAR; i++) {
			int x = layout.packX + Math.round(i * (layout.packWidth - layout.hotbarSlot) / (BagLayout.HOTBAR - 1f));
			tiles.add(new Tile(hotbarSlot(i), x, layout.hotbarY, layout.hotbarSlot));
		}

		int step = layout.slot + layout.gap;

		for (int i = 0; i < InventoryMenu.CRAFT_SLOT_COUNT; i++) {
			tiles.add(new Tile(menu.getSlot(InventoryMenu.CRAFT_SLOT_START + i), layout.midX + i % 2 * step, layout.craftY + i / 2 * step, layout.slot));
		}

		tiles.add(new Tile(menu.getSlot(InventoryMenu.RESULT_SLOT), layout.midX + layout.midWidth - layout.slot, layout.craftY + step / 2, layout.slot));
		int wornStep = layout.equipSlot + layout.gap;

		for (int i = 0; i < WORN.length; i++) {
			tiles.add(new Tile(wornSlot(i), layout.equipX, layout.equipY + i * wornStep, layout.equipSlot));
		}

		if (extrasOpen) {
			List<Slot> extras = extraWornSlots();

			for (int i = 0; i < extras.size(); i++) {
				tiles.add(new Tile(extras.get(i), layout.equipX - wornStep * (i / 4 + 1), layout.equipY + (i % 4 + 1) * wornStep, layout.equipSlot));
			}
		}
	}

	private Tile gridTile(Slot slot, int index, int x) {
		int step = layout.slot + layout.gap;
		return new Tile(slot, x + index % BagLayout.COLUMNS * step, layout.gridY + index / BagLayout.COLUMNS * step, layout.slot);
	}

	/** Usado pela tela do jogo no lugar da posição fixa de cada espaço. */
	public @Nullable Slot slotAt(double guiX, double guiY) {
		Tile tile = helpOpen ? null : tileAt(layout.toLayout(guiX), layout.toLayout(guiY));
		return tile == null ? null : tile.slot;
	}

	private @Nullable Tile tileAt(float x, float y) {
		for (Tile tile : tiles) {
			if (tile.contains(x, y)) {
				return tile;
			}
		}

		return null;
	}

	private @Nullable Tile tileOf(@Nullable Slot slot) {
		return tiles.stream().filter(tile -> tile.slot == slot).findFirst().orElse(null);
	}

	public void toggleExtras() {
		extrasOpen = !extrasOpen;
	}

	private AbstractContainerScreenAccessor internals() {
		return (AbstractContainerScreenAccessor) (Object) this;
	}

	/** Centro do espaço na tela, ou nulo se ele estiver em outra página. */
	public @Nullable ScreenPosition positionOf(int menuSlot) {
		Tile tile = tileOf(menu.getSlot(menuSlot));
		return tile == null ? null : new ScreenPosition(Math.round((tile.x + tile.size / 2f) * layout.zoom / layout.guiScale),
				Math.round((tile.y + tile.size / 2f) * layout.zoom / layout.guiScale));
	}

	public ScreenPosition recipePosition(int index) {
		ScreenPosition center = recipes.cellCenter(index);
		return new ScreenPosition(center.x() * layout.zoom / layout.guiScale, center.y() * layout.zoom / layout.guiScale);
	}

	public void toggleRecipes() {
		recipes.toggle();
	}

	private void select(@Nullable Slot slot) {
		Slot before = hoveredSlot;
		selected = slot;
		hoveredSlot = slot;

		if (before != null && before != slot) {
			internals().servidorsurvival$onStopHovering(before);
		}
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int guiX, int guiY, float partialTick) {
		extractBlurredBackground(graphics);
		graphics.fill(0, 0, width, height, DIM);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int guiX, int guiY, float partialTick) {
		refreshView();
		placeTiles();
		followMouse();
		rememberHeld();

		hero.draw(graphics, layout, mouseX, mouseY, menu.getInputGridSlots().stream().map(Slot::getItem).toList(), crafted, held);
		graphics.nextStratum();
		BagPainter painter = new BagPainter(graphics, layout);
		painter.begin();
		drawBar(painter);
		drawTabs(painter);
		drawGrid(painter);
		drawCraft(painter, partialTick);
		drawEquipment(painter);

		for (Tile tile : tiles) {
			if (!isGrid(tile) || !isSliding()) {
				drawTile(painter, tile);
			}
		}

		Tile chosen = tileOf(selected);

		if (chosen != null && !isSliding() && !recipes.contains(mouseX, mouseY)) {
			graphics.nextStratum();
			painter.selection(chosen.x, chosen.y, chosen.size, chosen.size);
		}

		drawCard(painter);
		drawMessage(painter);
		graphics.nextStratum();

		if (helpOpen) {
			drawHelp(painter);
		} else {
			drawHint(painter);
			drawCarried(painter);
		}

		painter.end();
	}

	private void followMouse() {
		Window window = minecraft.getWindow();
		float x = layout.toLayout(minecraft.mouseHandler.getScaledXPos(window));
		float y = layout.toLayout(minecraft.mouseHandler.getScaledYPos(window));

		if (x != mouseX || y != mouseY) {
			mouseX = x;
			mouseY = y;
			Tile tile = helpOpen ? null : tileAt(x, y);

			if (tile != null) {
				select(tile.slot);
			}
		}

		if (selected != null && tileOf(selected) == null && menu.getCarried().isEmpty()) {
			select(null);
		}
	}

	/** A arma ou ferramenta escolhida fica na mão do personagem até outra ser escolhida. */
	private void rememberHeld() {
		if (selected != null && selected.container instanceof Inventory && selected.hasItem() && selected.getItem().getMaxStackSize() == 1) {
			ItemCategory category = ItemCategory.of(selected.getItem());

			if (category == ItemCategory.WEAPON || category == ItemCategory.TOOL) {
				held = selected.getItem();
			}
		}
	}

	private boolean isGrid(Tile tile) {
		return tile.y >= layout.gridY && tile.y < layout.hotbarY && tile.x < layout.packX + layout.packWidth;
	}

	private float slide() {
		float progress = Math.min(1, (Util.getMillis() - slideStart) / (float) SLIDE_MILLIS);
		float left = (1 - progress) * (1 - progress) * (1 - progress);
		return sheet + (slideFrom - sheet) * left;
	}

	private float tabProgress() {
		return Math.min(1, (Util.getMillis() - tabStart) / (float) TAB_MILLIS);
	}

	private boolean isSliding() {
		return Util.getMillis() - slideStart < SLIDE_MILLIS || tabProgress() < 1;
	}

	private void drawBar(BagPainter painter) {
		painter.fill(0, 0, layout.width, layout.bar, BagPainter.GLASS);
		int size = layout.text;
		int titleSize = size * 2;
		int titleWidth = painter.width(title, titleSize);
		int titleX = (layout.width - titleWidth) / 2;
		painter.text(title, titleX, (layout.bar - 8 * titleSize) / 2 + size, titleSize, BagPainter.INK);
		drawEffects(painter, drawLife(painter) + layout.scaled(20), titleX - layout.scaled(12));

		Inventory inventory = minecraft.player.getInventory();
		Collection<ItemStack> items = Bag.allItems(inventory);
		long used = items.stream().filter(stack -> !stack.isEmpty()).count();
		ServerPayloads.Profile profile = ClientState.profile();
		List<Component> parts = new ArrayList<>();

		if (profile != null) {
			parts.add(BagText.of("coins", BagText.number(profile.balance())));
			parts.add(BagText.of("level", profile.level()));
		}

		int space = layout.width - layout.edge - titleX - titleWidth - layout.scaled(16);
		int taken = parts.stream().mapToInt(part -> painter.width(part, size) + layout.scaled(18)).sum();
		Component spaces = BagText.of("spaces", used, items.size());
		parts.add(painter.width(spaces, size) + taken <= space ? spaces : BagText.of("spaces_short", used, items.size()));
		int right = layout.width - layout.edge;
		int textY = (layout.bar - 7 * size) / 2;

		for (int i = 0; i < parts.size(); i++) {
			right -= painter.width(parts.get(i), size);
			painter.text(parts.get(i), right, textY, size, i == parts.size() - 1 ? BagPainter.INK : BagPainter.COPPER);
			right -= layout.scaled(18);
		}
	}

	private int drawLife(BagPainter painter) {
		LocalPlayer player = minecraft.player;
		int size = 9 * layout.text;
		int step = 8 * layout.text;
		int x = layout.edge;
		int heartsY = layout.bar / 2 - size - 1;
		int foodY = layout.bar / 2 + 2;
		float shown = Math.max(20, player.getMaxHealth());
		int health = Mth.ceil(player.getHealth() * 20 / shown);
		int hearts = Math.min(10, Mth.ceil(player.getMaxHealth() / 2));
		String type = player.hasEffect(MobEffects.POISON) ? "poisoned_" : player.hasEffect(MobEffects.WITHER) ? "withered_" : player.isFullyFrozen() ? "frozen_" : "";
		int food = player.getFoodData().getFoodLevel();
		String hunger = player.hasEffect(MobEffects.HUNGER) ? "_hunger" : "";

		for (int i = 0; i < 10; i++) {
			if (i < hearts) {
				painter.sprite(Identifier.withDefaultNamespace("hud/heart/container"), x + i * step, heartsY, size);
			}

			if (health > i * 2) {
				painter.sprite(Identifier.withDefaultNamespace("hud/heart/" + type + (health == i * 2 + 1 ? "half" : "full")), x + i * step, heartsY, size);
			}

			painter.sprite(Identifier.withDefaultNamespace("hud/food_empty" + hunger), x + i * step, foodY, size);

			if (food > i * 2) {
				painter.sprite(Identifier.withDefaultNamespace("hud/food_" + (food == i * 2 + 1 ? "half" : "full") + hunger), x + i * step, foodY, size);
			}
		}

		int end = x + 10 * step + layout.text;
		int absorption = Mth.ceil(player.getAbsorptionAmount());

		if (player.getMaxHealth() > 20 || absorption > 0) {
			Component exact = Component.literal(Mth.ceil(player.getHealth()) + (absorption > 0 ? "+" + absorption : "") + "/" + Mth.ceil(player.getMaxHealth()));
			painter.text(exact, end + 4, heartsY + layout.text, layout.text, BagPainter.INK);
			end += 4 + painter.width(exact, layout.text);
		}

		return end;
	}

	private void drawEffects(BagPainter painter, int x, int limit) {
		int size = layout.text;
		int icon = 18 * size * 2 / 3;
		boolean named = layout.width >= 1600;

		for (MobEffectInstance effect : minecraft.player.getActiveEffects().stream().filter(MobEffectInstance::showIcon).sorted().toList()) {
			Component time = MobEffectUtil.formatDuration(effect, 1, minecraft.level.tickRateManager().tickrate());
			Component name = effect.getEffect().value().getDisplayName();
			int width = named ? icon + 7 + Math.max(painter.width(name, size), painter.width(time, size)) : Math.max(icon, painter.width(time, size));

			if (x + width > limit) {
				return;
			}

			if (named) {
				painter.sprite(Hud.getMobEffectSprite(effect.getEffect()), x, (layout.bar - icon) / 2, icon);
				painter.text(name, x + icon + 7, layout.bar / 2 - 9 * size, size, BagPainter.INK);
				painter.text(time, x + icon + 7, layout.bar / 2 + 2, size, BagPainter.SOFT);
			} else {
				painter.sprite(Hud.getMobEffectSprite(effect.getEffect()), x + (width - icon) / 2, layout.bar / 2 - icon + 2, icon);
				painter.text(time, x + (width - painter.width(time, size)) / 2, layout.bar / 2 + 6, size, BagPainter.SOFT);
			}

			x += width + layout.scaled(12);
		}
	}

	private void drawTabs(BagPainter painter) {
		int bottom = layout.top + layout.head;
		painter.fill(layout.packX, bottom - 1, layout.packWidth, 1, 0x59F8F2E0);

		for (Tab shown : Tab.values()) {
			int x = tabX(shown);
			boolean chosen = shown == tab;
			int icon = Math.round(layout.slot * (chosen ? 0.54f : 0.46f));
			int iconY = bottom - Math.round(layout.slot * 0.38f) - icon / 2;
			boolean bright = chosen || !helpOpen && tabAt(mouseX, mouseY) == shown;
			painter.icon(shown.icon(), x + (layout.slot - icon) / 2, iconY, icon, bright ? BagPainter.WHITE : 0xFFD5D3C5, false);

			if (chosen) {
				Component name = BagText.of("tab_" + shown.icon());
				int nameX = x + (layout.slot - painter.width(name, layout.text)) / 2;
				painter.text(name, Math.max(layout.packX, nameX), iconY - 10 * layout.text, layout.text, BagPainter.INK);
				painter.fill(x, bottom - 2, layout.slot, 3, BagPainter.WHITE);
			}
		}
	}

	private int tabX(Tab shown) {
		return layout.packX + shown.ordinal() * (layout.slot + layout.gap);
	}

	private @Nullable Tab tabAt(float x, float y) {
		if (y >= layout.top + layout.head - layout.slot * 0.76f && y < layout.top + layout.head) {
			for (Tab shown : Tab.values()) {
				if (x >= tabX(shown) && x < tabX(shown) + layout.slot) {
					return shown;
				}
			}
		}

		return null;
	}

	/** Desenha a página que passa, a beirada das vizinhas e as setas. A página parada é desenhada com os outros espaços. */
	private void drawGrid(BagPainter painter) {
		int pageWidth = layout.packWidth + layout.gap;

		if (isSliding()) {
			int glow = 8;
			painter.graphics.enableScissor(layout.packX, layout.gridY - glow, layout.packX + layout.packWidth, layout.hotbarY - 1);
			float at = slide();
			float shift = tabShift * (1 - tabProgress());

			for (int page = Mth.floor(at); page <= Mth.floor(at) + 1; page++) {
				for (int i = 0; page >= 0 && i < BagLayout.SHEET && page * BagLayout.SHEET + i < view.size(); i++) {
					drawTile(painter, gridTile(view.get(page * BagLayout.SHEET + i), i, layout.packX + Math.round((page - at) * pageWidth + shift)));
				}
			}

			painter.graphics.disableScissor();
		} else {
			drawPeek(painter, sheet > 0, -1);
			drawPeek(painter, sheet < sheets() - 1, 1);
		}

		int icon = Math.round(layout.slot * 0.74f);
		int arrowY = layout.gridY + (layout.slot * BagLayout.ROWS + layout.gap * (BagLayout.ROWS - 1) - icon) / 2;

		if (sheet > 0) {
			drawPageArrow(painter, pageArrowX(-1), arrowY, icon, false);
		}

		if (sheet < sheets() - 1) {
			drawPageArrow(painter, pageArrowX(1), arrowY, icon, true);
		}
	}

	private int pageArrowX(int direction) {
		return direction < 0 ? layout.packX - layout.peek : layout.packX + layout.packWidth;
	}

	private void drawPageArrow(BagPainter painter, int x, int y, int size, boolean flipped) {
		boolean over = !helpOpen && pageArrowAt(mouseX, mouseY) == (flipped ? 1 : -1);
		int shown = over ? size * 8 / 7 : size;
		painter.icon("page", x + (layout.peek - shown) / 2, y - (shown - size) / 2, shown, BagPainter.WHITE, flipped);
	}

	private int pageArrowAt(float x, float y) {
		if (y < layout.gridY || y >= layout.hotbarY - layout.gap) {
			return 0;
		} else if (sheet > 0 && x >= layout.packX - layout.peek && x < layout.packX) {
			return -1;
		}

		return sheet < sheets() - 1 && x >= layout.packX + layout.packWidth && x < layout.packX + layout.packWidth + layout.peek ? 1 : 0;
	}

	private void drawPeek(BagPainter painter, boolean exists, int direction) {
		int visible = layout.peek - layout.gap;

		if (!exists || visible <= 0) {
			return;
		}

		for (int row = 0; row < BagLayout.ROWS; row++) {
			int y = layout.gridY + row * (layout.slot + layout.gap);

			for (int strip = 0; strip < PEEK_STRIPS; strip++) {
				int from = visible * strip / PEEK_STRIPS;
				int to = visible * (strip + 1) / PEEK_STRIPS;
				int x = direction > 0 ? layout.packX + layout.packWidth + layout.gap + from : layout.packX - layout.gap - to;
				int alpha = 0xD9 * (PEEK_STRIPS - strip) / (PEEK_STRIPS + 1);
				painter.fill(x, y, to - from, layout.slot, alpha << 24 | 0x060D0B);
			}
		}
	}

	private void drawTile(BagPainter painter, Tile tile) {
		Slot slot = tile.slot;
		ItemStack stack = slot.getItem();
		ItemStack carried = menu.getCarried();
		String count = BagPainter.count(stack);
		boolean painting = isQuickCrafting && quickCraftSlots.size() > 1 && quickCraftSlots.contains(slot) && !carried.isEmpty();

		if (painting && AbstractContainerMenu.canItemQuickReplace(slot, carried, true) && menu.canDragTo(slot)) {
			int type = internals().servidorsurvival$quickCraftingType();
			int amount = AbstractContainerMenu.getQuickCraftPlaceCount(quickCraftSlots.size(), type, carried) + stack.getCount();
			stack = carried.copyWithCount(Math.min(amount, slot.getMaxStackSize(carried)));
			count = "x" + stack.getCount();
		}

		painter.slot(tile.x, tile.y, tile.size, tile.size, painting ? BagPainter.SLOT_BRIGHT : BagPainter.SLOT);

		if (stack.isEmpty()) {
			drawGhost(painter, tile);
		} else {
			painter.stack(stack, tile.x, tile.y, tile.size, count);
		}
	}

	private void drawGhost(BagPainter painter, Tile tile) {
		int index = tile.slot.index;

		if (index < InventoryMenu.CRAFT_SLOT_END) {
			ItemStack ghost = recipes.ghost(index);

			if (!ghost.isEmpty()) {
				painter.ghost(ghost, tile.x, tile.y, tile.size);
			}

			return;
		}

		for (int i = 0; i < WORN.length; i++) {
			if (wornSlot(i) == tile.slot) {
				painter.ghost(new ItemStack(WORN_GHOSTS[i]), tile.x, tile.y, tile.size);
				return;
			}
		}

		Identifier icon = tile.slot.getNoItemIcon();

		if (icon != null) {
			int size = layout.itemSize(tile.size);
			painter.faded(icon, tile.x + (tile.size - size) / 2, tile.y + (tile.size - size) / 2, size);
		}
	}

	private void drawCraft(BagPainter painter, float partialTick) {
		int size = layout.bookButton;
		boolean open = recipes.isOpen();
		boolean over = !helpOpen && onBookButton(mouseX, mouseY);
		painter.slot(layout.midX, layout.bookButtonY, size, size, open ? 0x4DF8F2E0 : over ? BagPainter.SLOT_BRIGHT : BagPainter.SLOT);
		int icon = 16 * layout.text;
		painter.item(new ItemStack(Items.KNOWLEDGE_BOOK), layout.midX + (size - icon) / 2, layout.bookButtonY + (size - icon) / 2, icon);

		int grid = layout.slot * 2 + layout.gap;
		int dot = layout.text;
		int space = layout.midWidth - grid - layout.slot;
		painter.pixels(CRAFT_ARROW, layout.midX + grid + (space - 11 * dot) / 2, layout.craftY + (grid - 7 * dot) / 2, dot, BagPainter.INK);

		if (open) {
			recipes.draw(painter, helpOpen ? -1 : mouseX, helpOpen ? -1 : mouseY, partialTick);
		}
	}

	private boolean onBookButton(float x, float y) {
		return x >= layout.midX && x < layout.midX + layout.bookButton && y >= layout.bookButtonY && y < layout.bookButtonY + layout.bookButton;
	}

	private void drawEquipment(BagPainter painter) {
		if (!extraWornSlots().isEmpty()) {
			int width = moreWidth();
			int dot = Math.max(1, layout.equipSlot / 20);
			boolean over = !helpOpen && onMoreButton(mouseX, mouseY);
			painter.slot(moreX(), layout.equipY, width, layout.equipSlot, over ? BagPainter.SLOT_BRIGHT : BagPainter.SLOT);
			painter.pixels(extrasOpen ? LESS : MORE, moreX() + (width - 4 * dot) / 2, layout.equipY + (layout.equipSlot - 7 * dot) / 2, dot, BagPainter.INK);
		}
	}

	private int moreWidth() {
		return Math.round(layout.equipSlot * 0.62f);
	}

	private int moreX() {
		return layout.equipX - layout.gap - moreWidth();
	}

	private boolean onMoreButton(float x, float y) {
		return !extraWornSlots().isEmpty() && x >= moreX() && x < moreX() + moreWidth() && y >= layout.equipY && y < layout.equipY + layout.equipSlot;
	}

	private @Nullable ItemCard card() {
		boolean open = recipes.isOpen();
		RecipePanel.RecipeNeeds needs = helpOpen ? null : recipes.needsAt(mouseX, mouseY);

		if (needs != null) {
			return ItemCard.recipe(layout, needs);
		} else if (selected == null) {
			return null;
		}

		Component place = placeOf(selected);
		return selected.hasItem() ? ItemCard.item(layout, selected.getItem(), place, selected.index == InventoryMenu.RESULT_SLOT, open && layout.height <= 820)
				: place == null ? null : ItemCard.empty(layout, place);
	}

	private @Nullable Component placeOf(Slot slot) {
		for (int i = 0; i < WORN.length; i++) {
			if (wornSlot(i) == slot) {
				return ItemCard.placeOf(WORN[i]);
			}
		}

		return slot.index > InventoryMenu.SHIELD_SLOT && !(slot instanceof BagSlot) ? BagText.of("slot_extra") : null;
	}

	private int cardY() {
		return layout.cardY(recipes.isOpen(), recipes.height());
	}

	private int cardHeight(ItemCard card) {
		int y = cardY();
		int lowest = layout.height - 16;
		int usual = recipes.isOpen() ? 0 : layout.top + layout.packHeight - y;
		return Math.min(Math.max(usual, card.height()), lowest - y);
	}

	private void drawCard(BagPainter painter) {
		ItemCard card = card();

		if (card != null && cardHeight(card) > layout.scaled(40)) {
			card.draw(painter, layout.midX, cardY(), cardHeight(card));
		}
	}

	private void say(Component text) {
		message = text;
		messageUntil = Util.getMillis() + MESSAGE_MILLIS;
	}

	private void drawMessage(BagPainter painter) {
		if (message != null && Util.getMillis() < messageUntil) {
			int textHeight = 8 * layout.text;
			int y = layout.height - layout.scaled(24) - textHeight - 16;
			painter.fill(layout.edge, y, painter.width(message, layout.text) + 28, textHeight + 16, BagPainter.SOLID);
			painter.text(message, layout.edge + 14, y + 8 + layout.text / 2, layout.text, BagPainter.COPPER);
		}
	}

	private void drawHint(BagPainter painter) {
		Component hint = recipes.isOpen() ? recipes.hint(mouseX, mouseY) : null;

		if (hint != null) {
			int x = Math.round(mouseX) + 16;
			int y = Math.round(mouseY) - 12;
			painter.fill(x, y, painter.width(hint, layout.text) + 16, 8 * layout.text + 10, BagPainter.SOLID);
			painter.text(hint, x + 8, y + 5 + layout.text / 2, layout.text, BagPainter.INK);
		}
	}

	private void drawCarried(BagPainter painter) {
		ItemStack carried = menu.getCarried();

		if (carried.isEmpty()) {
			return;
		}

		int left = carried.getCount();

		if (isQuickCrafting && quickCraftSlots.size() > 1) {
			left = internals().servidorsurvival$quickCraftingRemainder();
		}

		Tile keyboard = minecraft.getLastInputType().isKeyboard() ? tileOf(selected) : null;
		int centerX = keyboard == null ? Math.round(mouseX) : keyboard.x + keyboard.size * 7 / 10;
		int centerY = keyboard == null ? Math.round(mouseY) : keyboard.y + keyboard.size * 7 / 10;

		if (left > 0) {
			painter.stack(carried, centerX - layout.slot / 2, centerY - layout.slot / 2, layout.slot, left > 1 ? "x" + left : null);
		}
	}

	private void drawHelp(BagPainter painter) {
		int x = layout.edge;
		int y = layout.bar + layout.scaled(12);
		int width = layout.width - layout.edge * 2;
		int size = layout.text;
		int line = 12 * size;
		int rows = Mth.positiveCeilDiv(HELP_LINES, 2);
		int inner = layout.scaled(28);
		int column = (width - inner * 2) / 2;
		int height = inner * 2 + 12 * size * 2 + rows * line;
		painter.fill(0, layout.bar, layout.width, layout.height - layout.bar, 0x99000000);
		painter.panel(x, y, width, height, BagPainter.SOLID);
		painter.text(BagText.of("help"), x + inner, y + inner, size + 1, BagPainter.INK);
		Component[] keys = {minecraft.options.keySwapOffhand.getTranslatedKeyMessage(), minecraft.options.keyDrop.getTranslatedKeyMessage(),
				minecraft.options.keyInventory.getTranslatedKeyMessage()};

		for (int i = 0; i < HELP_LINES; i++) {
			int lineX = x + inner + i / rows * column;
			int lineY = y + inner + 12 * size * 2 + i % rows * line;
			painter.text(Component.translatable("servidorsurvival.bag.help_" + i + "_key", (Object[]) keys), lineX, lineY, size, BagPainter.SOFT);
			painter.text(BagText.of("help_" + i), lineX + column * 2 / 5, lineY, size, BagPainter.INK);
		}
	}

	private void turnPage(int direction) {
		int next = Mth.clamp(sheet + direction, 0, sheets() - 1);

		if (next == sheet) {
			return;
		}

		int position = view.indexOf(selected);
		slideFrom = slide();
		slideStart = Util.getMillis();
		sheet = next;

		if (position >= 0) {
			int moved = position + direction * BagLayout.SHEET;
			select(moved >= 0 && moved < view.size() ? view.get(moved) : null);
		}

		placeTiles();
	}

	private void openTab(Tab opened) {
		if (opened == tab) {
			return;
		}

		tabShift = opened.ordinal() > tab.ordinal() ? TAB_SHIFT : -TAB_SHIFT;
		tabStart = Util.getMillis();
		tab = opened;
		sheet = 0;
		slideFrom = 0;
		view = List.of();
		refreshView();
		placeTiles();

		if (tileOf(selected) == null) {
			select(null);
		}
	}

	private void nextTab(int direction) {
		openTab(Tab.values()[Math.floorMod(tab.ordinal() + direction, Tab.values().length)]);
	}

	/** Escolhe o espaço mais próximo naquela direção; na beirada da mochila, passa a página. */
	private void step(int right, int down) {
		int position = view.indexOf(selected);
		int column = position % BagLayout.COLUMNS;

		if (position >= 0 && (right > 0 && column == BagLayout.COLUMNS - 1 && sheet < sheets() - 1 || right < 0 && column == 0 && sheet > 0)) {
			int landing = position + right * (BagLayout.SHEET - BagLayout.COLUMNS + 1);
			turnPage(right);
			select(view.get(Mth.clamp(landing, 0, view.size() - 1)));
			return;
		}

		Tile from = tileOf(selected);

		if (from == null) {
			select(tiles.getFirst().slot);
			return;
		}

		Tile best = null;
		float bestDistance = Float.MAX_VALUE;

		for (Tile tile : tiles) {
			float x = tile.x + tile.size / 2f - from.x - from.size / 2f;
			float y = tile.y + tile.size / 2f - from.y - from.size / 2f;
			float ahead = x * right + y * down;
			float aside = Math.abs(x * down) + Math.abs(y * right);

			if (ahead > from.size * 0.3f && ahead + aside * 2.5f < bestDistance) {
				best = tile;
				bestDistance = ahead + aside * 2.5f;
			}
		}

		if (best != null) {
			select(best.slot);
		}
	}

	private boolean isPanel(float x, float y) {
		boolean pack = x >= layout.packX - layout.peek && x < layout.packX + layout.packWidth + layout.peek && y >= layout.top && y < layout.top + layout.packHeight;
		boolean craft = x >= layout.midX && x < layout.midX + layout.midWidth && y >= layout.bookButtonY && y < cardY();
		boolean worn = x >= layout.equipX && y >= layout.equipY && y < layout.equipY + layout.equipSlot * 5 + layout.gap * 4;
		return y < layout.bar || pack || craft || worn || tileAt(x, y) != null || onMoreButton(x, y) || onCard(x, y);
	}

	private boolean onCard(float x, float y) {
		ItemCard card = x >= layout.midX && x < layout.midX + layout.cardWidth && y >= cardY() ? card() : null;
		return card != null && y < cardY() + cardHeight(card);
	}

	@Override
	protected boolean hasClickedOutside(double guiX, double guiY, int left, int top) {
		return !isPanel(layout.toLayout(guiX), layout.toLayout(guiY));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		float x = layout.toLayout(event.x());
		float y = layout.toLayout(event.y());

		if (helpOpen) {
			helpOpen = false;
			return true;
		}

		boolean searching = recipes.isOpen() && y >= layout.bookButtonY && y < layout.bookButtonY + layout.bookButton && x >= layout.midX + layout.bookButton
				&& x < layout.midX + layout.midWidth;
		recipes.search().setFocused(searching);
		setFocused(searching ? recipes.search() : null);

		if (searching) {
			return true;
		}

		Tab clickedTab = tabAt(x, y);
		int arrow = pageArrowAt(x, y);

		if (clickedTab != null) {
			openTab(clickedTab);
		} else if (arrow != 0) {
			turnPage(arrow);
		} else if (onBookButton(x, y)) {
			toggleRecipes();
		} else if (onMoreButton(x, y)) {
			toggleExtras();
		} else if (recipes.clicked(event, x, y)) {
			crafted = ItemStack.EMPTY;
		} else if (menu.getCarried().isEmpty() && !isPanel(x, y)) {
			turningHero = true;
		} else {
			return super.mouseClicked(event, doubleClick);
		}

		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (turningHero) {
			hero.rotate(layout.toLayout(dragX));
			return true;
		}

		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (turningHero) {
			turningHero = false;
			return true;
		}

		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double guiX, double guiY, double scrollX, double scrollY) {
		float x = layout.toLayout(guiX);
		float y = layout.toLayout(guiY);
		int direction = -Mth.sign(scrollY != 0 ? scrollY : -scrollX);

		if (helpOpen) {
			return true;
		} else if (recipes.contains(x, y)) {
			recipes.turn(direction);
		} else if (hoveredSlot == null || slotAt(guiX, guiY) != hoveredSlot || !super.mouseScrolled(guiX, guiY, scrollX, scrollY)) {
			turnPage(direction);
		}

		return true;
	}

	@Override
	protected void slotClicked(@Nullable Slot slot, int slotId, int button, ContainerInput input) {
		if (slot != null && slot.index < InventoryMenu.CRAFT_SLOT_END) {
			if (slot.index != InventoryMenu.RESULT_SLOT) {
				crafted = ItemStack.EMPTY;
			} else if (slot.hasItem() && slot.mayPickup(minecraft.player)) {
				crafted = slot.getItem().copyWithCount(1);
				hero.pop();
			}

			recipes.clearGhost();
		}

		super.slotClicked(slot, slotId, button, input);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return !ignoreLetter && recipes.search().isFocused() && recipes.search().charTyped(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		ignoreLetter = false;
		return super.keyReleased(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		ignoreLetter = false;

		if (recipes.search().isFocused()) {
			if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
				recipes.search().setFocused(false);
				setFocused(null);
			} else {
				recipes.search().keyPressed(event);
			}

			return true;
		} else if (helpOpen) {
			helpOpen = false;
			return true;
		}

		return isGameKey(event) || !runKey(event) ? super.keyPressed(event) : true;
	}

	/** As teclas que o jogador escolheu para o jogo valem mais que os atalhos desta tela. */
	private boolean isGameKey(KeyEvent event) {
		if (minecraft.options.keyInventory.matches(event) || minecraft.options.keyDrop.matches(event) || minecraft.options.keySwapOffhand.matches(event)) {
			return true;
		}

		for (var key : minecraft.options.keyHotbarSlots) {
			if (key.matches(event)) {
				return true;
			}
		}

		return false;
	}

	private boolean runKey(KeyEvent event) {
		Consumer<ContainerInput> click = input -> {
			if (selected != null) {
				slotClicked(selected, selected.index, 0, input);
			}
		};

		switch (event.key()) {
			case InputConstants.KEY_LEFT -> step(-1, 0);
			case InputConstants.KEY_RIGHT -> step(1, 0);
			case InputConstants.KEY_UP -> step(0, -1);
			case InputConstants.KEY_DOWN -> step(0, 1);
			case InputConstants.KEY_PAGEUP -> turnPage(-1);
			case InputConstants.KEY_PAGEDOWN -> turnPage(1);
			case InputConstants.KEY_A -> nextTab(-1);
			case InputConstants.KEY_D -> nextTab(1);
			case InputConstants.KEY_SPACE -> click.accept(ContainerInput.PICKUP);
			case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
				if (!recipes.repeatLast(event.hasShiftDown())) {
					click.accept(ContainerInput.QUICK_MOVE);
				}
			}
			case InputConstants.KEY_O -> {
				if (menu.getCarried().isEmpty()) {
					ClientState.request(ClientPayloads.Simple.SORT_BAG);
					say(BagText.of("sorted"));
				}
			}
			case InputConstants.KEY_T -> {
				if (!recipes.isOpen()) {
					recipes.toggle();
				}

				ignoreLetter = true;
				recipes.search().setFocused(true);
				setFocused(recipes.search());
			}
			case InputConstants.KEY_P -> hero.togglePause();
			case InputConstants.KEY_H -> helpOpen = true;
			default -> {
				return false;
			}
		}

		return true;
	}
}
