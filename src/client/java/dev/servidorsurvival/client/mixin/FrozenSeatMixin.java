package dev.servidorsurvival.client.mixin;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// O assento em que o Frostmaw congela o jogador fica sem id no cliente, e o Better Combat fecha o jogo ao ler esse id.
@Pseudo
@Mixin(targets = "com.bobmowzie.mowziesmobs.server.entity.frostmaw.EntityFrozenController")
abstract class FrozenSeatMixin {
	@Unique
	private static final AtomicInteger servidorsurvival$nextId = new AtomicInteger(-1_000_000);

	@Inject(method = "<init>", at = @At("TAIL"))
	private void servidorsurvival$assignId(EntityType<?> type, Level level, CallbackInfo info) {
		if (level.isClientSide()) {
			((Entity) (Object) this).setId(servidorsurvival$nextId.getAndDecrement());
		}
	}
}
