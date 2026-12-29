package dev.servidorsurvival.client.map;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.mixin.BiomeManagerAccessor;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Cartógrafo que acompanha o jogador e anota o terreno em volta dele, sem depender da distância de visão.
 * Só registra o que o jogador poderia ver andando: nada de cavernas ou construções enterradas longe dele.
 */
public final class Surveyor {
	private static final int SIGHT_CHUNKS = 8;
	/** Nas dimensões com teto, as paredes escondem o que está longe. */
	private static final int CAVE_SIGHT_CHUNKS = 3;
	private static final int CHUNKS_PER_TICK = 4;
	private static final int REVISIT_TICKS = 600;
	private static final int SAVE_TICKS = 600;
	private static final int SEARCH_TICKS = 20;
	private static final int SEARCH_CHUNKS = 2;
	private static final int SEARCH_HEIGHT = 20;
	/** Subir ou descer isto em uma caverna muda o que se vê. */
	private static final int CAVE_FLOOR = 10;

	private static final Map<Block, Stamp> LANDMARKS = Map.of(
			Blocks.BELL, Stamp.VILLAGE,
			Blocks.NETHER_PORTAL, Stamp.NETHER_PORTAL,
			Blocks.END_PORTAL, Stamp.END_PORTAL,
			Blocks.REINFORCED_DEEPSLATE, Stamp.ANCIENT_CITY);
	private static final Map<Stamp, Integer> SIZES = Map.of(Stamp.VILLAGE, 96, Stamp.NETHER_PORTAL, 12, Stamp.END_PORTAL, 32, Stamp.ANCIENT_CITY, 160);

	private static final List<ChunkPos> NEAREST_FIRST = IntStream.rangeClosed(-SIGHT_CHUNKS, SIGHT_CHUNKS).boxed()
			.flatMap(x -> IntStream.rangeClosed(-SIGHT_CHUNKS, SIGHT_CHUNKS).mapToObj(z -> new ChunkPos(x, z)))
			.filter(offset -> Math.hypot(offset.x(), offset.z()) <= SIGHT_CHUNKS + 0.5)
			.sorted(Comparator.comparingDouble(offset -> Math.hypot(offset.x(), offset.z()))).toList();

	private static final Map<Long, Integer> VISITED = new HashMap<>();
	private static @Nullable ClientLevel level;
	private static @Nullable MapAtlas atlas;
	private static int ticks;
	private static int caveY;

