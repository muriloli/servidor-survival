package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.servidorsurvival.client.bag.BagScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Gui.class)
abstract class GuiMixin {
	@Shadow
	private @Nullable Screen screen;

	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private @Nullable Screen servidorsurvival$openBag(@Nullable Screen opened) {
		return BagScreen.replace(opened);
	}

	// O fundo da mochila é só o mundo: vida, fome e barra já aparecem na própria tela.
	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/Hud;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
	private boolean servidorsurvival$hideHudBehindBag(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker delta) {
		return !(screen instanceof BagScreen);
	}

	/** Os avisos de conquista esperam a mochila fechar: eles cobririam o personagem. */
	@WrapWithCondition(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/toasts/ToastManager;update()V"))
	private boolean servidorsurvival$holdToasts(ToastManager toasts) {
		return !(screen instanceof BagScreen);
	}

	@WrapWithCondition(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/toasts/ToastManager;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"))
	private boolean servidorsurvival$hideToasts(ToastManager toasts, GuiGraphicsExtractor graphics) {
		return !(screen instanceof BagScreen);
	}
}
