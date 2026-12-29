package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.client.book.Quill;
import dev.servidorsurvival.config.ClanRules;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Atalhos para os comandos {@code /cla}, que fazem a conferência no servidor. */
public final class ClanScreen extends BookScreen {
	private static final int MAX_MEMBERS_SHOWN = 10;
	private static final int MAX_INVITES_SHOWN = 6;
	private static final int MEMBERS_TOP = TOP + 24;
	private static final int MEMBER_HEIGHT = 11;
	private static final int MEMBER_ACTIONS_Y = TOP + 138;
	private static final int SHIELD_WIDTH = 62;
	private static final int NAME_X = LEFT + SHIELD_WIDTH + 8;
	private static final int NAME_WIDTH = COLUMN - SHIELD_WIDTH - 8;
	private static final int SHIELD_COLOR = 0xFF59616B;
	private static final int EMPTY_HEART = 0xFF4A2A26;

	private String tag = "";
	private String name = "";
	private String player = "";
	private String amount = "";
	private String member = "";
	private String confirming = "";
	private Button deposit;
	private Button withdraw;
	private Button invite;
	private BooleanSupplier canWithdraw = () -> false;

	public ClanScreen() {
		super(Chapter.CLAN);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.CLAN);
	}

	private static Optional<ServerPayloads.ClanView> clan() {
		ServerPayloads.ClanInfo info = ClientState.clan();
		return info == null ? Optional.empty() : info.clan();
	}

	@Override
	protected void build(GameConfig config) {
		ServerPayloads.ClanInfo info = ClientState.clan();

		if (info != null) {
			info.clan().ifPresentOrElse(clan -> buildClan(config, clan), () -> buildWithoutClan(info.invites()));
		}
	}

	private void buildWithoutClan(List<String> invites) {
		field(text("clan_tag"), LEFT, TOP + 124, 42, 5, tag, value -> tag = value);
		field(text("clan_name"), LEFT + 50, TOP + 124, COLUMN - 50, 24, name, value -> name = value);
		button(text("create"), LEFT, TOP + 146, COLUMN, () -> run("criar " + tag.strip() + " " + name.strip()));

		for (int i = 0; i < Math.min(invites.size(), MAX_INVITES_SHOWN); i++) {
			String invited = invites.get(i);
			button(text("accept", invited), RIGHT, TOP + 28 + i * 20, COLUMN, () -> run("aceitar " + invited));
		}
	}

	private void buildClan(GameConfig config, ServerPayloads.ClanView clan) {
		boolean leader = clan.ownRole() == Clan.Role.LEADER;
		boolean officer = leader || clan.ownRole() == Clan.Role.OFFICER;
		ClanRules.Heart rules = config.clans().heart();

		field(text("amount"), LEFT, TOP + 134, 46, 13, amount, value -> amount = value);
		deposit = button(text("deposit"), LEFT + 52, TOP + 134, 50, () -> move("depositar"));
		withdraw = button(text("withdraw"), LEFT + 106, TOP + 134, 44, () -> move("sacar"));
		canWithdraw = () -> officer && parse(amount) > 0 && parse(amount) <= clan.vault();
		boolean maxed = clan.heartLevel() >= rules.maxLevel();
		button(maxed ? text("maxed") : text("heart_upgrade", number(rules.upgradeCost(clan.heartLevel()))), LEFT, TOP + 153, COLUMN,
				() -> run("coracao evoluir")).active = leader && !maxed;
		boolean placed = clan.heartHealth() > 0;
		button(text(placed ? "heart_remove" : "heart_place"), LEFT, TOP + 172, COLUMN, () -> run(placed ? "coracao remover" : "coracao colocar")).active = leader;

		buildMembers(clan, leader, officer);
		field(text("player_name"), RIGHT, TOP + 159, 92, 16, player, value -> player = value);
		invite = button(text("invite"), RIGHT + 98, TOP + 159, 52, () -> run("convidar " + player.strip()));
		button(confirmLabel("leave", leader ? "disband" : "leave"), RIGHT, TOP + 179, 92, () -> confirm("leave", leader ? "desfazer confirmar" : "sair"));
	}

	private void buildMembers(ServerPayloads.ClanView clan, boolean leader, boolean officer) {
		List<ServerPayloads.ClanMember> members = clan.members();

		for (int i = 0; i < Math.min(members.size(), MAX_MEMBERS_SHOWN); i++) {
			String clicked = members.get(i).name();
			row(Component.literal(clicked), RIGHT, MEMBERS_TOP + i * MEMBER_HEIGHT, MEMBER_HEIGHT, member.equals(clicked), () -> {
				member = clicked;
				confirming = "";
				rebuildWidgets();
			});
		}

		if (opened(clan).isPresent() && officer) {
			button(confirmLabel("kick", "kick"), RIGHT, MEMBER_ACTIONS_Y, 50, () -> confirm("kick", "expulsar " + member));
			button(text("officer"), RIGHT + 54, MEMBER_ACTIONS_Y, 44, () -> run("oficial " + member)).active = leader;
			button(confirmLabel("leader", "leader"), RIGHT + 102, MEMBER_ACTIONS_Y, 48, () -> confirm("leader", "lider " + member)).active = leader;
		}
	}

	/** Membro escolhido na lista. O próprio jogador não conta, porque nenhuma ação serve para ele. */
	private Optional<ServerPayloads.ClanMember> opened(ServerPayloads.ClanView clan) {
		return clan.members().stream().filter(other -> other.name().equals(member) && !member.equals(minecraft.player.getGameProfile().name())).findFirst();
	}

	private Component confirmLabel(String action, String label) {
		return text(confirming.equals(action) ? "sure" : label);
	}

	private void confirm(String action, String command) {
		if (confirming.equals(action)) {
			run(command);
			confirming = "";
		} else {
			confirming = action;
		}

		rebuildWidgets();
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		PageArt.shield(page, LEFT, TOP + 26, SHIELD_WIDTH, clan().isPresent() ? SHIELD_COLOR : Ink.parchment(3));

		if (clan().isEmpty()) {
			paintHeading(page, text("invites_title"), RIGHT);
			return;
		}

		ServerPayloads.ClanView clan = clan().orElseThrow();
		paintHeading(page, text("members_title"), RIGHT);
		PageArt.rule(page, RIGHT, TOP + 155, COLUMN);
		double health = (double) clan.heartHealth() / config.clans().heart().maxHealth(clan.heartLevel());
		PageArt.heart(page, LEFT + 15, TOP + 40, 3, health, EMPTY_HEART);
		List<String> lines = quilledName(clan.name());

		for (int i = 0; i < lines.size(); i++) {
			Quill.write(page, lines.get(i), NAME_X, TOP + 41 + i * 18, 1, Ink.BLACK);
		}
	}

	/** Nome do clã em até duas linhas de pena, ou vazio se ele não couber assim. */
	private static List<String> quilledName(String name) {
		List<String> lines = new ArrayList<>();

		for (String word : name.split(" ")) {
			if (!lines.isEmpty() && Quill.width(lines.getLast() + " " + word, 1) <= NAME_WIDTH) {
				lines.add(lines.removeLast() + " " + word);
			} else {
				lines.add(word);
			}
		}

		boolean fits = Quill.canWrite(name) && lines.size() <= 2 && lines.stream().allMatch(line -> Quill.width(line, 1) <= NAME_WIDTH);
		return fits ? lines : List.of();
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.ClanInfo info = ClientState.clan();

		if (info == null) {
			write(graphics, text("loading"), NAME_X, TOP + 30, Ink.SEPIA);
			return;
		}

		info.clan().ifPresentOrElse(clan -> drawClan(graphics, config, clan), () -> {
			writeParagraph(graphics, text("clan_create_hint", number(config.clans().createCost()), config.progression().unlockLevel(Progression.CLAN_CREATE)),
					NAME_X, TOP + 32, NAME_WIDTH, Ink.SEPIA);

			if (info.invites().isEmpty()) {
				writeParagraph(graphics, text("no_invites"), RIGHT, TOP + 27, COLUMN, Ink.SEPIA);
			}
		});
	}

	private void drawClan(GuiGraphicsExtractor graphics, GameConfig config, ServerPayloads.ClanView clan) {
		ServerPayloads.Profile profile = ClientState.profile();
		deposit.active = parse(amount) > 0 && (profile == null || parse(amount) <= profile.balance());
		withdraw.active = canWithdraw.getAsBoolean();
		invite.active = clan.ownRole() != Clan.Role.MEMBER && !player.isBlank();

		if (quilledName(clan.name()).isEmpty()) {
			writeParagraph(graphics, Component.literal(clan.name()), NAME_X, TOP + 34, NAME_WIDTH, Ink.BLACK);
		}

		write(graphics, Component.literal("[" + clan.tag() + "]"), NAME_X, TOP + 72, Ink.RED);
		boolean placed = clan.heartHealth() > 0;
		ClanRules.Heart rules = config.clans().heart();
		writeLine(graphics, text("heart"), placed ? text("heart_health", clan.heartLevel(), clan.heartHealth(), rules.maxHealth(clan.heartLevel()))
				: text("heart_missing", clan.heartLevel()), LEFT, TOP + 101, Ink.BLACK);
		writeLine(graphics, text("land"), placed ? text("clan_land", rules.claimBonus(clan.heartLevel())) : text("clan_land_missing"), LEFT, TOP + 112, Ink.BLACK);
		write(graphics, text("vault"), LEFT, TOP + 123, Ink.SEPIA);
		writePrice(graphics, clan.vault(), LEFT + COLUMN, TOP + 123);
		drawMembers(graphics, config, clan);
	}

	private void drawMembers(GuiGraphicsExtractor graphics, GameConfig config, ServerPayloads.ClanView clan) {
		List<ServerPayloads.ClanMember> members = clan.members();
		writeRight(graphics, text("of", members.size(), config.clans().maxMembers()), RIGHT + COLUMN, TOP + 6, Ink.SEPIA);

		for (int i = 0; i < Math.min(members.size(), MAX_MEMBERS_SHOWN); i++) {
			ServerPayloads.ClanMember shown = members.get(i);
			int y = MEMBERS_TOP + i * MEMBER_HEIGHT + 2;
			writeFitted(graphics, shown.name(), RIGHT + 4, y, COLUMN - 44, Ink.BLACK);

			if (shown.role() != Clan.Role.MEMBER) {
				writeRight(graphics, text("role." + shown.role().name().toLowerCase(Locale.ROOT)), RIGHT + COLUMN, y, Ink.SOFT);
			}
		}

		if (opened(clan).isEmpty() && clan.ownRole() != Clan.Role.MEMBER) {
			writeFitted(graphics, text(members.size() > 1 ? "pick_member" : "alone").getString(), RIGHT, MEMBER_ACTIONS_Y + 3, COLUMN, Ink.SOFT);
		}
	}

	private void move(String command) {
		run(command + " " + parse(amount));
	}

	private void run(String command) {
		minecraft.player.connection.sendCommand("cla " + command);
	}
}
