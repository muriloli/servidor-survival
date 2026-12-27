package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Atalhos para os comandos {@code /cla}, que fazem a conferência no servidor. */
public final class ClanScreen extends ModScreen {
	private static final int ACTIONS_X = 170;
	private static final int ACTIONS_WIDTH = PANEL_WIDTH - PADDING - ACTIONS_X;
	private static final int MAX_MEMBERS_SHOWN = 10;

	private String tag = "";
	private String name = "";
	private String player = "";
	private String amount = "";
	private boolean confirmingLeave;

	public ClanScreen() {
		super(Tab.CLAN);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.CLAN);
	}

	@Override
	protected void build(GameConfig config) {
		ServerPayloads.ClanInfo info = ClientState.clan();

		if (info == null) {
			return;
		}

		info.clan().ifPresentOrElse(clan -> buildClan(config, clan), () -> buildWithoutClan(info.invites()));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.ClanInfo info = ClientState.clan();

		if (info == null) {
			write(graphics, text("loading"), PADDING, CONTENT_TOP, GRAY);
			return;
		}

		info.clan().ifPresentOrElse(clan -> drawClan(graphics, config, clan), () -> {
			write(graphics, text("clan_create_hint", number(config.clans().createCost()), config.progression().unlockLevel(Progression.CLAN_CREATE)), PADDING, CONTENT_TOP, GRAY);
			write(graphics, text(info.invites().isEmpty() ? "no_invites" : "invites"), PADDING, CONTENT_TOP + 44, WHITE);
		});
	}

	private void buildWithoutClan(List<String> invites) {
		field(text("clan_tag"), PADDING, CONTENT_TOP + 14, 50, 5, tag, value -> tag = value);
		field(text("clan_name"), PADDING + 54, CONTENT_TOP + 14, 160, 24, name, value -> name = value);
		button(text("create"), PADDING + 218, CONTENT_TOP + 14, 86, () -> run("criar " + tag.strip() + " " + name.strip()));

		for (int i = 0; i < Math.min(invites.size(), 6); i++) {
			String invite = invites.get(i);
			button(text("accept", invite), PADDING, CONTENT_TOP + 56 + i * 18, 150, () -> run("aceitar " + invite));
		}
	}

	private void buildClan(GameConfig config, ServerPayloads.ClanView clan) {
		boolean leader = clan.ownRole() == Clan.Role.LEADER;
		boolean officer = leader || clan.ownRole() == Clan.Role.OFFICER;
		int half = (ACTIONS_WIDTH - 2) / 2;

		field(text("amount"), ACTIONS_X, CONTENT_TOP, ACTIONS_WIDTH, 13, amount, value -> amount = value);
		button(text("deposit"), ACTIONS_X, CONTENT_TOP + 18, half, () -> run("depositar " + parse(amount)));
		button(text("withdraw"), ACTIONS_X + half + 2, CONTENT_TOP + 18, half, () -> run("sacar " + parse(amount))).active = officer;

		field(text("player_name"), ACTIONS_X, CONTENT_TOP + 42, ACTIONS_WIDTH, 16, player, value -> player = value);
		button(text("invite"), ACTIONS_X, CONTENT_TOP + 60, half, () -> run("convidar " + player.strip())).active = officer;
		button(text("kick"), ACTIONS_X + half + 2, CONTENT_TOP + 60, half, () -> run("expulsar " + player.strip())).active = officer;
		button(text("officer"), ACTIONS_X, CONTENT_TOP + 78, half, () -> run("oficial " + player.strip())).active = leader;
		button(text("leader"), ACTIONS_X + half + 2, CONTENT_TOP + 78, half, () -> run("lider " + player.strip())).active = leader;

		boolean placed = clan.heartHealth() > 0;
		button(text(placed ? "heart_remove" : "heart_place"), ACTIONS_X, CONTENT_TOP + 102, ACTIONS_WIDTH,
				() -> run(placed ? "coracao remover" : "coracao colocar")).active = leader;
		boolean maxed = clan.heartLevel() >= config.clans().heart().maxLevel();
		button(maxed ? text("maxed") : text("heart_upgrade", number(config.clans().heart().upgradeCost(clan.heartLevel()))), ACTIONS_X, CONTENT_TOP + 120, ACTIONS_WIDTH,
				() -> run("coracao evoluir")).active = leader && !maxed;

		button(text(confirmingLeave ? "confirm" : leader ? "disband" : "leave"), ACTIONS_X, CONTENT_TOP + 144, ACTIONS_WIDTH, () -> {
			if (confirmingLeave) {
				run(leader ? "desfazer confirmar" : "sair");
			}

			confirmingLeave = !confirmingLeave;
			rebuildWidgets();
		});
	}

	private void drawClan(GuiGraphicsExtractor graphics, GameConfig config, ServerPayloads.ClanView clan) {
		writeFitted(graphics, "[" + clan.tag() + "] " + clan.name(), PADDING, CONTENT_TOP, 156, WHITE);
		write(graphics, text("vault", number(clan.vault())), PADDING, CONTENT_TOP + 12, GOLD);
		write(graphics, clan.heartHealth() > 0
				? text("heart", clan.heartLevel(), clan.heartHealth(), config.clans().heart().maxHealth(clan.heartLevel()))
				: text("heart_missing", clan.heartLevel()), PADDING, CONTENT_TOP + 24, GRAY);
		write(graphics, clan.heartHealth() > 0
				? text("clan_land", config.clans().heart().claimBonus(clan.heartLevel()))
				: text("clan_land_missing"), PADDING, CONTENT_TOP + 34, GRAY);
		write(graphics, text("members", clan.members().size(), config.clans().maxMembers()), PADDING, CONTENT_TOP + 48, WHITE);

		for (int i = 0; i < Math.min(clan.members().size(), MAX_MEMBERS_SHOWN); i++) {
			ServerPayloads.ClanMember member = clan.members().get(i);
			writeFitted(graphics, text("role." + member.role().name().toLowerCase(Locale.ROOT), member.name()).getString(), PADDING, CONTENT_TOP + 60 + i * 10, 156, GRAY);
		}
	}

	private void run(String command) {
		minecraft.player.connection.sendCommand("cla " + command);
	}
}
