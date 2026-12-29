package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.client.bag.BagScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Options.class)
abstract class OptionsMixin {
	private static final int BAG_BLUR = 7;

	// O mundo atrás da mochila fica sempre embaçado, mesmo com o desfoque dos menus desligado.
	@ModifyReturnValue(method = "getMenuBackgroundBlurriness", at = @At("RETURN"))
	private int servidorsurvival$blurBehindBag(int blur) {
		Minecraft client = Minecraft.getInstance();
		return client.gui != null && client.gui.screen() instanceof BagScreen ? Math.max(blur, BAG_BLUR) : blur;
	}
}
