package dev.servidorsurvival.forge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AuraFieldTest {
	private static final int SIZE = 60;

	@Test
	void simpleAuraIsOnlyTheColorAroundTheWeapon() {
		AuraLook look = new AuraLook(ForgeTier.RARE, AuraMotion.FIRE);
		AuraField field = field(look, 40);
		assertEquals(0, field.colorAt(30, 30, look));
		assertEquals(ForgeTier.RARE.color(), field.colorAt(24, 30, look));
		assertEquals(0, field.colorAt(30, 10, look));

		int[] before = colors(field, look);
		field.push(1);
		field.burst();
		field.step(look, 1);
		assertArrayEquals(before, colors(field, look), "Nada além da cor deve reagir ao ataque");
	}

	@Test
	void everyMotionShowsUpFromTheEpicTierOn() {
		for (AuraMotion motion : AuraMotion.values()) {
			AuraLook plain = new AuraLook(ForgeTier.RARE, motion);
			AuraLook epic = new AuraLook(ForgeTier.EPIC, motion);
			AuraLook mythic = new AuraLook(ForgeTier.MYTHIC, motion);
			assertTrue(changes(epic) > changes(plain), motion + " deveria se mexer no épico");
			assertTrue(lit(field(mythic, 60), mythic) > lit(field(epic, 60), epic), motion + " deveria ser maior no mítico");
		}
	}

	@Test
	void effectsFadeBeforeTheEdgeOfTheGrid() {
		for (AuraMotion motion : AuraMotion.values()) {
			AuraLook look = new AuraLook(ForgeTier.MYTHIC, motion);
			AuraField field = field(look, 200);

			for (int i = 0; i < SIZE; i++) {
				assertEquals(0, field.colorAt(0, i, look) | field.colorAt(SIZE - 1, i, look) | field.colorAt(i, 0, look) | field.colorAt(i, SIZE - 1, look), motion + " foi cortado");
			}
		}
	}

	@Test
	void fireRisesAndFrostFalls() {
		AuraLook fire = new AuraLook(ForgeTier.MYTHIC, AuraMotion.FIRE);
		AuraLook frost = new AuraLook(ForgeTier.MYTHIC, AuraMotion.FROST);
		AuraField burning = field(fire, 60);
		AuraField frozen = field(frost, 60);
		assertTrue(lit(burning, fire, 5, 24) > lit(burning, fire, 36, 55));
		assertTrue(lit(frozen, frost, 36, 55) > lit(frozen, frost, 5, 24));
	}

	@Test
	void attackLeavesATrailWhereTheWeaponWas() {
		AuraLook look = new AuraLook(ForgeTier.EPIC, AuraMotion.WEIGHT);
		AuraField field = field(look, 20);
		field.push(1);
		field.clearShape();
		square(field, 45, 30);
		field.finishShape();
		assertTrue(field.colorAt(30, 30, look) != 0);

		IntStream.range(0, 30).forEach(i -> {
			shape(field);
			field.step(look, 1);
		});
		field.clearShape();
		square(field, 45, 30);
		field.finishShape();
		assertEquals(0, field.colorAt(18, 30, look));
	}

	@Test
	void auraBehindTheWeaponGoesUnderItsEdge() {
		AuraLook look = new AuraLook(ForgeTier.RARE, AuraMotion.FIRE);
		AuraField field = field(look, 1);
		assertEquals(0, field.colorAt(25, 30, look));
		assertEquals(ForgeTier.RARE.color(), field.colorBehind(25, 30, look));
		assertEquals(ForgeTier.RARE.color(), field.colorBehind(24, 30, look));
		assertEquals(0, field.colorBehind(30, 30, look));
	}

	private static int changes(AuraLook look) {
		AuraField field = field(look, 40);
		int[] before = colors(field, look);
		int changed = 0;

		for (int i = 0; i < 20; i++) {
			field.step(look, 1);
			int[] after = colors(field, look);
			int[] last = before;
			changed += (int) IntStream.range(0, after.length).filter(cell -> after[cell] != last[cell]).count();
			before = after;
		}

		return changed;
	}

	private static AuraField field(AuraLook look, int steps) {
		AuraField field = new AuraField(SIZE, new SplittableRandom(7));

		for (int i = 0; i < steps; i++) {
			shape(field);
			field.step(look, 1);
		}

		return field;
	}

	private static void shape(AuraField field) {
		field.clearShape();
		square(field, 30, 30);
		field.finishShape();
	}

	private static void square(AuraField field, int centerX, int centerY) {
		for (int y = -5; y <= 5; y++) {
			for (int x = -5; x <= 5; x++) {
				field.cover(centerX + x, centerY + y, 1);
			}
		}
	}

	private static int lit(AuraField field, AuraLook look) {
		return lit(field, look, 0, SIZE);
	}

	private static int lit(AuraField field, AuraLook look, int fromY, int toY) {
		return (int) IntStream.range(fromY * SIZE, toY * SIZE).filter(cell -> field.colorAt(cell % SIZE, cell / SIZE, look) != 0).count();
	}

	private static int[] colors(AuraField field, AuraLook look) {
		return IntStream.range(0, SIZE * SIZE).map(cell -> field.colorAt(cell % SIZE, cell / SIZE, look)).toArray();
	}
}
