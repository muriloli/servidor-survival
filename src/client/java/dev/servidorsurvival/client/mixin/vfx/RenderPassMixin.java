package dev.servidorsurvival.client.mixin.vfx;

import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.shinyflvres.immersivevfx.client.VfxColoredLight;
import com.shinyflvres.immersivevfx.client.VfxShadows;
import com.shinyflvres.immersivevfx.fabric.FabricPipelineModifiers;
import dev.servidorsurvival.client.vfx.SodiumShadows;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Põe a sombra e a luz do ImmersiveVFX no desenho do terreno. */
@Mixin(RenderPass.class)
abstract class RenderPassMixin {
	@Unique
	private static final Identifier TERRAIN = Identifier.withDefaultNamespace("core/terrain");
	@Unique
	private static final Identifier SODIUM_TERRAIN = Identifier.fromNamespaceAndPath("sodium", "blocks/block_layer_opaque");
	@Unique
	private static final Map<RenderPipeline, Boolean> USES_SHADOW = new WeakHashMap<>();
	@Unique
	private static final Map<RenderPipeline, Boolean> USES_LIGHT = new WeakHashMap<>();

	@ModifyVariable(method = "setPipeline", at = @At("HEAD"), argsOnly = true)
	private RenderPipeline servidorsurvival$withShadows(RenderPipeline pipeline) {
		Identifier shader = pipeline.getVertexShader();
		return shader.equals(TERRAIN) || shader.equals(SODIUM_TERRAIN) ? FabricPipelineModifiers.apply(pipeline) : pipeline;
	}

	@Inject(method = "setPipeline", at = @At("TAIL"))
	private void servidorsurvival$bind(RenderPipeline pipeline, CallbackInfo info) {
		if (USES_LIGHT.computeIfAbsent(pipeline, key -> servidorsurvival$uses(key, "VfxLight"))) {
			VfxColoredLight.get().bind((RenderPass) (Object) this);
		}

		if (USES_SHADOW.computeIfAbsent(pipeline, key -> servidorsurvival$uses(key, "VfxShadow"))) {
			VfxShadows.get().bindGuard((RenderPass) (Object) this);
		}
	}

	/** O Sodium fecha a passagem quando termina de desenhar, mas esta é do mapa de sombras e continua. */
	@Inject(method = "close", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$keepOpen(CallbackInfo info) {
		if (SodiumShadows.pass() == (Object) this) {
			info.cancel();
		}
	}

	@Unique
	private static boolean servidorsurvival$uses(RenderPipeline pipeline, String uniform) {
		return BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts()).stream().anyMatch(entry -> entry.name().equals(uniform));
	}
}
