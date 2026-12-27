package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.QuestDefinition;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.quest.TargetNames;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public final class QuestsScreen extends ModScreen {
	private static final int PAGE_SIZE = 5;
	private static final int ROW_HEIGHT = 30;
	private static final int FOOTER_Y = PANEL_HEIGHT - 32;

	private static final DateTimeFormatter DAY_AND_MONTH = DateTimeFormatter.ofPattern("dd/MM");

	private int page;

	public QuestsScreen() {
		super(Tab.QUESTS);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.QUESTS);
	}

	@Override
	protected void build(GameConfig config) {
		List<ServerPayloads.QuestEntry> entries = entries();
		page = Math.min(page, Math.max(0, pageCount(entries) - 1));
		List<ServerPayloads.QuestEntry> visible = visible(entries);

		for (int i = 0; i < visible.size(); i++) {
			ServerPayloads.QuestEntry entry = visible.get(i);

			if (!entry.completed() && config.quest(entry.questId()).filter(quest -> quest.objective() == QuestDefinition.Objective.DELIVER).isPresent()) {
				button(text("deliver"), PANEL_WIDTH - PADDING - 56, rowY(i) + 12, 56,
						() -> ClientState.send(new ClientPayloads.DeliverQuest(entry.questId(), entry.period())));
			}
		}

		button(Component.literal("<"), PADDING, FOOTER_Y, 16, () -> turn(-1)).active = page > 0;
		button(Component.literal(">"), PADDING + 74, FOOTER_Y, 16, () -> turn(1)).active = page + 1 < pageCount(entries);
		button(text("contracts"), PANEL_WIDTH - PADDING - 80, FOOTER_Y, 80, () -> minecraft.gui.setScreen(new ContractsScreen()));
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		List<ServerPayloads.QuestEntry> entries = entries();
		List<ServerPayloads.QuestEntry> visible = visible(entries);
		graphics.centeredText(font, text("page", page + 1, Math.max(1, pageCount(entries))), left + PADDING + 45, top + FOOTER_Y + 4, GRAY);

		if (visible.isEmpty()) {
			write(graphics, text("no_quests"), PADDING, CONTENT_TOP, GRAY);
		}

		for (int i = 0; i < visible.size(); i++) {
			ServerPayloads.QuestEntry entry = visible.get(i);
			int y = rowY(i);
			config.quest(entry.questId()).ifPresent(quest -> {
				writeFitted(graphics, text("quest_title", kind(quest, entry.period()), quest.name()).getString(), PADDING, y, 180, WHITE);
				writeRight(graphics, text("quest_reward", quest.xp(), number(quest.money())), PANEL_WIDTH - PADDING, y, GOLD);
				writeFitted(graphics, objective(quest).getString(), PADDING, y + 10, 236, GRAY);
				bar(graphics, PADDING, y + 20, 180, (double) entry.progress() / quest.count(), entry.completed() ? GOLD : GREEN);
				write(graphics, entry.completed() ? text("done") : Component.literal(entry.progress() + "/" + quest.count()), PADDING + 186, y + 19, GRAY);
			});
		}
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

	private static int rowY(int index) {
		return CONTENT_TOP + index * ROW_HEIGHT;
	}
}
