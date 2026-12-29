package com.khaojee05.kjgrass.mixin;

import com.khaojee05.kjgrass.KjPlantState;
import com.khaojee05.kjgrass.PlantSet;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.RenderShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Plants that KJ Grass animates itself are made invisible for the chunk mesher: getRenderShape() answers INVISIBLE for the flagged states
 * (except on a thread that is just capturing the model, PlantSet.BYPASS). One boolean field per state, read only by the states that are flagged.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class AbstractBlockStateMixin implements KjPlantState {
    @Unique
    private boolean kj$flag;
    @Unique
    private boolean kj$cover;

    @Override
    public boolean kj$flagged() {
        return kj$flag;
    }

    @Override
    public void kj$setFlagged(boolean flagged) {
        kj$flag = flagged;
    }

    @Override
    public boolean kj$coverFern() {
        return kj$cover;
    }

    @Override
    public void kj$setCoverFern(boolean on) {
        kj$cover = on;
    }

    // require = 0: when this cannot be applied (another version of the game) the plants are simply not touched; PlantSet.hideWorks() checks it at run time
    @Inject(method = "getRenderShape", at = @At("HEAD"), cancellable = true, require = 0)
    private void kj$hidePlant(CallbackInfoReturnable<RenderShape> cir) {
        if (kj$flag && !PlantSet.BYPASS.get()) {
            cir.setReturnValue(RenderShape.INVISIBLE);
        }
    }
}
