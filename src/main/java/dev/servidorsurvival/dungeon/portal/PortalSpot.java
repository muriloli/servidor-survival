package dev.servidorsurvival.dungeon.portal;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.ClanDirectory;
import dev.servidorsurvival.compat.ClaimsCompat;
import dev.servidorsurvival.config.DungeonRules;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.DungeonType;
import dev.servidorsurvival.dungeon.gen.Rarity;
import dev.servidorsurvival.dungeon.play.Runs;
import dev.servidorsurvival.season.SeasonService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/** Escolha do lugar e da masmorra de um portal novo. */
record PortalSpot(PortalKind kind, DungeonType type, Rarity rarity, BlockPos at, int turns) {
	private static final int SAMPLES = 4;
	private static final int HOME_DISTANCE = 72;
	private static final int[] DEPTHS = {24, 48, 80};

	/** Um lugar sorteado em volta do ponto, ou nulo se ele não serve. Só olha pedaços do mundo já carregados. */
	static @Nullable PortalSpot search(ServerLevel level, BlockPos around, RandomSource random) {
		DungeonRules.Portals rules = ServidorSurvival.config().dungeons().portals();
		double angle = random.nextDouble() * Math.PI * 2, distance = rules.minDistance() + random.nextDouble() * (rules.maxDistance() - rules.minDistance());
		int x = around.getX() + (int) (Math.sin(angle) * distance), z = around.getZ() + (int) (Math.cos(angle) * distance);
		Integer ground = ground(level, x, z, around.getY());
		if (ground == null) {
			return null;
		}
		Rarity rarity = rarity(random);
		List<DungeonType> types = types(level, new BlockPos(x, ground, z), rarity);
		if (types.isEmpty()) {
			return null;
		}
		DungeonType type = types.get(random.nextInt(types.size()));
		PortalKind kind = PortalKind.of(type.portal == null ? rarity.id() : type.portal);
		int turns = Math.floorMod((int) Math.round(Math.atan2(around.getX() - x, around.getZ() - z) / (Math.PI / 2)), 4);
		BlockPos at = new BlockPos(x, ground, z);
		return fits(level, kind, at, turns, around.getY()) && !isHome(level, kind, at) ? new PortalSpot(kind, type, rarity, at, turns) : null;
	}

	private static Rarity rarity(RandomSource random) {
		List<Rarity> open = Runs.catalog().rarities().stream().filter(rarity -> Runs.catalog().types().stream().anyMatch(type -> allows(type, rarity) && type.week <= SeasonService.week())).toList();
		double left = random.nextDouble() * open.stream().mapToDouble(Rarity::chance).sum();
		for (Rarity rarity : open) {
			left -= rarity.chance();
			if (left < 0) {
				return rarity;
			}
		}
		return open.getFirst();
	}

	private static boolean allows(DungeonType type, Rarity rarity) {
		return Runs.catalog().raritiesOf(type).contains(rarity);
	}

	/** As gigantes combinam com o tipo de terreno; as outras são do bioma, da caverna embaixo dele ou, sem nenhuma, a Relojoaria. */
	private static List<DungeonType> types(ServerLevel level, BlockPos at, Rarity rarity) {
		Catalog catalog = Runs.catalog();
		List<DungeonType> allowed = catalog.types().stream().filter(type -> type.week <= SeasonService.week() && allows(type, rarity)).toList();
		Holder<Biome> biome = level.getBiome(at);
		if (allowed.stream().allMatch(DungeonType::vast)) {
			List<DungeonType> fitting = allowed.stream().filter(type -> suits(PortalKind.of(type.portal), biome)).toList();
			return fitting.isEmpty() ? allowed.stream().filter(type -> !isPicky(PortalKind.of(type.portal))).toList() : fitting;
		}
		List<Holder<Biome>> places = new ArrayList<>(List.of(biome));
		if (level.dimension().equals(Level.OVERWORLD)) {
			Arrays.stream(DEPTHS).mapToObj(depth -> level.getBiome(at.below(depth))).forEach(places::add);
		}
		Predicate<DungeonType> local = type -> places.stream().anyMatch(place -> type.biomes.stream().anyMatch(name -> place.unwrapKey().filter(key -> key.identifier().getPath().equals(name)).isPresent()));
		List<DungeonType> fitting = allowed.stream().filter(type -> !type.vast()).filter(local).toList();
		return fitting.isEmpty() ? allowed.stream().filter(type -> !type.vast() && type.biomes.isEmpty()).toList() : fitting;
	}

