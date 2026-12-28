package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.OpenBook;
import dev.servidorsurvival.client.book.Painting;
import dev.servidorsurvival.client.book.SkillTreeArt;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillBranch;
import dev.servidorsurvival.config.SkillNode;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Resumo dos ramos que são de todos, à esquerda, e a árvore da classe, à direita. */
public final class SkillsPage extends BookScreen {
	private static final int ROW_HEIGHT = 24;
	private static final int ROWS_TOP = TOP + 42;

	/** Lugar de cada habilidade no desenho, na ordem do arquivo de configuração. Todos os ramos de classe têm a mesma forma. */
	private static final int[][] SPOTS = {{75, 160}, {42, 134}, {28, 104}, {36, 72}, {108, 134}, {122, 104}, {114, 72}, {75, 88}, {24, 39}, {126, 39}};
	private static final int FIRST_MASTER = 8;

	public SkillsPage() {
		super(Chapter.SKILLS);
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected void build(GameConfig config) {
		int count = sharedBranches(config).size();
		button(text("open_tree"), LEFT, ROWS_TOP + count * ROW_HEIGHT + 38, COLUMN, () -> minecraft.gui.setScreen(new SkillsScreen()));
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			return;
		}

		if (profile.classId().isEmpty()) {
			button(text("go_to_class"), RIGHT, TOP + 158, COLUMN, () -> turnTo(Chapter.CLASS));
			return;
		}

		List<SkillNode> nodes = classNodes(config, profile);
		List<SkillTreeArt.Knot> knots = knots(config, profile, nodes);

		for (int i = 0; i < knots.size(); i++) {
			SkillTreeArt.Knot knot = knots.get(i);
			String id = nodes.get(i).id();
			area(Component.literal(nodes.get(i).name()), knot.x() - knot.radius(), knot.y() - knot.radius(), 2 * knot.radius(), 2 * knot.radius(),
					() -> ClientState.send(new ClientPayloads.UnlockSkill(id))).active = knot.available();
		}
	}

	@Override
	protected void paint(Painting page, GameConfig config) {
		paintHeading(page, title, LEFT);
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			return;
		}

		List<SkillBranch> branches = sharedBranches(config);

		for (int i = 0; i < branches.size(); i++) {
			paintProgress(page, ROWS_TOP + i * ROW_HEIGHT + 11, learned(config, profile, branches.get(i)), nodes(config, branches.get(i)).size());
		}

		Optional<SkillBranch> own = classBranch(config, profile);
		paintHeading(page, own.<Component>map(branch -> Component.literal(branch.name())).orElse(text("class_branch")), RIGHT);
		List<SkillTreeArt.Knot> knots = knots(config, profile, classNodes(config, profile));

