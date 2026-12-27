package dev.servidorsurvival.progress;

import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillNode;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** Caminho mais barato até uma habilidade, contando com ela e sem as que o jogador já tem. */
public final class SkillRoute {
	private SkillRoute() {
	}

	/** Vazio quando nenhum caminho leva à habilidade, o que só acontece com requisitos em círculo. */
	public static List<SkillNode> cheapest(GameConfig.Skills skills, Set<String> owned, SkillNode target) {
		return find(skills, owned, target, Set.of()).orElse(List.of());
	}

	public static int cost(List<SkillNode> route) {
		return route.stream().mapToInt(SkillNode::cost).sum();
	}

	private static Optional<List<SkillNode>> find(GameConfig.Skills skills, Set<String> owned, SkillNode node, Set<String> visited) {
		if (node.reachable(owned)) {
			return Optional.of(List.of(node));
		}

		Set<String> path = new HashSet<>(visited);
		path.add(node.id());
		return skills.nodes().stream()
				.filter(before -> node.requires().contains(before.id()) && !path.contains(before.id()))
				.flatMap(before -> find(skills, owned, before, path).stream())
				.min(Comparator.comparingInt(SkillRoute::cost))
				.map(route -> Stream.concat(route.stream(), Stream.of(node)).toList());
	}
}
