package dev.servidorsurvival.client.book;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Map;

/** Letra de pena: cada letra é o caminho da mão, e a pena inclinada dá os traços grossos e finos. */
public final class Quill {
	private static final int CAPITAL_HEIGHT = 4;
	private static final int LETTER_GAP = 3;
	private static final int SPACE_WIDTH = 6;
	private static final char CEDILLA = '\u0327';

	/** Traços separados por barra, cada um com os pontos por onde a pena passa. O zero é a linha em que a letra se apoia. */
	private static final Map<Character, int[][][]> LETTERS = Map.ofEntries(
			Map.entry('A', strokes("0,0 2,1 4,10|4,10 7,1 9,0|2,4 6,4|1,9 4,10")),
			Map.entry('B', strokes("2,10 2,0|0,9 1,10 5,10 7,8 6,6 2,5|5,5 8,3 8,2 6,0 0,0")),
			Map.entry('C', strokes("7,8 5,10 3,10 0,7 0,3 3,0 5,0 7,2|4,9 4,1")),
			Map.entry('D', strokes("1,10 1,0|0,10 5,10 8,7 8,3 5,0 0,0")),
			Map.entry('E', strokes("7,8 5,10 3,10 0,7 0,3 3,0 5,0 7,2|0,5 6,5")),
			Map.entry('F', strokes("2,10 2,1 0,0|0,9 1,10 6,10 8,9|2,5 6,5")),
			Map.entry('G', strokes("7,8 5,10 3,10 0,7 0,3 3,0 5,0 7,2|7,2 7,5 5,5|4,9 4,1")),
			Map.entry('H', strokes("2,10 2,1 0,0|0,9 2,10|2,5 5,6 7,5 7,1 9,0")),
			Map.entry('I', strokes("0,9 1,10 5,10 6,9|3,10 3,0|0,1 1,0 5,0 6,1")),
			Map.entry('J', strokes("1,9 2,10 6,10 7,9|5,10 5,1 3,-2 1,-2 0,-1")),
			Map.entry('K', strokes("2,10 2,1 0,0|0,9 2,10|8,10 2,5 8,0 9,0")),
			Map.entry('L', strokes("2,10 2,1 1,0 6,0 8,2|0,9 2,10")),
			Map.entry('M', strokes("5,10 5,0|5,9 2,9 0,6 0,2 2,0|5,9 8,9 10,6 10,1 11,0")),
			Map.entry('N', strokes("2,10 2,1 0,0|0,9 2,10 7,1|7,10 7,0|6,10 9,10")),
			Map.entry('O', strokes("3,10 0,7 0,3 3,0 5,0 8,3 8,7 5,10 3,10|4,9 4,1")),
			Map.entry('P', strokes("2,10 2,0|0,9 1,10 5,10 8,8 8,6 5,4 2,4|0,0 4,0")),
			Map.entry('Q', strokes("3,10 0,7 0,3 3,0 5,0 8,3 8,7 5,10 3,10|4,9 4,4|4,3 9,-2")),
			Map.entry('R', strokes("2,10 2,0|0,9 1,10 5,10 8,8 8,6 5,5 2,5|5,5 8,1 10,0|0,0 3,0")),
			Map.entry('S', strokes("8,8 6,10 2,10 0,8 0,7 2,5 6,5 8,3 8,2 6,0 2,0 0,2|8,8 9,10")),
			Map.entry('T', strokes("0,8 1,10 9,10|4,10 2,7 2,3 4,0 6,0 8,2|5,9 5,2")),
			Map.entry('U', strokes("0,9 2,10 2,3 4,0 6,0 8,3|8,10 8,1 10,0")),
			Map.entry('V', strokes("0,9 2,10 2,4 5,0 8,4 8,9 7,10")),
			Map.entry('W', strokes("0,9 1,10 1,3 3,0 5,2 5,8|5,2 7,0 9,3 9,9 8,10")),
			Map.entry('X', strokes("0,10 1,10 8,0 9,0|8,10 1,0|2,5 7,5")),
			Map.entry('Y', strokes("0,10 1,10 4,5 4,0|8,10 4,5|2,0 6,0")),
			Map.entry('Z', strokes("0,9 1,10 8,10 1,0 8,0 9,1|2,5 7,5")),
			Map.entry('a', strokes("0,5 1,6 4,6 4,1 5,0|4,3 1,3 0,2 0,1 1,0 3,0 4,1")),
			Map.entry('b', strokes("0,10 0,1 1,0 3,0 4,1 4,5 3,6 0,5")),
			Map.entry('c', strokes("4,5 3,6 1,6 0,5 0,1 1,0 3,0 4,1")),
			Map.entry('d', strokes("0,9 1,10 4,6 4,1 3,0 1,0 0,1 0,5 1,6 4,6")),
			Map.entry('e', strokes("0,3 4,4 4,5 3,6 1,6 0,5 0,1 1,0 3,0 4,1")),
			Map.entry('f', strokes("4,9 3,10 2,10 1,9 1,0|0,6 3,6")),
			Map.entry('g', strokes("4,6 1,6 0,5 0,2 1,1 4,1|4,6 4,-2 3,-3 0,-3")),
			Map.entry('h', strokes("0,10 0,0|0,5 3,6 4,5 4,1 5,0")),
			Map.entry('i', strokes("0,5 1,6 1,1 2,0|1,9 1,9")),
			Map.entry('j', strokes("1,6 1,-2 0,-3|1,9 1,9")),
			Map.entry('k', strokes("0,10 0,0|4,6 0,3 4,0")),
			Map.entry('l', strokes("0,10 0,1 1,0 2,0")),
			Map.entry('m', strokes("0,6 0,0|0,5 3,6 4,5 4,0|4,5 7,6 8,5 8,1 9,0")),
			Map.entry('n', strokes("0,6 0,0|0,5 3,6 4,5 4,1 5,0")),
			Map.entry('o', strokes("1,6 0,5 0,1 1,0 3,0 4,1 4,5 3,6 1,6")),
			Map.entry('p', strokes("0,6 0,-3|0,5 3,6 4,5 4,1 3,0 0,1")),
			Map.entry('q', strokes("4,6 4,-3|4,5 1,6 0,5 0,1 1,0 4,1")),
			Map.entry('r', strokes("0,6 0,0|0,5 2,6 4,5")),
			Map.entry('s', strokes("4,5 3,6 1,6 0,5 0,4 4,2 4,1 3,0 1,0 0,1")),
			Map.entry('t', strokes("1,9 1,1 2,0 3,0|0,6 3,6")),
			Map.entry('u', strokes("0,6 0,1 1,0 3,0 4,1|4,6 4,1 5,0")),
			Map.entry('v', strokes("0,6 0,3 2,0 4,3 4,6")),
			Map.entry('w', strokes("0,6 0,2 2,0 4,2 4,6|4,2 6,0 8,2 8,6")),
			Map.entry('x', strokes("0,6 4,0|4,6 0,0")),
			Map.entry('y', strokes("0,6 0,1 1,0 4,1|4,6 4,-2 3,-3 0,-3")),
			Map.entry('z', strokes("0,6 4,6 0,0 4,0")),
			Map.entry('-', strokes("0,4 4,4")),
			Map.entry('.', strokes("0,0 0,0")),
			Map.entry('_', strokes("0,-1 6,-1")),
			Map.entry('0', strokes("2,10 0,8 0,2 2,0 4,0 6,2 6,8 4,10 2,10")),
			Map.entry('1', strokes("0,8 2,10 2,0|0,0 4,0")),
			Map.entry('2', strokes("0,8 2,10 4,10 6,8 6,6 0,0 6,0")),
			Map.entry('3', strokes("0,9 1,10 5,10 6,8 5,6 3,5 5,5 6,3 6,2 4,0 1,0 0,1")),
			Map.entry('4', strokes("4,10 0,3 7,3|5,6 5,0")),
			Map.entry('5', strokes("6,10 1,10 0,5 4,6 6,4 6,2 4,0 1,0 0,1")),
			Map.entry('6', strokes("5,10 2,9 0,5 0,2 2,0 4,0 6,2 6,4 4,6 0,4")),
			Map.entry('7', strokes("0,10 6,10 2,0")),
			Map.entry('8', strokes("3,5 0,7 1,10 5,10 6,7 3,5 0,3 1,0 5,0 6,3 3,5")),
			Map.entry('9', strokes("6,6 2,4 0,6 0,8 2,10 4,10 6,8 6,5 4,1 1,0")));

