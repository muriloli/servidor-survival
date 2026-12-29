package dev.servidorsurvival.client.compat;

import dev.servidorsurvival.ServidorSurvival;
import net.fabricmc.loader.api.FabricLoader;

/**
 * O Distant Horizons desenha as próprias nuvens, em blocos, por cima das nossas. Desliga só elas, sem mexer na configuração salva do jogador.
 * Usa reflexão para o mod compilar sem baixar o Distant Horizons.
 */
public final class DistantHorizonsClouds {
	private static final String API = "com.seibel.distanthorizons.api.";
	private static final boolean INSTALLED = FabricLoader.getInstance().isModLoaded("distanthorizons");

	private static boolean hidden;
	private static boolean failed;

	private DistantHorizonsClouds() {
	}

	public static void setHidden(boolean hide) {
		if (!INSTALLED || failed || hidden == hide) {
			return;
		}

		try {
			Object configs = Class.forName(API + "DhApi$Delayed").getField("configs").get(null);

			if (configs == null) {
				return;
			}

			Object graphics = call("config.IDhApiConfig", "graphics", configs);
			Object generic = call("config.client.IDhApiGraphicsConfig", "genericRendering", graphics);
			Object clouds = call("config.client.IDhApiGenericRenderingConfig", "cloudRenderingEnabled", generic);

			if (hide) {
				Class.forName(API + "interfaces.config.IDhApiConfigValue").getMethod("setValue", Object.class).invoke(clouds, false);
			} else {
				call("config.IDhApiConfigValue", "clearValue", clouds);
			}

			hidden = hide;
		} catch (ReflectiveOperationException exception) {
			failed = true;
			ServidorSurvival.LOGGER.warn("Não foi possível desligar as nuvens do Distant Horizons", exception);
		}
	}

	private static Object call(String type, String method, Object target) throws ReflectiveOperationException {
		return Class.forName(API + "interfaces." + type).getMethod(method).invoke(target);
	}
}
