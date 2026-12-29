package dev.servidorsurvival.site;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.MapRules;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.resources.Identifier;

/** Recebe os pedidos do navegador e cuida do login. Sem sessão, só a página de entrada responde. */
final class SiteServer {
	private static final String COOKIE = "sessao";
	private static final String NOTICE = "<!-- aviso -->";
	private static final int THREADS = 4;
	private static final int MAX_FORM_BYTES = 1024;
	private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
	private static final Pattern ITEM_ICON = Pattern.compile("/icone/([a-z0-9_.-]+)/([a-z0-9_./-]+)\\.png");
	private static final Map<String, Boolean> FONTS = Map.of("fonte.ttf", false, "fonte-negrito.ttf", true);
	private static final List<String> PRIVATE_PAGES = List.of("entrar.html", "painel.html", "loja.html");
	private static final List<String> PUBLIC_FILES = List.of("estilo.css", "comum.js", "painel.js", "loja.js", "mapa.js", "icone.svg");

	private final Map<String, byte[]> resources = new HashMap<>();
	private final Map<String, byte[]> fonts = new ConcurrentHashMap<>();
	private final LoginLimiter limiter = new LoginLimiter();
	private final MapRules rules;
	private final SiteSessions sessions;
	private final SiteView view;
	private final MapPages map;
	private final GameAssets assets;
	private final ItemIcons icons;
	private final boolean passwordLogin;
	private final HttpServer http;
	private final ExecutorService workers;

	SiteServer(MapRules rules, Path mapFiles, SiteSessions sessions, SiteView view, GameAssets assets, boolean passwordLogin) throws IOException {
		this.rules = rules;
		this.sessions = sessions;
		this.view = view;
		this.map = new MapPages(rules, mapFiles, view);
		this.assets = assets;
		this.icons = new ItemIcons(assets);
		this.passwordLogin = passwordLogin && rules.acceptsPassword();

		for (String name : PUBLIC_FILES) {
			resources.put(name, Reply.resource(name));
		}

		for (String name : PRIVATE_PAGES) {
			resources.put(name, Reply.resource(name));
		}

		http = HttpServer.create(new InetSocketAddress(rules.address(), rules.port()), 0);
		workers = Executors.newFixedThreadPool(THREADS, Thread.ofPlatform().daemon().name("site-", 0).factory());
		http.setExecutor(workers);
		http.createContext("/", this::handle);
	}

	void start() {
		http.start();
	}

	void stop() {
		http.stop(0);
		workers.shutdownNow();
	}

