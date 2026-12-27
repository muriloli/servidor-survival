package dev.servidorsurvival.compat;

import java.util.Optional;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import xyz.nikitacartes.easyauth.EasyAuth;
import xyz.nikitacartes.easyauth.utils.AuthHelper;

/** Usa a conta do EasyAuth no site. A senha é conferida por ele e nunca é guardada nem registrada por nós. */
public final class LoginCompat {
	private static final String LOGIN_MOD = "easyauth";

	/** {@code password} demora de propósito, então deve ser testada fora da thread do servidor. */
	public record Account(String name, Predicate<String> password) {
	}

	private LoginCompat() {
	}

	public static boolean isAvailable() {
		return FabricLoader.getInstance().isModLoaded(LOGIN_MOD);
	}

	/** Só na thread do servidor. */
	public static Optional<Account> find(String name) {
		return isAvailable() ? Accounts.find(name) : Optional.empty();
	}

	// Classe separada para as classes do outro mod só serem carregadas quando ele existe.
	private static final class Accounts {
		private static Optional<Account> find(String name) {
			return Optional.ofNullable(EasyAuth.DB.getUserData(name)).map(entry -> new Account(entry.username,
					password -> AuthHelper.checkPassword(entry, password.toCharArray()) == AuthHelper.PasswordOptions.CORRECT));
		}
	}
}
