package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public final class ProfileScreen extends ModScreen {
	public ProfileScreen() {
		super(Tab.PROFILE);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void build(GameConfig config) {
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			write(graphics, text("loading"), PADDING, CONTENT_TOP, GRAY);
			return;
		}

		Progression progression = config.progression();
		write(graphics, minecraft.player.getDisplayName(), PADDING, CONTENT_TOP + 4, WHITE);
		writeRight(graphics, money(profile.balance()), PANEL_WIDTH - PADDING, CONTENT_TOP + 4, GOLD);
		write(graphics, text("level", profile.level(), progression.maxLevel()), PADDING, CONTENT_TOP + 24, WHITE);

		if (profile.level() < progression.maxLevel()) {
			long inLevel = profile.seasonXp() - progression.xpToReach(profile.level());
			long needed = progression.xpToNext(profile.level());
			writeRight(graphics, text("xp", number(inLevel), number(needed)), PANEL_WIDTH - PADDING, CONTENT_TOP + 24, GRAY);
			bar(graphics, PADDING, CONTENT_TOP + 36, PANEL_WIDTH - 2 * PADDING, (double) inLevel / needed, GREEN);
		} else {
			writeRight(graphics, text("max_level"), PANEL_WIDTH - PADDING, CONTENT_TOP + 24, GOLD);
			bar(graphics, PADDING, CONTENT_TOP + 36, PANEL_WIDTH - 2 * PADDING, 1, GOLD);
		}

		Component className = config.classById(profile.classId()).map(ClassDefinition::name).<Component>map(Component::literal).orElse(text("no_class"));
		write(graphics, text("class", className), PADDING, CONTENT_TOP + 54, WHITE);
		write(graphics, text("total_xp", number(profile.totalXp())), PADDING, CONTENT_TOP + 68, GRAY);
		drawSeason(graphics, config);
	}

	private void drawSeason(GuiGraphicsExtractor graphics, GameConfig config) {
		ServerPayloads.Season season = ClientState.season();

		if (season == null) {
			return;
		}

		write(graphics, season.started() ? text("season_week", season.week()) : text("season_waiting"), PADDING, CONTENT_TOP + 92, WHITE);
		write(graphics, text("season_mobs", config.season().rules(season.week()).mobHealthPercent(), config.season().rules(season.week()).mobDamagePercent()),
				PADDING, CONTENT_TOP + 106, GRAY);
		write(graphics, text(season.warOpen() ? "war_open" : "war_closed"), PADDING, CONTENT_TOP + 120, season.warOpen() ? RED : GRAY);
	}
}