	int port() {
		return http.getAddress().getPort();
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			try {
				Headers headers = exchange.getResponseHeaders();
				headers.set("Cache-Control", "no-store");
				headers.set("X-Content-Type-Options", "nosniff");
				headers.set("X-Frame-Options", "DENY");
				headers.set("Referrer-Policy", "same-origin");
				route(exchange);
			} catch (IOException | RuntimeException e) {
				ServidorSurvival.LOGGER.warn("Falha ao atender o site em {}", exchange.getRequestURI().getPath(), e);

				if (exchange.getResponseCode() == -1) {
					Reply.page(exchange, 500, "O site falhou", "Tente de novo em alguns instantes.");
				}
			}
		}
	}

	private void route(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		Optional<String> session = cookie(exchange);
		Optional<UUID> player = session.flatMap(id -> sessions.player(id, Instant.now()));

		switch (exchange.getRequestMethod()) {
			case "GET" -> {
				if (path.startsWith("/site/")) {
					publicFile(exchange, path.substring("/site/".length()));
				} else if (path.equals("/entrar")) {
					showLogin(exchange, player);
				} else if (player.isPresent()) {
					serve(exchange, player.get(), path);
				} else if (path.equals("/") || path.equals("/loja") || path.equals("/mapa/")) {
					Reply.redirect(exchange, "/entrar");
				} else {
					Reply.empty(exchange, 401);
				}
			}
			case "POST" -> {
				if (!sameSite(exchange)) {
					Reply.empty(exchange, 403);
				} else if (path.equals("/entrar")) {
					login(exchange);
				} else if (path.equals("/sair")) {
					session.ifPresent(sessions::end);
					setCookie(exchange, "", 0);
					Reply.redirect(exchange, "/entrar");
				} else {
					Reply.empty(exchange, 404);
				}
			}
			default -> Reply.empty(exchange, 405);
		}
	}

	private void serve(HttpExchange exchange, UUID player, String path) throws IOException {
		Matcher icon = ITEM_ICON.matcher(path);

		if (path.equals("/")) {
			ownPage(exchange, 200, resources.get("painel.html"));
		} else if (path.equals("/loja")) {
			ownPage(exchange, 200, resources.get("loja.html"));
		} else if (path.equals("/loja.json")) {
			Reply.json(exchange, view.shop(player));
		} else if (icon.matches()) {
			gameFile(exchange, "icone.png", icons.png(Identifier.fromNamespaceAndPath(icon.group(1), icon.group(2))));
		} else if (path.equals("/painel.json")) {
			Reply.json(exchange, view.panel(player));
		} else if (path.equals("/mapa")) {
			Reply.redirect(exchange, "/mapa/");
		} else if (path.startsWith("/mapa/")) {
			map.serve(exchange, player, path.substring("/mapa".length()));
		} else {
			Reply.empty(exchange, 404);
		}
	}

	private void publicFile(HttpExchange exchange, String name) throws IOException {
		if (PUBLIC_FILES.contains(name)) {
			exchange.getResponseHeaders().set("Cache-Control", "no-cache");
			Reply.send(exchange, 200, Reply.type(name), resources.get(name));
		} else if (FONTS.containsKey(name)) {
			gameFile(exchange, name, font(name));
		} else {
			Reply.empty(exchange, 404);
		}
	}

	private Optional<byte[]> font(String name) throws IOException {
		if (!fonts.containsKey(name)) {
			PixelFont.read(assets, FONTS.get(name)).ifPresent(font -> fonts.put(name, font));
		}

		return Optional.ofNullable(fonts.get(name));
	}

	/** Só muda quando a versão do jogo ou de um mod muda, então o navegador pode guardar por um dia. */
	private static void gameFile(HttpExchange exchange, String name, Optional<byte[]> file) throws IOException {
		if (file.isPresent()) {
			exchange.getResponseHeaders().set("Cache-Control", "private, max-age=86400");
			Reply.send(exchange, 200, Reply.type(name), file.get());
		} else {
			Reply.empty(exchange, 404);
		}
	}

	private void showLogin(HttpExchange exchange, Optional<UUID> player) throws IOException {
		String query = exchange.getRequestURI().getQuery();

		if (query != null && query.startsWith("codigo=")) {
			openLink(exchange, query.substring("codigo=".length()));
		} else if (player.isPresent()) {
			Reply.redirect(exchange, "/");
		} else {
			loginPage(exchange, 200, "");
		}
	}

	private void openLink(HttpExchange exchange, String code) throws IOException {
		Optional<String> session = sessions.open(code, Instant.now());

		if (session.isEmpty()) {
			loginPage(exchange, 401, "Este link não vale mais. Cada um serve uma vez e dura pouco.");
			return;
		}

		UUID player = sessions.player(session.get(), Instant.now()).orElseThrow();
		setCookie(exchange, session.get(), rules.sessionHours() * 3600L);
		Reply.redirect(exchange, map.address(view.territory(player)).orElse("/"));
	}

	private void login(HttpExchange exchange) throws IOException {
		if (!passwordLogin) {
			loginPage(exchange, 403, "");
			return;
		}

		Map<String, String> form = form(exchange);
		String name = form.getOrDefault("nome", "").strip();
		String password = form.getOrDefault("senha", "");

		if (!PLAYER_NAME.matcher(name).matches() || password.isEmpty()) {
			loginPage(exchange, 401, "Nome ou senha incorretos.");
			return;
		}

		if (!limiter.tryNow(name, Instant.now())) {
			loginPage(exchange, 429, "Muitas tentativas. Espere alguns minutos ou use o /mapa no jogo.");
			return;
		}

		Optional<UUID> player = view.login(name, password);

		if (player.isEmpty()) {
			loginPage(exchange, 401, "Nome ou senha incorretos.");
			return;
		}

		limiter.succeeded(name);
		setCookie(exchange, sessions.start(player.get(), Instant.now()), rules.sessionHours() * 3600L);
		Reply.redirect(exchange, "/");
	}

	private void loginPage(HttpExchange exchange, int status, String notice) throws IOException {
		if (!passwordLogin) {
			Reply.page(exchange, status, "Entre pelo jogo", (notice + " Digite /mapa no chat do servidor e clique no link que aparecer.").strip());
			return;
		}

		String page = new String(resources.get("entrar.html"), StandardCharsets.UTF_8);
		ownPage(exchange, status, page.replace(NOTICE, notice).getBytes(StandardCharsets.UTF_8));
	}

	private static void ownPage(HttpExchange exchange, int status, byte[] page) throws IOException {
		exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
		Reply.send(exchange, status, Reply.type("html"), page);
	}

	private static Map<String, String> form(HttpExchange exchange) throws IOException {
		byte[] body = exchange.getRequestBody().readNBytes(MAX_FORM_BYTES + 1);
		Map<String, String> values = new HashMap<>();

		if (body.length > MAX_FORM_BYTES) {
			return values;
		}

		for (String field : new String(body, StandardCharsets.UTF_8).split("&")) {
			int equals = field.indexOf('=');

			if (equals > 0) {
				try {
					values.put(field.substring(0, equals), URLDecoder.decode(field.substring(equals + 1), StandardCharsets.UTF_8));
				} catch (IllegalArgumentException e) {
					return Map.of();
				}
			}
		}

		return values;
	}

	/** Impede que outro site envie o formulário no lugar do jogador. */
	private boolean sameSite(HttpExchange exchange) {
		String fetchSite = exchange.getRequestHeaders().getFirst("Sec-Fetch-Site");
		return fetchSite != null ? fetchSite.equals("same-origin") : rules.publicUrl().equals(exchange.getRequestHeaders().getFirst("Origin"));
	}

	private void setCookie(HttpExchange exchange, String session, long seconds) {
		exchange.getResponseHeaders().set("Set-Cookie", COOKIE + "=" + session + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + seconds + (rules.secure() ? "; Secure" : ""));
	}

	private static Optional<String> cookie(HttpExchange exchange) {
		return exchange.getRequestHeaders().getOrDefault("Cookie", List.of()).stream()
				.flatMap(header -> Pattern.compile(";\\s*").splitAsStream(header))
				.filter(cookie -> cookie.startsWith(COOKIE + "="))
				.map(cookie -> cookie.substring(COOKIE.length() + 1))
				.findFirst();
	}
}
