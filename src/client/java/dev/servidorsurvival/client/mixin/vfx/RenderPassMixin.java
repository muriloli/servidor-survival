package dev.servidorsurvival.client.mixin.vfx;

import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderPass;
import com.shinyflvres.immersivevfx.client.VfxColoredLight;
import com.shinyflvres.immersivevfx.client.VfxShadows;
import com.shinyflvres.immersivevfx.fabric.FabricPipelineModifiers;
import dev.servidorsurvival.client.vfx.GrassLight;
import dev.servidorsurvival.client.vfx.ShadowPass;
import dev.servidorsurvival.client.vfx.VfxBridge;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Põe a sombra e a luz do ImmersiveVFX no desenho do terreno, das criaturas e da grama. */
@Mixin(RenderPass.class)
abstract class RenderPassMixin {
	@Unique
	private static final Identifier ENTITY = Identifier.withDefaultNamespace("core/entity");
	@Unique
	private static final Identifier ITEM = Identifier.withDefaultNamespace("core/item");
	@Unique
	private static final Set<Identifier> LIT = Set.of(ENTITY, Identifier.withDefaultNamespace("core/terrain"), Identifier.withDefaultNamespace("core/block"),
			Identifier.fromNamespaceAndPath("sodium", "blocks/block_layer_opaque"));
	@Unique
	private static final Map<RenderPipeline, RenderPipeline> ITEMS = new WeakHashMap<>();
	@Unique
	private static final Map<RenderPipeline, Boolean> USES_SHADOW = new WeakHashMap<>();
	@Unique
	private static final Map<RenderPipeline, Boolean> USES_LIGHT = new WeakHashMap<>();

	@ModifyVariable(method = "setPipeline", at = @At("HEAD"), argsOnly = true)
	private RenderPipeline servidorsurvival$withShadows(RenderPipeline pipeline) {
		Identifier shader = pipeline.getVertexShader();

		if (LIT.contains(shader) || ShadowPass.open() != null) {
			return FabricPipelineModifiers.apply(pipeline);
		}

		if (shader.equals(ITEM)) {
			return servidorsurvival$lightItem(pipeline);
		}

		return GrassLight.isGrass(shader) ? GrassLight.light(pipeline) : pipeline;
	}

	/** Na 26.3 o item tem vértices próprios. Na 26.2 eles são iguais aos das criaturas, e o shader delas serve. */
	@Unique
	private static RenderPipeline servidorsurvival$lightItem(RenderPipeline pipeline) {
		RenderPipeline entity = ITEMS.computeIfAbsent(pipeline, key -> VfxBridge.toBuilder(null, key).withVertexShader(ENTITY).withFragmentShader(ENTITY).build());
		RenderPipeline lit = FabricPipelineModifiers.apply(entity);
		return lit == entity ? pipeline : lit;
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

	/** Quem desenha fecha a passagem ao terminar, mas a do mapa de sombras continua. */
	@Inject(method = "close", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$keepOpen(CallbackInfo info) {
		if (ShadowPass.open() == (Object) this) {
			info.cancel();
		}
	}

	@Unique
	private static boolean servidorsurvival$uses(RenderPipeline pipeline, String uniform) {
		return BindGroupLayout.flattenUniforms(pipeline.getBindGroupLayouts()).stream().anyMatch(entry -> entry.name().equals(uniform));
	}
}
