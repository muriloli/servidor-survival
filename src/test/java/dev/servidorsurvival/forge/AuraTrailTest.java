package dev.servidorsurvival.forge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class AuraTrailTest {
	private static final double SPRINT = 5.6;
	private static final double FRAME = 1 / 60.0;

	@Test
	void trailGrowsWithTheTier() {
		for (AuraMotion motion : AuraMotion.values()) {
			double epic = length(ForgeTier.EPIC, motion);
			double legendary = length(ForgeTier.LEGENDARY, motion);
			double mythic = length(ForgeTier.MYTHIC, motion);
			assertTrue(epic > 1.5 && legendary > epic && mythic > legendary, motion + ": " + epic + " " + legendary + " " + mythic);
		}
	}

	@Test
	void lowTiersLeaveNothing() {
		assertEquals(0, length(ForgeTier.RARE, AuraMotion.FIRE));
	}

	@Test
	void trailFadesAfterTheRun() {
		AuraTrail trail = run(2);
		trail.rest();
		assertEquals(0, count(trail, 4, new AuraLook(ForgeTier.MYTHIC, AuraMotion.FIRE)));
		assertTrue(trail.isEmpty());
	}

	@Test
	void teleportDoesNotDrawALine() {
		AuraTrail trail = new AuraTrail();
		trail.follow(new Vec3(0, 0, 0), new Vec3(0, 1, 0), 0);
		trail.follow(new Vec3(100, 0, 0), new Vec3(100, 1, 0), FRAME);
		assertTrue(trail.isEmpty());
	}

	private static AuraTrail run(double seconds) {
		AuraTrail trail = new AuraTrail();

		for (double now = 0; now <= seconds; now += FRAME) {
			trail.follow(new Vec3(now * SPRINT, 0, 0), new Vec3(now * SPRINT, 1, 0), now);
		}

		return trail;
	}

	private static double length(ForgeTier tier, AuraMotion motion) {
		double[] farthest = {0};
		run(2).draw(2, new AuraLook(tier, motion), (x, y, z, size, color) -> farthest[0] = Math.max(farthest[0], 2 * SPRINT - x));
		return farthest[0];
	}

	private static int count(AuraTrail trail, double seconds, AuraLook look) {
		int[] cells = {0};
		trail.draw(seconds, look, (x, y, z, size, color) -> cells[0]++);
		return cells[0];
	}
}
