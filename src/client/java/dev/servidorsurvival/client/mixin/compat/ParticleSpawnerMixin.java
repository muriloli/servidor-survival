package dev.servidorsurvival.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.servidorsurvival.client.rain.Rain;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pigcart.particlerain.ParticleSpawner;

@Pseudo
@Mixin(value = ParticleSpawner.class, remap = false)
abstract class ParticleSpawnerMixin {
	@ModifyReturnValue(method = "getSkyParticleDensity", at = @At("RETURN"))
	private static int servidorsurvival$rate(int original) {
		return Math.round(original * Rain.rate());
	}

	/** O mod cria as partículas em cima do jogador, como se caíssem retas. Com vento forte, elas passariam sem chegar ao chão perto dele. */
	@Inject(method = "tickSkyFX", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC, ordinal = 0,
			target = "Lpigcart/particlerain/ParticleSpawner;pos:Lnet/minecraft/core/BlockPos$MutableBlockPos;"))
	private static void servidorsurvival$spawnUpwind(ClientLevel level, Vec3 camera, CallbackInfo info,
			@Local(index = 6) LocalFloatRef x, @Local(index = 7) LocalFloatRef y) {
		double sideways = x.get() - camera.x;
		double up = y.get() - camera.y;
		x.set((float) (camera.x + sideways * Rain.fallCos() + up * Rain.fallSin()));
		y.set((float) (camera.y + up * Rain.fallCos() - sideways * Rain.fallSin()));
	}

	/** O mod procura o bioma do mesmo bloco uma vez para cada tipo de partícula, em mais de mil blocos por tick. */
	@WrapOperation(method = "tickBlockFX", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
	private static Holder<Biome> servidorsurvival$biomeOnce(ClientLevel level, BlockPos pos, Operation<Holder<Biome>> original,
			@Share("biome") LocalRef<Holder<Biome>> biome) {
		if (biome.get() == null) {
			biome.set(original.call(level, pos));
		}

		return biome.get();
	}
}
