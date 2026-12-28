package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.aura.AuraLooks;
import dev.servidorsurvival.client.aura.ForgeStage;
import dev.servidorsurvival.client.aura.IconAura;
import dev.servidorsurvival.client.aura.WeaponAura;
import dev.servidorsurvival.config.ForgeRules;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.forge.AuraLook;
import dev.servidorsurvival.forge.ForgeData;
import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.progress.SkillTreeLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Forja em tela cheia: a arma e o núcleo vêm da barra, o jogador escolhe um poder e bate três vezes. */
public final class ForgeScreen extends ModScreen {
	private static final int HITS = 3;
	private static final int LINE = 11;
	private static final int SLOT = 20;
	private static final int SIDE_PANEL_MAX = 150;
	private static final int OPTION_MAX_HEIGHT = 34;
	private static final int OPTIONS_PER_LEVEL = 3;
	private static final int OPTIONS_TOP = 30;
	private static final int COST_HEIGHT = 4 * LINE + 2;
	private static final int OPTION_ICON = 20;
	private static final int PANEL_FILL = 0xE00D0B18;
	private static final int PANEL_EDGE = 0xFF8A6A35;
	private static final int LINK_OFF = 0xFF6B5D49;
	private static final float NODE_RADIUS = 0.41f;
	private static final float CLICK_DISTANCE = 4;
	private static final int RED_HOT = 0xFFFF9A9A;

	private record Option(ForgeRules.Power power, IconAura aura) {
	}

	private final WeaponAura aura = new WeaponAura();
	private final ForgeSparks sparks = new ForgeSparks();
	private final List<Option> options = new ArrayList<>();
	private ItemStack weapon = ItemStack.EMPTY;
	private int slot = -1;
	private int viewed = -1;
	private boolean coreIn;
	private boolean waiting;
	private @Nullable String chosen;
	private @Nullable AuraLook shown;
	private int hits;
	private int dragging = -1;
	private boolean turning;
	private double dragged;
	private float turnX;
	private float turnY;
	private float zoom = 1;
	private float heat;
	private float jolt;
	private float dial;
	private long lastMillis = Util.getMillis();
	private Component message = text("forge.drag");
	private int messageColor = GRAY;

	private int centerSize;
	private int centerX;
	private int centerY;
	private int panelWidth;
	private int optionHeight;

