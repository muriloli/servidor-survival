package dev.servidorsurvival.client.mixin;

import dev.servidorsurvival.client.aura.HandAuras;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	// Só este pacote diz quem acertou, e ele chega também para quem está olhando de fora.
	@Inject(method = "handleDamageEvent", at = @At("TAIL"))
	private void servidorsurvival$auraHit(ClientboundDamageEventPacket packet, CallbackInfo info) {
		HandAuras.hit(packet.getSource(Minecraft.getInstance().level).getEntity());
	}
}
