package dev.servidorsurvival.client.mixin.compat;

import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** O Distant Horizons desliga a opção Nuvens do jogador na primeira vez que desenha, e as nossas sumiriam junto. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.minecraft.MinecraftClientWrapper", remap = false)
abstract class DistantHorizonsClientMixin {
	@Inject(method = "disableVanillaClouds", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$keepClouds(CallbackInfo info) {
		if (Minecraft.getInstance().options.getCloudStatus() == CloudStatus.FANCY) {
			info.cancel();
		}
	}
}
