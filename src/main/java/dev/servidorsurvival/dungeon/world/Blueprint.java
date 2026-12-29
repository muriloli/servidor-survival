package dev.servidorsurvival.dungeon.world;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.dungeon.gen.Grid;
import dev.servidorsurvival.dungeon.gen.Num;
import dev.servidorsurvival.dungeon.gen.Palette;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChorusPlantBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SpeleothemBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;
import net.minecraft.world.level.block.state.properties.WallSide;

/** Traduz a planta para blocos do jogo, com direção, encaixe com os vizinhos e água. */
public final class Blueprint {
	private static final Direction[] DIRECTIONS = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};
	private static final Map<Integer, Block> BLOCKS = new ConcurrentHashMap<>();
	private static final int METAS = 4;

	private final Grid grid;
	private final BlockState[] states = new BlockState[Palette.size() * METAS];
	private final boolean flooded;

	Blueprint(Grid grid) {
		this.grid = grid;
		flooded = grid.type.theme.flooded;
	}

	public static Direction direction(int dir) {
		return DIRECTIONS[dir & 3];
	}

	/** Bloco de um nome da planta. Um nome que não existe nesta versão vira pedra e avisa no log. */
	public static Block block(String name) {
		Identifier id = Identifier.withDefaultNamespace(name);
		return BuiltInRegistries.BLOCK.getOptional(id).orElseGet(() -> {
			ServidorSurvival.LOGGER.error("Bloco desconhecido na planta da masmorra: {}", name);
			return Blocks.STONE;
		});
	}

	/** `x` e `z` na grade, não no mundo. */
	BlockState state(int x, int y, int z) {
		int i = grid.at(x, y, z);
		int id = grid.block[i];
		if (id == Palette.VOID) {
			return touchesAir(x, y, z) ? Blocks.BARRIER.defaultBlockState() : Blocks.AIR.defaultBlockState();
		}
		if (id == Palette.AIR) {
			return (flooded && grid.area[i] != 0 ? Blocks.WATER : Blocks.AIR).defaultBlockState();
		}
		int key = id * METAS + (grid.meta[i] & 3);
		BlockState state = states[key];
		if (state == null) {
			state = turned(BLOCKS.computeIfAbsent(id, k -> block(Palette.name(k))).defaultBlockState(), grid.meta[i] & 3);
			states[key] = state;
		}
		return joined(state, x, y, z);
	}

	/** O lado de fora da planta é vazio, mas não pode ser atravessado. */
	private boolean touchesAir(int x, int y, int z) {
		if (open(x, y - 1, z) || open(x, y + 1, z)) {
			return true;
		}
		for (int[] d : Num.DIRS) {
			if (open(x + d[0], y, z + d[1])) {
				return true;
			}
		}
		return false;
	}

	private boolean open(int x, int y, int z) {
		int id = grid.get(x, y, z);
		return id != Palette.VOID && !Palette.opaque(id);
	}

	private BlockState turned(BlockState state, int meta) {
		if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
			state = state.setValue(BlockStateProperties.WATERLOGGED, flooded);
		}
		if (state.hasProperty(BlockStateProperties.HANGING)) {
			return state.setValue(BlockStateProperties.HANGING, meta == 1);
		}
		if (state.hasProperty(BlockStateProperties.BELL_ATTACHMENT)) {
			return state.setValue(BlockStateProperties.BELL_ATTACHMENT, meta == 1 ? BellAttachType.CEILING : BellAttachType.FLOOR);
		}
		if (state.hasProperty(BlockStateProperties.RAIL_SHAPE)) {
			return state.setValue(BlockStateProperties.RAIL_SHAPE, meta == 1 ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST);
		}
		return switch (state.getBlock()) {
			case StairBlock stairs -> state.setValue(StairBlock.FACING, direction(meta));
			case RotatedPillarBlock pillar -> state.setValue(RotatedPillarBlock.AXIS, meta == 1 ? Direction.Axis.X : meta == 2 ? Direction.Axis.Z : Direction.Axis.Y);
			case SpeleothemBlock stone -> state.setValue(SpeleothemBlock.TIP_DIRECTION, meta == 1 ? Direction.DOWN : Direction.UP);
			case LeavesBlock leaves -> state.setValue(LeavesBlock.PERSISTENT, true).setValue(LeavesBlock.DISTANCE, 1);
			case CandleBlock candle -> state.setValue(CandleBlock.LIT, true).setValue(CandleBlock.CANDLES, 3);
			default -> state;
		};
	}

	private BlockState joined(BlockState state, int x, int y, int z) {
		switch (state.getBlock()) {
			case CrossCollisionBlock fence -> {
				for (int k = 0; k < 4; k++) {
					state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(DIRECTIONS[k]), holds(x + Num.DIRS[k][0], y, z + Num.DIRS[k][1]));
				}
			}
			case WallBlock wall -> {
				WallSide side = holds(x, y + 1, z) ? WallSide.TALL : WallSide.LOW;
				for (int k = 0; k < 4; k++) {
					state = state.setValue(WallBlock.PROPERTY_BY_DIRECTION.get(DIRECTIONS[k]), holds(x + Num.DIRS[k][0], y, z + Num.DIRS[k][1]) ? side : WallSide.NONE);
				}
			}
			case ChorusPlantBlock plant -> {
				for (Direction direction : Direction.values()) {
					int id = grid.get(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ());
					state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction), Palette.name(id).startsWith("chorus") || direction == Direction.DOWN && Palette.opaque(id));
				}
			}
			case VineBlock vine -> {
				state = state.setValue(VineBlock.UP, holds(x, y + 1, z));
				for (int k = 0; k < 4; k++) {
					state = state.setValue(VineBlock.PROPERTY_BY_DIRECTION.get(DIRECTIONS[k]), holds(x + Num.DIRS[k][0], y, z + Num.DIRS[k][1]));
				}
			}
			case SpeleothemBlock stone -> {
				int toward = state.getValue(SpeleothemBlock.TIP_DIRECTION).getStepY();
				int here = grid.get(x, y, z);
				boolean first = grid.get(x, y + toward, z) != here;
				boolean second = !first && grid.get(x, y + toward * 2, z) != here;
				boolean base = grid.get(x, y - toward, z) != here;
				state = state.setValue(SpeleothemBlock.THICKNESS, first ? SpeleothemThickness.TIP : second ? SpeleothemThickness.FRUSTUM : base ? SpeleothemThickness.BASE : SpeleothemThickness.MIDDLE);
			}
			default -> {
			}
		}
		return state;
	}

	private boolean holds(int x, int y, int z) {
		int id = grid.get(x, y, z);
		if (Palette.opaque(id)) {
			return true;
		}
		String name = Palette.name(id);
		return name.endsWith("_fence") || name.endsWith("_wall") || name.endsWith("_bars") || name.endsWith("_pane");
	}
}
