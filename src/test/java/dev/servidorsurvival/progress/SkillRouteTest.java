package dev.servidorsurvival.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillBranch;
import dev.servidorsurvival.config.SkillNode;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SkillRouteTest {
	private static final List<SkillNode> NODES = List.of(
			node("inicio", 1), node("caro", 5, "inicio"), node("barato", 2, "inicio"), node("ponte", 1, "caro", "barato"), node("mestre", 7, "caro", "ponte"),
			node("volta", 1, "ida"), node("ida", 1, "volta"));

	@Test
	void takesTheCheapestPathAndSkipsWhatIsOwned() {
		assertEquals(List.of("inicio", "barato", "ponte", "mestre"), route("mestre"));
		assertEquals(11, SkillRoute.cost(SkillRoute.cheapest(skills(), Set.of(), NODES.get(4))));
		assertEquals(List.of("mestre"), route("mestre", "inicio", "caro"));
		assertEquals(List.of("inicio"), route("inicio"));
	}

	@Test
	void circularRequirementsHaveNoPath() {
		assertEquals(List.of(), route("ida"));
	}

	private static List<String> route(String target, String... owned) {
		SkillNode node = NODES.stream().filter(other -> other.id().equals(target)).findFirst().orElseThrow();
		return SkillRoute.cheapest(skills(), Set.of(owned), node).stream().map(SkillNode::id).toList();
	}

	private static GameConfig.Skills skills() {
		return new GameConfig.Skills(List.of(new SkillBranch("ramo", "Ramo", null)), NODES);
	}

	private static SkillNode node(String id, int cost, String... requires) {
		return new SkillNode(id, "ramo", id, "", null, cost, 1, List.of(requires), List.of());
	}
}
