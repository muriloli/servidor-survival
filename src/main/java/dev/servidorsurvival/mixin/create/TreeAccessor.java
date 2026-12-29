package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.content.kinetics.saw.TreeCutter.Tree;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Tree.class)
public interface TreeAccessor {
	@Accessor
	List<BlockPos> getLogs();

	@Accessor
	List<BlockPos> getLeaves();

	@Accessor
	List<BlockPos> getAttachments();
}
