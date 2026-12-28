package dev.servidorsurvival.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Aura em volta de uma silhueta, em uma grade quadrada de células. A cada quadro a silhueta é refeita com a posição atual da
 * arma; o movimento anda 20 vezes por segundo, como o tempo do jogo.
 */
public final class AuraField {
	public static final int STEPS_PER_SECOND = 20;
	/** Menor folga: a arma encostada na câmera. */
	public static final float TIGHT = 0.35f;

	/** Tamanho de grade para o qual as medidas foram afinadas. */
	private static final float REFERENCE = 108;
	/** Parte da grade, em cada lado, em que o efeito se desfaz para não terminar em uma linha reta. */
	private static final float BORDER = 0.12f;
	private static final float FAR = 99;
	private static final float TIGHT_REACH = 14;
	private static final float OUTLINE = 1.5f;
	private static final float WAVE_SPEED = 1.6f;
	private static final float WAVE_END = 26;
	private static final float PULSE_END = 13;
	private static final float WAVE_WIDTH = 0.8f;
	private static final int PULSE_STEPS = 60;
	private static final int[][] SIDES = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
	private static final int[][] LETTERS = {{7, 1, 2, 4, 7}, {5, 5, 7, 1, 1}, {2, 7, 2, 2, 6}, {7, 5, 1, 5, 7}, {4, 6, 5, 4, 7}, {1, 7, 4, 6, 2}};

	private final int size;
	private final float scale;
	private final float[] border;
	private final RandomGenerator random;
	private final boolean[] covered;
	private final boolean[] wasCovered;
	private final float[] distance;
	private final float[] depth;
	private final float[] trail;
	private final List<Mote> motes = new ArrayList<>();
	private final List<Arc> arcs = new ArrayList<>();
	private final List<Mote> embers = new ArrayList<>();
	private float[] heat;
	private float[] next;
	private float wave;
	private float waveReach;
	private float effort;
	private int steps;
	private float glow;
	private float limit = FAR;

	private static final class Mote {
		private float x;
		private float y;
		private float speedX;
		private float speedY;
		private float life;
		private int kind;
	}

	private static final class Arc {
		private final List<int[]> cells;
		private int life = 4;

		private Arc(List<int[]> cells) {
			this.cells = cells;
		}
	}

	@FunctionalInterface
	private interface Source {
		float at(int x, int y);
	}

	public AuraField(int size, RandomGenerator random) {
		this(size, size / REFERENCE, random);
	}

