package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Palette;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Água e lava que sobem e descem dentro de uma sala, em blocos de verdade. */
final class Pools {
	private static final int STEPS = 4;

	private final Run run;
	/** Altura atual em quartos de bloco acima do piso. */
	private final Map<Place, Integer> heights = new HashMap<>();

	Pools(Run run) {
		this.run = run;
	}

	/** Altura em blocos acima do piso da sala; zero ou menos esvazia. */
	void fill(Place place, double height) {
		int wanted = (int) Math.round(Math.max(0, height) * STEPS), current = heights.getOrDefault(place, 0);
		if (wanted == current) {
			return;
		}
		int top = Math.ceilDiv(Math.max(wanted, current), STEPS);
		for (BlockPos floor : cells(place)) {
			for (int layer = 0; layer < top; layer++) {
				BlockPos pos = floor.above(layer);
				if (isFree(pos)) {
					set(pos, Blocks.WATER, wanted - layer * STEPS);
				}
			}
		}
		if (wanted == 0) {
			heights.remove(place);
		} else {
			heights.put(place, wanted);
		}
	}

	private void set(BlockPos pos, Block liquid, int quarters) {
		if (quarters <= 0) {
			run.site.restore(run.level, pos);
			return;
		}
		int level = quarters >= STEPS ? 0 : 8 - quarters * 2;
		BlockState state = liquid.defaultBlockState().setValue(LiquidBlock.LEVEL, level);
		if (run.site.state(pos) != state) {
			run.site.set(run.level, pos, state);
		}
	}

	private boolean isFree(BlockPos pos) {
		return run.site.has(pos.getX(), pos.getY(), pos.getZ()) && run.site.plan(pos.getX(), pos.getY(), pos.getZ()) == Palette.AIR && run.fittings.at(pos) == null && run.gates.at(pos) == null;
	}

	List<BlockPos> cells(Place place) {
		List<BlockPos> cells = new ArrayList<>();
		for (int dz = -place.room.rz; dz <= place.room.rz; dz++) {
			for (int dx = -place.room.rx; dx <= place.room.rx; dx++) {
				if (place.room.contains(dx, dz)) {
					cells.add(new BlockPos(place.room.x + dx, place.room.y, place.room.z + dz));
				}
			}
		}
		return cells;
	}

	/** Lava rasa junto às paredes: some quando `on` é falso. */
	void edge(Place place, double share, boolean on) {
		for (BlockPos pos : cells(place)) {
			if (place.edge(pos.getX() + 0.5, pos.getZ() + 0.5) >= share && isFree(pos) && run.site.solid(pos.getX(), pos.getY() - 1, pos.getZ())) {
				set(pos, Blocks.LAVA, on ? 1 : 0);
			}
		}
	}

	void paint(BlockPos floor, BlockState state) {
		if (run.fittings.at(floor) == null) {
			run.site.set(run.level, floor, state);
		}
	}
}
