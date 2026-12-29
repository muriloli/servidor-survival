package dev.servidorsurvival.client.map;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.servidorsurvival.ServidorSurvival;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;

/**
 * Tudo o que o jogador já explorou em uma dimensão. Fica só no computador dele, em uma pasta por mundo.
 * Usar na thread do jogo: só a gravação dos arquivos acontece fora dela.
 */
public final class MapAtlas {
	/** Lado de uma casa do mapa, em blocos. */
	static final int CELL = 2;

	private static final int MAX_PLACES = 500;
	private static final int MAX_TRAIL = 400;
	private static final int TRAIL_STEP = 8;
	private static final String PLACES_FILE = "places.json";
	private static final Gson GSON = new Gson();
	private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(task -> Thread.ofPlatform().daemon().name("Map writer").unstarted(task));

	private final Identifier dimension;
	private final Path folder;
	private final boolean cave;
	private final Map<Long, MapRegion> regions = new HashMap<>();
	private long lastKey = ChunkPos.INVALID_CHUNK_POS;
	private MapRegion lastRegion;
	private final List<Place> places;
	private int placesRevision;
	private boolean placesUnsaved;
	private final List<BlockPos> trail = new ArrayList<>();

	MapAtlas(Path folder, Identifier dimension, boolean cave) {
		// O jogador pode voltar ao mundo antes de a última gravação terminar.
		CompletableFuture.runAsync(() -> {
		}, WRITER).join();
		this.folder = folder;
		this.dimension = dimension;
		this.cave = cave;
		places = readPlaces(folder.resolve(PLACES_FILE));
	}

	public Identifier dimension() {
		return dimension;
	}

	/** Dimensão com teto: o mapa mostra o andar em que o jogador passou. */
	boolean isCave() {
		return cave;
	}

	/* ---- Terreno ---- */

	Land land(int cellX, int cellZ) {
		MapRegion region = region(cellX, cellZ);
		return region == null ? Land.UNKNOWN : region.land(Math.floorMod(cellX, MapRegion.SIZE), Math.floorMod(cellZ, MapRegion.SIZE));
	}

	int height(int cellX, int cellZ) {
		MapRegion region = region(cellX, cellZ);
		return region == null ? 0 : region.height(Math.floorMod(cellX, MapRegion.SIZE), Math.floorMod(cellZ, MapRegion.SIZE));
	}

	public boolean isKnown(int blockX, int blockZ) {
		return land(Math.floorDiv(blockX, CELL), Math.floorDiv(blockZ, CELL)) != Land.UNKNOWN;
	}

	void set(int cellX, int cellZ, Land land, int height) {
		long key = key(cellX, cellZ);
		MapRegion region = region(cellX, cellZ);

		if (region == null) {
			region = new MapRegion();
			regions.put(key, region);
			lastRegion = region;
		}

		region.set(Math.floorMod(cellX, MapRegion.SIZE), Math.floorMod(cellZ, MapRegion.SIZE), land, height);
	}

	/** Muda sempre que algo entre estas casas muda. 0 quando nada ali foi explorado. */
	long revision(int fromCellX, int fromCellZ, int toCellX, int toCellZ) {
		long sum = 0;

		for (int z = Math.floorDiv(fromCellZ, MapRegion.SIZE); z <= Math.floorDiv(toCellZ, MapRegion.SIZE); z++) {
			for (int x = Math.floorDiv(fromCellX, MapRegion.SIZE); x <= Math.floorDiv(toCellX, MapRegion.SIZE); x++) {
				MapRegion region = region(x * MapRegion.SIZE, z * MapRegion.SIZE);
				sum += region == null ? 0 : region.revision();
			}
		}

		return sum;
	}

	private static long key(int cellX, int cellZ) {
		return ChunkPos.pack(Math.floorDiv(cellX, MapRegion.SIZE), Math.floorDiv(cellZ, MapRegion.SIZE));
	}

