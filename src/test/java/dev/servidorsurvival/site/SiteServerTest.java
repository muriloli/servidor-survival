package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.config.MapRules;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SiteServerTest {
	private static final UUID ANA = UUID.randomUUID();
	private static final UUID BIA = UUID.randomUUID();

	private final SiteSessions sessions = new SiteSessions(Duration.ofMinutes(5), Duration.ofHours(1));
	private final HttpClient client = HttpClient.newHttpClient();
	private SiteServer server;

	@TempDir
	private Path files;

	@BeforeEach
	void start() throws IOException {
		write("index.html", "pagina");
		write("sql.php", "segredo");
		write("settings.json", "{\"maps\":[\"world\",\"world_the_end\",\"outro\"]}");
		write("maps/world/settings.json", "{}");
		write("maps/world/rstate/regions", "segredo");
		write("maps/world/live/players.json", "segredo");
		Path tile = files.resolve("maps/world/tiles/0/x0/z0.prbm.gz");
		Files.createDirectories(tile.getParent());

		try (GZIPOutputStream output = new GZIPOutputStream(Files.newOutputStream(tile))) {
			output.write(TileFilterTest.model(new float[][] {{5, 0}, {20, 0}}));
		}

		int port;

		try (ServerSocket free = new ServerSocket(0)) {
			port = free.getLocalPort();
		}

		MapRules rules = new MapRules(true, "127.0.0.1", port, "http://127.0.0.1:" + port, 5, 1, 1, "web", Map.of("world", "minecraft:overworld", "world_the_end", "minecraft:the_end"));
		server = new SiteServer(rules, files, sessions, new FakeView(), new GameAssets(files.resolve("sem-jogo.jar"), List.of()), true);
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop();
		client.close();
	}

	@Test
	void nothingIsServedWithoutALogin() throws Exception {
		for (String path : List.of("/painel.json", "/loja.json", "/icone/minecraft/stone.png", "/mapa/settings.json", "/mapa/maps/world/settings.json", "/mapa/maps/world/tiles/0/x0/z0.prbm", "/entrar?codigo=0")) {
			assertEquals(401, get(path, "sessao=0").statusCode(), path);
		}

		for (String path : List.of("/", "/loja", "/mapa/")) {
			assertEquals("/entrar", get(path, "").headers().firstValue("Location").orElseThrow(), path);
		}

		assertTrue(text(get("/entrar", "")).contains("name=\"senha\""));
	}

	@Test
	void linkFromTheGameOpensTheOwnMap() throws Exception {
		HttpResponse<byte[]> entered = get("/entrar?codigo=" + sessions.createLink(ANA, Instant.now()), "");
		assertEquals(303, entered.statusCode());
		assertEquals("/mapa/#world:8:70:8:150:0:0.6:0:0:perspective", entered.headers().firstValue("Location").orElseThrow());
		assertEquals("pagina", text(get("/mapa/", cookie(entered))));
		assertEquals("/", get("/entrar?codigo=" + sessions.createLink(BIA, Instant.now()), "").headers().firstValue("Location").orElseThrow());
	}

	@Test
	void gamePasswordOpensThePanelUntilLeaving() throws Exception {
		HttpResponse<byte[]> entered = post("/entrar", "nome=Ana&senha=s%26nha+1", "", "same-origin");
		assertEquals(303, entered.statusCode());
		String header = entered.headers().firstValue("Set-Cookie").orElseThrow();
		assertTrue(header.contains("HttpOnly") && header.contains("SameSite=Lax"), header);
		String ana = cookie(entered);
		assertTrue(text(get("/", ana)).contains("painel.js"));
		assertTrue(text(get("/painel.json", ana)).contains("\"name\":\"Ana\""));
		assertEquals("/", get("/entrar", ana).headers().firstValue("Location").orElseThrow());

		assertEquals(303, post("/sair", "", ana, "same-origin").statusCode());
		assertEquals(401, get("/painel.json", ana).statusCode());
	}

	@Test
	void wrongPasswordUnknownNameAndBadFormsGetTheSameAnswer() throws Exception {
		String wrong = text(post("/entrar", "nome=Ana&senha=errada", "", "same-origin"));
		assertTrue(wrong.contains("Nome ou senha incorretos."));

		for (String form : List.of("nome=Ninguem&senha=errada", "nome=Ana&senha=", "nome=a%27b&senha=x", "nome=Ana&senha=%zz", "", "nome=Ana&senha=" + "x".repeat(2000))) {
			HttpResponse<byte[]> response = post("/entrar", form, "", "same-origin");
			assertEquals(401, response.statusCode(), form);
			assertEquals(wrong, text(response), form);
		}
	}

	@Test
	void manyWrongPasswordsLockTheNameEvenForTheRightOne() throws Exception {
		for (int i = 0; i < 5; i++) {
			assertEquals(401, post("/entrar", "nome=aNa&senha=errada", "", "same-origin").statusCode());
		}

		assertEquals(429, post("/entrar", "nome=Ana&senha=s%26nha+1", "", "same-origin").statusCode());
	}

	@Test
	void otherSitesCannotSendTheForms() throws Exception {
		assertEquals(403, post("/entrar", "nome=Ana&senha=s%26nha+1", "", "cross-site").statusCode());
		assertEquals(403, post("/sair", "", login(ANA), null).statusCode());
	}

	@Test
	void onlyMapsAndTilesOfTheTerritoryAreServed() throws Exception {
		String ana = login(ANA);
		assertEquals("{\"maps\":[\"world\"],\"scripts\":[\"/site/mapa.js\"]}", text(get("/mapa/settings.json", ana)));
		assertTrue(text(get("/site/mapa.js", "")).contains("terrainHeightAt"));
		assertEquals(200, get("/mapa/maps/world/tiles/0/x0/z0.prbm", ana).statusCode());
		assertEquals(204, get("/mapa/maps/world/tiles/1/x5/z0.png", ana).statusCode());
		assertEquals(404, get("/mapa/maps/world/tiles/0/x5/z0.png", ana).statusCode());
		assertEquals("{\"players\":[]}", text(get("/mapa/maps/world/live/players.json", ana)));

		String bia = login(BIA);
		HttpResponse<byte[]> hidden = get("/mapa/maps/world/tiles/0/x0/z0.prbm", bia);
		HttpResponse<byte[]> missing = get("/mapa/maps/world/tiles/0/x5/z0.prbm", bia);
		assertArrayEquals(TileFilter.EMPTY_MODEL, hidden.body());
		assertArrayEquals(missing.body(), hidden.body());
		assertEquals(missing.headers().map().keySet(), hidden.headers().map().keySet());
		assertTrue(text(get("/mapa/", bia)).contains("ainda não tem terreno"));
	}

	@Test
	void otherFilesStayHidden() throws Exception {
		String ana = login(ANA);

		for (String path : List.of("/sql.php", "/mapa/sql.php", "/mapa/maps/world/rstate/regions", "/mapa/maps/outro/settings.json", "/mapa/assets/../sql.php", "/mapa/assets/..%2Fsql.php",
				"/mapa/maps/world/..%2F..%2Fsql.php", "/mapa/maps/world/live/sse", "/site/entrar.html", "/icone/minecraft/..%2F..%2Fsql.png", "/icone/minecraft/stone.png", "/site/fonte.ttf", "/site/..%2Fsql.php")) {
			HttpResponse<byte[]> response = get(path, ana);
			assertEquals(404, response.statusCode(), path);
			assertFalse(text(response).contains("segredo"), path);
		}
	}

	private String login(UUID player) {
		return "sessao=" + sessions.start(player, Instant.now());
	}

	private HttpResponse<byte[]> get(String path, String cookie) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path)).header("Cookie", cookie).build();
		return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
	}

	private HttpResponse<byte[]> post(String path, String form, String cookie, String fetchSite) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path)).header("Cookie", cookie)
				.POST(HttpRequest.BodyPublishers.ofString(form));

		if (fetchSite != null) {
			request.header("Sec-Fetch-Site", fetchSite);
		}

		return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
	}

	private static String cookie(HttpResponse<byte[]> response) {
		return response.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
	}

	private static String text(HttpResponse<byte[]> response) {
		return new String(response.body(), StandardCharsets.UTF_8);
	}

	private void write(String name, String content) throws IOException {
		Path file = files.resolve(name);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content);
	}

	private static final class FakeView implements SiteView {
		@Override
		public Optional<UUID> login(String name, String password) {
			return name.equals("Ana") && password.equals("s&nha 1") ? Optional.of(ANA) : Optional.empty();
		}

		@Override
		public Panel panel(UUID player) {
			return new Panel(new Panel.Me("Ana", 1, 0, 100, 0, null, 0, 0, 1), List.of(), new Panel.Land(0, 0), null, List.of(),
					new Panel.Season(false, 1, 0, 0, false, null, List.of()), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
		}

		@Override
		public Shop shop(UUID player) {
			return new Shop("Ana", 0, List.of(), List.of(), List.of());
		}

		@Override
		public Territory territory(UUID player) {
			return player.equals(ANA) ? new Territory(Map.of("minecraft:overworld", Set.of(new ChunkPos(0, 0)))) : Territory.EMPTY;
		}

		@Override
		public Territory visible(UUID player) {
			return territory(player).withSurroundings(1, (dimension, chunk) -> false);
		}

		@Override
		public List<PlayerOnMap> players(UUID player, String dimension) {
			return List.of();
		}
	}
}
