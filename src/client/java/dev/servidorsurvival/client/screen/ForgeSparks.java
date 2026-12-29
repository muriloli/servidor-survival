package dev.servidorsurvival.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** O martelo e as faíscas de cada batida. As medidas são em um quadro de {@link #SIDE} por {@link #SIDE}. */
final class ForgeSparks {
	static final int SIDE = 180;
	private static final float FALL_SECONDS = 0.12f;
	private static final float TOTAL_SECONDS = 0.34f;
	private static final float GRAVITY = 150;
	private static final int[] METAL = {0xFFB8330F, 0xFFFF8A2B, 0xFFFFE28A, 0xFFFFFFFF};
	private static final String[] HAMMER = {"..hhhhhh..", ".hHHHHHHd.", ".hHHHHHHd.", ".hHHHHHHd.", "..dddddd..", "....cC....", "....cC....", "....cC....",
			"....cC....", "....cC....", "....cC...."};

	private final List<Spark> sparks = new ArrayList<>();
	private float hammerX;
	private float hammerY;
	private float swing = -1;
	private boolean landed;
	private long lastNanos = System.nanoTime();

	private static final class Spark {
		private float x;
		private float y;
		private float speedX;
		private float speedY;
		private float life;
		private int size;
		private int[] colors;
	}

	boolean swinging() {
		return swing >= 0;
	}

	void swing(float x, float y) {
		hammerX = x;
		hammerY = y;
		swing = 0;
		landed = false;
	}

	void scatter(int count, float speed) {
		scatter(hammerX, hammerY, count, speed, METAL);
	}

	void scatter(float x, float y, int count, float speed, int[] colors) {
		ThreadLocalRandom random = ThreadLocalRandom.current();

		for (int i = 0; i < count; i++) {
			double angle = -Math.PI * random.nextDouble();
			float force = speed * random.nextFloat(0.3f, 1);
			Spark spark = new Spark();
			spark.x = x;
			spark.y = y;
			spark.speedX = (float) Math.cos(angle) * force;
			spark.speedY = (float) Math.sin(angle) * force;
			spark.life = random.nextFloat(0.4f, 1);
			spark.size = random.nextFloat() < 0.3f ? 2 : 1;
			spark.colors = colors;
			sparks.add(spark);
		}
	}

	/** Devolve verdadeiro no instante em que o martelo encosta na arma. */
	boolean draw(GuiGraphicsExtractor graphics) {
		long now = System.nanoTime();
		float seconds = Math.min(0.1f, (now - lastNanos) / 1.0e9f);
		lastNanos = now;
		sparks.removeIf(spark -> (spark.life -= seconds) <= 0);

		for (Spark spark : sparks) {
			spark.speedY += GRAVITY * seconds;
			spark.x += spark.speedX * seconds;
			spark.y += spark.speedY * seconds;
			int color = spark.colors[Math.clamp((int) (spark.life * spark.colors.length), 0, spark.colors.length - 1)];
			graphics.fill((int) spark.x, (int) spark.y, (int) spark.x + spark.size, (int) spark.y + spark.size, color);
		}

		if (swing < 0) {
			return false;
		}

		swing += seconds;
		boolean hit = !landed && swing >= FALL_SECONDS;
		landed |= hit;

		if (swing > TOTAL_SECONDS) {
			swing = -1;
		} else {
			drawHammer(graphics);
		}

		return hit;
	}

	private void drawHammer(GuiGraphicsExtractor graphics) {
		float fall = swing / FALL_SECONDS;
		graphics.pose().pushMatrix();
		graphics.pose().translate(hammerX + 20, hammerY + 20);
		graphics.pose().rotate(-0.75f + (fall < 1 ? 1.1f * (1 - fall * fall) : swing * 0.9f - 0.1f));

		for (int row = 0; row < HAMMER.length; row++) {
			for (int column = 0; column < HAMMER[row].length(); column++) {
				int color = switch (HAMMER[row].charAt(column)) {
					case 'h' -> 0xFFC9D0DA;
					case 'H' -> 0xFF8A93A1;
					case 'd' -> 0xFF4C535E;
					case 'c' -> 0xFF8A5A30;
					case 'C' -> 0xFF5C3A1E;
					default -> 0;
				};

				if (color != 0) {
					graphics.fill((column - 5) * 3, (row - 10) * 3, (column - 4) * 3, (row - 9) * 3, color);
				}
			}
		}

		graphics.pose().popMatrix();
	}
}
