package dev.servidorsurvival.dungeon.play;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Textos das masmorras. Os nomes que vêm do arquivo de tipos já estão prontos e passam direto. */
public final class Say {
	private Say() {
	}

	public static MutableComponent of(String key, Object... args) {
		return Component.translatable("servidorsurvival.dungeon." + key, args);
	}

	public static MutableComponent plain(String text) {
		return Component.literal(text);
	}

	public static MutableComponent lower(String text) {
		return Component.literal(text.toLowerCase(Locale.ROOT));
	}
}
