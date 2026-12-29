package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;
import com.seibel.distanthorizons.common.render.openGl.GlDhMetaRenderer;
import com.shinyflvres.immersivevfx.client.VfxProjection;
import com.shinyflvres.immersivevfx.client.VfxReflections;
import com.shinyflvres.immersivevfx.client.VfxShadows;
import dev.servidorsurvival.ServidorSurvival;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL43C;

/**
 * O Distant Horizons pinta o terreno distante numa tela só dele, com a luz do jogo, e o ImmersiveVFX não sabe que ele existe.
 * Aqui essa tela recebe o sol, a lua e as sombras do ImmersiveVFX, e a distância dela entra na cena, para nuvens, neblina e reflexos a respeitarem.
 */
public final class DistantTerrain {
	private static final Identifier SCREEN = Identifier.withDefaultNamespace("core/screenquad");
	private static final RenderPipeline LIGHT = RenderPipeline.builder()
			.withLocation(ServidorSurvival.id("pipeline/distant_light"))
			.withVertexShader(SCREEN)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withFragmentShader(ServidorSurvival.id("core/distant_light"))
			.withBindGroupLayout(BindGroupLayouts.GLOBALS)
			.withBindGroupLayout(BindGroupLayouts.FOG)
			.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
			.withBindGroupLayout(VfxShadows.SHADOW_LAYOUT)
			.withBindGroupLayout(BindGroupLayout.builder().withSampler("DistantColor").withSampler("DistantDepth").withSampler("GameLight").build())
			.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL))
			.build();
	private static final RenderPipeline DEPTH = RenderPipeline.builder()
			.withLocation(ServidorSurvival.id("pipeline/distant_depth"))
			.withVertexShader(SCREEN)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withFragmentShader(ServidorSurvival.id("core/distant_depth"))
			.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
			.withBindGroupLayout(BindGroupLayout.builder().withSampler("DistantDepth").withSampler("SceneDepth").build())
			.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_NONE))
			.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
			.build();
	private static final int SAMPLER_UNITS = 16;

	private static @Nullable Textures textures;
	private static final Matrix4f projection = new Matrix4f();
	private static boolean lit;

	private record Textures(GpuTexture color, GpuTextureView colorView, GpuTexture result, GpuTextureView resultView,
			GpuTexture depth, GpuTextureView depthView, GpuTexture scene, GpuTextureView sceneView) {
		private static Textures create(int width, int height) {
			GpuTexture color = texture("color", GpuFormat.RGBA8_UNORM, width, height);
			GpuTexture result = texture("light", GpuFormat.RGBA8_UNORM, width, height);
			GpuTexture depth = texture("depth", GpuFormat.D32_FLOAT, width, height);
			GpuTexture scene = texture("scene depth", GpuFormat.D32_FLOAT, width, height);
			return new Textures(color, view(color), result, view(result), depth, view(depth), scene, view(scene));
		}

		private static GpuTexture texture(String name, GpuFormat format, int width, int height) {
			return RenderSystem.getDevice().createTexture(() -> "Survival distant " + name,
					GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, format, width, height, 1, 1);
		}

		private static GpuTextureView view(GpuTexture texture) {
			return RenderSystem.getDevice().createTextureView(texture);
		}

		private boolean fits(int width, int height) {
			return color.getWidth(0) == width && color.getHeight(0) == height;
		}

		private void close() {
			colorView.close();
			color.close();
			resultView.close();
			result.close();
			depthView.close();
			depth.close();
			sceneView.close();
			scene.close();
		}
	}

	private DistantTerrain() {
	}

	/** O Distant Horizons vai começar um quadro novo. */
	public static void begin() {
		lit = false;
	}

	/** @return se o terreno distante deste quadro já recebeu a luz daqui, e a do próprio mod sobraria */
	public static boolean isLit() {
		return lit;
	}

	/** Refaz a luz antes de o Distant Horizons misturar a neblina e o terreno próximo. */
	public static void light(DhApiMat4f matrix) {
		VfxShadows shadows = VfxShadows.get();

		if (lit || GL.getCapabilities().glCopyImageSubData == 0 || !shadows.swapped() || !shadows.enhancedLive()) {
			return;
		}

		RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();

		if (textures == null || !textures.fits(target.width, target.height)) {
			if (textures != null) {
				textures.close();
			}

			textures = Textures.create(target.width, target.height);
		}

		projection.setTransposed(matrix.getValuesAsArray());
		int colorId = GlDhMetaRenderer.INSTANCE.getActiveColorTextureId();
		copy(colorId, id(textures.color));
		copy(GlDhMetaRenderer.INSTANCE.getActiveDepthTextureId(), id(textures.depth));
		VfxReflections.get().ensureFallback();
		GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);

		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Survival distant light", textures.resultView, Optional.empty())) {
			pass.setPipeline(LIGHT);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(projection.invert(new Matrix4f()), new Matrix4f(projection)));
			shadows.bind(pass);
			pass.bindTexture("DistantColor", textures.colorView, sampler);
			pass.bindTexture("DistantDepth", textures.depthView, sampler);
			pass.bindTexture("GameLight", Minecraft.getInstance().gameRenderer.levelLightmap(), sampler);
			pass.draw(3, 1, 0, 0);
		}

		copy(id(textures.result), colorId);
		releaseSamplers();
		lit = true;
	}

	/** Põe a distância do terreno distante onde o jogo não desenhou nada. */
	static void join(CameraRenderState camera) {
		if (!lit || textures == null) {
			return;
		}

		RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		encoder.copyTextureToTexture(target.getDepthTexture(), textures.scene, 0, 0, 0, 0, 0, target.width, target.height);
		Matrix4f toScene = VfxProjection.level(camera.projectionMatrix).mul(camera.viewRotationMatrix).mul(projection.invert(new Matrix4f()));
		GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);

		try (RenderPass pass = encoder.createRenderPass(() -> "Survival distant depth",
				target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(DEPTH);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(toScene));
			pass.bindTexture("DistantDepth", textures.depthView, sampler);
			pass.bindTexture("SceneDepth", textures.sceneView, sampler);
			pass.draw(3, 1, 0, 0);
		}
	}

	private static int id(GpuTexture texture) {
		return ((GlTexture) texture).glId();
	}

	private static void copy(int from, int to) {
		GL43C.glCopyImageSubData(from, GL43C.GL_TEXTURE_2D, 0, 0, 0, 0, to, GL43C.GL_TEXTURE_2D, 0, 0, 0, 0, textures.color.getWidth(0), textures.color.getHeight(0), 1);
	}

	/** O Distant Horizons lê as texturas sem contar com os filtros que o jogo deixa ligados. */
	private static void releaseSamplers() {
		for (int unit = 0; unit < SAMPLER_UNITS; unit++) {
			GL33C.glBindSampler(unit, 0);
		}
	}
}
