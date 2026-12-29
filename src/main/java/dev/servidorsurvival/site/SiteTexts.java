package dev.servidorsurvival.site;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.servidorsurvival.ServidorSurvival;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Escreve em português os textos do jogo, porque o servidor só conhece os nomes em inglês. O arquivo do jogo
 * não pode vir junto do mod: o {@code preparar-servidor.ps1} baixa da Mojang. Sem ele, os nomes saem em inglês.
 */
final class SiteTexts {
	private static final String LANGUAGE_FILE = "pt_br.json";
	private static final TypeToken<Map<String, String>> WORDS = new TypeToken<>() {
	};

	private final Map<String, String> words;

	SiteTexts(Map<String, String> words) {
		this.words = words;
	}

	static SiteTexts load(Path directory) {
		Map<String, String> words = new HashMap<>();
		FabricLoader.getInstance().getAllMods().forEach(mod -> mod.getRootPaths().forEach(root -> readMod(root.resolve("assets"), words)));
		Path game = directory.resolve(LANGUAGE_FILE);

		if (Files.isRegularFile(game)) {
			read(game, words);
		} else {
			ServidorSurvival.LOGGER.warn("Sem {}, o site mostra os itens em inglês", game);
		}

		return new SiteTexts(words);
	}

	private static void readMod(Path assets, Map<String, String> words) {
		if (!Files.isDirectory(assets)) {
			return;
		}

		try (Stream<Path> namespaces = Files.list(assets)) {
			namespaces.map(namespace -> namespace.resolve("lang").resolve(LANGUAGE_FILE)).filter(Files::isRegularFile).forEach(file -> read(file, words));
		} catch (IOException e) {
			ServidorSurvival.LOGGER.warn("Não foi possível ler as traduções em {}", assets, e);
		}
	}

	private static void read(Path file, Map<String, String> words) {
		try {
			words.putAll(new Gson().fromJson(Files.readString(file), WORDS));
		} catch (IOException | JsonParseException e) {
			ServidorSurvival.LOGGER.warn("Não foi possível ler as traduções em {}", file, e);
		}
	}

	String of(String key, Object... values) {
		return of(Component.translatable(key, values));
	}

	String of(Component component) {
		StringBuilder text = new StringBuilder(component.getContents() instanceof TranslatableContents translation
				? translate(translation) : component.plainCopy().getString());
		component.getSiblings().forEach(sibling -> text.append(of(sibling)));
		return text.toString();
	}

	private String translate(TranslatableContents text) {
		String fallback = Language.getInstance().getOrDefault(text.getKey(), Objects.requireNonNullElse(text.getFallback(), text.getKey()));
		Object[] values = Arrays.stream(text.getArgs()).map(value -> value instanceof Component component ? of(component) : value).toArray();

		for (String template : List.of(words.getOrDefault(text.getKey(), fallback), fallback)) {
			try {
				return template.formatted(values);
			} catch (IllegalFormatException e) {
				ServidorSurvival.LOGGER.debug("Tradução inválida em {}", text.getKey(), e);
			}
		}

		return fallback;
	}
}
