package dev.servidorsurvival.client.bag;

import dev.servidorsurvival.bag.ItemCategory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/** A ficha do item escolhido: nome, tipo, texto, o que outros mods contam dele e os números. */
final class ItemCard {
	private static final List<String> OWN_STATS = List.of("attribute.name.armor", "attribute.name.armor_toughness", "attribute.name.attack_damage",
			"attribute.name.attack_speed");
	private static final String STATS_HEADER = "item.modifiers.";
	private static final int BUNDLE_COLUMNS = 8;

	private final Font font = Minecraft.getInstance().font;
	private final BagLayout layout;
	private final Component title;
	private final List<FormattedCharSequence> kind = new ArrayList<>();
	private final List<FormattedCharSequence> body = new ArrayList<>();
	private final List<FormattedCharSequence> details = new ArrayList<>();
	private final List<FormattedCharSequence> stats = new ArrayList<>();
	private List<ItemStack> contents = List.of();
	private int chosen = -1;

	private ItemCard(BagLayout layout, Component title) {
		this.layout = layout;
		this.title = title;
	}

	static ItemCard empty(BagLayout layout, Component place) {
		ItemCard card = new ItemCard(layout, place);
		card.wrap(card.body, BagText.of("nothing_worn"));
		return card;
	}

	static ItemCard recipe(BagLayout layout, RecipePanel.RecipeNeeds needs) {
		ItemCard card = new ItemCard(layout, needs.result().getHoverName());
		needs.lines().forEach(line -> card.wrap(card.body, line));
		return card;
	}

	/** {@code place} é onde o item está em uso, ou nulo se estiver guardado. */
	static ItemCard item(BagLayout layout, ItemStack stack, @Nullable Component place, boolean result, boolean brief) {
		Minecraft client = Minecraft.getInstance();
		ItemCard card = new ItemCard(layout, stack.getHoverName());

		if (!brief) {
			Component kind = result ? BagText.of("result") : place != null ? place : BagText.of("kind_" + ItemCategory.of(stack).name().toLowerCase(Locale.ROOT));
			card.wrap(card.kind, stack.getCount() > 1 ? BagText.of("kind_units", kind, stack.getCount()) : kind);
			Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
			String key = "servidorsurvival.item_text." + id.getNamespace() + "." + id.getPath();

			if (Language.getInstance().has(key)) {
				card.wrap(card.body, Component.translatable(key));
			}

			tooltip(client, stack).forEach(line -> card.wrap(card.details, line));
			BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);

			if (bundle != null) {
				card.contents = bundle.itemCopyStream().toList();
				card.chosen = bundle.getSelectedItemIndex();
			}
		}

		Component stats = stats(client.player, stack, place != null);

		if (!stats.getString().isEmpty()) {
			card.wrap(card.stats, stats);
		}

