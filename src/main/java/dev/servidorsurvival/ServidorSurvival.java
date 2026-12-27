package dev.servidorsurvival;

import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.database.Database;
import dev.servidorsurvival.network.Handshake;
import dev.servidorsurvival.network.ModPayloads;
import dev.servidorsurvival.player.PlayerService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.sql.SQLException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ServidorSurvival implements ModInitializer {
	public static final String MOD_ID = "servidorsurvival";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final String DATABASE_FILE = MOD_ID + ".db";

	private static Database database;
	private static GameConfig config;

	@Override
	public void onInitialize() {
		ModPayloads.register();
		Handshake.register();
		PlayerService.register();

		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			loadConfig();
			openDatabase(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> closeDatabase());
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** Só existe enquanto há um servidor ligado. */
	public static Database database() {
		if (database == null) {
			throw new IllegalStateException("O banco só existe com o servidor ligado");
		}

		return database;
	}

	public static GameConfig config() {
		if (config == null) {
			throw new IllegalStateException("A configuração só existe com o servidor ligado");
		}

		return config;
	}

	private static void loadConfig() {
		try {
			config = ConfigFiles.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID));
		} catch (IOException e) {
			throw new UncheckedIOException(e.getMessage(), e);
		}
	}

	// Fica na pasta do mundo para que o mesmo backup guarde itens e dinheiro do mesmo momento.
	private static void openDatabase(MinecraftServer server) {
		Path file = server.getWorldPath(LevelResource.ROOT).resolve(DATABASE_FILE).normalize();

		try {
			database = Database.open(file);
			LOGGER.info("Banco aberto em {}", file);
		} catch (SQLException e) {
			throw new IllegalStateException("Não foi possível abrir o banco em " + file, e);
		}
	}

	private static void closeDatabase() {
		if (database == null) {
			return;
		}

		try {
			database.close();
		} catch (SQLException e) {
			LOGGER.error("Falha ao fechar o banco", e);
		} finally {
			database = null;
		}
	}
}
