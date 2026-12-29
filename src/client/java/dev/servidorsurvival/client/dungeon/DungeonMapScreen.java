package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.dungeon.play.Say;
import dev.servidorsurvival.dungeon.world.Site;
import dev.servidorsurvival.network.DungeonPayloads;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Mapa do que já foi visto, com o tempo e as regras da masmorra. */
final class DungeonMapScreen extends DungeonScreen {
	private static final int SEEN = 0xFF3C424B, FIGHT = 0xFFB0584A, DONE = 0xFF8B9099, PATH = 0xFF5C636D, OUTLINE = 0xFF20242B, HERE = 0xFFFFE08A;
	private static final int HEAD = 24;
	private static final int FOOT = 30;
	private static final Map<String, Item> ICONS = Map.of("entrada", Items.CRYING_OBSIDIAN, "fonte", Items.WATER_BUCKET, "mercador", Items.EMERALD, "altar", Items.ENCHANTING_TABLE,
			"selo", Items.RESPAWN_ANCHOR, "tesouro", Items.CHEST, "final", Items.IRON_SWORD, "chefe", Items.WITHER_SKELETON_SKULL, "minichefe", Items.SKELETON_SKULL);

	private final DungeonPayloads.Enter entered;
	private float zoom;
	private double originX, originZ;

	DungeonMapScreen() {
		super(Say.plain(DungeonState.entered().name()).withColor(DungeonState.entered().color()));
		entered = DungeonState.entered();
	}

	@Override
	protected void init() {
		panel(380, 250);
	}

	@Override
	public void tick() {
		if (DungeonState.entered() == null) {
			onClose();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		DungeonPayloads.MapView map = DungeonState.map();
		if (map != null && !map.rooms().isEmpty()) {
			place(map);
			graphics.enableScissor(left + 1, top + HEAD, left + panelWidth - 1, top + panelHeight - FOOT);
			map.paths().forEach(path -> drawPath(graphics, path));
			map.rooms().stream().sorted((a, b) -> b.rx() * b.rz() - a.rx() * a.rz()).forEach(room -> drawRoom(graphics, room));
			map.paths().forEach(path -> drawLock(graphics, path));
			drawPlayer(graphics, minecraft.player);
			graphics.disableScissor();
		}
		drawFoot(graphics);
	}

	/** Encaixa tudo o que já foi visto no espaço do painel. */
	private void place(DungeonPayloads.MapView map) {
		int west = Integer.MAX_VALUE, east = Integer.MIN_VALUE, north = Integer.MAX_VALUE, south = Integer.MIN_VALUE;
		for (DungeonPayloads.RoomView room : map.rooms()) {
			west = Math.min(west, room.x() - room.rx());
			east = Math.max(east, room.x() + room.rx() + 1);
			north = Math.min(north, room.z() - room.rz());
			south = Math.max(south, room.z() + room.rz() + 1);
		}
		int wide = panelWidth - 24, high = panelHeight - HEAD - FOOT - 12;
		zoom = Math.clamp(Math.min((float) wide / (east - west + 12), (float) high / (south - north + 12)), 0.2F, 4);
		originX = left + panelWidth / 2.0 - (west + east) / 2.0 * zoom;
		originZ = top + HEAD + 6 + high / 2.0 - (north + south) / 2.0 * zoom;
	}

	private int x(double x) {
		return (int) Math.round(originX + x * zoom);
	}

	private int z(double z) {
		return (int) Math.round(originZ + z * zoom);
	}

	private void drawPath(GuiGraphicsExtractor graphics, DungeonPayloads.PathView path) {
		List<Integer> points = path.points();
		for (int i = 0; i + 1 < points.size(); i += 2) {
			graphics.fill(x(points.get(i) - 1), z(points.get(i + 1) - 1), x(points.get(i) + 2), z(points.get(i + 1) + 2), PATH);
		}
	}

	private void drawRoom(GuiGraphicsExtractor graphics, DungeonPayloads.RoomView room) {
		int x0 = x(room.x() - room.rx()), z0 = z(room.z() - room.rz()), x1 = x(room.x() + room.rx() + 1), z1 = z(room.z() + room.rz() + 1);
		graphics.fill(x0, z0, x1, z1, room.state() == 0 ? SEEN : room.state() == 1 ? FIGHT : DONE);
		graphics.outline(x0, z0, x1 - x0, z1 - z0, OUTLINE);
		Item icon = ICONS.get(room.kind());
		if (icon != null) {
			icon(graphics, icon, (x0 + x1) / 2, (z0 + z1) / 2);
		}
	}

	private void drawLock(GuiGraphicsExtractor graphics, DungeonPayloads.PathView path) {
		Item icon = lock(path.lock());
		int points = path.points().size() / 2;
		if (icon != null && points > 0) {
			icon(graphics, icon, x(path.points().get(points / 2 * 2) + 0.5), z(path.points().get(points / 2 * 2 + 1) + 0.5));
		}
	}

	private static @Nullable Item lock(String lock) {
		return lock.isEmpty() ? null : "boss".equals(lock) ? Items.OMINOUS_TRIAL_KEY : DungeonHud.KEYS.get(lock);
	}

	private static void icon(GuiGraphicsExtractor graphics, Item item, int x, int y) {
		graphics.item(new ItemStack(item), x - 8, y - 8);
	}

	private void drawPlayer(GuiGraphicsExtractor graphics, LocalPlayer player) {
		graphics.nextStratum();
		graphics.pose().pushMatrix();
		graphics.pose().translate(x(Mth.positiveModulo(player.getX(), Site.SPACING)), z(player.getZ()));
		graphics.pose().rotate((player.getYRot() + 180) * Mth.DEG_TO_RAD);
		for (int row = 0; row < 7; row++) {
			graphics.fill(-row / 2 - 1, row - 4, row / 2 + 1, row - 3, HERE);
		}
		graphics.pose().popMatrix();
	}

	private void drawFoot(GuiGraphicsExtractor graphics) {
		DungeonPayloads.Status status = DungeonState.status();
		int y = top + panelHeight - FOOT + 6;
		Component about = Say.of("map.about", entered.rarity(), entered.level());
		graphics.text(font, about, left + 10, y, GRAY);
		if (status != null) {
			Component time = Say.of("map.time", clock(status.pouch().seconds()), clock(status.pouch().limit()));
			graphics.text(font, time, left + panelWidth - 10 - font.width(time), y, status.pouch().seconds() > status.pouch().limit() ? GRAY : GOLD);
		}
		if (!entered.rules().isEmpty()) {
			graphics.text(font, String.join(", ", entered.rules()), left + 10, y + 11, GRAY);
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (DungeonKeys.MAP.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
