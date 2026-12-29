package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.BookArt;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.client.book.Quill;
import dev.servidorsurvival.config.ClanRules;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.config.SeasonRules;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Quem é o jogador, à esquerda, e em que pé está a temporada, à direita. */
public final class ProfileScreen extends BookScreen {
	private static final int NAME_X = LEFT + 53;
	private static final int NAME_WIDTH = COLUMN - 53;
	private static final int CLASS_Y = TOP + 115;
	private static final int MEDALS = 6;
	private static final int MEDALS_PER_ROW = 3;

	public ProfileScreen() {
		super(Chapter.PROFILE);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void build(GameConfig config) {
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		PageArt.title(page, text("season").getString(), RIGHT, TOP);
		PageArt.rule(page, RIGHT, TOP + 19, COLUMN);
		PageArt.rule(page, LEFT, TOP + 107, COLUMN);
		PageArt.rule(page, RIGHT, TOP + 121, COLUMN);
		paintSeason(page, config);
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			return;
		}

		Progression progression = config.progression();
		double grown = profile.level() < progression.maxLevel() ? (double) inLevel(progression, profile) / progression.xpToNext(profile.level()) : 1;
		PageArt.vine(page, new int[][] {{LEFT - 10, BookArt.PAGE_HEIGHT - 14}, {LEFT - 10, 9}, {LEFT + COLUMN, 9}}, grown);

		String name = name();
		String first = name.substring(0, 1).toUpperCase(Locale.ROOT);
		PageArt.illuminated(page, first, LEFT, TOP + 2);

		if (isQuilled(name)) {
			Quill.write(page, name.substring(1), NAME_X, TOP + 20, 1, Ink.BLACK);
		}

		if (!profile.classId().isEmpty()) {
			PageArt.shield(page, LEFT + COLUMN - 30, CLASS_Y, 28, look().field());
		}
	}

	private static void paintSeason(Painting page, GameConfig config) {
		List<SeasonRules.Week> weeks = config.season().weeks();
		int current = week();
		int first = firstShown(weeks);

		for (int i = first; i < Math.min(weeks.size(), first + MEDALS); i++) {
			PageArt.Medal medal = i + 1 == current ? PageArt.Medal.CURRENT : i + 1 < current ? PageArt.Medal.PAST : PageArt.Medal.FUTURE;
			PageArt.medal(page, weeks.get(i).opens().stream().findFirst().orElse(""), medalX(i - first), medalY(i - first), medal);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		drawSeason(graphics, config);
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			write(graphics, text("loading"), LEFT, TOP, Ink.SEPIA);
			return;
		}

		Progression progression = config.progression();
		String name = name();

		if (!isQuilled(name)) {
			writeFitted(graphics, name, NAME_X, TOP + 11, NAME_WIDTH, Ink.BLACK);
		}

		ClassDefinition type = config.classById(profile.classId()).orElse(null);
		write(graphics, type == null ? text("no_class") : Component.literal(type.name()), NAME_X + 1, TOP + 28, Ink.RED);
		write(graphics, text("level", profile.level(), progression.maxLevel()), NAME_X + 1, TOP + 39, Ink.SEPIA);
		boolean maxed = profile.level() >= progression.maxLevel();
		writeLine(graphics, text("xp_in_level"), maxed ? text("max_level") : text("of", number(inLevel(progression, profile)), number(progression.xpToNext(profile.level()))),
				LEFT, TOP + 62, Ink.GREEN);
		write(graphics, text("coins"), LEFT, TOP + 76, Ink.SEPIA);
		writePrice(graphics, profile.balance(), LEFT + COLUMN, TOP + 76);
		writeLine(graphics, text("xp_sum"), Component.literal(number(profile.totalXp())), LEFT, TOP + 90, Ink.BLACK);

		write(graphics, text("chosen"), LEFT, CLASS_Y, Ink.RED);

		if (type == null) {
			writeParagraph(graphics, text("class_hint", progression.unlockLevel(Progression.CLASS)), LEFT, CLASS_Y + 12, COLUMN, Ink.SEPIA);
		} else {
			writeParagraph(graphics, Component.literal(type.description()), LEFT, CLASS_Y + 12, COLUMN - 40, Ink.SEPIA);
			graphics.item(stack(type.icon()), left + LEFT + COLUMN - 24, top + CLASS_Y + 6);
		}

		writeLine(graphics, text("learned"), text("skills_count", profile.skills().size()), LEFT, CLASS_Y + 52, Ink.BLACK);
	}

	private void drawSeason(GuiGraphicsExtractor graphics, GameConfig config) {
		List<SeasonRules.Week> weeks = config.season().weeks();
		int current = week();
		int first = firstShown(weeks);

		for (int i = first; i < Math.min(weeks.size(), first + MEDALS); i++) {
			String dimension = weeks.get(i).opens().stream().findFirst().map(opened -> opened.substring(opened.indexOf(':') + 1)).orElse("last");
			writeCentered(graphics, Component.translatableWithFallback("servidorsurvival.screen.world." + dimension, dimension), medalX(i - first), medalY(i - first) + 17,
					i + 1 == current ? Ink.RED : i + 1 < current ? Ink.BLACK : Ink.SOFT);
		}

		ServerPayloads.Season season = ClientState.season();

		if (season == null || !season.started()) {
			writeParagraph(graphics, text("season_waiting"), RIGHT, TOP + 129, COLUMN, Ink.SEPIA);
			return;
		}

		SeasonRules.Week rules = config.season().rules(season.week());
		write(graphics, text("season_week", season.week()), RIGHT, TOP + 129, Ink.RED);
		writeLine(graphics, text("mob_health"), text("more_percent", rules.mobHealthPercent()), RIGHT, TOP + 141, Ink.BLACK);
		writeLine(graphics, text("mob_damage"), text("more_percent", rules.mobDamagePercent()), RIGHT, TOP + 152, Ink.BLACK);
		writeLine(graphics, text("war"), text(season.warOpen() ? "war_open" : "war_closed"), RIGHT, TOP + 163, season.warOpen() ? Ink.RED : Ink.BLACK);
		ClanRules.War war = config.clans().war();
		String days = war.days().stream().map(day -> day.getDisplayName(TextStyle.SHORT, Locale.of("pt", "BR"))).collect(Collectors.joining(", "));
		writeFitted(graphics, (season.week() < war.minWeek() ? text("war_from_week", war.minWeek()) : text("war_hours", days, war.startHour(), war.endHour())).getString(),
				RIGHT, TOP + 174, COLUMN, Ink.SOFT);
	}

	private String name() {
		return minecraft.player.getGameProfile().name();
	}

	/** Nomes com letras que a pena não tem, ou compridos demais, saem com a letra do jogo. */
	private static boolean isQuilled(String name) {
		return Quill.canWrite(name) && Quill.width(name.substring(1), 1) <= NAME_WIDTH;
	}

	private static long inLevel(Progression progression, ServerPayloads.Profile profile) {
		return profile.seasonXp() - progression.xpToReach(profile.level());
	}

	/** Antes de a temporada começar, nenhum mundo está aberto além do primeiro. */
	private static int week() {
		ServerPayloads.Season season = ClientState.season();
		return season == null ? 1 : season.week();
	}

	private static int firstShown(List<SeasonRules.Week> weeks) {
		return Math.clamp(week() - MEDALS, 0, Math.max(0, weeks.size() - MEDALS));
	}

	private static int medalX(int index) {
		return RIGHT + 22 + index % MEDALS_PER_ROW * 53;
	}

	private static int medalY(int index) {
		return TOP + 42 + index / MEDALS_PER_ROW * 45;
	}
}
