package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.config.StatusDefinition;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public final class StatusScreen extends BookScreen {
	private static final int LEFT_ROWS = 3;
	private static final int ROW_HEIGHT = 54;
	private static final int TEXT_X = 21;
	private static final int MARK_STEP = 8;
	private static final int MOST_MARKS = 10;
	private static final int NOTE_Y = TOP + 118;

	public StatusScreen() {
		super(Chapter.STATUS);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void build(GameConfig config) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			return;
		}

		int allowed = config.progression().maxStatusLevel(profile.level());
		List<StatusDefinition> statuses = config.statuses().statuses();

		for (int i = 0; i < statuses.size(); i++) {
			StatusDefinition status = statuses.get(i);
			int level = profile.statuses().getOrDefault(status.id(), 0);
			boolean maxed = level >= status.maxLevel();
			Component label = maxed ? text("maxed") : level >= allowed ? text("tier_locked") : money(status.cost(level + 1));
			button(label, rowX(i) + COLUMN - 58, rowY(i) + 32, 58, () -> ClientState.send(new ClientPayloads.BuyStatus(status.id())))
					.active = !maxed && level < allowed && profile.balance() >= status.cost(level + 1);
		}
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		PageArt.rule(page, RIGHT, NOTE_Y - 6, COLUMN);
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			return;
		}

		int allowed = config.progression().maxStatusLevel(profile.level());
		List<StatusDefinition> statuses = config.statuses().statuses();

		for (int i = 0; i < statuses.size(); i++) {
			int level = profile.statuses().getOrDefault(statuses.get(i).id(), 0);
			int maxLevel = statuses.get(i).maxLevel();

			if (maxLevel > MOST_MARKS) {
				PageArt.bar(page, rowX(i), rowY(i) + 37, MOST_MARKS * MARK_STEP, (double) level / maxLevel, Ink.RED);
				continue;
			}

			for (int mark = 0; mark < maxLevel; mark++) {
				paintMark(page, rowX(i) + mark * MARK_STEP, rowY(i) + 36, mark < level, mark < allowed);
			}
		}
	}

	/** Um quadrado por nível: os comprados em cera, e mais claros os que o nível do jogador já libera. */
	private static void paintMark(Painting page, int x, int y, boolean bought, boolean allowed) {
		page.block(x, y, 6, 6, bought ? Ink.BLACK : allowed ? Ink.SEPIA : Ink.FADED);
		page.block(x + 1, y + 1, 4, 4, bought ? Ink.RED : Ink.parchment(allowed ? 5 : 3));

		if (bought) {
			page.block(x + 1, y + 1, 2, 1, 0xFFD8584A);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			write(graphics, text("loading"), LEFT, TOP + 27, Ink.SEPIA);
			return;
		}

		writePrice(graphics, profile.balance(), LEFT + COLUMN, TOP + 5);
		List<StatusDefinition> statuses = config.statuses().statuses();

		for (int i = 0; i < statuses.size(); i++) {
			StatusDefinition status = statuses.get(i);
			int x = rowX(i);
			int y = rowY(i);
			graphics.item(SkillIcons.of(status.effect()), left + x, top + y);
			write(graphics, Component.literal(status.name()), x + TEXT_X, y, Ink.BLACK);
			writeRight(graphics, text("of", profile.statuses().getOrDefault(status.id(), 0), status.maxLevel()), x + COLUMN, y, Ink.SEPIA);
			writeParagraph(graphics, Component.literal(status.description()), x + TEXT_X, y + 11, COLUMN - TEXT_X, Ink.SEPIA);
		}

		int next = writeParagraph(graphics, text("status_limit", config.progression().maxStatusLevel(profile.level())), RIGHT, NOTE_Y, COLUMN, Ink.SEPIA);
		config.progression().statusTiers().stream().filter(tier -> tier.level() > profile.level()).min(Comparator.comparingInt(Progression.StatusTier::level))
				.ifPresent(tier -> writeParagraph(graphics, text("status_next", tier.level(), tier.maxStatusLevel()), RIGHT, next, COLUMN, Ink.SEPIA));
	}

	private static int rowX(int index) {
		return index < LEFT_ROWS ? LEFT : RIGHT;
	}

	/** A página da direita não tem título, então começa mais em cima. */
	private static int rowY(int index) {
		return index < LEFT_ROWS ? TOP + 27 + index * ROW_HEIGHT : TOP + (index - LEFT_ROWS) * ROW_HEIGHT;
	}
}
