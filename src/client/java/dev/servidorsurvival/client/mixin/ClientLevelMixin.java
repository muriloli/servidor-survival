package dev.servidorsurvival.client.mixin;

import dev.servidorsurvival.client.dungeon.PortalWeather;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Deixa o clima dos portais e das masmorras mudar o céu e a névoa pelos controles do próprio jogo. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
	@Inject(method = "addEnvironmentAttributeLayers", at = @At("RETURN"))
	private void servidorsurvival$weather(EnvironmentAttributeSystem.Builder builder, CallbackInfoReturnable<EnvironmentAttributeSystem.Builder> result) {
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (color, tick) -> PortalWeather.sky(color));
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_COLOR, (color, tick) -> PortalWeather.fog(color));
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_START_DISTANCE, (distance, tick) -> PortalWeather.fogStart(distance));
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_END_DISTANCE, (distance, tick) -> PortalWeather.fogEnd(distance));
	}
}
