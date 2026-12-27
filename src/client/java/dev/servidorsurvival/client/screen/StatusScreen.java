package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.StatusDefinition;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class StatusScreen extends ModScreen {
	private static final int ROW_HEIGHT = 28;

	public StatusScreen() {
		super(Tab.STATUS);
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
			Button buy = button(label, PANEL_WIDTH - PADDING - 84, rowY(i) + 3, 84, () -> ClientState.send(new ClientPayloads.BuyStatus(status.id())));
			buy.active = !maxed && level < allowed && profile.balance() >= status.cost(level + 1);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			write(graphics, text("loading"), PADDING, CONTENT_TOP, GRAY);
			return;
		}

		write(graphics, money(profile.balance()), PADDING, CONTENT_TOP, GOLD);
		List<StatusDefinition> statuses = config.statuses().statuses();

		for (int i = 0; i < statuses.size(); i++) {
			StatusDefinition status = statuses.get(i);
			int level = profile.statuses().getOrDefault(status.id(), 0);
			writeFitted(graphics, status.name(), PADDING, rowY(i), 90, WHITE);
			writeRight(graphics, Component.literal(level + "/" + status.maxLevel()), 210, rowY(i), GRAY);
			writeFitted(graphics, status.description(), PADDING, rowY(i) + 10, 202, GRAY);
			bar(graphics, PADDING, rowY(i) + 20, 202, (double) level / status.maxLevel(), GREEN);
		}
	}

	private static int rowY(int index) {
		return CONTENT_TOP + 16 + index * ROW_HEIGHT;
	}
}
