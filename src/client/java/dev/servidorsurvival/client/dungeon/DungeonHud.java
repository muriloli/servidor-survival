package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.dungeon.play.Say;
import dev.servidorsurvival.network.DungeonPayloads;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** O que aparece durante a partida: objetivo, medidor, avisos e a bolsa. O tempo e as regras ficam no mapa. */
final class DungeonHud {
	private static final int WHITE = 0xFFFFFFFF, GRAY = 0xFFC8CCD4, GOLD = 0xFFFFC94D, RED = 0xFFFF6B5E;
	/** O objetivo ocupa o lugar da barra de chefe, que nunca aparece junto com ele. */
	private static final int GOAL_TOP = 6, METER_TOP = 30;
	private static final int BAR_WIDTH = 120;
	private static final int TITLE_TICKS = 36, TEXT_TICKS = 64, FADE = 8;
	private static final int FOUND_TICKS = 100;
	private static final int MOST_FOUND = 6;
	private static final int MOST_WAITING = 2;
	private static final double ALARM = 0.6;
	static final Map<String, Item> KEYS = Map.of("cobre", Items.COPPER_INGOT, "ferro", Items.IRON_INGOT, "ouro", Items.GOLD_INGOT, "esmeralda", Items.EMERALD);

	private record Row(ItemStack item, int until) {
	}

	private static final Deque<DungeonPayloads.Message> MESSAGES = new ArrayDeque<>();
	private static final List<Row> FOUND = new ArrayList<>();
	private static DungeonPayloads.@Nullable Message message;
	private static int messageAge;

	private DungeonHud() {
	}

