package dev.servidorsurvival.dungeon;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.servidorsurvival.dungeon.portal.PortalKind;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Todo texto usado nas masmorras existe no arquivo de idioma. */
class DungeonTextTest {
	private static final String PREFIX = "servidorsurvival.dungeon.";
	private static final Pattern CALL = Pattern.compile("Say\\.of\\(");
	private static final Pattern LITERAL = Pattern.compile("\"([^\"]*)\"");

	@Test
	void everyTextExists() throws IOException {
		JsonObject texts = JsonParser.parseReader(new InputStreamReader(getClass().getResourceAsStream("/assets/servidorsurvival/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();
		Set<String> missing = new TreeSet<>();
		for (String source : List.of("src/main/java/dev/servidorsurvival/dungeon", "src/client/java/dev/servidorsurvival/client/dungeon")) {
			try (Stream<Path> files = Files.walk(Path.of(System.getProperty("projeto"), source))) {
				for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
					for (String key : keys(Files.readString(file))) {
						boolean known = key.endsWith(".") ? texts.keySet().stream().anyMatch(text -> text.startsWith(PREFIX + key)) : texts.has(PREFIX + key);
						if (!known) {
							missing.add(key);
						}
					}
				}
			}
		}
		for (PortalKind kind : PortalKind.values()) {
			Stream.of("portal.", "portal.kind.").map(start -> start + kind.id).filter(key -> !texts.has(PREFIX + key)).forEach(missing::add);
		}
		assertEquals(Set.of(), missing);
	}

	/** Só o primeiro argumento de cada chamada, que pode ser uma escolha entre dois textos. */
	private static Set<String> keys(String code) {
		Set<String> keys = new TreeSet<>();
		Matcher calls = CALL.matcher(code);
		while (calls.find()) {
			int depth = 0, end = calls.end();
			while (depth > 0 || code.charAt(end) != ',' && code.charAt(end) != ')') {
				depth += code.charAt(end) == '(' ? 1 : code.charAt(end) == ')' ? -1 : 0;
				end++;
			}
			LITERAL.matcher(code.substring(calls.end(), end)).results().map(found -> found.group(1)).forEach(keys::add);
		}
		return keys;
	}
}
