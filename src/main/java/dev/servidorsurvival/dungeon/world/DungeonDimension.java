package dev.servidorsurvival.dungeon.world;

import dev.servidorsurvival.ServidorSurvival;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

/** A dimensão vazia onde as masmorras são montadas. Nada dela é guardado de uma ligada do servidor para outra. */
public final class DungeonDimension {
	public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, ServidorSurvival.id("masmorras"));
	private static final List<String> SAVED = List.of("region", "entities", "poi");

	private DungeonDimension() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, ServidorSurvival.id("masmorras"), DungeonTerrain.CODEC);
		Site.register();
		ServerLifecycleEvents.SERVER_STARTING.register(DungeonDimension::forget);
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (is(level)) {
				Site.loaded(chunk);
			}
		});
	}

	public static boolean is(Level level) {
		return level.dimension().equals(KEY);
	}

	public static ServerLevel level(MinecraftServer server) {
		return server.getLevel(KEY);
	}

	/** As faixas recomeçam do início a cada ligada, então o terreno antigo ficaria no lugar das masmorras novas. */
	private static void forget(MinecraftServer server) {
		Site.clear();
		Path folder = DimensionType.getStorageFolder(KEY, server.getWorldPath(LevelResource.ROOT)).normalize();
		for (String name : SAVED) {
			delete(folder.resolve(name));
		}
	}

	private static void delete(Path folder) {
		if (Files.notExists(folder)) {
			return;
		}
		try (Stream<Path> files = Files.walk(folder)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(file);
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Não foi possível limpar as masmorras antigas em " + folder, e);
		}
	}
}
