package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.client.book.SceneArt;
import dev.servidorsurvival.client.graphics.GraphicsFeature;
import dev.servidorsurvival.client.graphics.GraphicsPreset;
import dev.servidorsurvival.config.GameConfig;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Tudo aqui vale só neste computador: nada vai para o servidor. */
public final class GraphicsScreen extends BookScreen {
	private static final int PRESETS_TOP = TOP + 25;
	private static final int PRESET_HEIGHT = SceneArt.HEIGHT + 6;
	private static final int PRESET_TEXT = SceneArt.WIDTH + 10;
	private static final int FEATURE_HEIGHT = 22;
	private static final int BUTTON_WIDTH = 58;
	private static final int DISTANCE_Y = TOP + GraphicsFeature.values().length * FEATURE_HEIGHT + 12;
	private static final int MIN_DISTANCE = 2;
	private static final int MAX_DISTANCE = 32;

	public GraphicsScreen() {
		super(Chapter.GRAPHICS);
	}

	@Override
	protected void requestData() {
	}

	@Override
	protected void build(GameConfig config) {
		Optional<GraphicsPreset> current = GraphicsPreset.current();

		for (GraphicsPreset preset : GraphicsPreset.values()) {
			boolean selected = current.filter(preset::equals).isPresent();
			row(text(key(preset)), LEFT, presetY(preset), PRESET_HEIGHT, selected, () -> {
				preset.apply();
				rebuildWidgets();
			});
		}

		for (GraphicsFeature feature : GraphicsFeature.values()) {
			button(state(feature), RIGHT + COLUMN - BUTTON_WIDTH, featureY(feature), BUTTON_WIDTH, () -> {
				feature.set(!feature.enabled());
				rebuildWidgets();
			}).active = feature.available();
		}

		int distance = minecraft.options.renderDistance().get();
		button(Component.literal("-"), RIGHT + COLUMN - BUTTON_WIDTH, DISTANCE_Y, 14, () -> changeDistance(-1)).active = distance > MIN_DISTANCE;
		button(Component.literal("+"), RIGHT + COLUMN - 14, DISTANCE_Y, 14, () -> changeDistance(1)).active = distance < MAX_DISTANCE;
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		PageArt.rule(page, RIGHT, DISTANCE_Y - 9, COLUMN);
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		writeRight(graphics, text("graphics.fps", minecraft.getFps()), LEFT + COLUMN, TOP + 5, Ink.SOFT);

		for (GraphicsPreset preset : GraphicsPreset.values()) {
			SceneArt.draw(graphics, preset, left + LEFT + 2, top + presetY(preset) + 3);
			write(graphics, text(key(preset)), LEFT + PRESET_TEXT, presetY(preset) + 4, Ink.BLACK);
			writeParagraph(graphics, text(key(preset) + ".hint"), LEFT + PRESET_TEXT, presetY(preset) + 15, COLUMN - PRESET_TEXT, Ink.SEPIA);
		}

		for (GraphicsFeature feature : GraphicsFeature.values()) {
			int y = featureY(feature);
			write(graphics, text(key(feature)), RIGHT, y + 3, feature.available() ? Ink.BLACK : Ink.SOFT);

			if (isOver(RIGHT, y, COLUMN, BookButton.HEIGHT, mouseX, mouseY)) {
				showTip(List.of(text(key(feature) + ".hint")));
			}
		}

		write(graphics, text("graphics.distance"), RIGHT, DISTANCE_Y + 3, Ink.BLACK);

		if (isOver(RIGHT, DISTANCE_Y, COLUMN - BUTTON_WIDTH, BookButton.HEIGHT, mouseX, mouseY)) {
			showTip(List.of(text("graphics.distance.hint")));
		}

		writeCentered(graphics, Component.literal(Integer.toString(minecraft.options.renderDistance().get())), RIGHT + COLUMN - BUTTON_WIDTH / 2, DISTANCE_Y + 3, Ink.RED);

		if (GraphicsPreset.current().isEmpty()) {
			writeParagraph(graphics, text("graphics.custom"), RIGHT, DISTANCE_Y + 24, COLUMN, Ink.SOFT);
		}
	}

	private void changeDistance(int chunks) {
		OptionInstance<Integer> distance = minecraft.options.renderDistance();
		distance.set(Math.clamp(distance.get() + chunks, MIN_DISTANCE, MAX_DISTANCE));
		minecraft.options.save();
		rebuildWidgets();
	}

	private static int presetY(GraphicsPreset preset) {
		return PRESETS_TOP + preset.ordinal() * PRESET_HEIGHT;
	}

	private static int featureY(GraphicsFeature feature) {
		return TOP + feature.ordinal() * FEATURE_HEIGHT;
	}

	private static Component state(GraphicsFeature feature) {
		if (!feature.available()) {
			return text("graphics.missing");
		}

		return text(feature.enabled() ? "graphics.on" : "graphics.off");
	}

	private static String key(Enum<?> value) {
		return "graphics." + value.name().toLowerCase(Locale.ROOT);
	}
}
