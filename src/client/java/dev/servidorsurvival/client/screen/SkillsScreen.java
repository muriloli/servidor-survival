package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClassBooks;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillBranch;
import dev.servidorsurvival.config.SkillNode;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.progress.SkillRoute;
import dev.servidorsurvival.progress.SkillTreeLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Árvore em tela cheia: arrastar move, a roda do mouse aproxima e um clique aprende. */
public final class SkillsScreen extends ModScreen {
	private static final Identifier BACKGROUND = texture("background");
	private static final Identifier CORE = texture("core");
	private static final Identifier LINK = texture("link");
	private static final Identifier GLOW = texture("glow");
	private static final Identifier RING = texture("ring");
	private static final Identifier SHADE = texture("shade");
	private static final Identifier NODE = texture("node");
	private static final Identifier MASTER_NODE = texture("node_master");

	private static final SkillTreeLayout.Point CENTER = new SkillTreeLayout.Point(0, 0);
	private static final int[] BRANCH_COLORS = {0xFFFF6A4D, 0xFF6FE07A, 0xFFFFA83D, 0xFFFFD95A, 0xFFFF8552, 0xFFA97BFF, 0xFFFFF0B0, 0xFF9DB8D6, 0xFF55E0A8, 0xFFD968F0};
	private static final int LINK_LOCKED = 0xFF6B5D49;
	private static final int LINK_ROUTE = 0xFFFFF3D0;
	private static final int BAR_COLOR = 0xF008080E;
	private static final int BAR_HEIGHT = 26;
	private static final int TEXTURE_SIZE = 16;
	private static final int ITEM_SIZE = 16;
	private static final int BACKGROUND_SIZE = 512;
	private static final float BACKGROUND_DEPTH = 0.12f;
	private static final float NODE_RADIUS = 12.5f;
	private static final float NOTABLE_RADIUS = 16;
	private static final float MASTER_RADIUS = 22;
	private static final int TOOLTIP_WIDTH = 190;
	private static final float CORE_SIZE = SkillTreeLayout.CORE_RADIUS * 2.15f;
	private static final float MAX_ZOOM = 2.2f;
	private static final float ZOOM_STEP = 1.18f;
	private static final float CLICK_DISTANCE = 4;
	private static final double PULSE_MILLIS = 380;

	private enum State {
		OWNED, AVAILABLE, LOCKED, OTHER_CLASS
	}

	private final Map<String, State> states = new HashMap<>();
	private final Map<String, ItemStack> icons = new HashMap<>();
	private final Map<String, Integer> colors = new HashMap<>();
	private @Nullable SkillTreeLayout layout;
	private boolean confirmingReset;
	private boolean pressed;
	private double dragged;
	private float zoom;
	private float panX;
	private float panY;

	/** Preenchido quando a tela mostra só a árvore da classe de um livro. */
	private final ClassBooks.@Nullable ClassBook book;

	public SkillsScreen() {
		super(Tab.SKILLS);
		book = null;
	}

	public SkillsScreen(ClassBooks.ClassBook book) {
		super(Tab.SKILLS);
		this.book = book;
	}

	@Override
	protected ClassBooks.@Nullable ClassBook classTab() {
		return book;
	}

	private GameConfig.Skills shown(GameConfig.Skills skills) {
		// Os ramos de um livro ficam fora da árvore geral.
		List<SkillBranch> branches = skills.branches().stream()
				.filter(branch -> book == null ? branch.book() == null : branch.id().equals(book.branch())).toList();
		return new GameConfig.Skills(branches,
				skills.nodes().stream().filter(node -> branches.stream().anyMatch(branch -> branch.id().equals(node.branch()))).toList());
	}

	@Override
	protected void requestData() {
		ClientState.request(ClientPayloads.Simple.PROFILE);
	}

	@Override
	protected int panelHeight() {
		return height;
	}