		return card;
	}

	/** O texto que o jogo e os mods mostrariam, sem o nome e sem os números que a ficha já conta. */
	private static List<Component> tooltip(Minecraft client, ItemStack stack) {
		List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(client, stack));

		if (!lines.isEmpty()) {
			lines.removeFirst();
		}

		lines.removeIf(line -> OWN_STATS.stream().anyMatch(stat -> mentions(line, stat, false)));

		for (int i = lines.size() - 1; i >= 0; i--) {
			boolean last = i == lines.size() - 1;
			boolean blank = lines.get(i).getString().isBlank();

			if (blank || mentions(lines.get(i), STATS_HEADER, true) && (last || mentions(lines.get(i + 1), STATS_HEADER, true))) {
				lines.remove(i);
			}
		}

		return lines;
	}

	private static boolean mentions(Component line, String key, boolean prefix) {
		if (line.getContents() instanceof TranslatableContents text) {
			if (prefix ? text.getKey().startsWith(key) : text.getKey().equals(key)) {
				return true;
			}

			for (Object argument : text.getArgs()) {
				if (argument instanceof Component component && mentions(component, key, prefix)) {
					return true;
				}
			}
		}

		return line.getSiblings().stream().anyMatch(sibling -> mentions(sibling, key, prefix));
	}

	private static Component stats(Player player, ItemStack stack, boolean worn) {
		List<Component> parts = new ArrayList<>();
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		double armor = sum(stack, Attributes.ARMOR);

		if (equippable != null && armor > 0) {
			int now = player.getArmorValue();
			double next = now - sum(player.getItemBySlot(equippable.slot()), Attributes.ARMOR) + armor;
			parts.add(worn ? BagText.of("armor_worn", BagText.decimal(armor), now) : BagText.of("armor_next", BagText.decimal(armor), now, BagText.decimal(Math.min(20, next))));
		} else if (sum(stack, Attributes.ATTACK_DAMAGE) > 0) {
			double damage = player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + sum(stack, Attributes.ATTACK_DAMAGE);
			double speed = player.getAttributeBaseValue(Attributes.ATTACK_SPEED) + sum(stack, Attributes.ATTACK_SPEED);
			parts.add(BagText.of("damage", BagText.decimal(damage), BagText.decimal(speed)));
		}

		FoodProperties food = stack.get(DataComponents.FOOD);

		if (food != null) {
			parts.add(BagText.of("food", food.nutrition()));
		}

		if (stack.isDamageableItem()) {
			parts.add(BagText.of("uses", BagText.number(stack.getMaxDamage() - stack.getDamageValue()), BagText.number(stack.getMaxDamage())));
		}

		return parts.stream().reduce((all, part) -> Component.empty().append(all).append(". ").append(part)).orElse(Component.empty());
	}

	private static double sum(ItemStack stack, Holder<Attribute> attribute) {
		return stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers().stream()
				.filter(entry -> entry.attribute().equals(attribute) && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE)
				.mapToDouble(entry -> entry.modifier().amount()).sum();
	}

	private void wrap(List<FormattedCharSequence> lines, Component text) {
		lines.addAll(font.split(text, (layout.cardWidth - paddingX() * 2) / layout.text));
	}

	private int paddingX() {
		return layout.scaled(18);
	}

	private int paddingY() {
		return layout.scaled(16);
	}

	private int line() {
		return 9 * layout.text + layout.text;
	}

	private int titleSize() {
		int big = layout.text + 1;
		return font.width(title) * big <= layout.cardWidth - paddingX() * 2 ? big : layout.text;
	}

	private int bundleCell() {
		return layout.scaled(42);
	}

	private int bundleHeight() {
		return contents.isEmpty() ? 0 : ((Math.min(contents.size(), BUNDLE_COLUMNS * 2) - 1) / BUNDLE_COLUMNS + 1) * (bundleCell() + 4) + 6;
	}

	int height() {
		int spaces = (body.isEmpty() ? 0 : 5) + (details.isEmpty() ? 0 : 5) + (stats.isEmpty() ? 0 : 8);
		return paddingY() * 2 + titleSize() * 9 + 3 + (kind.size() + body.size() + details.size() + stats.size()) * line() + spaces + bundleHeight();
	}

	void draw(BagPainter painter, int x, int y, int height) {
		painter.panel(x, y, layout.cardWidth, height, BagPainter.GLASS);
		int left = x + paddingX();
		int lineY = y + paddingY();
		int statsY = y + height - paddingY() - stats.size() * line() + layout.text;
		painter.text(title, left, lineY, titleSize(), BagPainter.INK);
		lineY = lines(painter, kind, left, lineY + titleSize() * 9 + 3, statsY, BagPainter.SOFT);

		if (!body.isEmpty()) {
			lineY = lines(painter, body, left, lineY + 5, statsY, BagPainter.INK);
		}

		for (int i = 0; i < Math.min(contents.size(), BUNDLE_COLUMNS * 2); i++) {
			int cell = bundleCell();
			int cellX = left + i % BUNDLE_COLUMNS * (cell + 4);
			int cellY = lineY + 6 + i / BUNDLE_COLUMNS * (cell + 4);
			painter.slot(cellX, cellY, cell, cell, i == chosen ? BagPainter.COPPER : BagPainter.SLOT);
			painter.stack(contents.get(i), cellX, cellY, cell, BagPainter.count(contents.get(i)));
		}

		lineY += bundleHeight();

		if (!details.isEmpty()) {
			lines(painter, details, left, lineY + 5, statsY, BagPainter.SOFT);
		}

		lines(painter, stats, left, statsY, y + height, BagPainter.COPPER);
	}

	private int lines(BagPainter painter, List<FormattedCharSequence> lines, int x, int y, int limit, int color) {
		for (FormattedCharSequence line : lines) {
			if (y + 8 * layout.text > limit) {
				break;
			}

			painter.text(line, x, y, layout.text, color);
			y += line();
		}

		return y;
	}

	static @Nullable Component placeOf(@Nullable EquipmentSlot slot) {
		return slot == null ? null : BagText.of("slot_" + slot.getName());
	}
}
