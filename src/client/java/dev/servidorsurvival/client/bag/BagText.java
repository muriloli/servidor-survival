package dev.servidorsurvival.client.bag;

import java.util.Locale;
import net.minecraft.network.chat.Component;

final class BagText {
	private BagText() {
	}

	static Component of(String key, Object... arguments) {
		return Component.translatable("servidorsurvival.bag." + key, arguments);
	}

	static String number(long amount) {
		return String.format(Locale.of("pt", "BR"), "%,d", amount);
	}

	static String decimal(double value) {
		return String.format(Locale.of("pt", "BR"), value % 1 == 0 ? "%.0f" : "%.1f", value);
	}
}