	public ForgeScreen() {
		super(Tab.FORGE);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected int panelHeight() {
		return height;
	}

	@Override
	protected void build(GameConfig config) {
		centerSize = Math.min(height - SkillsScreen.BAR_HEIGHT - 48, width - 2 * (112 + 2 * PADDING));
		centerX = (width - centerSize) / 2;
		centerY = SkillsScreen.BAR_HEIGHT + 4;
		panelWidth = Math.min(SIDE_PANEL_MAX, centerX - 2 * PADDING);
		optionHeight = Math.min(OPTION_MAX_HEIGHT, (centerSize - OPTIONS_TOP - COST_HEIGHT - 2) / OPTIONS_PER_LEVEL);
		refreshOptions(config);

		if (chosen != null && !waiting) {
			button(text("forge.strike"), PADDING + 6 - left, centerY + 62 - top, panelWidth - 12, () -> swing(ForgeSparks.SIDE / 2f, ForgeSparks.SIDE / 2f));
		}
	}

	@Override
	public void removed() {
		aura.close();
		closeOptions();
	}

	private void closeOptions() {
		options.forEach(option -> option.aura.close());
		options.clear();
	}

	private void refreshOptions(GameConfig config) {
		closeOptions();
		int target = target();

		if (!weapon.isEmpty() && chosen == null) {
			group(config).ifPresent(group -> group.choices().get(target).forEach(id -> config.forge().power(id).ifPresent(power ->
					options.add(new Option(power, new IconAura(weapon, new AuraLook(ForgeTier.ofLevel(target + 1), power.motion())))))));
		}
	}

	private Optional<ForgeRules.Weapon> group(GameConfig config) {
		return config.forge().weapon(weapon);
	}

	private int level() {
		return ForgeItems.data(weapon).level();
	}

	/** Índice do nível mostrado à esquerda: o que o jogador clicou ou o próximo. */
	private int target() {
		return viewed >= 0 ? viewed : Math.min(level(), ForgeTier.MAX_LEVEL - 1);
	}

	/* ---- Regras da tela ---- */

	private void say(Component text, int color) {
		message = text;
		messageColor = color;
	}

	private void refuse(Component text) {
		say(text, RED_HOT);
	}

	private void use(int hotbarSlot) {
		ItemStack stack = inventory().getItem(hotbarSlot);
		GameConfig config = ClientState.config();

		if (stack.isEmpty() || config == null) {
			return;
		} else if (chosen != null) {
			refuse(text("forge.busy"));
			return;
		}

		Optional<ForgeTier> core = ForgeItems.tierOfCore(stack);

		if (core.isPresent()) {
			useCore(core.get());
		} else if (config.forge().weapon(stack).isEmpty()) {
			refuse(Component.translatable("servidorsurvival.refusal.forge_not_a_weapon"));
		} else {
			slot = hotbarSlot;
			weapon = stack.copy();
			coreIn = false;
			viewed = -1;
			heat = 0;
			turnX = 0.12f;
			turnY = -0.45f;
			aura.reset();
			say(level() < ForgeTier.MAX_LEVEL ? text("forge.placed", weapon.getHoverName(), coreName(level() + 1)) : text("forge.placed_maxed", weapon.getHoverName()), WHITE);
			rebuildWidgets();
		}
	}

	private void useCore(ForgeTier tier) {
		if (weapon.isEmpty()) {
			refuse(text("forge.weapon_first"));
		} else if (level() == ForgeTier.MAX_LEVEL) {
			refuse(Component.translatable("servidorsurvival.refusal.forge_maxed"));
		} else if (tier.ordinal() != level()) {
			refuse(text("forge.wrong_core", coreName(level() + 1)));
		} else {
			coreIn = true;
			viewed = -1;
			say(text("forge.choose_hint"), tier.textColor());
			rebuildWidgets();
		}
	}

	private static Component coreName(int level) {
		return ForgeItems.core(ForgeTier.ofLevel(level)).getDefaultInstance().getHoverName();
	}

	/** Avisa antes das marteladas o que o servidor recusaria depois delas. */
	private void choose(GameConfig config, ForgeRules.Power power) {
		ServerPayloads.Profile profile = ClientState.profile();
		ForgeRules.Level cost = config.forge().level(ForgeTier.ofLevel(level() + 1));

		if (profile == null) {
			return;
		} else if (profile.level() < cost.level()) {
			refuse(Component.translatable("servidorsurvival.refusal.level_required", cost.level()));
			return;
		} else if (profile.balance() < cost.price()) {
			refuse(Component.translatable("servidorsurvival.refusal.insufficient_funds"));
			return;
		}

		chosen = power.id();
		hits = 0;
		heat = 1;
		say(text("forge.hot"), ForgeTier.ofLevel(level() + 1).textColor());
		rebuildWidgets();
	}

	private void swing(float x, float y) {
		if (chosen != null && !waiting && !sparks.swinging()) {
			sparks.swing(x, y);
		}
	}

	private void strike() {
		hits++;
		jolt = 0.16f;
		sparks.scatter(14 + hits * 8, 70 + hits * 18);
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ANVIL_PLACE, 0.9f + hits * 0.15f, 0.35f));

		if (hits < HITS) {
			heat = 1 - hits * 0.14f;
			say(hits == HITS - 1 ? text("forge.last_hit") : text("forge.more_hits", HITS - hits), ForgeTier.ofLevel(level() + 1).textColor());
			return;
		}

