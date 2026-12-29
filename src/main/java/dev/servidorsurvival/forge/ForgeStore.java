package dev.servidorsurvival.forge;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.config.ForgeRules;
import dev.servidorsurvival.economy.Wallet;
import dev.servidorsurvival.player.PlayerRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

public final class ForgeStore {
	private ForgeStore() {
	}

	/** Os poderes ficam na própria arma; no banco só entra o pagamento. */
	public static void pay(Connection connection, UUID player, ForgeRules.Level level, Instant now) throws SQLException {
		if (PlayerRepository.get(connection, player).level() < level.level()) {
			throw new Refusal("level_required", level.level());
		}

		Wallet.debit(connection, player, level.price(), "forge", now);
	}
}
