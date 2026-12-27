package dev.servidorsurvival.progress;

import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillBranch;
import dev.servidorsurvival.config.SkillNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Posição de cada habilidade na árvore, calculada só com os ramos e os requisitos do arquivo de configuração.
 * Cada ramo é um braço que sai do centro (0, 0), e as habilidades do mesmo passo ficam lado a lado, na ordem do arquivo.
 */
public record SkillTreeLayout(List<Arm> arms, List<Spot> spots, List<Link> links, float radius) {
	public static final float CORE_RADIUS = 28;

	private static final float START = 62;
	private static final float CLASS_START = 92;
	private static final float STEP = 40;
	private static final float MASTER_GAP = 12;
	private static final float LABEL_GAP = 26;
	private static final float MARGIN = 70;
	private static final double LANE_ANGLE = Math.toRadians(13);
	private static final double SMALLEST_LANE = 27;

	public record Point(float x, float y) {
		public float distance(Point other) {
			return (float) Math.hypot(x - other.x, y - other.y);
		}

		private static Point polar(double angle, float distance) {
			return new Point((float) (Math.cos(angle) * distance), (float) (Math.sin(angle) * distance));
		}
	}

	/** {@code tip} é o ponto logo depois da última habilidade, onde fica o nome do ramo. */
	public record Arm(SkillBranch branch, Point tip) {
	}

	/** Mestre não leva a nenhuma outra habilidade, e notável só leva a mestres. */
	public enum Rank {
		COMMON, NOTABLE, MASTER
	}

	public record Spot(SkillNode node, Point point, Rank rank) {
	}

	/** Sem {@code from}, a ligação sai do centro. */
	public record Link(@Nullable SkillNode from, SkillNode to, Point start, Point end) {
	}

	public static SkillTreeLayout of(GameConfig.Skills skills) {
		List<SkillBranch> branches = spread(skills.branches().stream().filter(branch -> skills.nodes().stream().anyMatch(node -> node.branch().equals(branch.id()))).toList());
		Map<String, Integer> steps = steps(skills.nodes());
		Map<String, Rank> ranks = ranks(skills.nodes());
		Map<String, Spot> spots = new HashMap<>();
		List<Arm> arms = new ArrayList<>();
		float radius = 0;

		for (int i = 0; i < branches.size(); i++) {
			SkillBranch branch = branches.get(i);
			double angle = 2 * Math.PI * i / branches.size() - Math.PI / 2;
			float end = 0;

			for (SkillNode node : skills.nodes().stream().filter(node -> node.branch().equals(branch.id())).toList()) {
				int step = steps.get(node.id());
				Rank rank = ranks.get(node.id());
				List<SkillNode> lanes = skills.nodes().stream().filter(other -> other.branch().equals(branch.id()) && steps.get(other.id()) == step).toList();
				float distance = (branch.classId() == null ? START : CLASS_START) + step * STEP + (rank == Rank.MASTER ? MASTER_GAP : 0);
				double lane = (lanes.indexOf(node) - (lanes.size() - 1) / 2.0) * Math.max(LANE_ANGLE, SMALLEST_LANE / distance);
				spots.put(node.id(), new Spot(node, Point.polar(angle + lane, distance), rank));
				end = Math.max(end, distance);
			}

			arms.add(new Arm(branch, Point.polar(angle, end + LABEL_GAP)));
			radius = Math.max(radius, end + MARGIN);
		}

		return new SkillTreeLayout(List.copyOf(arms), skills.nodes().stream().map(node -> spots.get(node.id())).toList(), links(skills.nodes(), spots), radius);
	}

	private static List<Link> links(List<SkillNode> nodes, Map<String, Spot> spots) {
		return nodes.stream().flatMap(node -> {
			Point end = spots.get(node.id()).point();

			if (node.requires().isEmpty()) {
				return Stream.of(new Link(null, node, Point.polar(Math.atan2(end.y(), end.x()), CORE_RADIUS), end));
			}

			return node.requires().stream().map(spots::get).map(from -> new Link(from.node(), node, from.point(), end));
		}).toList();
	}

	/** Mistura os ramos gerais com os das classes, para os dois tipos ficarem em volta do centro inteiro. */
	private static List<SkillBranch> spread(List<SkillBranch> branches) {
		Predicate<SkillBranch> general = branch -> branch.classId() == null;
		Map<SkillBranch, Double> order = new HashMap<>();

		for (List<SkillBranch> group : List.of(branches.stream().filter(general).toList(), branches.stream().filter(general.negate()).toList())) {
			IntStream.range(0, group.size()).forEach(i -> order.put(group.get(i), (i + 0.5) / group.size()));
		}

		return branches.stream().sorted(Comparator.comparing(order::get)).toList();
	}

	/** Quantas habilidades do mesmo ramo vêm antes de cada uma. O limite evita um laço sem fim se o arquivo tiver requisitos em círculo. */
	private static Map<String, Integer> steps(List<SkillNode> nodes) {
		Map<String, Integer> steps = new HashMap<>();
		nodes.forEach(node -> steps.put(node.id(), 0));

		for (int i = 0; i < nodes.size(); i++) {
			for (SkillNode node : nodes) {
				Stream<SkillNode> before = nodes.stream().filter(other -> other.branch().equals(node.branch()) && node.requires().contains(other.id()));
				steps.put(node.id(), Math.min(nodes.size(), before.mapToInt(other -> steps.get(other.id()) + 1).max().orElse(0)));
			}
		}

		return steps;
	}

	private static Map<String, Rank> ranks(List<SkillNode> nodes) {
		Predicate<SkillNode> master = node -> nodes.stream().noneMatch(other -> other.requires().contains(node.id()));
		Map<String, Rank> ranks = new HashMap<>();

		for (SkillNode node : nodes) {
			boolean notable = nodes.stream().filter(other -> other.requires().contains(node.id())).allMatch(master);
			ranks.put(node.id(), master.test(node) ? Rank.MASTER : notable ? Rank.NOTABLE : Rank.COMMON);
		}

		return ranks;
	}
}
