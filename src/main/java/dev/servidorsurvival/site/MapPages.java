package dev.servidorsurvival.site;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import dev.servidorsurvival.config.MapRules;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.world.level.ChunkPos;

/**
 * Entrega a página e os arquivos do BlueMap, só com o território do jogador.
 * O servidor web do próprio BlueMap precisa ficar desligado, porque mostra o mundo inteiro a qualquer um.
 */
final class MapPages {
	private static final String MODEL_TYPE = "application/octet-stream";
	private static final String PAGE_SCRIPT = "/site/mapa.js";
	private static final Gson GSON = new Gson();
	private static final Pattern PAGE_FILE = Pattern.compile("/(?:assets|lang)/[A-Za-z0-9_-][A-Za-z0-9_.-]*");
	private static final Pattern MAP_FILE = Pattern.compile("/maps/([A-Za-z0-9_-]+)/(.+)");

	private final MapRules rules;
	private final Path files;
	private final SiteView view;

	MapPages(MapRules rules, Path files, SiteView view) {
		this.rules = rules;
		this.files = files;
		this.view = view;
	}

	/** {@code path} já vem sem o {@code /mapa} do começo. */
	void serve(HttpExchange exchange, UUID player, String path) throws IOException {
		Matcher mapFile = MAP_FILE.matcher(path);

		if (path.equals("/")) {
			if (address(view.territory(player)).isEmpty()) {
				Reply.page(exchange, 200, "Você ainda não tem terreno no mapa", "Reivindique uma área com /oclaims claim. Ela aparece aqui depois que o mapa for desenhado.");
			} else {
				Reply.file(exchange, files.resolve("index.html"), Reply.type("html"));
			}
		} else if (path.equals("/settings.json")) {
			Reply.json(exchange, settings(view.territory(player)));
		} else if (PAGE_FILE.matcher(path).matches()) {
			exchange.getResponseHeaders().set("Cache-Control", "private, max-age=3600");
			Reply.file(exchange, files.resolve(path.substring(1)), Reply.type(path));
		} else if (mapFile.matches() && rules.dimensions().containsKey(mapFile.group(1))) {
			map(exchange, player, mapFile.group(1), mapFile.group(2));
		} else {
			Reply.empty(exchange, 404);
		}
	}

	Optional<String> address(Territory territory) {
		return territory.bases().stream().flatMap(base -> address(base).stream()).findFirst();
	}

	/** Endereço que abre o mapa em cima da base, ou vazio se a dimensão ainda não foi desenhada. */
	Optional<String> address(Territory.Base base) {
		ChunkPos middle = base.middle();
		return map(base.dimension()).map(map -> "/mapa/#" + map + ":" + middle.getMiddleBlockX() + ":70:" + middle.getMiddleBlockZ() + ":150:0:0.6:0:0:perspective");
	}

	private Optional<String> map(String dimension) {
		return rules.dimensions().entrySet().stream()
				.filter(map -> map.getValue().equals(dimension))
				.map(Map.Entry::getKey)
				.filter(map -> Files.isRegularFile(files.resolve("maps").resolve(map).resolve("settings.json")))
				.findFirst();
	}

	private void map(HttpExchange exchange, UUID player, String map, String name) throws IOException {
		Path folder = files.resolve("maps").resolve(map);
		String dimension = rules.dimensions().get(map);

		if (name.equals("settings.json")) {
			Reply.file(exchange, folder.resolve("settings.json"), Reply.type("json"));
		} else if (name.equals("textures.json")) {
			exchange.getResponseHeaders().set("Content-Encoding", "gzip");
			Reply.file(exchange, folder.resolve("textures.json.gz"), Reply.type("json"));
		} else if (name.equals("live/players.json")) {
			Reply.json(exchange, Map.of("players", view.players(player, dimension)));
		} else if (name.equals("live/markers.json")) {
			Reply.json(exchange, Map.of());
		} else if (name.startsWith("tiles/")) {
			tile(exchange, folder, MapTile.parse(name.substring("tiles/".length())), view.visible(player).in(dimension));
		} else {
			Reply.empty(exchange, 404);
		}
	}

	/** Peça proibida e peça que não existe têm a mesma resposta, para não revelar onde há algo desenhado. */
	private static void tile(HttpExchange exchange, Path folder, Optional<MapTile> requested, Set<ChunkPos> visible) throws IOException {
		if (requested.isEmpty()) {
			Reply.empty(exchange, 404);
			return;
		}

		MapTile tile = requested.get();
		Path file = folder.resolve("tiles").resolve(tile.file());

		if (!tile.touches(visible) || !Files.isRegularFile(file)) {
			if (tile.isModel()) {
				Reply.send(exchange, 200, MODEL_TYPE, TileFilter.EMPTY_MODEL);
			} else {
				Reply.empty(exchange, 204);
			}
		} else if (tile.isModel()) {
			byte[] model;

			try (InputStream input = new GZIPInputStream(Files.newInputStream(file))) {
				model = input.readAllBytes();
			}

			exchange.getResponseHeaders().set("Content-Encoding", "gzip");
			Reply.send(exchange, 200, MODEL_TYPE, gzip(TileFilter.model(model, tile, visible)));
		} else {
			Reply.send(exchange, 200, Reply.type("png"), TileFilter.image(Files.readAllBytes(file), tile, visible));
		}
	}

	private JsonObject settings(Territory territory) throws IOException {
		JsonObject settings = GSON.fromJson(Files.readString(files.resolve("settings.json")), JsonObject.class);
		List<String> visible = territory.bases().stream().flatMap(base -> map(base.dimension()).stream()).distinct().toList();
		JsonArray maps = new JsonArray();

		for (JsonElement map : settings.getAsJsonArray("maps")) {
			if (visible.contains(map.getAsString())) {
				maps.add(map);
			}
		}

		JsonArray scripts = new JsonArray();
		scripts.add(PAGE_SCRIPT);
		settings.add("maps", maps);
		settings.add("scripts", scripts);
		return settings;
	}

	private static byte[] gzip(byte[] data) throws IOException {
		ByteArrayOutputStream output = new ByteArrayOutputStream();

		try (OutputStream compressed = new GZIPOutputStream(output)) {
			compressed.write(data);
		}

		return output.toByteArray();
	}
}
