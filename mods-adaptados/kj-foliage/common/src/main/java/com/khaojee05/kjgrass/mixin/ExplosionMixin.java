package com.khaojee05.kjgrass.mixin;

import com.khaojee05.kjgrass.KJGrassClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An explosion happened (the packet reached the client): the grass gets a shock wave (ImpactField). */
@Mixin(ClientPacketListener.class)
public abstract class ExplosionMixin {
    @Inject(method = "handleExplosion(Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;)V", at = @At("HEAD"))
    private void kjgrass$explosion(ClientboundExplodePacket packet, CallbackInfo ci) {
        // the packet is handled twice: first on the network thread (which hands it over), then on the game thread; only the second one counts
        if (Minecraft.getInstance().isSameThread()) {
            KJGrassClient.onExplosion(packet.center().x, packet.center().y, packet.center().z, packet.radius());   // (26.x: center() + radius(); 1.21.1: getX/Y/Z + getPower)
        }
    }
}
