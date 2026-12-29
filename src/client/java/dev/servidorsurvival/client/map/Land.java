package dev.servidorsurvival.client.map;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;

/** O que o cartógrafo distingue no terreno. A ordem é gravada nos arquivos do mapa: novos tipos entram só no fim. */
enum Land {
	UNKNOWN(0),
	WATER(0x6F95A0),
	ICE(0xA9C7CC),
	LAVA(0xD0672A),
	VOID(0),
	PLAIN(0xB9B268),
	FOREST(0x7D9150),
	TAIGA(0x6D8A62),
	JUNGLE(0x6A9440),
	SAVANNA(0xB8A24E),
	DESERT(0xD49F4C),
	BADLANDS(0xC0713A),
	SWAMP(0x75804A),
	SNOW(0xE9E6DA),
	MOUNTAIN(0x9A8872),
	BLOSSOM(0xD39AA0),
	MUSHROOM(0x9C7F8C),
	BEACH(0xDCC48A),
	/** Rocha sem caminho, nas dimensões com teto. */
	ROCK(0x7A6A52),
	NETHER(0x8A4A3C),
	CRIMSON(0x9A3636),
	WARPED(0x3F8C82),
	SOUL(0x7A6552),
	BASALT(0x6B6468),
	SCULK(0x2F6470),
	END(0xDDD59A);

	private static final Land[] ALL = values();

	final int wash;

	Land(int wash) {
		this.wash = wash;
	}

	static Land byId(byte id) {
		return id >= 0 && id < ALL.length ? ALL[id] : UNKNOWN;
	}

	boolean isLiquid() {
		return this == WATER || this == LAVA || this == ICE;
	}

	/** O que fica abaixo da margem desenhada a tinta. */
	boolean isBelowShore() {
		return isLiquid() || this == VOID;
	}

	/** A copa das árvores conta como altura, então o relevo dela não diz nada. */
	boolean isWooded() {
		return switch (this) {
			case FOREST, TAIGA, JUNGLE, SAVANNA, SWAMP, BLOSSOM, MUSHROOM, CRIMSON, WARPED -> true;
			default -> false;
		};
	}

	/** Biomas de outros mods caem no mais parecido pelas etiquetas ou pelo nome. */
	static Land of(Holder<Biome> biome) {
		String name = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");

		if (biome.is(BiomeTags.IS_NETHER)) {
			return name.contains("crimson") ? CRIMSON : name.contains("warped") ? WARPED : name.contains("soul") ? SOUL : name.contains("basalt") ? BASALT : NETHER;
		}

		if (biome.is(BiomeTags.IS_END)) {
			return END;
		}

		if (name.contains("deep_dark") || name.contains("warden")) {
			return SCULK;
		}

		if (name.contains("mushroom")) {
			return MUSHROOM;
		}

		if (name.contains("cherry")) {
			return BLOSSOM;
		}

		if (name.contains("swamp")) {
			return SWAMP;
		}

		if (biome.is(BiomeTags.IS_BADLANDS)) {
			return BADLANDS;
		}

		if (biome.is(BiomeTags.IS_JUNGLE)) {
			return JUNGLE;
		}

		if (biome.is(BiomeTags.IS_SAVANNA)) {
			return SAVANNA;
		}

		if (name.contains("desert")) {
			return DESERT;
		}

		if (name.contains("peaks") || name.contains("slopes") || name.contains("windswept") || name.contains("highlands")) {
			return MOUNTAIN;
		}

		if (biome.is(BiomeTags.IS_TAIGA) || name.contains("grove")) {
			return TAIGA;
		}

		if (name.contains("snow") || name.contains("ice") || name.contains("frozen")) {
			return SNOW;
		}

		if (biome.is(BiomeTags.IS_FOREST) || name.contains("forest")) {
			return FOREST;
		}

		return biome.is(BiomeTags.IS_BEACH) ? BEACH : PLAIN;
	}
}
