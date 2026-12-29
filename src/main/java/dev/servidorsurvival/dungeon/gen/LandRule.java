package dev.servidorsurvival.dungeon.gen;

/** Tudo o que muda de uma terra gigante para outra. */
final class LandRule {
	/** Camadas do chão de uma área: a de cima, a do meio, a rocha, a encosta, o alto da encosta e a estrada. */
	record Skin(Mix top, Mix sub, Mix rock, Mix cliff, Mix peak, Mix road) {
		Mix summit() {
			return peak != null ? peak : cliff;
		}
	}

	record Landmark(String build, int foot) {
	}

	/** Onde fica a criatura do portal: no meio do mapa, em volta da arena ou no fundo dela. */
	record Beast(String at, int up) {
	}

	interface Relief {
		double at(Vast land, int x, int z, int zone);
	}

	interface Post {
		void raise(Paint paint, int x, int y, int z);
	}

	interface Growth {
		void grow(Vast land, Paint paint);
	}

	interface Tree {
		void raise(Paint paint, int x, int y, int z, Rng rng, int zone, double r, int tall, int roots);
	}

	String mode = "vale";
	String sky = "open";
	int areas = 3, cell, radius, places = 5, packs = 9, arena, above, below = 16, rise = 3, tall = 26, jump = 7, postStep = 24;
	final int deep = 2;
	double hills = 4, bumps = 1.4;
	String liquid, ceiling, flame = "campfire";
	double[][] blocked = {};
	Skin[] skins;
	Landmark[] marks;
	String[][] styles;
	Beast beast;
	Relief relief = (land, x, z, zone) -> 0;
	Post post;
	Growth growth;
	Tree tree;

	boolean lava() {
		return "lava".equals(liquid);
	}

	Skin skin(int zone) {
		return skins[zone % skins.length];
	}
}
