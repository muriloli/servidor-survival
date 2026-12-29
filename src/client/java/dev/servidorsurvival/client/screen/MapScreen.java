package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.BookArt;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.client.map.MapArt;
import dev.servidorsurvival.client.map.MapAtlas;
import dev.servidorsurvival.client.map.MapTiles;
import dev.servidorsurvival.client.map.Place;
import dev.servidorsurvival.client.map.Stamp;
import dev.servidorsurvival.client.map.Surveyor;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.joml.Vector2i;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** Mapa do que o jogador já explorou, nas duas páginas. O papel continua em branco onde ele nunca esteve. */
public final class MapScreen extends BookScreen {
	private static final int MAP_X = 12;
	private static final int MAP_Y = 9;
	private static final int MAP_WIDTH = 336;
	private static final int MAP_HEIGHT = 186;
	private static final double[] BLOCKS_PER_POINT = {0.5, 1, 2, 4, 8};
	private static final int RULER = 50;
	private static final int REFRESH_TICKS = 40;
	private static final int TRAIL_GAP = 5;
	private static final int DASH_STEP = 8;
	private static final int TRAIL_COLOR = 0xC09C2418;

	private static final int COMPASS_X = MAP_X + MAP_WIDTH - MapArt.COMPASS_WIDTH - 4;
	private static final int COMPASS_Y = MAP_Y + MAP_HEIGHT - MapArt.COMPASS_HEIGHT - 2;
	private static final int SLIP_WIDTH = 132;
	private static final int SLIP_HEIGHT = 65;
	private static final int SLIP_X = MAP_X + MAP_WIDTH - SLIP_WIDTH - 5;
	private static final int SLIP_Y = MAP_Y + 5;
	private static final int STAMP_STEP = 20;
	private static final int CORNER = 90;
	private static final int FOOTER_FROM_FOLD = 82;
	private static final int MAX_NOTE_LENGTH = 24;

	/** Escritos no papel que ainda está em branco, um a cada área deste tamanho. */
	private static final int WRITING_STEP_X = 230;
	private static final int WRITING_STEP_Y = 130;

	private static int zoom = 1;

	/** Lugar que mostra uma dica com o mouse em cima. */
	private record Spot(int x, int y, int width, int height, List<Component> tip, @Nullable Place place) {
	}

	private final List<Spot> spots = new ArrayList<>();
	private double centerX;
	private double centerZ;
	private int ticks;
	private @Nullable Vector2i restingMouse;

	private ServerPayloads.@Nullable MapInfo indexed;
	private final Set<ChunkPos> ownLand = new HashSet<>();
	private final Set<ChunkPos> land = new HashSet<>();

	private @Nullable Place draft;
	private @Nullable Place edited;
	private @Nullable EditBox nameField;

