package dev.servidorsurvival.client.book;

/** Tintas do livro. As cores que mudam com a classe ficam em {@link BookLook}. */
public final class Ink {
	public static final int BLACK = 0xFF2C1A10;
	public static final int SEPIA = 0xFF5D4326;
	public static final int FADED = 0xFFA5875A;
	/** Texto secundário, ainda legível sobre o papel. */
	public static final int SOFT = 0xFF7A5C34;
	public static final int RED = 0xFF9C2418;
	public static final int BLUE = 0xFF234A86;
	public static final int GREEN = 0xFF3C6A34;
	public static final int GOLD = 0xFFD39A1E;
	public static final int LIGHT = 0xFFF6D877;
	public static final int BRONZE = 0xFF8A5D14;
	public static final int ROW_LINE = 0xFFC4A672;
	public static final int ROW_HOVERED = 0xFFEAD3A0;
	public static final int ROW_SELECTED = 0xFFDFC183;

	static final int[] PARCHMENT = {0xFF8F7146, 0xFFAD8D5B, 0xFFC6A873, 0xFFD6BB88, 0xFFE2CB9B, 0xFFEBD7AC, 0xFFF2E2BD};

	private Ink() {
	}

	/** Do papel mais escuro, 0, ao mais claro, 6. */
	public static int parchment(int level) {
		return PARCHMENT[level];
	}
}
