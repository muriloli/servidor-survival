package dev.servidorsurvival.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ConfigFiles {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	private ConfigFiles() {
	}

	/** Cria os arquivos que faltam com os valores padrão e lê todos. Erro em qualquer um impede o servidor de ligar. */
	public static GameConfig load(Path directory) throws IOException {
		Files.createDirectories(directory);

		return new GameConfig(
				read(directory, "economy.json", Economy.class),
				read(directory, "progression.json", Progression.class),
				read(directory, "statuses.json", GameConfig.Statuses.class),
				read(directory, "skills.json", GameConfig.Skills.class),
				read(directory, "classes.json", GameConfig.Classes.class),
				read(directory, "quests.json", GameConfig.Quests.class),
				read(directory, "clans.json", ClanRules.class),
				read(directory, "season.json", SeasonRules.class),
				read(directory, "teleport.json", TeleportRules.class),
				read(directory, "contracts.json", ContractRules.class),
				read(directory, "forge.json", ForgeRules.class),
				read(directory, "dungeons.json", DungeonRules.class));
	}

	public static MapRules loadMap(Path directory) throws IOException {
		Files.createDirectories(directory);
		return read(directory, "map.json", MapRules.class);
	}

	public static ClientSettings loadClient(Path directory) throws IOException {
		Files.createDirectories(directory);
		return read(directory, "client.json", ClientSettings.class);
	}

	public static String toJson(GameConfig config) {
		return GSON.toJson(config);
	}

	public static GameConfig fromJson(String json) {
		return GSON.fromJson(json, GameConfig.class);
	}

	private static <T> T read(Path directory, String name, Class<T> type) throws IOException {
		Path file = directory.resolve(name);

		if (Files.notExists(file)) {
			try (InputStream defaults = ConfigFiles.class.getResourceAsStream("/defaults/" + name)) {
				if (defaults == null) {
					throw new IOException("Padrão não encontrado para " + name);
				}

				Files.copy(defaults, file);
			}
		}

		try {
			T value = GSON.fromJson(Files.readString(file), type);

			if (value == null) {
				throw new IOException(file + " está vazio");
			}

			return value;
		} catch (RuntimeException e) {
			throw new IOException("Erro em " + file + ": " + rootCause(e).getMessage(), e);
		}
	}

	private static Throwable rootCause(Throwable error) {
		return error.getCause() == null ? error : rootCause(error.getCause());
	}
}
