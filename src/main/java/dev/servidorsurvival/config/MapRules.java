package dev.servidorsurvival.config;

import java.util.Map;

/** Fica fora de {@link GameConfig} porque os jogadores não precisam destes valores. */
public record MapRules(boolean enabled, String address, int port, String publicUrl, int linkMinutes, int sessionHours, int surroundingChunks, String files, Map<String, String> dimensions) {
	private static final int MAX_SURROUNDING_CHUNKS = 32;

	public MapRules {
		Checks.require(address != null && !address.isBlank(), "map.json: address não pode ficar vazio");
		Checks.require(port > 0 && port < 65536, "map.json: port deve ficar entre 1 e 65535");
		Checks.require(publicUrl != null && publicUrl.matches("https?://[^/\\s?#]+"), "map.json: publicUrl deve ser como https://mapa.exemplo.com, sem barra no fim");
		Checks.require(linkMinutes > 0 && sessionHours > 0, "map.json: linkMinutes e sessionHours devem ser maiores que zero");
		Checks.require(surroundingChunks >= 0 && surroundingChunks <= MAX_SURROUNDING_CHUNKS, "map.json: surroundingChunks deve ficar entre 0 e " + MAX_SURROUNDING_CHUNKS);
		Checks.require(files != null && !files.isBlank(), "map.json: files não pode ficar vazio");
		Checks.require(dimensions != null && dimensions.keySet().stream().allMatch(id -> id.matches("[A-Za-z0-9_-]+")), "map.json: dimensions tem um mapa com nome inválido");
		dimensions = Map.copyOf(dimensions);
	}

	public boolean secure() {
		return publicUrl.startsWith("https://");
	}

	/** Sem HTTPS a senha passaria aberta pela rede, então só vale quando o site abre no próprio computador. */
	public boolean acceptsPassword() {
		return secure() || publicUrl.matches("http://(127\\.0\\.0\\.1|localhost)(:\\d+)?");
	}
}
