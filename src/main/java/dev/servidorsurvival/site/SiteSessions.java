package dev.servidorsurvival.site;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Quem está logado no site. Fica só na memória, então reiniciar o servidor encerra todas as sessões. */
final class SiteSessions {
	private static final int MAX_SESSIONS_PER_PLAYER = 5;

	private final SecureRandom random = new SecureRandom();
	private final Map<String, Access> links = new HashMap<>();
	private final Map<String, Access> sessions = new HashMap<>();
	private final Duration linkDuration;
	private final Duration sessionDuration;

	private record Access(UUID player, Instant expiresAt) {
	}

	SiteSessions(Duration linkDuration, Duration sessionDuration) {
		this.linkDuration = linkDuration;
		this.sessionDuration = sessionDuration;
	}

	/** Um link novo invalida o anterior do mesmo jogador. */
	synchronized String createLink(UUID player, Instant now) {
		removeExpired(now);
		links.values().removeIf(link -> link.player().equals(player));
		String code = token();
		links.put(code, new Access(player, now.plus(linkDuration)));
		return code;
	}

	/** Troca o link por uma sessão. O link só serve uma vez. */
	synchronized Optional<String> open(String code, Instant now) {
		removeExpired(now);
		Access link = links.remove(code);

		return link == null ? Optional.empty() : Optional.of(start(link.player(), now));
	}

	synchronized String start(UUID player, Instant now) {
		removeExpired(now);

		if (sessions.values().stream().filter(session -> session.player().equals(player)).count() >= MAX_SESSIONS_PER_PLAYER) {
			sessions.entrySet().stream()
					.filter(entry -> entry.getValue().player().equals(player))
					.min(Comparator.comparing(entry -> entry.getValue().expiresAt()))
					.ifPresent(oldest -> sessions.remove(oldest.getKey()));
		}

		String session = token();
		sessions.put(session, new Access(player, now.plus(sessionDuration)));
		return session;
	}

	synchronized void end(String session) {
		sessions.remove(session);
	}

	synchronized Optional<UUID> player(String session, Instant now) {
		return Optional.ofNullable(sessions.get(session)).filter(access -> now.isBefore(access.expiresAt())).map(Access::player);
	}

	private void removeExpired(Instant now) {
		links.values().removeIf(link -> !now.isBefore(link.expiresAt()));
		sessions.values().removeIf(session -> !now.isBefore(session.expiresAt()));
	}

	private String token() {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		return HexFormat.of().formatHex(bytes);
	}
}
