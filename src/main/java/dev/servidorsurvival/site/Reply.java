package dev.servidorsurvival.site;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/** Formas de responder a um pedido do navegador. */
final class Reply {
	private static final Gson GSON = new Gson();
	private static final Map<String, String> TYPES = Map.of(
			"css", "text/css; charset=utf-8", "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8", "json", "application/json",
			"png", "image/png", "svg", "image/svg+xml", "ttf", "font/ttf", "webmanifest", "application/manifest+json");

	private Reply() {
	}

	static String type(String name) {
		return TYPES.getOrDefault(name.substring(name.lastIndexOf('.') + 1), "text/plain; charset=utf-8");
	}

	static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
		exchange.getResponseHeaders().set("Content-Type", type);
		exchange.sendResponseHeaders(status, body.length);
		exchange.getResponseBody().write(body);
	}

	static void empty(HttpExchange exchange, int status) throws IOException {
		exchange.sendResponseHeaders(status, -1);
	}

	static void json(HttpExchange exchange, Object value) throws IOException {
		send(exchange, 200, type("json"), GSON.toJson(value).getBytes(StandardCharsets.UTF_8));
	}

	static void redirect(HttpExchange exchange, String location) throws IOException {
		exchange.getResponseHeaders().set("Location", location);
		empty(exchange, 303);
	}

	static void file(HttpExchange exchange, Path file, String type) throws IOException {
		if (Files.isRegularFile(file)) {
			send(exchange, 200, type, Files.readAllBytes(file));
		} else {
			exchange.getResponseHeaders().remove("Content-Encoding");
			empty(exchange, 404);
		}
	}

	/** {@code title} e {@code text} vão direto para a página, então nunca podem vir do navegador. */
	static void page(HttpExchange exchange, int status, String title, String text) throws IOException {
		send(exchange, status, type("html"), """
				<!DOCTYPE html>
				<html lang="pt-BR">
				<meta charset="utf-8">
				<meta name="viewport" content="width=device-width, initial-scale=1">
				<title>%1$s</title>
				<link rel="icon" href="/site/icone.svg">
				<link rel="stylesheet" href="/site/estilo.css">
				<body class="porta">
				<main class="cartao">
				<h1>%1$s</h1>
				<p>%2$s</p>
				<p><a href="/">Voltar ao painel</a></p>
				</main>
				</html>
				""".formatted(title, text).getBytes(StandardCharsets.UTF_8));
	}

	static byte[] resource(String name) throws IOException {
		try (InputStream input = Objects.requireNonNull(Reply.class.getResourceAsStream("/site/" + name), name)) {
			return input.readAllBytes();
		}
	}
}
