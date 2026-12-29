package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.client.firearm.FirearmControls;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractClientPlayer.class)
abstract class AbstractClientPlayerMixin {
	@ModifyReturnValue(method = "getFieldOfViewModifier", at = @At("RETURN"))
	private float servidorsurvival$zoomFirearm(float modifier) {
		AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		return player == Minecraft.getInstance().player ? modifier / FirearmControls.zoom(player) : modifier;
	}
}
