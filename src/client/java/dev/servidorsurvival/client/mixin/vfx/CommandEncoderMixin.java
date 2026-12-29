package dev.servidorsurvival.client.mixin.vfx;

import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderPassDescriptor;
import dev.servidorsurvival.client.vfx.ShadowPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CommandEncoder.class)
abstract class CommandEncoderMixin {
	@Inject(method = "createRenderPass(Lcom/mojang/blaze3d/systems/RenderPassDescriptor;)Lcom/mojang/blaze3d/systems/RenderPass;", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$useShadowPass(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> info) {
		if (ShadowPass.open() != null) {
			info.setReturnValue(ShadowPass.open());
		}
	}
}
