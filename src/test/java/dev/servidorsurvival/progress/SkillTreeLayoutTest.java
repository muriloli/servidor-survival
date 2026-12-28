package dev.servidorsurvival.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillBranch;
import dev.servidorsurvival.config.SkillNode;
import java.awt.geom.Line2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkillTreeLayoutTest {
	private static final float SMALLEST_GAP = 26;
	private static final float NODE_RADIUS = 12.5f;

	@TempDir
	Path directory;
	private GameConfig.Skills skills;

	@BeforeEach
	void loadSkills() throws IOException {
		skills = ConfigFiles.load(directory).skills();
	}

	@Test
	void everySkillHasItsOwnPlace() {
		SkillTreeLayout layout = SkillTreeLayout.of(skills);
		assertEquals(skills.nodes().size(), layout.spots().size());
		assertEquals(skills.branches().size(), layout.arms().size());
		assertSeparated(layout);
	}

	@Test
	void linksJoinEverySkillToAllItsRequirements() {
		SkillTreeLayout layout = SkillTreeLayout.of(skills);
		assertEquals(skills.nodes().stream().mapToInt(node -> Math.max(1, node.requires().size())).sum(), layout.links().size());

		for (SkillTreeLayout.Link link : layout.links()) {
			assertEquals(point(layout, link.to()), link.end());
			assertTrue(link.from() == null || point(layout, link.from()).equals(link.start()), link.to().id());
		}
	}

	@Test
	void pathsCrossOnlyAtTheSkillsTheyJoin() {
		SkillTreeLayout layout = SkillTreeLayout.of(skills);

		for (SkillTreeLayout.Link link : layout.links()) {
			for (SkillTreeLayout.Spot spot : layout.spots()) {
				if (!spot.node().equals(link.to()) && !spot.node().equals(link.from())) {
					assertTrue(distance(spot.point(), link) > NODE_RADIUS, spot.node().id() + " no caminho até " + link.to().id());
				}
			}
		}
	}

	@Test
	void everyBranchEndsInTwoMasters() {
		SkillTreeLayout layout = SkillTreeLayout.of(skills);

		for (SkillBranch branch : skills.branches()) {
			List<SkillTreeLayout.Spot> spots = layout.spots().stream().filter(spot -> spot.node().branch().equals(branch.id())).toList();
			// O Curandeiro tem um terceiro caminho, o de ataque, com o próprio final.
			int attackPath = branch.id().equals("curandeiro") ? 1 : 0;
			assertEquals(2 + attackPath, spots.stream().filter(spot -> spot.rank() == SkillTreeLayout.Rank.MASTER).count(), branch.id());
			assertEquals((branch.classId() == null ? 3 : 2) + attackPath, spots.stream().filter(spot -> spot.rank() == SkillTreeLayout.Rank.NOTABLE).count(), branch.id());
		}
	}

	@Test
	void forkedShortAndCircularBranchesStillWork() {
		assertSeparated(layout(node("a"), node("b", "a"), node("c", "a"), node("d", "b"), node("e", "c"), node("f", "d", "e")));
		assertSeparated(layout(node("a")));
		assertSeparated(layout(node("a"), node("b", "a")));
		assertEquals(2, layout(node("a", "b"), node("b", "a")).spots().size());
		assertTrue(SkillTreeLayout.of(new GameConfig.Skills(List.of(), List.of())).spots().isEmpty());
	}

	private static SkillTreeLayout layout(SkillNode... nodes) {
		return SkillTreeLayout.of(new GameConfig.Skills(List.of(new SkillBranch("ramo", "Ramo", null)), List.of(nodes)));
	}

	private static SkillNode node(String id, String... requires) {
		return new SkillNode(id, "ramo", id, "", null, 1, 1, List.of(requires), List.of());
	}

	private static SkillTreeLayout.Point point(SkillTreeLayout layout, SkillNode node) {
		return layout.spots().stream().filter(spot -> spot.node().equals(node)).findFirst().orElseThrow().point();
	}

	private static double distance(SkillTreeLayout.Point point, SkillTreeLayout.Link link) {
		return Line2D.ptSegDist(link.start().x(), link.start().y(), link.end().x(), link.end().y(), point.x(), point.y());
	}

	private static void assertSeparated(SkillTreeLayout layout) {
		for (SkillTreeLayout.Spot spot : layout.spots()) {
			for (SkillTreeLayout.Spot other : layout.spots()) {
				assertTrue(spot == other || spot.point().distance(other.point()) >= SMALLEST_GAP - 0.1, spot.node().id() + " e " + other.node().id());
			}
		}
	}
}
