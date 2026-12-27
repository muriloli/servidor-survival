package dev.servidorsurvival.site;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.resources.Identifier;

/**
 * Lê fontes, modelos e texturas do jogo e dos mods. Os do jogo vêm do cliente oficial que o BlueMap baixa da Mojang
 * para a pasta dele, então nada disso precisa estar no nosso mod.
 */
final class GameAssets implements AutoCloseable {
	private static final Gson GSON = new Gson();

	private final Path clientFile;
	private final List<Path> mods;
	private ZipFile client;

	GameAssets(Path clientFile, List<Path> mods) {
		this.clientFile = clientFile;
		this.mods = mods;
	}

	static GameAssets of(Path mapFiles) {
		FabricLoader loader = FabricLoader.getInstance();
		String version = loader.getModContainer("minecraft").orElseThrow().getMetadata().getVersion().getFriendlyString();
		return new GameAssets(mapFiles.resolveSibling("minecraft-client-" + version + ".jar"),
				loader.getAllMods().stream().map(ModContainer::getRootPaths).flatMap(List::stream).toList());
	}

	/** Falso até o BlueMap terminar de baixar o cliente, na primeira vez que o servidor liga. */
	synchronized boolean isReady() throws IOException {
		if (client == null && Files.isRegularFile(clientFile)) {
			client = new ZipFile(clientFile.toFile());
		}

		return client != null;
	}

	Optional<JsonObject> json(String folder, Identifier id) throws IOException {
		return read(id.getNamespace(), folder + "/" + id.getPath() + ".json").map(data -> GSON.fromJson(new String(data, StandardCharsets.UTF_8), JsonObject.class));
	}

	/** Das texturas animadas, só o primeiro quadro. */
	Optional<BufferedImage> texture(Identifier id) throws IOException {
		String path = "textures/" + id.getPath() + ".png";
		Optional<byte[]> data = read(id.getNamespace(), path);

		if (data.isEmpty()) {
			return Optional.empty();
		}

		BufferedImage image = ImageIO.read(new ByteArrayInputStream(data.get()));
		boolean animated = image.getHeight() > image.getWidth() && read(id.getNamespace(), path + ".mcmeta").isPresent();
		return Optional.of(animated ? image.getSubimage(0, 0, image.getWidth(), image.getWidth()) : image);
	}

	private Optional<byte[]> read(String namespace, String path) throws IOException {
		String name = "assets/" + namespace + "/" + path;

		for (Path mod : mods) {
			Path file = mod.resolve(name);

			if (Files.isRegularFile(file)) {
				return Optional.of(Files.readAllBytes(file));
			}
		}

		ZipEntry entry = isReady() ? client.getEntry(name) : null;

		if (entry == null) {
			return Optional.empty();
		}

		try (InputStream input = client.getInputStream(entry)) {
			return Optional.of(input.readAllBytes());
		}
	}

	@Override
	public synchronized void close() throws IOException {
		if (client != null) {
			client.close();
		}
	}
}