	private static boolean isPicky(PortalKind kind) {
		return kind == PortalKind.ARVORE || kind == PortalKind.MONTANHA || kind == PortalKind.ABISSAL;
	}

	private static boolean suits(PortalKind kind, Holder<Biome> biome) {
		return switch (kind) {
			case ARVORE -> biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_JUNGLE) || biome.is(BiomeTags.IS_TAIGA);
			case MONTANHA -> biome.value().getBaseTemperature() < 0.15F;
			case ABISSAL -> biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH) || biome.is(BiomeTags.IS_RIVER);
			default -> !biome.is(BiomeTags.IS_OCEAN);
		};
	}

	/** Altura do chão, no fundo quando há água. Em dimensão com teto, o primeiro piso com espaço livre perto da altura pedida. */
	private static @Nullable Integer ground(ServerLevel level, int x, int z, int near) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) {
			return null;
		}
		if (!level.dimensionType().hasCeiling()) {
			int height = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15) + 1;
			return height <= level.getMinY() + 1 ? null : height;
		}
		BlockPos.MutableBlockPos spot = new BlockPos.MutableBlockPos();
		for (int step = 0; step < 48; step++) {
			int y = near + (step % 2 == 0 ? step / 2 : -(step + 1) / 2);
			if (chunk.getBlockState(spot.set(x, y - 1, z)).blocksMotion() && chunk.getBlockState(spot.set(x, y, z)).isAir() && chunk.getBlockState(spot.set(x, y + 1, z)).isAir() && chunk.getBlockState(spot.set(x, y + 8, z)).isAir()) {
				return y;
			}
		}
		return null;
	}

	private static boolean fits(ServerLevel level, PortalKind kind, BlockPos at, int turns, int near) {
		int slack = 3 + kind.radius / 7, good = 0, all = 0;
		for (int i = -SAMPLES; i <= SAMPLES; i++) {
			for (int j = -SAMPLES; j <= SAMPLES; j++) {
				Integer height = ground(level, at.getX() + i * kind.radius / SAMPLES, at.getZ() + j * kind.radius / SAMPLES, near);
				if (height == null && !level.dimensionType().hasCeiling()) {
					return false;
				}
				all++;
				good += height != null && Math.abs(height - at.getY()) <= slack ? 1 : 0;
			}
		}
		if (good < all * (level.dimensionType().hasCeiling() ? 0.45 : 0.75)) {
			return false;
		}
		double yaw = turns * Math.PI / 2;
		for (int step = 0; step <= 8; step += 2) {
			Integer height = ground(level, at.getX() + (int) Math.round(Math.sin(yaw) * (kind.door + step)), at.getZ() + (int) Math.round(Math.cos(yaw) * (kind.door + step)), at.getY());
			if (height == null || Math.abs(height - at.getY()) > 2) {
				return false;
			}
		}
		return true;
	}

	/** Terreno protegido, coração de clã ou cama por perto, seja base ou vila. */
	private static boolean isHome(ServerLevel level, PortalKind kind, BlockPos at) {
		int reach = kind.radius + 16;
		for (int dx = -reach; dx <= reach; dx += 16) {
			for (int dz = -reach; dz <= reach; dz += 16) {
				if (ClaimsCompat.isClaimed(level, at.offset(dx, 0, dz))) {
					return true;
				}
			}
		}
		String dimension = level.dimension().identifier().toString();
		return ClanDirectory.hasHeartNear(dimension, at, HOME_DISTANCE + kind.radius)
				|| level.getPoiManager().getCountInRange(type -> type.is(PoiTypes.HOME), at, HOME_DISTANCE, PoiManager.Occupancy.ANY) > 0;
	}
}
