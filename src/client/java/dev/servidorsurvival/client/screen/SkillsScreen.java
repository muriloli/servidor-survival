package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillBranch;
import dev.servidorsurvival.config.SkillNode;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Uma coluna por ramo: os gerais e o da classe escolhida. */
public final class SkillsScreen extends ModScreen {
	private static final int NODE_HEIGHT = 16;
	private static final int NODE_STEP = 18;
	private static final int NODES_TOP = CONTENT_TOP + 26;

	private boolean confirmingReset;

	public SkillsScreen() {
		super(Tab.SKILLS);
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

		List<SkillBranch> branches = branches(config, profile);

		for (int column = 0; column < branches.size(); column++) {
			List<SkillNode> nodes = nodes(config, branches.get(column));

			for (int row = 0; row < nodes.size(); row++) {
				addNode(config, profile, nodes.get(row), columnX(branches, column), NODES_TOP + row * NODE_STEP, columnWidth(branches) - 4);
			}
		}

		Component label = confirmingReset ? text("confirm") : text("reset_skills");
		Button reset = button(label, PANEL_WIDTH - PADDING - 90, CONTENT_TOP - 3, 90, text("reset_skills_tooltip", number(config.progression().skillResetCost())), () -> {
			if (confirmingReset) {
				ClientState.request(ClientPayloads.Simple.RESET_SKILLS);
			}

			confirmingReset = !confirmingReset;
			rebuildWidgets();
		});
		reset.active = !profile.skills().isEmpty();
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			write(graphics, text("loading"), PADDING, CONTENT_TOP, GRAY);
			return;
		}

		write(graphics, text("points", points(config, profile)), PADDING, CONTENT_TOP, GOLD);
		List<SkillBranch> branches = branches(config, profile);

		for (int column = 0; column < branches.size(); column++) {
			int x = columnX(branches, column);
			int center = left + x + (columnWidth(branches) - 4) / 2;
			writeFitted(graphics, branches.get(column).name(), x, CONTENT_TOP + 15, columnWidth(branches) - 4, WHITE);
			List<SkillNode> nodes = nodes(config, branches.get(column));

			for (int row = 1; row < nodes.size(); row++) {
				int y = top + NODES_TOP + row * NODE_STEP;
				graphics.fill(center - 1, y - (NODE_STEP - NODE_HEIGHT), center + 1, y, profile.skills().contains(nodes.get(row).id()) ? GREEN : GRAY);
			}
		}
	}

	private void addNode(GameConfig config, ServerPayloads.Profile profile, SkillNode node, int x, int y, int nodeWidth) {
		boolean owned = profile.skills().contains(node.id());
		boolean available = !owned && profile.level() >= node.level() && profile.skills().containsAll(node.requires()) && points(config, profile) >= node.cost();
		Component tooltip = Component.literal(node.name()).withStyle(ChatFormatting.GOLD)
				.append("\n").append(Component.literal(node.description()).withStyle(ChatFormatting.WHITE))
				.append("\n").append((owned ? text("skill_owned") : text("skill_cost", node.cost(), node.level())).copy().withStyle(ChatFormatting.GRAY));
		Component label = Component.literal(node.name()).withStyle(owned ? ChatFormatting.GREEN : available ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY);
		button(label, x, y, nodeWidth, tooltip, () -> ClientState.send(new ClientPayloads.UnlockSkill(node.id()))).active = available;
	}

	private static int points(GameConfig config, ServerPayloads.Profile profile) {
		int spent = profile.skills().stream().flatMap(id -> config.skill(id).stream()).mapToInt(SkillNode::cost).sum();
		return Math.max(0, config.progression().skillPoints(profile.level()) - spent);
	}

	private static List<SkillBranch> branches(GameConfig config, ServerPayloads.Profile profile) {
		return config.skills().branches().stream().filter(branch -> branch.classId() == null || branch.classId().equals(profile.classId())).toList();
	}

	private static List<SkillNode> nodes(GameConfig config, SkillBranch branch) {
		return config.skills().nodes().stream().filter(node -> node.branch().equals(branch.id())).toList();
	}

	private static int columnWidth(List<SkillBranch> branches) {
		return (PANEL_WIDTH - 2 * PADDING) / Math.max(1, branches.size());
	}

	private static int columnX(List<SkillBranch> branches, int column) {
		return PADDING + column * columnWidth(branches);
	}
}