	static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, ServidorSurvival.id("dungeon"), DungeonHud::draw);
	}

	static void clear() {
		MESSAGES.clear();
		FOUND.clear();
		message = null;
	}

	static void message(DungeonPayloads.Message next) {
		MESSAGES.add(next);
		while (MESSAGES.size() > MOST_WAITING) {
			MESSAGES.removeFirst();
		}
	}

	static void found(DungeonPayloads.Found found) {
		found.items().forEach(item -> FOUND.add(new Row(item, DungeonState.ticks() + FOUND_TICKS)));
		while (FOUND.size() > MOST_FOUND) {
			FOUND.removeFirst();
		}
	}

	static void tick() {
		FOUND.removeIf(row -> row.until < DungeonState.ticks());
		messageAge++;
		if (message == null || messageAge >= length(message)) {
			message = MESSAGES.poll();
			messageAge = 0;
		}
	}

	private static int length(DungeonPayloads.Message message) {
		return message.text().getString().isEmpty() ? TITLE_TICKS : TEXT_TICKS;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		DungeonPayloads.Status status = DungeonState.status();
		if (status == null || player == null || client.gui.hud.isHidden()) {
			return;
		}
		Font font = client.font;
		int middle = graphics.guiWidth() / 2;
		drawMessage(graphics, font, middle, delta.getGameTimeDeltaPartialTick(false));
		if (status.goal().isPresent()) {
			drawMeter(graphics, font, status.goal().get(), middle, GOAL_TOP, 0);
		}
		if (status.meter().isPresent()) {
			drawMeter(graphics, font, status.meter().get(), middle, METER_TOP, player.getViewYRot(delta.getGameTimeDeltaPartialTick(false)));
		}
		if (status.prompt().isPresent() && client.gui.screen() == null) {
			graphics.centeredText(font, status.prompt().get(), middle, graphics.guiHeight() / 2 + 14, WHITE);
		}
		drawPouch(graphics, font, status.pouch());
		drawFound(graphics, font);
	}

	private static void drawMessage(GuiGraphicsExtractor graphics, Font font, int middle, float partial) {
		if (message == null) {
			return;
		}
		float age = messageAge + partial, alpha = Mth.clamp(Math.min(age, length(message) - age) / FADE, 0, 1);
		if (alpha < 0.05F) {
			return;
		}
		int top = graphics.guiHeight() / 4;
		graphics.pose().pushMatrix();
		graphics.pose().translate(middle, top);
		graphics.pose().scale(2, 2);
		graphics.centeredText(font, message.title(), 0, 0, ARGB.color(alpha, WHITE));
		graphics.pose().popMatrix();
		int y = top + 22;
		for (var line : font.split(message.text(), Math.min(300, graphics.guiWidth() - 20))) {
			graphics.centeredText(font, line, middle, y, ARGB.color(alpha, GRAY));
			y += 10;
		}
	}

	/** O texto e, quando existe, a barra ou a seta que gira com o olhar do jogador. */
	private static void drawMeter(GuiGraphicsExtractor graphics, Font font, DungeonPayloads.Meter meter, int middle, int y, float yaw) {
		Component label = meter.count() < 0 ? meter.label() : Say.of("hud.count", meter.label(), meter.count());
		boolean alarm = meter.danger() && meter.value() > ALARM;
		graphics.centeredText(font, label, middle, y, alarm ? RED : WHITE);
		if (meter.value() >= 0) {
			int left = middle - BAR_WIDTH / 2;
			graphics.fill(left - 1, y + 10, left + BAR_WIDTH + 1, y + 15, 0xA0101216);
			graphics.fill(left, y + 11, left + Math.round(BAR_WIDTH * Math.min(1, meter.value())), y + 14, alarm ? RED : meter.danger() ? GOLD : GRAY);
		}
		if (meter.angle() > -100) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(middle, y + 18);
			graphics.pose().rotate(-meter.angle() - yaw * Mth.DEG_TO_RAD);
			for (int row = 0; row < 5; row++) {
				graphics.fill(-row, row - 6, row + 1, row - 5, GOLD);
			}
			graphics.fill(-1, -1, 2, 6, GOLD);
			graphics.pose().popMatrix();
		}
	}

	/** Duas linhas à esquerda da hotbar, embaixo do chat. */
	private static void drawPouch(GuiGraphicsExtractor graphics, Font font, DungeonPayloads.Pouch pouch) {
		int y = graphics.guiHeight() - 19, x = 4;
		x = entry(graphics, font, Items.HONEY_BOTTLE, Say.of("hud.flasks", pouch.flasks(), DungeonKeys.FLASK.getTranslatedKeyMessage()), x, y, pouch.flasks() == 0);
		entry(graphics, font, Items.GOLD_NUGGET, Component.literal(String.valueOf(pouch.coins())), x, y, false);
		x = 4;
		y -= 18;
		if (pouch.sealsNeeded() > 0) {
			x = entry(graphics, font, Items.RESPAWN_ANCHOR, Say.of("hud.seals", pouch.seals(), pouch.sealsNeeded()), x, y, false);
		}
		if (pouch.souls() > 0) {
			x = entry(graphics, font, Items.GHAST_TEAR, Component.literal(String.valueOf(pouch.souls())), x, y, false);
		}
		for (String key : pouch.keys()) {
			graphics.item(new ItemStack(KEYS.getOrDefault(key, Items.TRIAL_KEY)), x, y);
			x += 15;
		}
		if (pouch.bossKey()) {
			graphics.item(new ItemStack(Items.OMINOUS_TRIAL_KEY), x, y);
		}
	}

	private static int entry(GuiGraphicsExtractor graphics, Font font, Item item, Component text, int x, int y, boolean faded) {
		graphics.item(new ItemStack(item), x, y);
		graphics.text(font, text, x + 17, y + 5, faded ? 0xFF8A8F99 : WHITE);
		return x + 23 + font.width(text);
	}

	private static void drawFound(GuiGraphicsExtractor graphics, Font font) {
		int y = graphics.guiHeight() / 2 - FOUND.size() * 9;
		for (Row row : FOUND) {
			Component name = row.item.getCount() > 1 ? Say.of("loot.many", row.item.getCount(), row.item.getHoverName()) : row.item.getHoverName();
			int x = graphics.guiWidth() - 24;
			graphics.item(row.item, x, y);
			graphics.text(font, name, x - 4 - font.width(name), y + 4, WHITE);
			y += 18;
		}
	}
}