	private static final Map<Character, int[][][]> ACCENTS = Map.of(
			'\u0301', strokes("2,8 4,10"),
			'\u0300', strokes("0,10 2,8"),
			'\u0303', strokes("0,8 1,9 3,8 4,9"),
			'\u0302', strokes("0,8 2,10 4,8"),
			CEDILLA, strokes("2,-1 3,-2 2,-3"));

	private Quill() {
	}

	public static boolean canWrite(String text) {
		return letters(text).chars().allMatch(letter -> letter == ' ' || LETTERS.containsKey((char) letter) || ACCENTS.containsKey((char) letter));
	}

	public static int width(String text, int scale) {
		return letters(text).chars().filter(letter -> !ACCENTS.containsKey((char) letter)).map(letter -> advance((char) letter)).sum() * scale;
	}

	/** Escreve e devolve a largura ocupada, para continuar a palavra com outra tinta. */
	public static int write(Painting painting, String text, int x, int baseline, int scale, int color) {
		int next = x;
		int letterX = x;
		boolean capital = false;

		for (char letter : letters(text).toCharArray()) {
			if (ACCENTS.containsKey(letter)) {
				boolean raised = capital && letter != CEDILLA;
				draw(painting, ACCENTS.get(letter), letterX + (capital ? 2 * scale : 0), baseline - (raised ? CAPITAL_HEIGHT * scale : 0), scale, color);
				continue;
			}

			letterX = next;
			capital = Character.isUpperCase(letter);

			if (LETTERS.containsKey(letter)) {
				draw(painting, LETTERS.get(letter), letterX, baseline, scale, color);
			}

			next += advance(letter) * scale;
		}

		return next - x;
	}

