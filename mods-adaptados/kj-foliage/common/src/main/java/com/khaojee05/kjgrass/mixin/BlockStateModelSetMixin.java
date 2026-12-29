package com.khaojee05.kjgrass.mixin;

import com.khaojee05.kjgrass.PlantSet;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Windfall bakes small plants (fern, grass, flowers ...) into the model of its layer blocks (the block state property "cover"), so the game's chunk mesher draws them as part of the layer and
 * KJ Grass never sees a fern block there. For the states PlantSet flagged (a layer with cover = fern, only while KJ Grass draws the ferns itself) the model lookup is asked for the same layer
 * WITHOUT the cover: the layer stays, the baked fern is gone, and the grass meshes put the fern of the author's model on it (GrassMeshBuilder.addReplacedFerns).
 * require = 0: when this cannot be applied the baked fern simply stays (and /kjgrass status shows coverFern=..hits 0).
 */
@Mixin(BlockStateModelSet.class)
public abstract class BlockStateModelSetMixin {
    @ModifyVariable(method = "get", at = @At("HEAD"), argsOnly = true, require = 0)
    private BlockState kj$noCover(BlockState state) {
        return PlantSet.stripCover(state);
    }
}