		waiting = true;
		ClientState.send(new ClientPayloads.ForgeWeapon(slot, BuiltInRegistries.ITEM.getKey(weapon.getItem()), level() + 1, chosen));
		rebuildWidgets();
	}

	@Override
	public void showNotice(ServerPayloads.Notice notice) {
		say(notice.message(), notice.success() ? GREEN : RED_HOT);

		if (waiting && !notice.success()) {
			finishForging();
		}
	}

	private void finishForging() {
		waiting = false;
		chosen = null;
		coreIn = false;
		rebuildWidgets();
	}

	/** Acompanha a arma de verdade no inventário, que é quem manda no que a tela mostra. */
	private void follow() {
		if (slot < 0) {
			return;
		}

		ItemStack current = inventory().getItem(slot);

		if (waiting) {
			if (ForgeItems.data(current).level() > level()) {
				weapon = current.copy();
				aura.reset();
				aura.burst();
				int color = ForgeTier.ofLevel(level()).color();
				sparks.scatter(ForgeSparks.SIDE / 2f, ForgeSparks.SIDE / 2f, 20 + 8 * level(), 90 + 10 * level(), new int[] {ARGB.scaleRGB(color, 0.6f), color, WHITE});
				finishForging();
			}
		} else if (!ItemStack.isSameItem(current, weapon)) {
			slot = -1;
			weapon = ItemStack.EMPTY;
			chosen = null;
			coreIn = false;
			viewed = -1;
			rebuildWidgets();
		} else if (!ItemStack.isSameItemSameComponents(current, weapon)) {
			weapon = current.copy();
		}
	}

	private Inventory inventory() {
		return minecraft.player.getInventory();
	}

	/* ---- Desenho ---- */

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int size = Math.max(width, height);
		graphics.blit(RenderPipelines.GUI_TEXTURED, SkillsScreen.BACKGROUND, (width - size) / 2, (height - size) / 2, 0, 0, size, size,
				SkillsScreen.BACKGROUND_SIZE, SkillsScreen.BACKGROUND_SIZE, SkillsScreen.BACKGROUND_SIZE, SkillsScreen.BACKGROUND_SIZE);
		graphics.fill(0, 0, width, SkillsScreen.BAR_HEIGHT, SkillsScreen.BAR_COLOR);

		if (ClientState.config() != null) {
			panel(graphics, PADDING);
			panel(graphics, width - PADDING - panelWidth);
		}
	}

	private void panel(GuiGraphicsExtractor graphics, int x) {
		graphics.fill(x, centerY, x + panelWidth, centerY + centerSize, PANEL_FILL);
		graphics.outline(x, centerY, panelWidth, centerSize, PANEL_EDGE);
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		follow();
		animate();
		int hovered = hoveredOption(mouseX, mouseY);
		drawDial(graphics, config);
		drawStage(graphics, hovered);
		drawPlan(graphics, config, hovered);
		drawWeapon(graphics, config, mouseX, mouseY);
		drawHotbar(graphics, mouseX, mouseY);
		boolean describing = chosen == null && hovered >= 0;
		graphics.centeredText(font, describing ? Component.literal(options.get(hovered).power.name() + ": " + options.get(hovered).power.description()) : message, width / 2, height - SLOT - 16,
				describing ? WHITE : messageColor);

		if (dragging >= 0 && dragged >= CLICK_DISTANCE) {
			graphics.nextStratum();
			graphics.item(inventory().getItem(dragging), mouseX - 8, mouseY - 8);
		}
	}

	private void animate() {
		long now = Util.getMillis();
		float seconds = Math.min(0.1f, (now - lastMillis) / 1000f);
		lastMillis = now;

		if (chosen == null) {
			heat = Math.max(0, heat - seconds * 0.75f);
		}

		if (chosen == null && !turning) {
			turnY += seconds * 0.3f;
		}

		jolt *= (float) Math.pow(0.001, seconds);
		dial += (level() * Mth.TWO_PI / ForgeTier.MAX_LEVEL - dial) * Math.min(1, seconds * 6);
	}

	/** A bússola da árvore: gira um passo por nível e acende os núcleos já usados. */
	private void drawDial(GuiGraphicsExtractor graphics, GameConfig config) {
		float middleX = centerX + centerSize / 2f;
		float middleY = centerY + centerSize / 2f;
		graphics.pose().pushMatrix();
		graphics.pose().translate(middleX, middleY);
		graphics.pose().rotate(dial);
		SkillsScreen.drawImage(graphics, SkillsScreen.CORE, new SkillTreeLayout.Point(0, 0), centerSize * 0.7f, ARGB.white(weapon.isEmpty() ? 0.8f : 0.3f));
		graphics.pose().popMatrix();

		for (int i = 1; i < ForgeTier.MAX_LEVEL; i++) {
			boolean lit = level() > i;
			int pieces = 8;

			for (int piece = 0; piece < pieces; piece++) {
				SkillsScreen.drawLine(graphics, onDial(i - 1 + (float) piece / pieces), onDial(i - 1 + (piece + 1f) / pieces), lit ? 8 : 5,
						lit ? ForgeTier.ofLevel(i + 1).color() : ARGB.color(0.6f, LINK_OFF));
			}
		}

		for (ForgeTier tier : ForgeTier.values()) {
			boolean next = !weapon.isEmpty() && tier.ordinal() == level() && chosen == null;
			boolean open = !weapon.isEmpty() && tier.ordinal() <= level();
			boolean master = tier == ForgeTier.MYTHIC;
			SkillTreeLayout.Point point = onDial(tier.ordinal());
			SkillsScreen.drawImage(graphics, master ? SkillsScreen.MASTER_NODE : SkillsScreen.NODE, point, nodeSize(tier), WHITE);
			// O núcleo que falta sobe e desce para dizer o que a Forja espera.
			float lift = next && !coreIn ? 1.5f * (float) Math.sin(Util.getMillis() / 260.0) : 0;
			SkillsScreen.drawIcon(graphics, ForgeItems.core(tier).getDefaultInstance(), new SkillTreeLayout.Point(point.x(), point.y() + lift), centerSize * 0.09f);

			if (!open) {
				SkillsScreen.drawImage(graphics, SkillsScreen.SHADE, point, nodeSize(tier) * (master ? 0.6f : 0.74f), ARGB.white(0.55f));
			}

			Component name = tier.displayName();
			int labelY = Math.round(point.y() + nodeSize(tier) * 0.42f);
			int half = font.width(name) / 2;
			graphics.fill((int) point.x() - half - 2, labelY - 1, (int) point.x() + half + 2, labelY + 8, 0xD908080E);
			graphics.centeredText(font, name, (int) point.x(), labelY, WHITE);
		}
	}

	private SkillTreeLayout.Point onDial(float index) {
		double angle = Math.toRadians(-90 + 60 * (index + 1));
		return new SkillTreeLayout.Point(centerX + centerSize * (0.5f + NODE_RADIUS * (float) Math.cos(angle)),
				centerY + centerSize * (0.5f + NODE_RADIUS * (float) Math.sin(angle)));
	}

	private float nodeSize(ForgeTier tier) {
		return centerSize * (tier == ForgeTier.MYTHIC ? 0.22f : 0.17f);
	}

	private void drawStage(GuiGraphicsExtractor graphics, int hovered) {
		if (weapon.isEmpty()) {
			graphics.centeredText(font, text("forge.empty"), width / 2, centerY + centerSize / 2 - 4, GRAY);
			return;
		}

		AuraLook look = null;

		if (chosen == null) {
			look = coreIn && hovered >= 0 ? new AuraLook(ForgeTier.ofLevel(level() + 1), options.get(hovered).power.motion()) : AuraLooks.of(weapon).orElse(null);
		}

		if (look != null && !look.equals(shown)) {
			aura.reset();
		}

		shown = look;
		ForgeStage.draw(graphics, centerX, centerY, centerSize, weapon, turnX + jolt, turnY, zoom, heat, look, aura);
		graphics.pose().pushMatrix();
		graphics.pose().translate(centerX, centerY);
		graphics.pose().scale((float) centerSize / ForgeSparks.SIDE);
		boolean hit = sparks.draw(graphics);
		graphics.pose().popMatrix();

		if (hit) {
			strike();
		}
	}

	private void drawPlan(GuiGraphicsExtractor graphics, GameConfig config, int hovered) {
		int x = PADDING + 6;
		int y = centerY + 6;

		if (weapon.isEmpty()) {
			graphics.text(font, title, x, y, GOLD);
			paragraph(graphics, text("forge.intro"), x, y + 14, GRAY);
			return;
		}

		int target = target();
		ForgeTier tier = ForgeTier.ofLevel(target + 1);
		String heading = chosen != null ? "anvil" : target < level() ? "done" : coreIn && target == level() ? "choose" : target == level() ? "next" : "future";
		graphics.text(font, text("forge." + heading), x, y, GOLD);
		graphics.text(font, tier.displayName(), x, y + LINE, WHITE);
		Component kind = text(target % 2 == 0 ? "forge.effect" : "forge.spell");
		graphics.text(font, kind, x + panelWidth - 12 - font.width(kind), y + LINE, GRAY);

		if (chosen != null) {
			line(graphics, x, y + 2 * LINE + 4, text("forge.hits"), text("forge.hits_of", hits, HITS), WHITE);
			return;
		}

		ForgeData data = ForgeItems.data(weapon);

		for (int i = 0; i < options.size(); i++) {
			drawOption(graphics, options.get(i), i, tier, i == hovered && canChoose(), target < level() && !data.powers().get(target).equals(options.get(i).power.id()));
		}

		ForgeRules.Level cost = config.forge().level(tier);
		ServerPayloads.Profile profile = ClientState.profile();
		boolean poor = profile != null && profile.balance() < cost.price();
		boolean low = profile != null && profile.level() < cost.level();
		int bottom = centerY + centerSize - COST_HEIGHT;

		if (target >= level()) {
			line(graphics, x, bottom, text("forge.item"), coreName(target + 1), tier.textColor());
			line(graphics, x, bottom + LINE, text("forge.money"), Component.literal(number(cost.price())), poor ? RED : WHITE);
			line(graphics, x, bottom + 2 * LINE, text("forge.level"), Component.literal(number(cost.level())), low ? RED : WHITE);
			writeFitted(graphics, cost.source(), x - left, bottom + 3 * LINE - top, panelWidth - 12, GRAY);
		}
	}

	private void drawOption(GuiGraphicsExtractor graphics, Option option, int index, ForgeTier tier, boolean highlighted, boolean lost) {
		int x = PADDING + 4;
		int y = optionY(index);
		int right = PADDING + panelWidth - 4;
		graphics.fill(x, y, right, y + optionHeight - 2, highlighted ? 0x2AFFFFFF : 0x10FFFFFF);
		graphics.outline(x, y, right - x, optionHeight - 2, highlighted ? tier.color() : 0x30FFFFFF);
		option.aura.draw(graphics, x + 6, y + (optionHeight - 2 - OPTION_ICON) / 2, OPTION_ICON);
		int textX = x + OPTION_ICON + 13;
		writeFitted(graphics, option.power.name(), textX - left, y + 2 - top, right - textX - 2, lost ? 0xFF6E6A78 : WHITE);
		// A fonte do jogo é larga para esta coluna, então a descrição vai em tamanho menor.
		graphics.pose().pushMatrix();
		graphics.pose().translate(textX, y + 12);
		graphics.pose().scale(0.75f);
		List<FormattedCharSequence> lines = font.split(Component.literal(option.power.description()), (int) ((right - textX - 2) / 0.75f));

		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			graphics.text(font, lines.get(i), 0, i * 10, lost ? 0xFF55515E : GRAY);
		}

		graphics.pose().popMatrix();
	}

	private int optionY(int index) {
		return centerY + OPTIONS_TOP + index * optionHeight;
	}

	private boolean canChoose() {
		return coreIn && target() == level() && chosen == null;
	}

	private int hoveredOption(double x, double y) {
		if (x < PADDING + 4 || x >= PADDING + panelWidth - 4 || options.isEmpty() || y < optionY(0)) {
			return -1;
		}

		int index = (int) (y - optionY(0)) / optionHeight;
		return index < options.size() ? index : -1;
	}

	private void drawWeapon(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		int x = width - PADDING - panelWidth + 6;
		int y = centerY + 6;
		graphics.text(font, text("forge.your_weapon"), x, y, GOLD);

		if (weapon.isEmpty()) {
			paragraph(graphics, text("forge.no_weapon"), x, y + 14, GRAY);
			return;
		}

		ForgeData data = ForgeItems.data(weapon);
		ForgeTier tier = data.level() == 0 ? null : ForgeTier.ofLevel(data.level());
		writeFitted(graphics, weapon.getHoverName().getString(), x - left, y + LINE - top, panelWidth - 12, tier == null ? WHITE : tier.textColor());
		line(graphics, x, y + 2 * LINE + 2, text("forge.rarity"), tier == null ? text("forge.no_rarity") : tier.displayName(), WHITE);
		String bonusName = group(config).map(ForgeRules.Weapon::bonusName).orElse("");
		Component bonus = tier == null ? text("forge.no_bonus") : Component.literal("+" + number(Math.round(config.forge().level(tier).bonusPercent())) + "%");
		line(graphics, x, y + 3 * LINE + 2, text("forge.bonus"), bonus, WHITE);

		if (tier != null) {
			writeFitted(graphics, bonusName, x - left, y + 4 * LINE - top, panelWidth - 12, GRAY);
		}

		boolean choosesMotion = AuraLooks.of(weapon).filter(AuraLook::moves).isPresent();

		for (int i = 0; i < data.level(); i++) {
			int lineY = powerY(i);
			ForgeTier forged = ForgeTier.ofLevel(i + 1);

			if (choosesMotion && hoveredPower(mouseX, mouseY) == i) {
				graphics.fill(x - 3, lineY - 2, x + panelWidth - 9, lineY + 9, 0x24FFFFFF);
			}

			if (choosesMotion && data.motion() == i) {
				graphics.fill(x - 3, lineY - 2, x - 1, lineY + 9, forged.color());
			}

			writeFitted(graphics, config.forge().power(data.powers().get(i)).map(ForgeRules.Power::name).orElse(data.powers().get(i)), x + 2 - left, lineY - top, panelWidth - 16,
					forged.textColor());
		}

		if (data.level() > 0) {
			paragraph(graphics, text(choosesMotion ? "forge.motion_hint" : "forge.motion_locked"), x, powerY(data.level()) + 4, GRAY);
		}
	}

	private int powerY(int index) {
		return centerY + 6 + 5 * LINE + 6 + index * 12;
	}

	private int hoveredPower(double x, double y) {
		int index = Math.floorDiv((int) y - powerY(0) + 2, 12);
		boolean inside = x >= width - PADDING - panelWidth && x < width - PADDING;
		return inside && index >= 0 && index < level() ? index : -1;
	}

	private void drawHotbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = (width - 9 * SLOT) / 2;
		int y = height - SLOT - 4;
		graphics.fill(x - 2, y - 2, x + 9 * SLOT + 2, y + SLOT + 2, 0xE008080E);
		graphics.outline(x - 2, y - 2, 9 * SLOT + 4, SLOT + 4, 0xFF55505F);

		for (int i = 0; i < 9; i++) {
			int slotX = x + i * SLOT;
			boolean hovered = slotAt(mouseX, mouseY) == i;
			graphics.outline(slotX, y, SLOT, SLOT, hovered ? WHITE : 0xFF35313F);
			ItemStack stack = inventory().getItem(i);

			if (stack.isEmpty() || i == dragging && dragged >= CLICK_DISTANCE) {
				continue;
			}

			graphics.item(stack, slotX + 2, y + 2);
			graphics.itemDecorations(font, stack, slotX + 2, y + 2);

			if (i == slot) {
				graphics.fill(slotX + 1, y + 1, slotX + SLOT - 1, y + SLOT - 1, 0xB008080E);
			} else if (hovered && dragging < 0) {
				graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY);
			}
		}
	}

	private void line(GuiGraphicsExtractor graphics, int x, int y, Component label, Component value, int color) {
		graphics.text(font, label, x, y, GRAY);
		graphics.text(font, value, x + panelWidth - 12 - font.width(value), y, color);
	}

	private void paragraph(GuiGraphicsExtractor graphics, Component text, int x, int y, int color) {
		List<FormattedCharSequence> lines = font.split(text, panelWidth - 12);

		for (int i = 0; i < lines.size(); i++) {
			graphics.text(font, lines.get(i), x, y + i * 10, color);
		}
	}

	/* ---- Mouse ---- */

	private int slotAt(double x, double y) {
		int startX = (width - 9 * SLOT) / 2;
		int startY = height - SLOT - 4;
		return x >= startX && x < startX + 9 * SLOT && y >= startY && y < startY + SLOT ? (int) (x - startX) / SLOT : -1;
	}

	private boolean onStage(double x, double y) {
		return Math.hypot(x - centerX - centerSize / 2.0, y - centerY - centerSize / 2.0) < centerSize * 0.33;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		} else if (event.button() != 0 || ClientState.config() == null) {
			return false;
		}

		dragged = 0;
		int pressedSlot = slotAt(event.x(), event.y());
		int option = hoveredOption(event.x(), event.y());
		int power = hoveredPower(event.x(), event.y());

		if (pressedSlot >= 0) {
			dragging = inventory().getItem(pressedSlot).isEmpty() ? -1 : pressedSlot;
		} else if (onStage(event.x(), event.y())) {
			turning = true;
		} else if (option >= 0 && canChoose()) {
			choose(ClientState.config(), options.get(option).power);
		} else if (power >= 0 && AuraLooks.of(weapon).filter(AuraLook::moves).isPresent()) {
			ClientState.send(new ClientPayloads.ForgeMotion(slot, BuiltInRegistries.ITEM.getKey(weapon.getItem()), power));
		} else {
			viewTier(event.x(), event.y());
		}

		return true;
	}

	private void viewTier(double x, double y) {
		if (weapon.isEmpty() || chosen != null) {
			return;
		}

		for (ForgeTier tier : ForgeTier.values()) {
			SkillTreeLayout.Point point = onDial(tier.ordinal());

			if (Math.hypot(point.x() - x, point.y() - y) < nodeSize(tier) / 2) {
				viewed = tier.ordinal();
				rebuildWidgets();
			}
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double movedX, double movedY) {
		dragged += Math.abs(movedX) + Math.abs(movedY);

		if (turning) {
			turnY += (float) movedX * 0.02f;
			turnX = Mth.clamp(turnX + (float) movedY * 0.02f, -1.4f, 1.4f);
		}

		return turning || dragging >= 0 || super.mouseDragged(event, movedX, movedY);
	}

	/** Clicar no item e arrastar até a Forja dão no mesmo; arrastar para fora desiste. */
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		int released = dragging;
		boolean struck = turning && dragged < CLICK_DISTANCE;
		dragging = -1;
		turning = false;

		if (released >= 0 && (dragged < CLICK_DISTANCE || onStage(event.x(), event.y()))) {
			use(released);
		} else if (struck) {
			float scale = (float) ForgeSparks.SIDE / centerSize;
			swing((float) (event.x() - centerX) * scale, (float) (event.y() - centerY) * scale);
		}

		return released >= 0 || struck || super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		zoom = Mth.clamp(zoom * (float) Math.pow(1.08, scrollY), 0.7f, 1.3f);
		return true;
	}

	/* ---- Pontos da tela usados pelos testes ---- */

	public ScreenPosition slotPosition(int index) {
		return new ScreenPosition((width - 9 * SLOT) / 2 + index * SLOT + SLOT / 2, height - 4 - SLOT / 2);
	}

	public ScreenPosition stagePosition() {
		return new ScreenPosition(centerX + centerSize / 2, centerY + centerSize / 2);
	}

	public ScreenPosition optionPosition(int index) {
		return new ScreenPosition(PADDING + panelWidth / 2, optionY(index) + optionHeight / 2);
	}

	public ScreenPosition powerPosition(int index) {
		return new ScreenPosition(width - PADDING - panelWidth / 2, powerY(index) + 4);
	}
}