	/** Separa os acentos das letras. */
	private static String letters(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFD);
	}

	private static int advance(char letter) {
		int[][][] strokes = LETTERS.get(letter);
		return strokes == null ? SPACE_WIDTH : Arrays.stream(strokes).flatMap(Arrays::stream).mapToInt(point -> point[0]).max().orElse(0) + LETTER_GAP;
	}

	private static void draw(Painting painting, int[][][] strokes, int x, int baseline, int scale, int color) {
		for (int[][] stroke : strokes) {
			for (int i = 1; i < stroke.length; i++) {
				int acrossX = (stroke[i][0] - stroke[i - 1][0]) * scale;
				int acrossY = (stroke[i][1] - stroke[i - 1][1]) * scale;
				int steps = Math.max(1, Math.max(Math.abs(acrossX), Math.abs(acrossY)));

				for (int step = 0; step <= steps; step++) {
					nib(painting, x + Math.round(stroke[i - 1][0] * scale + acrossX * step / (float) steps),
							baseline - Math.round(stroke[i - 1][1] * scale + acrossY * step / (float) steps), scale, color);
				}
			}
		}
	}

	private static void nib(Painting painting, int x, int y, int scale, int color) {
		if (scale == 1) {
			painting.block(x, y, 2, 1, color);
			painting.dot(x + 1, y - 1, color);
			return;
		}

		for (int i = 0; i < scale + 2; i++) {
			painting.block(x + i, y - i, 2, 1, color);
			painting.dot(x + i, y - i + 1, color);
		}
	}

	private static int[][][] strokes(String path) {
		return Arrays.stream(path.split("\\|"))
				.map(stroke -> Arrays.stream(stroke.split(" "))
						.map(point -> Arrays.stream(point.split(",")).mapToInt(Integer::parseInt).toArray())
						.toArray(int[][]::new))
				.toArray(int[][][]::new);
	}
}
