package dev.servidorsurvival.forge;

/**
 * O quanto a aura mostra em cada raridade. Até o raro é só a cor em volta da arma; o épico ganha o movimento do poder
 * e o rastro; do lendário em diante entram brasas soltas, reflexo na lâmina e a onda ao acertar.
 */
public record AuraLook(ForgeTier tier, AuraMotion motion) {
	public boolean moves() {
		return tier.compareTo(ForgeTier.EPIC) >= 0;
	}

	public boolean grand() {
		return tier.compareTo(ForgeTier.LEGENDARY) >= 0;
	}

	/** Alcance dos movimentos, de 1 em diante. */
	float strength() {
		return switch (tier) {
			case EPIC -> 1.25f;
			case LEGENDARY -> 1.75f;
			case MYTHIC -> 2.1f;
			default -> 0;
		};
	}

	/** Quanto dura o rastro da corrida. Correndo, cada segundo são quase 6 blocos. */
	public float trailSeconds() {
		return switch (tier) {
			case EPIC -> 0.6f;
			case LEGENDARY -> 0.95f;
			case MYTHIC -> 1.3f;
			default -> 0;
		};
	}

	/** Altura mínima do rastro, em blocos. A arma que aponta para a frente deixaria só um fio. */
	public float trailHeight() {
		return 0.5f * trailSeconds() + 0.2f;
	}

	/** Espessura da aura simples, em células. */
	float glow() {
		return 1.6f + 0.7f * tier.ordinal();
	}
}