	/** Nulo onde nada foi explorado. O que já se sabe que não existe fica guardado, para não procurar o arquivo de novo. */
	private MapRegion region(int cellX, int cellZ) {
		long key = key(cellX, cellZ);

		if (key == lastKey) {
			return lastRegion;
		}

		MapRegion region = regions.get(key);

		if (region == null && !regions.containsKey(key)) {
			region = readRegion(regionFile(key));
			regions.put(key, region);
		}

		lastKey = key;
		lastRegion = region;
		return region;
	}

	private Path regionFile(long key) {
		return folder.resolve("r." + ChunkPos.getX(key) + "." + ChunkPos.getZ(key) + ".map");
	}

	/* ---- Lugares ---- */

	public List<Place> places() {
		return List.copyOf(places);
	}

	/** Falso quando não cabem mais lugares. */
	public boolean add(Place place) {
		if (places.size() >= MAX_PLACES) {
			return false;
		}

		places.add(place);
		placesChanged();
		return true;
	}

	public void remove(Place place) {
		if (places.remove(place)) {
			placesChanged();
		}
	}

	private void placesChanged() {
		placesRevision++;
		placesUnsaved = true;
	}

	int placesRevision() {
		return placesRevision;
	}

	/** Por onde o jogador andou desde que chegou à dimensão, do mais antigo ao mais novo. Não é gravado. */
	public List<BlockPos> trail() {
		return Collections.unmodifiableList(trail);
	}

	void walk(BlockPos here) {
		if (!trail.isEmpty() && trail.getLast().distSqr(here) < TRAIL_STEP * TRAIL_STEP) {
			return;
		}

		if (trail.size() == MAX_TRAIL) {
			trail.removeFirst();
		}

		trail.add(here);
	}

	/* ---- Arquivos ---- */

	public void save() {
		regions.forEach((key, region) -> {
			byte[] unsaved = region == null ? null : region.takeUnsaved();

			if (unsaved != null) {
				write(regionFile(key), unsaved);
			}
		});

		if (placesUnsaved) {
			placesUnsaved = false;
			write(folder.resolve(PLACES_FILE), GSON.toJson(places).getBytes(StandardCharsets.UTF_8));
		}
	}

	/** Espera o que falta gravar antes de o jogo fechar. */
	static void finishWriting() {
		WRITER.shutdown();

		try {
			if (!WRITER.awaitTermination(10, TimeUnit.SECONDS)) {
				ServidorSurvival.LOGGER.error("O mapa não terminou de ser gravado");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Grava ao lado e troca no fim, para uma queda no meio não estragar o mapa. */
	private static void write(Path file, byte[] content) {
		WRITER.execute(() -> {
			try {
				Files.createDirectories(file.getParent());
				Path partial = file.resolveSibling(file.getFileName() + ".tmp");
				Files.write(partial, content);
				Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException e) {
				ServidorSurvival.LOGGER.error("Falha ao gravar o mapa em {}", file, e);
			}
		});
	}

	private static MapRegion readRegion(Path file) {
		if (!Files.exists(file)) {
			return null;
		}

		try {
			return MapRegion.read(Files.readAllBytes(file));
		} catch (IOException e) {
			ServidorSurvival.LOGGER.error("Parte do mapa não pôde ser lida: {}", file, e);
			return null;
		}
	}

	private static List<Place> readPlaces(Path file) {
		if (!Files.exists(file)) {
			return new ArrayList<>();
		}

		try {
			List<Place> places = GSON.fromJson(Files.readString(file), new TypeToken<List<Place>>() {
			}.getType());
			return places == null ? new ArrayList<>() : new ArrayList<>(places.stream().filter(place -> place != null && place.stamp() != null && place.name() != null).toList());
		} catch (IOException | JsonParseException e) {
			ServidorSurvival.LOGGER.error("As anotações do mapa não puderam ser lidas: {}", file, e);
			return new ArrayList<>();
		}
	}
}
