package dev.servidorsurvival.client.mixin.vfx;

import com.mojang.blaze3d.shaders.ShaderType;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.client.vfx.VfxShaders;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$CompilationCache")
abstract class ShaderCacheMixin {
	@ModifyReturnValue(method = "getShaderSource", at = @At("RETURN"))
	private @Nullable String servidorsurvival$translate(@Nullable String source, Identifier id, ShaderType type) {
		return source != null && VfxShaders.isForNewerGame(id, source) ? VfxShaders.translate(id, source, type) : source;
	}
}
