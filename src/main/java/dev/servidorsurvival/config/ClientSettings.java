package dev.servidorsurvival.config;

/** Preferências de cada jogador. Com {@code hotbarSeconds} em 0, a hotbar nunca se esconde. */
public record ClientSettings(int hotbarSeconds) {
	public static final ClientSettings DEFAULT = new ClientSettings(3);

	public ClientSettings {
		Checks.require(hotbarSeconds >= 0, "client.json: hotbarSeconds não pode ser negativo");
	}
}
