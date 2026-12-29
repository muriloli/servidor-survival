package dev.servidorsurvival.client.mixin;

import dev.servidorsurvival.client.book.PagePress;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
	private void servidorsurvival$printPages(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo info) {
		PagePress.run();
	}
}
