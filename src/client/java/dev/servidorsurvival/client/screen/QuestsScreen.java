package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.OpenBook;
import dev.servidorsurvival.client.book.PageArt;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.QuestDefinition;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.quest.TargetNames;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

public final class QuestsScreen extends BookScreen {
	private static final int PAGE_SIZE = 7;
	private static final int LEFT_ROWS = 3;
	private static final int BAR_WIDTH = 100;
	private static final int FOOTER_Y = TOP + 184;
	private static final int SEAL_MILLIS = 170;

	private static final DateTimeFormatter DAY_AND_MONTH = DateTimeFormatter.ofPattern("dd/MM");

	/** Hora em que cada quest foi feita com esta página aberta, para o lacre cair nela. */
	private final Map<String, Long> sealedAt = new HashMap<>();
	private List<ServerPayloads.QuestEntry> known = List.of();
	private int page;

	public QuestsScreen() {
		super(Chapter.QUESTS);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.QUESTS);
	}

	@Override
	public void dataChanged() {
		List<ServerPayloads.QuestEntry> now = entries();
		known.stream().filter(entry -> !entry.completed())
				.filter(entry -> now.stream().anyMatch(other -> other.completed() && key(other).equals(key(entry))))
				.forEach(entry -> sealedAt.put(key(entry), Util.getMillis()));
		known = now;
		super.dataChanged();
	}

	@Override
	protected void build(GameConfig config) {
		List<ServerPayloads.QuestEntry> entries = entries();
		page = Math.min(page, Math.max(0, pageCount(entries) - 1));
		List<ServerPayloads.QuestEntry> visible = visible(entries);

		for (int i = 0; i < visible.size(); i++) {
			ServerPayloads.QuestEntry entry = visible.get(i);

			if (isDelivery(config, entry)) {
				button(text("deliver"), rowX(i), rowY(i) + 28, 64, () -> ClientState.send(new ClientPayloads.DeliverQuest(entry.questId(), entry.period())));
			}
		}

		if (pageCount(entries) > 1) {
			pager(RIGHT, FOOTER_Y, page, pageCount(entries), () -> turn(-1), () -> turn(1));
		}

		button(text("contracts"), RIGHT + 76, FOOTER_Y, 66, () -> turnTo(new ContractsScreen(), true));
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		PageArt.joust(page, LEFT + 12, TOP + 169);
		List<ServerPayloads.QuestEntry> visible = visible(entries());

		for (int i = 0; i < visible.size(); i++) {
			ServerPayloads.QuestEntry entry = visible.get(i);
			int x = rowX(i);
			int y = rowY(i) + 30;

			if (!isDelivery(config, entry)) {
				config.quest(entry.questId()).ifPresent(quest -> PageArt.bar(page, x, y, BAR_WIDTH, entry.completed() ? 1 : (double) entry.progress() / quest.count(),
						entry.completed() ? Ink.GOLD : Ink.GREEN));
			}
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		List<ServerPayloads.QuestEntry> entries = entries();
		List<ServerPayloads.QuestEntry> visible = visible(entries);

		if (pageCount(entries) > 1) {
			writePager(graphics, RIGHT, FOOTER_Y, page, pageCount(entries));
		}

		if (visible.isEmpty()) {
			write(graphics, text("no_quests"), LEFT, TOP + 27, Ink.SEPIA);
		}

		for (int i = 0; i < visible.size(); i++) {
			ServerPayloads.QuestEntry entry = visible.get(i);
			int x = rowX(i);
			int y = rowY(i);
			config.quest(entry.questId()).ifPresent(quest -> drawQuest(graphics, entry, quest, x, y, isDelivery(config, entry)));
		}
	}

	private void drawQuest(GuiGraphicsExtractor graphics, ServerPayloads.QuestEntry entry, QuestDefinition quest, int x, int y, boolean delivery) {
		write(graphics, kind(quest, entry.period()), x, y, Ink.RED);
		writeRight(graphics, text("quest_xp", quest.xp()), x + COLUMN, y, Ink.GREEN);
		writeFitted(graphics, quest.name(), x, y + 9, COLUMN - font.width(number(quest.money())) - 12, Ink.BLACK);
		writePrice(graphics, quest.money(), x + COLUMN, y + 9);
		writeFitted(graphics, objective(quest).getString(), x, y + 18, COLUMN, Ink.SEPIA);

		if (entry.completed()) {
			long sealed = sealedAt.getOrDefault(key(entry), 0L);
			OpenBook.drawSeal(graphics, left + x + COLUMN - 12, top + y + 30, Math.min(1, (Util.getMillis() - sealed) / (float) SEAL_MILLIS));
		} else if (!delivery) {
			writeRight(graphics, text("progress", entry.progress(), quest.count()), x + COLUMN, y + 28, Ink.SEPIA);
		}
	}

	/** Quest que ainda espera o jogador entregar os itens. */
	private static boolean isDelivery(GameConfig config, ServerPayloads.QuestEntry entry) {
		return !entry.completed() && config.quest(entry.questId()).filter(quest -> quest.objective() == QuestDefinition.Objective.DELIVER).isPresent();
	}

	/** A mesma diária pode sair em dias diferentes, então a data diferencia uma da outra. */
	private static Component kind(QuestDefinition quest, String period) {
		return quest.kind() == QuestDefinition.Kind.DAILY
				? text("kind.daily", LocalDate.parse(period).format(DAY_AND_MONTH))
				: text("kind." + quest.kind().name().toLowerCase(Locale.ROOT));
	}

	private static Component objective(QuestDefinition quest) {
		return text("objective." + quest.objective().name().toLowerCase(Locale.ROOT), quest.count(), TargetNames.of(quest));
	}

	private void turn(int direction) {
		page += direction;
		rebuildWidgets();
	}

	private static String key(ServerPayloads.QuestEntry entry) {
		return entry.questId() + "@" + entry.period();
	}

	private List<ServerPayloads.QuestEntry> visible(List<ServerPayloads.QuestEntry> entries) {
		return entries.stream().skip((long) page * PAGE_SIZE).limit(PAGE_SIZE).toList();
	}

	private static int pageCount(List<ServerPayloads.QuestEntry> entries) {
		return (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE;
	}

	private static List<ServerPayloads.QuestEntry> entries() {
		ServerPayloads.Quests quests = ClientState.quests();
		return quests == null ? List.of() : quests.entries();
	}

	private static int rowX(int index) {
		return index < LEFT_ROWS ? LEFT : RIGHT;
	}

	private static int rowY(int index) {
		return index < LEFT_ROWS ? TOP + 26 + index * 48 : TOP - 3 + (index - LEFT_ROWS) * 47;
	}
}