		if (!knots.isEmpty()) {
			SkillTreeArt.paint(page, knots, look());
		}
	}

	private static void paintProgress(Painting page, int y, int learned, int total) {
		int step = Math.max(3, (COLUMN - 21) / Math.max(1, total));

		for (int i = 0; i < total; i++) {
			page.block(LEFT + 21 + i * Math.min(step, 7), y, Math.min(step, 7) - 2, 2, i < learned ? Ink.GREEN : Ink.ROW_LINE);
		}
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			write(graphics, text("loading"), LEFT, TOP + 27, Ink.SEPIA);
			return;
		}

		writeLine(graphics, text("free_points"), Component.literal(number(SkillsScreen.points(config, profile))), LEFT, TOP + 27, Ink.RED);
		List<SkillBranch> branches = sharedBranches(config);

		for (int i = 0; i < branches.size(); i++) {
			List<SkillNode> nodes = nodes(config, branches.get(i));
			int y = ROWS_TOP + i * ROW_HEIGHT;
			graphics.item(SkillIcons.of(nodes.getFirst()), left + LEFT, top + y - 4);
			write(graphics, Component.literal(branches.get(i).name()), LEFT + 21, y, Ink.BLACK);
			writeRight(graphics, text("of", learned(config, profile, branches.get(i)), nodes.size()), LEFT + COLUMN, y, Ink.SEPIA);
		}

		writeParagraph(graphics, text("skills_page"), LEFT, ROWS_TOP + branches.size() * ROW_HEIGHT + 2, COLUMN, Ink.SEPIA);

		if (profile.classId().isEmpty()) {
			writeParagraph(graphics, text("no_branch"), RIGHT, TOP + 27, COLUMN, Ink.SEPIA);
			return;
		}

		List<SkillNode> nodes = classNodes(config, profile);
		List<SkillTreeArt.Knot> knots = knots(config, profile, nodes);

		for (int i = 0; i < knots.size(); i++) {
			SkillTreeArt.Knot knot = knots.get(i);
			graphics.item(SkillIcons.of(nodes.get(i)), left + knot.x() - 8, top + knot.y() - 8);

			if (!knot.owned() && !knot.available()) {
				OpenBook.drawVeil(graphics, left + knot.x(), top + knot.y());
			}

			if (isOver(knot.x() - knot.radius(), knot.y() - knot.radius(), 2 * knot.radius(), 2 * knot.radius(), mouseX, mouseY)) {
				showTip(tooltip(config, profile, nodes.get(i)));
			}
		}
	}

	private static List<Component> tooltip(GameConfig config, ServerPayloads.Profile profile, SkillNode node) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal(node.name()).withStyle(ChatFormatting.GOLD));
		lines.add(Component.literal(node.description()));

		if (node.drawback() != null) {
			lines.add(Component.literal(node.drawback()).withStyle(ChatFormatting.RED));
		}

		SkillsScreen.State state = SkillsScreen.state(config, profile, node);

		if (state == SkillsScreen.State.OWNED) {
			lines.add(text("skill_owned").copy().withStyle(ChatFormatting.GREEN));
			return lines;
		}

		lines.add(text("skill_cost", node.cost()).copy().withStyle(ChatFormatting.GRAY));

		if (state == SkillsScreen.State.AVAILABLE) {
			lines.add(text("skill_learn").copy().withStyle(ChatFormatting.GREEN));
		} else if (profile.level() < node.level()) {
			lines.add(text("skill_level", node.level()).copy().withStyle(ChatFormatting.RED));
		}

		return lines;
	}

	private static List<SkillBranch> sharedBranches(GameConfig config) {
		return config.skills().branches().stream().filter(branch -> branch.classId() == null).toList();
	}

	private static Optional<SkillBranch> classBranch(GameConfig config, ServerPayloads.Profile profile) {
		return config.skills().branches().stream().filter(branch -> profile.classId().equals(branch.classId())).findFirst();
	}

	private static List<SkillNode> nodes(GameConfig config, SkillBranch branch) {
		return config.skills().nodes().stream().filter(node -> node.branch().equals(branch.id())).toList();
	}

	/** Um ramo que não cabe no desenho fica só na árvore inteira. */
	private static List<SkillNode> classNodes(GameConfig config, ServerPayloads.Profile profile) {
		return classBranch(config, profile).map(branch -> nodes(config, branch)).filter(nodes -> nodes.size() == SPOTS.length).orElse(List.of());
	}

	private static int learned(GameConfig config, ServerPayloads.Profile profile, SkillBranch branch) {
		return (int) nodes(config, branch).stream().filter(node -> profile.skills().contains(node.id())).count();
	}

	private static List<SkillTreeArt.Knot> knots(GameConfig config, ServerPayloads.Profile profile, List<SkillNode> nodes) {
		List<String> ids = nodes.stream().map(SkillNode::id).toList();
		List<SkillTreeArt.Knot> knots = new ArrayList<>();

		for (int i = 0; i < nodes.size(); i++) {
			SkillNode node = nodes.get(i);
			SkillsScreen.State state = SkillsScreen.state(config, profile, node);
			List<Integer> parents = node.requires().stream().map(ids::indexOf).filter(parent -> parent >= 0).toList();
			knots.add(new SkillTreeArt.Knot(RIGHT + SPOTS[i][0], TOP + SPOTS[i][1], i >= FIRST_MASTER, parents,
					state == SkillsScreen.State.OWNED, state == SkillsScreen.State.AVAILABLE));
		}

		return knots;
	}
}
