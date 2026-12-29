package dev.servidorsurvival.compat.create;

import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import com.zurrtum.create.content.kinetics.saw.TreeCutter.Tree;
import dev.servidorsurvival.compat.MachineClaims;
import dev.servidorsurvival.mixin.create.TreeAccessor;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class CreateMachines {
	private CreateMachines() {
	}

	public static boolean allows(BlockEntity machine, BlockPos target) {
		return MachineClaims.allows(machine.getLevel(), machine.getBlockPos(), target);
	}

	public static boolean allows(MovementContext context, BlockPos target) {
		return ((MachineOrigin) context.contraption).servidorsurvival$allows(context.world, target);
	}

	/** Com o isqueiro, a mão mecânica pode acender o bloco vizinho ao que ela alcança. */
	public static boolean allowsDeployer(ItemStack held, BlockPos target, Predicate<BlockPos> allowed) {
		if (!allowed.test(target)) {
			return false;
		}

		return !held.is(Items.FLINT_AND_STEEL) || Direction.stream().map(target::relative).allMatch(allowed);
	}

	public static Tree keepAllowed(Tree tree, Predicate<BlockPos> allowed) {
		TreeAccessor parts = (TreeAccessor) tree;
		return new Tree(keep(parts.getLogs(), allowed), keep(parts.getLeaves(), allowed), keep(parts.getAttachments(), allowed));
	}

	private static List<BlockPos> keep(List<BlockPos> blocks, Predicate<BlockPos> allowed) {
		return blocks.stream().filter(allowed).toList();
	}
}
