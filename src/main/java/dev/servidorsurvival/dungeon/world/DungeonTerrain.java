package dev.servidorsurvival.dungeon.world;

import com.mojang.serialization.MapCodec;
import dev.servidorsurvival.ServidorSurvival;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** Terreno da dimensão das masmorras: cada pedaço sai pronto da planta do lugar, já com luz e fora da linha principal. */
public final class DungeonTerrain extends ChunkGenerator {
	public static final MapCodec<DungeonTerrain> CODEC = BiomeSource.CODEC.fieldOf("biome_source").xmap(DungeonTerrain::new, terrain -> terrain.biomeSource);
	static final int HEIGHT = 256;

	public DungeonTerrain(BiomeSource biomeSource) {
		super(biomeSource);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	@Override
	public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState, StructureManager structureManager, ChunkAccess chunk) {
		Site site = Site.at(chunk.getPos().getMinBlockX());
		if (site == null || !site.covers(chunk.getPos())) {
			return CompletableFuture.completedFuture(chunk);
		}
		return CompletableFuture.supplyAsync(() -> fill(site, chunk), Util.backgroundExecutor().forName("masmorra"));
	}

	/** Cada masmorra tem o próprio bioma, que dá a cor da névoa, do céu, da grama e da água. */
	@Override
	public CompletableFuture<ChunkAccess> createBiomes(RandomState randomState, Blender blender, StructureManager structureManager, ChunkAccess chunk) {
		Site site = Site.at(chunk.getPos().getMinBlockX());
		if (site == null) {
			return super.createBiomes(randomState, blender, structureManager, chunk);
		}
		Holder<Biome> biome = structureManager.registryAccess().getOrThrow(ResourceKey.create(Registries.BIOME, ServidorSurvival.id("masmorra/" + site.dungeon.type().id)));
		chunk.fillBiomesFromNoise((x, y, z, sampler) -> biome, randomState.sampler());
		return CompletableFuture.completedFuture(chunk);
	}

	private static ChunkAccess fill(Site site, ChunkAccess chunk) {
		int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
		int top = Math.min(HEIGHT, site.dungeon.grid().ny);
		for (int index = 0; index < chunk.getSectionsCount(); index++) {
			int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
			if (baseY >= top) {
				break;
			}
			LevelChunkSection section = chunk.getSection(index);
			section.acquire();
			try {
				for (int y = baseY; y < Math.min(top, baseY + 16); y++) {
					for (int dz = 0; dz < 16; dz++) {
						for (int dx = 0; dx < 16; dx++) {
							BlockState state = site.planned(baseX + dx, y, baseZ + dz);
							if (state.isAir()) {
								continue;
							}
							section.setBlockState(dx, y & 15, dz, state, false);
							if (state.hasBlockEntity()) {
								chunk.setBlockEntityNbt(pending(baseX + dx, y, baseZ + dz));
							}
						}
					}
				}
			} finally {
				section.release();
			}
		}
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
		return chunk;
	}

	/** Marca que o jogo usa durante a geração para criar o objeto do bloco quando o pedaço ficar pronto. */
	private static CompoundTag pending(int x, int y, int z) {
		CompoundTag tag = new CompoundTag();
		tag.putInt("x", x);
		tag.putInt("y", y);
		tag.putInt("z", z);
		tag.putString("id", "DUMMY");
		return tag;
	}

	@Override
	public void createStructures(RegistryAccess registryAccess, ChunkGeneratorStructureState state, StructureManager structureManager, ChunkAccess chunk, StructureTemplateManager templates, ResourceKey<Level> level) {
	}

	@Override
	public void createReferences(WorldGenLevel level, StructureManager structureManager, ChunkAccess chunk) {
	}

	@Override
	public void applyCarvers(WorldGenRegion region, long seed, RandomState randomState, BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk) {
	}

	@Override
	public void buildSurface(WorldGenRegion region, StructureManager structureManager, RandomState randomState, ChunkAccess chunk) {
	}

	@Override
	public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getGenDepth() {
		return HEIGHT;
	}

	@Override
	public int getSeaLevel() {
		return -1;
	}

	@Override
	public int getMinY() {
		return 0;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heightAccessor, RandomState randomState) {
		return 0;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heightAccessor, RandomState randomState) {
		return new NoiseColumn(0, new BlockState[0]);
	}

	@Override
	public void addDebugScreenInfo(List<String> result, RandomState randomState, BlockPos feetPos) {
	}
}