	/** {@code scale} é o tamanho dos movimentos: 1 para uma arma de 62 células de ponta a ponta. */
	public AuraField(int size, float scale, RandomGenerator random) {
		this.size = size;
		this.scale = scale;
		this.random = random;
		int cells = size * size;
		covered = new boolean[cells];
		wasCovered = new boolean[cells];
		distance = new float[cells];
		depth = new float[cells];
		trail = new float[cells];
		heat = new float[cells];
		next = new float[cells];
		border = new float[cells];

		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				float inside = Math.min(Math.min(x, size - 1 - x), Math.min(y, size - 1 - y)) / (size * BORDER);
				border[y * size + x] = inside == 0 ? 1 : Math.clamp((1 - inside) * (0.6f + 0.8f * random.nextFloat()), 0, 1);
			}
		}
	}

	public int size() {
		return size;
	}

	/** Começa a silhueta do quadro atual. */
	public void clearShape() {
		System.arraycopy(covered, 0, wasCovered, 0, covered.length);
		Arrays.fill(covered, false);
	}

	/** Marca uma célula da arma. Guarda a menor distância até a câmera, para a aura ficar na mesma profundidade. */
	public void cover(int x, int y, float cellDepth) {
		if (x < 1 || y < 1 || x >= size - 1 || y >= size - 1) {
			return;
		}

		int cell = y * size + x;

		if (!covered[cell] || cellDepth < depth[cell]) {
			covered[cell] = true;
			depth[cell] = cellDepth;
		}
	}

	/** Termina a silhueta. Em um golpe, o lugar de onde a arma acabou de sair continua aceso. */
	public void finishShape() {
		if (effort > 0.35f) {
			for (int cell = 0; cell < covered.length; cell++) {
				if (wasCovered[cell] && !covered[cell]) {
					trail[cell] = effort;
					heat[cell] = 0;
				}
			}
		}

		measure();
	}

	/** Distância de cada célula até a arma, em duas passadas, levando junto a profundidade da célula mais próxima. */
	private void measure() {
		for (int cell = 0; cell < covered.length; cell++) {
			distance[cell] = covered[cell] ? 0 : FAR;
		}

		for (int y = 1; y < size - 1; y++) {
			for (int x = 1; x < size - 1; x++) {
				int cell = y * size + x;
				reach(cell, cell - 1, 1);
				reach(cell, cell - size, 1);
				reach(cell, cell - size - 1, 1.4f);
				reach(cell, cell - size + 1, 1.4f);
			}
		}

		for (int y = size - 2; y > 0; y--) {
			for (int x = size - 2; x > 0; x--) {
				int cell = y * size + x;
				reach(cell, cell + 1, 1);
				reach(cell, cell + size, 1);
				reach(cell, cell + size + 1, 1.4f);
				reach(cell, cell + size - 1, 1.4f);
			}
		}
	}

	private void reach(int cell, int from, float cost) {
		if (distance[from] + cost < distance[cell]) {
			distance[cell] = distance[from] + cost;
			depth[cell] = depth[from];
		}
	}

	/** Profundidade da parte da arma mais próxima da célula, ou {@code fallback} longe dela. */
	public float depthAt(int x, int y, float fallback) {
		int cell = Math.clamp(y, 1, size - 2) * size + Math.clamp(x, 1, size - 2);
		return distance[cell] < FAR ? depth[cell] : fallback;
	}

	/** Desloca o que já está no ar, para a aura ficar para trás quando a arma se move. */
	public void drift(int dx, int dy) {
		if (dx == 0 && dy == 0) {
			return;
		}

		shift(heat, dx, dy);
		shift(trail, dx, dy);
		motes.forEach(mote -> move(mote, dx, dy));
		embers.forEach(ember -> move(ember, dx, dy));
	}

	private static void move(Mote mote, int dx, int dy) {
		mote.x += dx;
		mote.y += dy;
	}

	private void shift(float[] values, int dx, int dy) {
		float[] copy = values.clone();

		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				int fromX = x - dx;
				int fromY = y - dy;
				values[y * size + x] = inside(fromX, fromY) ? copy[fromY * size + fromX] : 0;
			}
		}
	}

	/** {@code amount} de 0 a 1: o quanto o dono está atacando agora. */
	public void push(float amount) {
		effort = Math.max(effort, amount);
	}

	/** Solta uma onda a partir do contorno. */
	public void burst() {
		startWave(WAVE_END);
	}

	private void startWave(float reach) {
		wave = 1;
		waveReach = reach;
	}

	public void reset() {
		Arrays.fill(heat, 0);
		Arrays.fill(trail, 0);
		motes.clear();
		arcs.clear();
		embers.clear();
		wave = 0;
		effort = 0;
	}

	/**
	 * {@code room} é a folga entre a arma e a câmera, de {@link #TIGHT} a 1. Sem folga os efeitos tapariam a visão, então
	 * encolhem até sobrar só o contorno.
	 */
	public void step(AuraLook look, float room) {
		steps++;
		limit = room < 1 ? OUTLINE + TIGHT_REACH * scale * (room - TIGHT) / (1 - TIGHT) : FAR;
		effort = effort < 0.02f ? 0 : effort * 0.86f;

		if (!look.moves()) {
			glow = look.glow() + 0.35f * (float) Math.sin(steps * 0.08);
			return;
		}

		for (int cell = 0; cell < trail.length; cell++) {
			trail[cell] = trail[cell] < 0.1f ? 0 : trail[cell] * 0.78f;
		}

		float reach = look.strength() * (1 + 0.6f * effort) * room * scale;
		move(look.motion(), reach, look.tier().ordinal() + 1);

		if (look.grand()) {
			stepEmbers(look, reach);
		}

		if (look.tier() == ForgeTier.MYTHIC && wave == 0 && steps % PULSE_STEPS == 0) {
			startWave(PULSE_END);
		}

		if (wave > 0) {
			wave += WAVE_SPEED;

			if (wave > waveEnd()) {
				wave = 0;
			}
		}
	}

	private float waveEnd() {
		return waveReach * scale;
	}

	private void move(AuraMotion motion, float reach, int level) {
		float time = steps / (float) STEPS_PER_SECOND;
		boolean even = steps % 2 == 0;

		switch (motion) {
			case FIRE -> flow(0, -1, 0.55f, 0.1f / reach, (x, y) -> 0.35f + 0.75f * ripple(x, y, 0.55f, 0.3f, time));
			case SHADOW -> {
				if (even) {
					flow(0, -1, 0.8f, 0.075f / reach, (x, y) -> 1.15f * (float) Math.pow(ripple(x, y, 0.3f, 0.22f, time), 1.5));
				}
			}
			case FROST -> {
				if (even) {
					flow(0, 1, 0.35f, 0.1f / reach, (x, y) -> 0.3f + 0.75f * ripple(x, y, 0.8f, 0.2f, time));
				}
			}
			case BLOOD -> flow(0, 1, 0, 0.065f / reach, (x, y) -> Math.sin(x * 2.1) + Math.sin(x * 0.77 + Math.floor(time * 0.8) * 1.9) > 1.15 ? 1 : 0.3f);
			case WIND -> flow(-1, random.nextFloat() < 0.3f ? 1 : 0, 0, 0.06f / reach,
					(x, y) -> Math.sin(y * 1.3 + time * 5) + Math.sin(y * 0.45 - time * 3) > 0.7 ? 1 : 0.25f);
			case WEIGHT -> beat(reach, time);
			case EDGE -> glint(reach, time);
			case SPARK -> {
				cool();
				stepArcs(reach, level);
			}
			case BUBBLES -> {
				cool();
				stepBubbles(reach, level);
			}
			case LETTERS -> {
				cool();
				stepLetters(reach, level);
			}
		}
	}

	private static float ripple(int x, int y, float a, float b, float time) {
		return (float) (0.5 + 0.25 * Math.sin(x * a + time * 3.3) + 0.25 * Math.sin(y * b - time * 2.1 + x * 0.13));
	}

	/** O calor sai da arma e anda sempre para o mesmo lado, perdendo força no caminho. */
	private void flow(int dx, int dy, float sway, float loss, Source source) {
		for (int y = 1; y < size - 1; y++) {
			for (int x = 1; x < size - 1; x++) {
				int cell = y * size + x;

				if (covered[cell]) {
					next[cell] = source.at(x, y);
					continue;
				}

				int fromX = x - dx + (random.nextFloat() < sway ? random.nextBoolean() ? -1 : 1 : 0);
				int fromY = y - dy;
				next[cell] = inside(fromX, fromY) ? Math.max(0, heat[fromY * size + fromX] - random.nextFloat() * loss * 2) : 0;
			}
		}

		float[] swap = heat;
		heat = next;
		next = swap;
	}

	private void beat(float reach, float time) {
		float phase = time * 0.85f % 1;
		float pulse = (float) (Math.exp(-5 * phase) + 0.55 * Math.exp(-7 * Math.abs(phase - 0.28)));
		float radius = 1.4f + reach * 5.5f * pulse;

		for (int cell = 0; cell < heat.length; cell++) {
			heat[cell] = !covered[cell] && distance[cell] < radius ? 1 - 0.75f * distance[cell] / radius : 0;
		}
	}

	private void glint(float reach, float time) {
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				int cell = y * size + x;
				double turn = ((Math.atan2(y - size / 2.0, x - size / 2.0) / (2 * Math.PI) + 1.5 - time * 0.4) % 0.5 + 0.5) % 0.5;
				float shine = (float) Math.max(0, 1 - turn * 3.2);
				heat[cell] = !covered[cell] && distance[cell] < 1.3f + reach * 3.2f * shine ? 0.3f + 0.75f * shine : 0;
			}
		}
	}

	private void cool() {
		for (int cell = 0; cell < heat.length; cell++) {
			heat[cell] = covered[cell] ? 0 : heat[cell] * 0.6f;
		}
	}

	private void stepArcs(float reach, int level) {
		if (random.nextFloat() < 0.05f + 0.05f * level + 0.4f * effort) {
			int[] start = edge(1, 2.5f);

			if (start != null) {
				arcs.add(new Arc(crawl(start, reach)));
			}
		}

		arcs.removeIf(arc -> arc.life-- <= 0);

		for (Arc arc : arcs) {
			arc.cells.forEach(cell -> light(cell[0], cell[1], arc.life > 1 ? 1 : 0.6f));
		}
	}

	/** Anda aos trancos rente ao contorno. */
	private List<int[]> crawl(int[] start, float reach) {
		List<int[]> cells = new ArrayList<>();
		int directionX = random.nextBoolean() ? -1 : 1;
		int directionY = random.nextBoolean() ? -1 : 1;
		int[] current = start;

		for (int i = 0; i < 14 + 16 * reach && current != null; i++) {
			cells.add(current);
			int[] following = null;

			for (int attempt = 0; attempt < 7 && following == null; attempt++) {
				int x = current[0] + (random.nextFloat() < 0.75f ? directionX : -directionX);
				int y = current[1] + (random.nextFloat() < 0.75f ? directionY : 0);

				if (inside(x, y) && distance[y * size + x] >= 1 && distance[y * size + x] < 2.5f + 3 * reach) {
					following = new int[] {x, y};
				} else if (attempt == 3) {
					directionX = -directionX;
				} else if (attempt == 5) {
					directionY = -directionY;
				}
			}

			current = following;
		}

		return cells;
	}

	private void stepBubbles(float reach, int level) {
		if (random.nextFloat() < 0.12f + 0.09f * level + 0.4f * effort) {
			Mote bubble = born(1, 2, 12 + 12 * reach + random.nextFloat() * 12);

			if (bubble != null) {
				bubble.kind = random.nextFloat() < 0.4f ? 1 : 0;
				bubble.speedX = random.nextFloat() * 7;
				motes.add(bubble);
			}
		}

		motes.removeIf(bubble -> bubble.life-- <= 0);

		for (Mote bubble : motes) {
			bubble.y -= 0.42f;
			int x = Math.round(bubble.x + (float) Math.sin(bubble.y * 0.35 + bubble.speedX) * 1.6f);
			int y = Math.round(bubble.y);

			if (bubble.life < 2) {
				cross(x, y, 2, 0.8f);
			} else if (bubble.kind == 1) {
				cross(x, y, 1, 0.7f);
				light(x - 1, y - 1, 1);
			} else {
				light(x, y, 0.9f);
			}
		}
	}

	private void cross(int x, int y, int radius, float value) {
		light(x - radius, y, value);
		light(x + radius, y, value);
		light(x, y - radius, value);
		light(x, y + radius, value);
	}

	/** As letras nascem longe e são puxadas para a arma, como na mesa de encantamentos. */
	private void stepLetters(float reach, int level) {
		if (random.nextFloat() < 0.08f + 0.05f * level + 0.3f * effort) {
			Mote letter = born(9 * scale + 3 * reach, 14 * scale + 5 * reach, 0);

			if (letter != null) {
				letter.kind = random.nextInt(LETTERS.length);
				motes.add(letter);
			}
		}

		for (Iterator<Mote> iterator = motes.iterator(); iterator.hasNext(); ) {
			Mote letter = iterator.next();
			int x = Math.round(letter.x);
			int y = Math.round(letter.y);

			if (x < 1 || y < 1 || x >= size - 1 || y >= size - 1 || distance[y * size + x] <= 2 || distance[y * size + x] > 60) {
				iterator.remove();
				continue;
			}

			int cell = y * size + x;
			float pullX = distance[cell + 1] - distance[cell - 1];
			float pullY = distance[cell + size] - distance[cell - size];
			float length = Math.max(0.01f, (float) Math.hypot(pullX, pullY));
			letter.x -= pullX / length * 0.5f;
			letter.y -= pullY / length * 0.5f;
			int[] rows = LETTERS[letter.kind];

			for (int row = 0; row < rows.length; row++) {
				for (int column = 0; column < 3; column++) {
					if ((rows[row] >> column & 1) == 1) {
						light(x + 1 - column, y + row - 2, 0.9f);
					}
				}
			}
		}
	}

	/** Brasas que se soltam do contorno. Em um ataque são arrancadas com mais força. */
	private void stepEmbers(AuraLook look, float reach) {
		int wanted = (look.tier() == ForgeTier.MYTHIC ? 2 : 1) + (int) (5 * effort);

		for (int i = 0; i < wanted; i++) {
			Mote ember = random.nextFloat() < 0.3f + effort ? born(1, 2, 10 + random.nextFloat() * 14) : null;

			if (ember != null) {
				float speed = 0.35f + 0.9f * effort;
				ember.speedX = (random.nextFloat() - 0.5f) * 2 * speed;
				ember.speedY = -speed * (0.4f + random.nextFloat() * reach);
				embers.add(ember);
			}
		}

		embers.removeIf(ember -> ember.life-- <= 0);

		for (Mote ember : embers) {
			ember.x += ember.speedX;
			ember.y += ember.speedY;
			ember.speedX *= 0.94f;
			int x = Math.round(ember.x);
			int y = Math.round(ember.y);

			if (inside(x, y) && !covered[y * size + x]) {
				trail[y * size + x] = ember.life > 5 ? 0.95f : 0.6f;
			}
		}
	}

	private Mote born(float nearest, float farthest, float life) {
		int[] cell = edge(nearest, farthest);

		if (cell == null) {
			return null;
		}

		Mote mote = new Mote();
		mote.x = cell[0];
		mote.y = cell[1];
		mote.life = life;
		return mote;
	}

	/** Uma célula qualquer a essa distância da arma, ou nulo se o sorteio não achar. */
	private int[] edge(float nearest, float farthest) {
		for (int attempt = 0; attempt < 400; attempt++) {
			int x = 1 + random.nextInt(size - 2);
			int y = 1 + random.nextInt(size - 2);
			float here = distance[y * size + x];

			if (here >= nearest && here <= farthest) {
				return new int[] {x, y};
			}
		}

		return null;
	}

	private void light(int x, int y, float value) {
		if (inside(x, y) && !covered[y * size + x]) {
			heat[y * size + x] = value;
		}
	}

	private boolean inside(int x, int y) {
		return x >= 0 && y >= 0 && x < size && y < size;
	}

	/** Cor ARGB da célula em três tons, ou 0 onde não há aura. Nunca cobre a arma. */
	public int colorAt(int x, int y, AuraLook look) {
		int cell = y * size + x;

		if (covered[cell]) {
			return 0;
		}

		if (!look.moves()) {
			return distance[cell] < OUTLINE ? shade(look, 1, 255) : distance[cell] < glow ? shade(look, 0.6f, 130) : 0;
		}

		if (distance[cell] > limit) {
			return 0;
		}

		if (wave > 0 && Math.abs(distance[cell] - wave) < WAVE_WIDTH) {
			return faded(bright(look), (1 - wave / waveEnd()) * (1 - border[cell]));
		}

		float value = distance[cell] < OUTLINE ? Math.max(heat[cell], 0.45f) : heat[cell] - border[cell];
		float left = trail[cell] - border[cell];

		// O rastro é transparente para o golpe não esconder o alvo.
		if (left > value) {
			return faded(left > 0.72f ? bright(look) : shade(look, 1, 255), left * 0.75f);
		}

		return value > 0.72f ? bright(look) : value > 0.4f ? shade(look, 1, 255) : value > 0.15f ? shade(look, 0.5f, 215) : 0;
	}

	/** Para a aura desenhada atrás da arma: entra por baixo da borda, senão sobra um vão nas células que a arma cobre só em parte. */
	public int colorBehind(int x, int y, AuraLook look) {
		if (!covered[y * size + x]) {
			return colorAt(x, y, look);
		}

		for (int[] side : SIDES) {
			int color = colorAt(x + side[0], y + side[1], look);

			if (color != 0) {
				return color;
			}
		}

		return 0;
	}

	/** Os mesmos tons para algo que se apaga: {@code progress} vai de 0, recém-criado, a 1. */
	static int fading(AuraLook look, float progress) {
		return progress < 0.18f ? bright(look) : progress < 0.5f ? shade(look, 1, 255) : shade(look, 0.5f, progress < 0.78f ? 215 : 110);
	}

	static boolean inLetter(int letter, int column, int row) {
		return column < 3 && row < 5 && (LETTERS[Math.floorMod(letter, LETTERS.length)][row] >> 2 - column & 1) == 1;
	}

	private static int faded(int color, float alpha) {
		return Math.clamp((int) (alpha * 255), 0, 255) << 24 | color & 0xFFFFFF;
	}

	private static int shade(AuraLook look, float amount, int alpha) {
		int color = look.tier().color();
		return alpha << 24 | (int) ((color >> 16 & 255) * amount) << 16 | (int) ((color >> 8 & 255) * amount) << 8 | (int) ((color & 255) * amount);
	}

	private static int bright(AuraLook look) {
		int color = look.tier().color();
		return 0xFF000000 | towardsWhite(color >> 16 & 255) << 16 | towardsWhite(color >> 8 & 255) << 8 | towardsWhite(color & 255);
	}

	private static int towardsWhite(int channel) {
		return (int) (channel + (255 - channel) * 0.6f);
	}
}