	@Override
	protected void build(GameConfig config) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null) {
			return;
		}

		if (layout == null) {
			layout = SkillTreeLayout.of(shown(config.skills()));
			config.skills().nodes().forEach(node -> icons.put(node.id(), SkillIcons.of(node)));
			List<SkillBranch> branches = config.skills().branches();
			branches.forEach(branch -> colors.put(branch.id(), BRANCH_COLORS[branches.indexOf(branch) % BRANCH_COLORS.length]));
			center();
		}

		config.skills().nodes().forEach(node -> states.put(node.id(), state(config, profile, node)));
		Component label = confirmingReset ? text("confirm") : text("reset_skills");
		Button reset = button(label, width - left - PADDING - 90, BAR_HEIGHT + 4, 90, text("reset_skills_tooltip", number(config.progression().skillResetCost())), () -> {
			if (confirmingReset) {
				ClientState.request(ClientPayloads.Simple.RESET_SKILLS);
			}

			confirmingReset = !confirmingReset;
			rebuildWidgets();
		});
		reset.active = !profile.skills().isEmpty();
		button(text("center_skills"), width - left - PADDING - 70, height - 16 - PADDING, 70, this::center);
	}

	private static State state(GameConfig config, ServerPayloads.Profile profile, SkillNode node) {
		String classId = config.branch(node).classId();

		if (profile.skills().contains(node.id())) {
			return State.OWNED;
		} else if (classId != null && !classId.equals(profile.classId())) {
			return State.OTHER_CLASS;
		}

		boolean available = profile.level() >= node.level() && node.reachable(profile.skills()) && !node.blocked(profile.skills()) && points(config, profile) >= node.cost();
		return available ? State.AVAILABLE : State.LOCKED;
	}

	private void center() {
		zoom = fittingZoom();
		panX = 0;
		panY = 0;

		// Um ramo sozinho cresce só para cima, então a câmera enquadra o braço em vez do centro.
		if (book != null) {
			float highest = (float) layout.spots().stream().mapToDouble(spot -> spot.point().y()).min().orElse(0) - 40;
			float lowest = SkillTreeLayout.CORE_RADIUS + 12;
			zoom = Mth.clamp((height - BAR_HEIGHT - 24) / (lowest - highest), fittingZoom(), MAX_ZOOM);
			panY = -(highest + lowest) / 2 * zoom;
		}
	}

	private float fittingZoom() {
		return Math.min(1, (height - BAR_HEIGHT) / (2 * layout.radius()));
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int size = Math.max(width, height) * 5 / 4;
		int x = (int) ((width - size) / 2 + Mth.clamp(panX * BACKGROUND_DEPTH, (width - size) / 2f, (size - width) / 2f));
		int y = (int) ((height - size) / 2 + Mth.clamp(panY * BACKGROUND_DEPTH, (height - size) / 2f, (size - height) / 2f));
		graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, x, y, 0, 0, size, size, BACKGROUND_SIZE, BACKGROUND_SIZE, BACKGROUND_SIZE, BACKGROUND_SIZE);

		if (layout != null) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(originX(), originY());
			graphics.pose().scale(zoom);
			drawTree(graphics, spotAt(mouseX, mouseY));
			graphics.pose().popMatrix();
			drawBranchNames(graphics);
		}

		graphics.fill(0, 0, width, BAR_HEIGHT, BAR_COLOR);
		graphics.fillGradient(0, BAR_HEIGHT, width, BAR_HEIGHT + 6, BAR_COLOR, 0);
	}

	private void drawTree(GuiGraphicsExtractor graphics, Optional<SkillTreeLayout.Spot> hovered) {
		Set<String> route = hovered.map(spot -> route(spot.node())).orElse(List.of()).stream().map(SkillNode::id).collect(Collectors.toSet());
		float pulse = 0.5f + 0.5f * (float) Math.sin(Util.getMillis() / PULSE_MILLIS);

		layout.links().forEach(link -> drawLink(graphics, link, route.contains(link.to().id()) && (reached(link) || route.contains(link.from().id())), pulse));
		drawImage(graphics, GLOW, CENTER, CORE_SIZE * 2.4f, ARGB.color(0.35f, GOLD));
		drawImage(graphics, CORE, CENTER, CORE_SIZE * 1.6f, WHITE);
		layout.spots().forEach(spot -> drawSpot(graphics, spot, route.contains(spot.node().id()), hovered.filter(spot::equals).isPresent(), pulse));
	}

	/** Uma habilidade pode ter vários caminhos até ela, e só os que o jogador já percorreu acendem. */
	private boolean reached(SkillTreeLayout.Link link) {
		return link.from() == null || states.get(link.from().id()) == State.OWNED;
	}

	private void drawLink(GuiGraphicsExtractor graphics, SkillTreeLayout.Link link, boolean onRoute, float pulse) {
		int color = colors.get(link.to().branch());

		State state = states.get(link.to().id());

		switch (state == State.OTHER_CLASS || reached(link) ? state : State.LOCKED) {
			case OWNED -> {
				drawLine(graphics, link, 13, color);
				drawLine(graphics, link, 5, WHITE);
			}
			case AVAILABLE -> drawLine(graphics, link, 9, ARGB.color(0.45f + 0.4f * pulse, color));
			case LOCKED -> drawLine(graphics, link, onRoute ? 9 : 7, onRoute ? LINK_ROUTE : ARGB.color(0.4f, color));
			case OTHER_CLASS -> drawLine(graphics, link, 6, ARGB.color(0.4f, LINK_LOCKED));
		}
	}

	private void drawSpot(GuiGraphicsExtractor graphics, SkillTreeLayout.Spot spot, boolean onRoute, boolean hovered, float pulse) {
		State state = states.get(spot.node().id());
		int color = colors.get(spot.node().branch());
		float size = 2 * radius(spot);
		boolean master = spot.rank() == SkillTreeLayout.Rank.MASTER;
		float inside = master ? 0.58f * size : 0.74f * size;

		if (state == State.OWNED || state == State.AVAILABLE) {
			drawImage(graphics, GLOW, spot.point(), size * 2, ARGB.color(state == State.OWNED ? 0.85f : 0.2f + 0.5f * pulse, color));
		}

		drawImage(graphics, master ? MASTER_NODE : NODE, spot.point(), size, switch (state) {
			case OWNED, AVAILABLE -> WHITE;
			case LOCKED -> 0xFFA0A0A0;
			case OTHER_CLASS -> 0xFF5A5A60;
		});
		drawIcon(graphics, icons.get(spot.node().id()), spot.point(), inside * 0.78f);

		if (state == State.LOCKED || state == State.OTHER_CLASS) {
			drawImage(graphics, SHADE, spot.point(), inside, ARGB.white(state == State.LOCKED ? 0.42f : 0.72f));
		}

		if (hovered || onRoute) {
			drawImage(graphics, RING, spot.point(), inside / 0.74f, hovered ? WHITE : LINK_ROUTE);
		} else if (state == State.OWNED) {
			drawImage(graphics, RING, spot.point(), inside / 0.74f, color);
		} else if (spot.rank() == SkillTreeLayout.Rank.NOTABLE) {
			drawImage(graphics, RING, spot.point(), inside / 0.74f, ARGB.color(state == State.OTHER_CLASS ? 0.25f : 0.6f, color));
		}
	}

	private void drawBranchNames(GuiGraphicsExtractor graphics) {
		for (SkillTreeLayout.Arm arm : layout.arms()) {
			boolean otherClass = layout.spots().stream().anyMatch(spot -> spot.node().branch().equals(arm.branch().id()) && states.get(spot.node().id()) == State.OTHER_CLASS);
			float distance = arm.tip().distance(CENTER);
			int x = Math.round(screenX(arm.tip()) + Mth.clamp(2 * arm.tip().x() / distance, -1, 1) * font.width(arm.branch().name()) / 2);
			int y = Math.round(screenY(arm.tip()) + arm.tip().y() / distance * font.lineHeight / 2) - font.lineHeight / 2;
			graphics.centeredText(font, arm.branch().name(), x, y, otherClass ? 0xFF7C7C88 : colors.get(arm.branch().id()));
		}
	}

	private static void drawImage(GuiGraphicsExtractor graphics, Identifier texture, SkillTreeLayout.Point center, float size, int color) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(center.x() - size / 2, center.y() - size / 2);
		graphics.pose().scale(size / TEXTURE_SIZE);
		graphics.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0, 0, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, color);
		graphics.pose().popMatrix();
	}

	private static void drawIcon(GuiGraphicsExtractor graphics, ItemStack icon, SkillTreeLayout.Point center, float size) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(center.x() - size / 2, center.y() - size / 2);
		graphics.pose().scale(size / ITEM_SIZE);
		graphics.item(icon, 0, 0);
		graphics.pose().popMatrix();
	}

	private static void drawLine(GuiGraphicsExtractor graphics, SkillTreeLayout.Link link, float thickness, int color) {
		SkillTreeLayout.Point from = link.start();
		SkillTreeLayout.Point to = link.end();
		graphics.pose().pushMatrix();
		graphics.pose().translate(from.x(), from.y());
		graphics.pose().rotate((float) Math.atan2(to.y() - from.y(), to.x() - from.x()));
		graphics.pose().scale(from.distance(to) / TEXTURE_SIZE, thickness / TEXTURE_SIZE);
		graphics.blit(RenderPipelines.GUI_TEXTURED, LINK, 0, -TEXTURE_SIZE / 2, 0, 0, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, color);
		graphics.pose().popMatrix();
	}

	@Override
	protected void draw(GuiGraphicsExtractor graphics, GameConfig config, int mouseX, int mouseY) {
		ServerPayloads.Profile profile = ClientState.profile();

		if (profile == null || layout == null) {
			graphics.centeredText(font, text("loading"), width / 2, height / 2, GRAY);
			return;
		}

		graphics.text(font, text("points", points(config, profile)), PADDING, BAR_HEIGHT + 8, GOLD);

		if (!noticeVisible()) {
			graphics.text(font, text("skills_drag"), PADDING, height - PADDING - 2 * font.lineHeight, GRAY);
			graphics.text(font, text("skills_zoom"), PADDING, height - PADDING - font.lineHeight + 2, GRAY);
		}

		spotAt(mouseX, mouseY).ifPresent(spot -> graphics.setTooltipForNextFrame(font,
				tooltip(config, profile, spot.node()).stream().flatMap(line -> font.split(line, TOOLTIP_WIDTH).stream()).toList(), mouseX, mouseY));
	}

	private List<Component> tooltip(GameConfig config, ServerPayloads.Profile profile, SkillNode node) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.literal(node.name()).withColor(colors.get(node.branch())));
		lines.add(Component.literal(node.description()));

		if (node.drawback() != null) {
			lines.add(Component.literal(node.drawback()).withStyle(ChatFormatting.RED));
		}

		switch (states.get(node.id())) {
			case OWNED -> lines.add(text("skill_owned").copy().withStyle(ChatFormatting.GREEN));
			case AVAILABLE -> {
				lines.add(text("skill_cost", node.cost()).copy().withStyle(ChatFormatting.GRAY));
				lines.add(text("skill_learn").copy().withStyle(ChatFormatting.GREEN));
			}
			case OTHER_CLASS -> lines.add(text("skill_other_class", config.branch(node).name()).copy().withStyle(ChatFormatting.RED));
			case LOCKED -> {
				List<SkillNode> route = route(node);
				int cost = SkillRoute.cost(route);
				lines.add(text("skill_cost", node.cost()).copy().withStyle(ChatFormatting.GRAY));

				if (route.size() > 1) {
					lines.add(text("skill_route", route.size(), cost).copy().withStyle(ChatFormatting.GRAY));
				}

				if (profile.level() < node.level()) {
					lines.add(text("skill_level", node.level()).copy().withStyle(ChatFormatting.RED));
				}

				if (points(config, profile) < cost) {
					lines.add(text("skill_points_missing", cost - points(config, profile)).copy().withStyle(ChatFormatting.RED));
				}
			}
		}

		return lines;
	}

	private List<SkillNode> route(SkillNode node) {
		boolean wanted = states.get(node.id()) == State.AVAILABLE || states.get(node.id()) == State.LOCKED;
		return wanted ? SkillRoute.cheapest(ClientState.config().skills(), ClientState.profile().skills(), node) : List.of();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}

		pressed = event.button() == 0;
		dragged = 0;
		return pressed;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double movedX, double movedY) {
		if (!pressed || layout == null) {
			return super.mouseDragged(event, movedX, movedY);
		}

		dragged += Math.abs(movedX) + Math.abs(movedY);
		pan(panX + (float) movedX, panY + (float) movedY);
		return true;
	}

	/** Só aprende ao soltar sem ter arrastado, para mover a árvore nunca gastar pontos. */
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (!pressed) {
			return super.mouseReleased(event);
		}

		pressed = false;

		if (dragged < CLICK_DISTANCE) {
			spotAt(event.x(), event.y()).filter(spot -> states.get(spot.node().id()) == State.AVAILABLE)
					.ifPresent(spot -> ClientState.send(new ClientPayloads.UnlockSkill(spot.node().id())));
		}

		return true;
	}

	/** Aproxima mantendo parado o ponto que está embaixo do mouse. */
	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (layout == null) {
			return false;
		}

		float before = zoom;
		zoom = Mth.clamp(zoom * (float) Math.pow(ZOOM_STEP, scrollY), fittingZoom(), MAX_ZOOM);
		float change = 1 - zoom / before;
		pan(panX + ((float) x - originX()) * change, panY + ((float) y - originY()) * change);
		return true;
	}

	private void pan(float x, float y) {
		float limit = layout.radius() * zoom;
		panX = Mth.clamp(x, -limit, limit);
		panY = Mth.clamp(y, -limit, limit);
	}

	private Optional<SkillTreeLayout.Spot> spotAt(double x, double y) {
		if (layout == null || y < BAR_HEIGHT) {
			return Optional.empty();
		}

		SkillTreeLayout.Point mouse = new SkillTreeLayout.Point(((float) x - originX()) / zoom, ((float) y - originY()) / zoom);
		return layout.spots().stream().filter(spot -> spot.point().distance(mouse) <= radius(spot)).findFirst();
	}

	public Optional<ScreenPosition> positionOf(String skillId) {
		return layout == null ? Optional.empty() : layout.spots().stream().filter(spot -> spot.node().id().equals(skillId)).findFirst()
				.map(spot -> new ScreenPosition(screenX(spot.point()), screenY(spot.point())));
	}

	private float originX() {
		return width / 2f + panX;
	}

	private float originY() {
		return (height + BAR_HEIGHT) / 2f + panY;
	}

	private int screenX(SkillTreeLayout.Point point) {
		return Math.round(originX() + point.x() * zoom);
	}

	private int screenY(SkillTreeLayout.Point point) {
		return Math.round(originY() + point.y() * zoom);
	}

	private static float radius(SkillTreeLayout.Spot spot) {
		return switch (spot.rank()) {
			case COMMON -> NODE_RADIUS;
			case NOTABLE -> NOTABLE_RADIUS;
			case MASTER -> MASTER_RADIUS;
		};
	}

	private static int points(GameConfig config, ServerPayloads.Profile profile) {
		int spent = profile.skills().stream().flatMap(id -> config.skill(id).stream()).mapToInt(SkillNode::cost).sum();
		return Math.max(0, config.progression().skillPoints(profile.level()) - spent);
	}

	private static Identifier texture(String name) {
		return ServidorSurvival.id("textures/gui/skills/" + name + ".png");
	}
}