	private Surveyor() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(Surveyor::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			follow(null);
			MapAtlas.finishWriting();
		});
	}

	/** O mapa da dimensão em que o jogador está, ou nulo fora de um mundo. */
	public static @Nullable MapAtlas atlas() {
		return atlas;
	}

	private static void tick(Minecraft client) {
		if (client.level != level) {
			follow(client.level);
		}

		if (atlas == null || client.player == null) {
			return;
		}

		ticks++;
		BlockPos here = client.player.blockPosition();
		boolean cave = atlas.isCave();
		atlas.walk(here);

		if (cave && Math.abs(here.getY() - caveY) > CAVE_FLOOR) {
			caveY = here.getY();
			VISITED.clear();
		}

		surveyAround(ChunkPos.containing(here), cave);

		if (ticks % SEARCH_TICKS == 0) {
			searchLandmarks(here);
		}

		if (ticks % SAVE_TICKS == 0) {
			atlas.save();
		}
	}

	private static void follow(@Nullable ClientLevel next) {
		if (atlas != null) {
			atlas.save();
		}

		VISITED.clear();
		level = next;
		atlas = next == null ? null : new MapAtlas(folder(next), next.dimension().identifier(), next.dimensionType().hasCeiling());
	}

	/** O jogo já manda ao cliente um resumo da semente, que separa os mundos e as temporadas sem revelar a semente. */
	private static Path folder(ClientLevel level) {
		Identifier dimension = level.dimension().identifier();
		String world = Long.toHexString(((BiomeManagerAccessor) level.getBiomeManager()).servidorsurvival$biomeZoomSeed());
		return FabricLoader.getInstance().getGameDir().resolve(ServidorSurvival.MOD_ID).resolve("maps").resolve(world)
				.resolve(dimension.getNamespace() + "." + dimension.getPath().replace('/', '.'));
	}

	private static void surveyAround(ChunkPos center, boolean cave) {
		int left = CHUNKS_PER_TICK;

		for (ChunkPos offset : NEAREST_FIRST) {
			if (cave && Math.hypot(offset.x(), offset.z()) > CAVE_SIGHT_CHUNKS + 0.5) {
				return;
			}

			long key = ChunkPos.pack(center.x() + offset.x(), center.z() + offset.z());
			Integer visited = VISITED.get(key);

			if (visited != null && ticks - visited < REVISIT_TICKS) {
				continue;
			}

			LevelChunk chunk = level.getChunkSource().getChunk(ChunkPos.getX(key), ChunkPos.getZ(key), ChunkStatus.FULL, false);

			if (chunk != null) {
				VISITED.put(key, ticks);
				survey(chunk, cave);

				if (--left == 0) {
					return;
				}
			}
		}
	}

	private static void survey(LevelChunk chunk, boolean cave) {
		int startX = chunk.getPos().getMinBlockX();
		int startZ = chunk.getPos().getMinBlockZ();

		for (int z = MapAtlas.CELL / 2; z < 16; z += MapAtlas.CELL) {
			for (int x = MapAtlas.CELL / 2; x < 16; x += MapAtlas.CELL) {
				int y = cave ? caveFloor(chunk, startX + x, startZ + z) : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
				BlockPos pos = new BlockPos(startX + x, y, startZ + z);
				atlas.set(Math.floorDiv(pos.getX(), MapAtlas.CELL), Math.floorDiv(pos.getZ(), MapAtlas.CELL), landAt(chunk, pos, cave), y);
			}
		}
	}

	private static Land landAt(LevelChunk chunk, BlockPos pos, boolean cave) {
		if (pos.getY() < level.getMinY()) {
			return cave ? Land.ROCK : Land.VOID;
		}

		BlockState surface = chunk.getBlockState(pos);
		// Vitória-régia e outras plantas ficam em cima da água.
		BlockState ground = surface.blocksMotion() || !surface.getFluidState().isEmpty() ? surface : chunk.getBlockState(pos.below());

		if (ground.getFluidState().is(FluidTags.WATER)) {
			return Land.WATER;
		}

		if (ground.getFluidState().is(FluidTags.LAVA)) {
			return Land.LAVA;
		}

		return ground.is(BlockTags.ICE) ? Land.ICE : Land.of(level.getBiome(pos));
	}

	/** Chão da caverna na altura do jogador, ou abaixo do mundo se ali só há rocha. */
	private static int caveFloor(LevelChunk chunk, int x, int z) {
		boolean open = false;

		for (int y = Math.min(caveY + CAVE_FLOOR, level.getMaxY()); y >= level.getMinY(); y--) {
			boolean air = chunk.getBlockState(new BlockPos(x, y, z)).isAir();

			if (open && !air) {
				return y;
			}

			open |= air;

			if (!open && y < caveY - 2 * CAVE_FLOOR) {
				break;
			}
		}

		return level.getMinY() - 1;
	}

	/* ---- Lugares ---- */

	private static void searchLandmarks(BlockPos here) {
		atlas.places().stream().filter(place -> !place.isNote() && isGone(place, here)).forEach(atlas::remove);
		ChunkPos center = ChunkPos.containing(here);

		for (int z = -SEARCH_CHUNKS; z <= SEARCH_CHUNKS; z++) {
			for (int x = -SEARCH_CHUNKS; x <= SEARCH_CHUNKS; x++) {
				LevelChunk chunk = level.getChunkSource().getChunk(center.x() + x, center.z() + z, ChunkStatus.FULL, false);

				if (chunk != null) {
					searchChunk(chunk, here.getY());
				}
			}
		}
	}

	private static void searchChunk(LevelChunk chunk, int playerY) {
		int lowest = Math.max(level.getMinY(), playerY - SEARCH_HEIGHT);
		int highest = Math.min(level.getMaxY(), playerY + SEARCH_HEIGHT);

		for (int sectionY = lowest >> 4; sectionY <= highest >> 4; sectionY++) {
			LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sectionY));

			if (!section.maybeHas(state -> LANDMARKS.containsKey(state.getBlock()))) {
				continue;
			}

			for (int i = 0; i < 4096; i++) {
				Stamp stamp = LANDMARKS.get(section.getBlockState(i & 15, i >> 8, i >> 4 & 15).getBlock());

				if (stamp != null) {
					note(new Place(stamp, "", chunk.getPos().getMinBlockX() + (i & 15), (sectionY << 4) + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15)));
				}
			}
		}
	}

	private static void note(Place found) {
		int size = SIZES.get(found.stamp());

		if (atlas.places().stream().noneMatch(place -> !place.isNote() && place.stamp() == found.stamp() && Math.hypot(place.x() - found.x(), place.z() - found.z()) < size)) {
			atlas.add(found);
		}
	}

	/** O jogador passou por perto e o lugar não está mais lá. */
	private static boolean isGone(Place place, BlockPos here) {
		return here.closerThan(place.pos(), SEARCH_HEIGHT) && level.isLoaded(place.pos()) && LANDMARKS.get(level.getBlockState(place.pos()).getBlock()) != place.stamp();
	}
}
