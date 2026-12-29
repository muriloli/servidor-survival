package dev.servidorsurvival.forge;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Raridades da Forja, na ordem dos níveis. Os números de cada uma ficam em {@code forge.json}. */
public enum ForgeTier {
	COMMON(0xFF7DEA86, 0xFF7DEA86),
	UNCOMMON(0xFF1FA34C, 0xFF35C46A),
	RARE(0xFF3F8CFF, 0xFF3F8CFF),
	EPIC(0xFFA955F7, 0xFFBD7BFF),
	LEGENDARY(0xFFFFD23D, 0xFFFFD23D),
	MYTHIC(0xFFFF3B3B, 0xFFFF3B3B);

	private static final ForgeTier[] VALUES = values();
	public static final int MAX_LEVEL = VALUES.length;

	private final int color;
	private final int textColor;

	ForgeTier(int color, int textColor) {
		this.color = color;
		this.textColor = textColor;
	}

	/** {@code level} vai de 1 a {@link #MAX_LEVEL}. */
	public static ForgeTier ofLevel(int level) {
		return VALUES[Math.clamp(level, 1, MAX_LEVEL) - 1];
	}

	public int color() {
		return color;
	}

	/** Mais clara que a da aura quando esta não dá leitura sobre o fundo escuro. */
	public int textColor() {
		return textColor;
	}

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public MutableComponent displayName() {
		return Component.translatable("servidorsurvival.forge." + key()).withColor(textColor);
	}
}