	public MapScreen() {
		super(Chapter.MAP);
		centerOnPlayer();
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.MAP);
	}

	@Override
	public void tick() {
		if (++ticks % REFRESH_TICKS == 0) {
			requestData();
		}
	}

	/** O mapa lê os dados novos a cada quadro. Montar de novo apagaria a anotação que está sendo escrita. */
	@Override
	public void dataChanged() {
		if (children().stream().noneMatch(Paper.class::isInstance)) {
			super.dataChanged();
		}
	}

	private void centerOnPlayer() {
		LocalPlayer player = Minecraft.getInstance().player;
		centerX = player.getX();
		centerZ = player.getZ();
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		page.outline(MAP_X - 3, MAP_Y - 3, MAP_WIDTH + 6, MAP_HEIGHT + 6, Ink.SEPIA);
		page.outline(MAP_X - 1, MAP_Y - 1, MAP_WIDTH + 2, MAP_HEIGHT + 2, Ink.SEPIA);
	}

	@Override
	protected void build(GameConfig config) {
		MapAtlas atlas = Surveyor.atlas();

		if (atlas != null) {
			MapTiles.prepare(view(atlas));
		}

		// O papel é desenhado antes de tudo, mas só recebe o clique que nada em cima dele quis.
		Paper paper = addRenderableOnly(new Paper());

		if (draft != null) {
			buildSlip();
		}

		area(text("map_center"), COMPASS_X, COMPASS_Y, MapArt.COMPASS_WIDTH, MapArt.COMPASS_HEIGHT, this::centerOnPlayer);
		addWidget(paper);
	}

	/* ---- Medidas ---- */

	private static double blocksPerPoint() {
		return BLOCKS_PER_POINT[zoom];
	}

	private MapTiles.View view(MapAtlas atlas) {
		return new MapTiles.View(atlas, blocksPerPoint(), firstX(), firstZ(), MAP_WIDTH + 1, MAP_HEIGHT + 1);
	}

	private double exactFirstX() {
		return centerX / blocksPerPoint() - MAP_WIDTH / 2.0;
	}

	private double exactFirstZ() {
		return centerZ / blocksPerPoint() - MAP_HEIGHT / 2.0;
	}

	private int firstX() {
		return (int) Math.floor(exactFirstX());
	}

	private int firstZ() {
		return (int) Math.floor(exactFirstZ());
	}

	/** Do mundo para a dupla de páginas. */
	private int pageX(double blockX) {
		return MAP_X + (int) Math.floor(blockX / blocksPerPoint()) - firstX();
	}

	private int pageY(double blockZ) {
		return MAP_Y + (int) Math.floor(blockZ / blocksPerPoint()) - firstZ();
	}

	private int blockX(double pageX) {
		return (int) Math.floor((pageX - MAP_X + exactFirstX()) * blocksPerPoint());
	}

	private int blockZ(double pageY) {
		return (int) Math.floor((pageY - MAP_Y + exactFirstZ()) * blocksPerPoint());
	}

	private static int blockAt(int point) {
		return (int) Math.floor(point * blocksPerPoint());
	}

	private static boolean isOverMap(int x, int y) {
		return isOver(MAP_X, MAP_Y, MAP_WIDTH, MAP_HEIGHT, x, y);
	}

	private boolean isCovered(int x, int y) {
		return isOver(COMPASS_X, COMPASS_Y, MapArt.COMPASS_WIDTH, MapArt.COMPASS_HEIGHT, x, y)
				|| draft != null && isOver(SLIP_X, SLIP_Y, SLIP_WIDTH, SLIP_HEIGHT, x, y);
	}

	/* ---- Desenho ---- */

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		if (!isOverMap(mouseX, mouseY) || isCovered(mouseX, mouseY)) {
			writeFooter(graphics, text("map_drag"), text("map_scroll"));

			if (isOver(COMPASS_X, COMPASS_Y, MapArt.COMPASS_WIDTH, MapArt.COMPASS_HEIGHT, mouseX, mouseY)) {
				showTip(List.of(text("map_center")));
			}

			return;
		}

		int x = blockX(mouseX);
		int z = blockZ(mouseY);
		writeFooter(graphics, position(x, z), text("map_note_help"));
		Spot spot = spotAt(mouseX, mouseY);
		ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);

		if (!hasMouseMoved(mouseX, mouseY)) {
			return;
		}

		if (spot != null) {
			showTip(spot.tip());
		} else if (land.contains(chunk)) {
			showTip(List.of(text(ownLand.contains(chunk) ? "map_own_land" : "map_clan_land")));
		}
	}

	/** Uma frase em cada página, para nenhuma cair na dobra. */
	private void writeFooter(GuiGraphicsExtractor graphics, Component leftText, Component rightText) {
		int y = MAP_Y + MAP_HEIGHT + 5;
		writeCentered(graphics, leftText, BookArt.PAGE_WIDTH - FOOTER_FROM_FOLD, y, Ink.SOFT);
		writeCentered(graphics, rightText, BookArt.PAGE_WIDTH + FOOTER_FROM_FOLD, y, Ink.SOFT);
	}

	/** O mapa abre com o mouse e o jogador no centro, e a dica dele esconderia o que está em volta. */
	private boolean hasMouseMoved(int mouseX, int mouseY) {
		if (restingMouse == null) {
			restingMouse = new Vector2i(mouseX, mouseY);
		}

		return !restingMouse.equals(mouseX, mouseY);
	}

	private @Nullable Spot spotAt(double x, double y) {
		return spots.reversed().stream().filter(spot -> x >= spot.x() && x < spot.x() + spot.width() && y >= spot.y() && y < spot.y() + spot.height()).findFirst().orElse(null);
	}

	private void drawMap(GuiGraphicsExtractor graphics, MapAtlas atlas) {
		LocalPlayer player = minecraft.player;
		ServerPayloads.MapInfo info = ClientState.map();

		if (info != null && !info.dimension().equals(atlas.dimension())) {
			info = null;
		}

		indexLand(info);
		spots.clear();
		int x = left + MAP_X;
		int y = top + MAP_Y;
		graphics.enableScissor(x, y, x + MAP_WIDTH, y + MAP_HEIGHT);
		graphics.pose().pushMatrix();
		graphics.pose().translate(-wholePixels(exactFirstX() - firstX()), -wholePixels(exactFirstZ() - firstZ()));
		drawWritings(graphics, atlas);
		MapTiles.draw(graphics, view(atlas), x, y);
		land.forEach(chunk -> drawLand(graphics, chunk));
		drawTrail(graphics, atlas);
		drawPlaces(graphics, atlas, info, player);

		if (info != null) {
			info.members().forEach(member -> drawMember(graphics, member));
		}

		int playerX = pageX(player.getX());
		int playerY = pageY(player.getZ());
		MapArt.drawPlayer(graphics, left + playerX, top + playerY, player.getYRot());
		addSpot(playerX - MapArt.ARROW / 2, playerY - MapArt.ARROW / 2, MapArt.ARROW, MapArt.ARROW, null, text("map_you"), position(player.getBlockX(), player.getBlockZ()));
		graphics.pose().popMatrix();
		graphics.disableScissor();
	}

	/** Arrastar anda em pontos da janela, menores que os do livro, sem borrar o desenho. */
	private float wholePixels(double points) {
		int guiScale = minecraft.getWindow().getGuiScale();
		return Math.round(points * guiScale) / (float) guiScale;
	}

	private void drawWritings(GuiGraphicsExtractor graphics, MapAtlas atlas) {
		for (int row = Math.floorDiv(firstZ(), WRITING_STEP_Y) - 1; row * WRITING_STEP_Y < firstZ() + MAP_HEIGHT; row++) {
			for (int column = Math.floorDiv(firstX(), WRITING_STEP_X) - 1; column * WRITING_STEP_X < firstX() + MAP_WIDTH; column++) {
				if (Painting.random(column, row, 81) > 0.7) {
					continue;
				}

				boolean surface = atlas.dimension().equals(Level.OVERWORLD.identifier());
				String words = text(surface && (column + row & 1) == 0 ? "map_creepers" : "map_nameless").getString();
				int mapX = column * WRITING_STEP_X + (int) (Painting.random(column, row, 82) * 80);
				int mapY = row * WRITING_STEP_Y + (int) (Painting.random(column, row, 83) * 90);

				int x = MAP_X + mapX - firstX();
				int y = MAP_Y + mapY - firstZ();
				int width = MapArt.writingWidth(words);

				if (!isUnderOrnament(x, y, width) && isBlank(atlas, mapX, mapY, width)) {
					MapArt.write(graphics, words, left + x, top + y, 0xFFB3955F);
				}
			}
		}
	}

	/** Os cantos têm o título, a régua e a rosa dos ventos. */
	private static boolean isUnderOrnament(int x, int y, int width) {
		boolean atLeft = x < MAP_X + CORNER;
		boolean atRight = x + width > COMPASS_X;
		return atLeft && (y < MAP_Y + 40 || y + MapArt.WRITING_HEIGHT > MAP_Y + MAP_HEIGHT - 26) || atRight && y + MapArt.WRITING_HEIGHT > COMPASS_Y;
	}

	private static boolean isBlank(MapAtlas atlas, int mapX, int mapY, int width) {
		for (int y = -8; y <= MapArt.WRITING_HEIGHT + 8; y += 8) {
			for (int x = -8; x <= width + 8; x += 8) {
				if (atlas.isKnown(blockAt(mapX + x), blockAt(mapY + y))) {
					return false;
				}
			}
		}

		return true;
	}

	private void indexLand(ServerPayloads.@Nullable MapInfo info) {
		if (info == indexed) {
			return;
		}

		indexed = info;
		ownLand.clear();
		land.clear();

		if (info != null) {
			ownLand.addAll(info.ownLand());
			land.addAll(info.ownLand());
			land.addAll(info.clanLand());
		}
	}

	/** Um chunk do terreno, com a borda tracejada só onde ele acaba. */
	private void drawLand(GuiGraphicsExtractor graphics, ChunkPos chunk) {
		int size = (int) (16 / blocksPerPoint());
		int x = left + pageX(chunk.getMinBlockX());
		int y = top + pageY(chunk.getMinBlockZ());

		if (x + size < left || y + size < top || x > left + MAP_X + MAP_WIDTH || y > top + MAP_Y + MAP_HEIGHT) {
			return;
		}

		graphics.fill(x, y, x + size, y + size, 0x389C2418);

		if (!land.contains(new ChunkPos(chunk.x(), chunk.z() - 1))) {
			drawDashes(graphics, x, y, size, true);
		}

		if (!land.contains(new ChunkPos(chunk.x(), chunk.z() + 1))) {
			drawDashes(graphics, x, y + size - 1, size, true);
		}

		if (!land.contains(new ChunkPos(chunk.x() - 1, chunk.z()))) {
			drawDashes(graphics, x, y, size, false);
		}

		if (!land.contains(new ChunkPos(chunk.x() + 1, chunk.z()))) {
			drawDashes(graphics, x + size - 1, y, size, false);
		}
	}

	private static void drawDashes(GuiGraphicsExtractor graphics, int x, int y, int length, boolean level) {
		int step = Math.min(length, DASH_STEP);
		int dash = Math.max(1, step * 5 / 8);

		for (int from = 0; from < length; from += step) {
			graphics.fill(level ? x + from : x, level ? y : y + from, level ? x + from + dash : x + 1, level ? y + 1 : y + from + dash, Ink.RED);
		}
	}

	private void drawTrail(GuiGraphicsExtractor graphics, MapAtlas atlas) {
		int lastX = Integer.MIN_VALUE / 2;
		int lastY = lastX;

		for (BlockPos step : atlas.trail()) {
			int x = pageX(step.getX());
			int y = pageY(step.getZ());

			if (Math.hypot(x - lastX, y - lastY) >= TRAIL_GAP) {
				lastX = x;
				lastY = y;

				if (isOverMap(x, y)) {
					graphics.fill(left + x - 1, top + y - 1, left + x + 1, top + y + 1, TRAIL_COLOR);
				}
			}
		}
	}

	private void drawPlaces(GuiGraphicsExtractor graphics, MapAtlas atlas, ServerPayloads.@Nullable MapInfo info, LocalPlayer player) {
		atlas.places().stream().filter(place -> !place.equals(edited)).sorted(Comparator.comparingInt(Place::z)).forEach(place -> {
			if (place.isNote()) {
				drawNote(graphics, place);
			} else {
				drawStamp(graphics, place.stamp(), text("map_" + place.stamp().name().toLowerCase(Locale.ROOT)), place.x(), place.z());
			}
		});

		if (info != null) {
			info.bed().ifPresent(bed -> drawStamp(graphics, Stamp.HOUSE, text("map_bed"), bed.getX(), bed.getZ()));
			info.heart().ifPresent(heart -> drawStamp(graphics, Stamp.CASTLE, text("map_heart"), heart.getX(), heart.getZ()));
		}

		player.getLastDeathLocation().filter(death -> death.dimension() == player.level().dimension()).map(GlobalPos::pos)
				.ifPresent(death -> drawStamp(graphics, Stamp.TOMB, text("map_death"), death.getX(), death.getZ()));

		if (draft != null) {
			drawNote(graphics, draft);
		}
	}

	private void drawStamp(GuiGraphicsExtractor graphics, Stamp stamp, Component name, int blockX, int blockZ) {
		int x = pageX(blockX);
		int y = pageY(blockZ);
		stamp.draw(graphics, left + x, top + y);
		addSpot(x - 10, y - 15, 20, 18, null, name, position(blockX, blockZ));
	}

	private void drawNote(GuiGraphicsExtractor graphics, Place note) {
		int x = pageX(note.x());
		int y = pageY(note.z());
		note.stamp().draw(graphics, left + x, top + y);

		if (!note.name().isEmpty()) {
			MapArt.drawTag(graphics, font, Component.literal(note.name()), left + x, top + y + 3);
		}

		if (note != draft) {
			addSpot(x - 9, y - 16, 18, 19, note, Component.literal(note.name()), position(note.x(), note.z()), text("map_note_edit"));
			int half = font.width(note.name()) / 2 + 4;
			addSpot(x - half, y + 3, 2 * half, 11, note, Component.literal(note.name()), position(note.x(), note.z()), text("map_note_edit"));
		}
	}

	private void drawMember(GuiGraphicsExtractor graphics, ServerPayloads.MapMember member) {
		int x = pageX(member.x());
		int y = pageY(member.z());
		PlayerInfo online = minecraft.getConnection().getPlayerInfo(member.uuid());
		MapArt.drawMember(graphics, font, online == null ? null : online.getSkin(), member.name(), left + x, top + y);
		addSpot(x - 7, y - 17, 14, 18, null, Component.literal(member.name()), text("map_member"), position(member.x(), member.z()));
	}

	private void addSpot(int x, int y, int width, int height, @Nullable Place place, Component... tip) {
		spots.add(new Spot(x, y, width, height, List.of(tip), place));
	}

	private static Component position(int x, int z) {
		return text("map_place", x, z);
	}

	private void drawOrnaments(GuiGraphicsExtractor graphics, Identifier dimension) {
		String title = getTitle().getString();
		Component name = Component.translatableWithFallback("servidorsurvival.dimension." + dimension.toString().replace(':', '.'), dimension.getPath());
		int width = Math.max(MapArt.writingWidth(title), font.width(name)) + 16;
		int x = left + MAP_X + 5;
		int y = top + MAP_Y + 5;
		MapArt.drawPaper(graphics, x, y, width, 31);
		graphics.fill(x - 1, y - 1, x + width + 1, y + 1, Ink.GOLD);
		graphics.fill(x - 1, y + 30, x + width + 1, y + 32, Ink.GOLD);
		MapArt.write(graphics, title, x + (width - MapArt.writingWidth(title)) / 2, y + 2, Ink.RED);
		graphics.text(font, name, x + (width - font.width(name)) / 2, y + 20, Ink.SOFT, false);

		Component length = text("map_scale", number(Math.round(RULER * blocksPerPoint())));
		int rulerY = top + MAP_Y + MAP_HEIGHT - 23;
		MapArt.drawPaper(graphics, x, rulerY, Math.max(RULER, font.width(length)) + 10, 19);
		graphics.text(font, length, x + 5, rulerY + 3, Ink.BLACK, false);
		MapArt.drawRuler(graphics, x + 5, rulerY + 13, RULER);
		MapArt.drawCompass(graphics, left + COMPASS_X, top + COMPASS_Y);
	}

	/* ---- Anotações ---- */

	private void buildSlip() {
		nameField = field(text("map_note_name"), SLIP_X + 7, SLIP_Y + 4, SLIP_WIDTH - 14, MAX_NOTE_LENGTH, draft.name(), null);

		for (int i = 0; i < Stamp.NOTES.size(); i++) {
			Stamp stamp = Stamp.NOTES.get(i);
			area(getTitle(), SLIP_X + 7 + i * STAMP_STEP, SLIP_Y + 21, STAMP_STEP - 2, STAMP_STEP + 1,
					() -> draft = new Place(stamp, draft.name(), draft.x(), draft.y(), draft.z()));
		}

		Button save = button(text("map_note_save"), SLIP_X + 7, SLIP_Y + 46, 56, this::saveNote);
		save.active = !draft.name().isEmpty();
		nameField.setResponder(name -> {
			draft = new Place(draft.stamp(), name.strip(), draft.x(), draft.y(), draft.z());
			save.active = !draft.name().isEmpty();
		});

		if (edited != null) {
			button(text("map_note_erase"), SLIP_X + 69, SLIP_Y + 46, 56, () -> {
				Surveyor.atlas().remove(edited);
				closeSlip();
			});
		}
	}

	private void drawSlip(GuiGraphicsExtractor graphics) {
		MapArt.drawPaper(graphics, left + SLIP_X, top + SLIP_Y, SLIP_WIDTH, SLIP_HEIGHT);

		for (int i = 0; i < Stamp.NOTES.size(); i++) {
			int x = left + SLIP_X + 7 + i * STAMP_STEP;
			int y = top + SLIP_Y + 21;

			if (Stamp.NOTES.get(i) == draft.stamp()) {
				graphics.fill(x, y, x + STAMP_STEP - 2, y + STAMP_STEP + 1, Ink.ROW_SELECTED);
				graphics.fill(x, y + STAMP_STEP, x + STAMP_STEP - 2, y + STAMP_STEP + 1, Ink.RED);
			}

			Stamp.NOTES.get(i).draw(graphics, x + STAMP_STEP / 2 - 1, y + STAMP_STEP - 2);
		}
	}

	private void openSlip(Place note, @Nullable Place original) {
		draft = note;
		edited = original;
		rebuildWidgets();
	}

	private void closeSlip() {
		draft = null;
		edited = null;
		rebuildWidgets();
	}

	private void saveNote() {
		MapAtlas atlas = Objects.requireNonNull(Surveyor.atlas());

		if (edited != null) {
			atlas.remove(edited);
		}

		if (!atlas.add(draft)) {
			showNotice(new ServerPayloads.Notice(false, text("map_full")));
		}

		closeSlip();
	}

	/** O clique leva o foco para o que foi clicado, mas quem está anotando continua escrevendo o nome. */
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean clicked = super.mouseClicked(event, doubleClick);

		if (draft != null) {
			setFocused(nameField);
		}

		return clicked;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (draft != null && event.isEscape()) {
			closeSlip();
			return true;
		}

		if (draft != null && getFocused() == nameField && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			if (!draft.name().isEmpty()) {
				saveNote();
			}

			return true;
		}

		return super.keyPressed(event);
	}

	/** A folha do mapa: arrastar move, a roda aproxima, o botão direito anota e o esquerdo abre uma anotação. */
	private final class Paper extends AbstractWidget {
		private Paper() {
			super(left + MAP_X, top + MAP_Y, MAP_WIDTH, MAP_HEIGHT, MapScreen.this.getTitle());
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
			MapAtlas atlas = Surveyor.atlas();

			if (atlas == null) {
				return;
			}

			drawMap(graphics, atlas);
			drawOrnaments(graphics, atlas.dimension());

			if (draft != null) {
				drawSlip(graphics);
			}
		}

		@Override
		protected boolean isValidClickButton(MouseButtonInfo button) {
			return button.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT || button.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			double x = event.x() - left;
			double y = event.y() - top;

			if (isCovered((int) x, (int) y)) {
				return;
			}

			if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
				openSlip(new Place(Stamp.CROSS, "", blockX(x), 0, blockZ(y)), null);
				return;
			}

			Spot spot = spotAt(x, y);

			if (spot != null && spot.place() != null) {
				openSlip(spot.place(), spot.place());
			}
		}

		@Override
		protected void onDrag(MouseButtonEvent event, double movedX, double movedY) {
			centerX -= movedX * blocksPerPoint();
			centerZ -= movedY * blocksPerPoint();
		}

		/** O lugar embaixo do mouse continua embaixo dele. */
		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrolledX, double scrolledY) {
			double before = blocksPerPoint();
			zoom = Math.clamp(zoom - (int) Math.signum(scrolledY), 0, BLOCKS_PER_POINT.length - 1);
			double change = before - blocksPerPoint();
			centerX += (mouseX - left - MAP_X - MAP_WIDTH / 2.0) * change;
			centerZ += (mouseY - top - MAP_Y - MAP_HEIGHT / 2.0) * change;
			return true;
		}

		@Override
		public void playDownSound(SoundManager sounds) {
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput narration) {
			defaultButtonNarrationText(narration);
		}
	}
}
