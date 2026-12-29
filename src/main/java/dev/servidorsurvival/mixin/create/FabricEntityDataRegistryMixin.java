package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.AllSynchedDatas;
import java.util.List;
import net.fabricmc.fabric.impl.object.builder.FabricEntityDataRegistryImpl;
import net.minecraft.network.syncher.EntityDataSerializer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * O Create registra os tipos de dado dele cedo demais, e a Fabric API os numera como se fossem do jogo, antes dos tipos dos outros mods.
 * Com o Create só no cliente, os números ficavam deslocados e o jogador caía perto de criaturas do Twilight Forest.
 * Fora desta lista, a Fabric API os coloca no fim.
 */
@Mixin(value = FabricEntityDataRegistryImpl.class, remap = false)
abstract class FabricEntityDataRegistryMixin {
	@Shadow
	@Final
	private static List<EntityDataSerializer<?>> VANILLA_HANDLERS;

	@Inject(method = "storeVanillaHandlers", at = @At("TAIL"))
	private static void servidorsurvival$leaveCreateForLast(CallbackInfo info) {
		VANILLA_HANDLERS.removeAll(AllSynchedDatas.HANDLERS);
	}
}
