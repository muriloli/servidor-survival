package dev.servidorsurvival.client.book;

import java.util.Map;

/** Cores que o livro ganha com a classe: o couro da capa, o campo do escudo e as folhas da árvore. */
public record BookLook(int[] leather, int field, int leafDark, int leafLight) {
	private static final BookLook NO_CLASS = of(0x2A1A0E, 0x432B18, 0x5D3E24, 0x7A5634, 0x8A6A3A, 0x2A5A2C, 0x6FA550);
	private static final Map<String, BookLook> CLASSES = Map.of(
			"guerreiro", of(0x2E0F0C, 0x4A1913, 0x66251B, 0x7F3426, 0x9C2418, 0x7C1710, 0xC0392B),
			"mago", of(0x121A38, 0x1D2B58, 0x2A3E78, 0x3D5597, 0x234A86, 0x1D3A78, 0x5B86C9),
			"curandeiro", of(0x4A3A20, 0x6D5730, 0x8F7645, 0xB0965F, 0xD8B45A, 0x9A7420, 0xE6C65A),
			"pesado", of(0x17191D, 0x272B31, 0x3A4048, 0x535B65, 0x59616B, 0x3D454F, 0x8B96A3),
			"arqueiro", of(0x10261A, 0x1B3D29, 0x29563A, 0x3B7350, 0x2F6A42, 0x2A5A2C, 0x6FA550),
			"ladino", of(0x1D1126, 0x301D3E, 0x462C59, 0x604078, 0x5B3676, 0x4A2670, 0x9A6CC4),
			"atirador", of(0x24140A, 0x3E2412, 0x5E381C, 0x7E5230, 0x9C5A24, 0x7A4218, 0xD08A48));

	/** Quem ainda não escolheu a classe tem um livro de couro cru. */
	public static BookLook of(String classId) {
		return CLASSES.getOrDefault(classId, NO_CLASS);
	}

	private static BookLook of(int darkest, int dark, int medium, int light, int field, int leafDark, int leafLight) {
		return new BookLook(new int[] {opaque(darkest), opaque(dark), opaque(medium), opaque(light)}, opaque(field), opaque(leafDark), opaque(leafLight));
	}

	private static int opaque(int rgb) {
		return 0xFF000000 | rgb;
	}
}
