package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.platform.BlendOp;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.shinyflvres.immersivevfx.client.VfxPlatform;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** Responde na 26.2 às chamadas da 26.3 que o ImmersiveVFX faz. A lista de quem chama o quê está em trocas.txt. */
public final class VfxBridge {
	private static final BindGroupLayout TERRAIN_LAYOUT = BindGroupLayout.builder().withUniform("TerrainUniform", UniformType.UNIFORM_BUFFER).build();
	private static final int TERRAIN_SIZE = 80;
	private static int requestedIndices = 98304;

	private VfxBridge() {
	}

	public static void texture(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
		pass.bindTexture(name, view, sampler);
	}

	public static void upload(RenderPass.UniformUploader uploader, String name, GpuBufferSlice slice) {
		uploader.upload(name, slice);
	}

	public static RenderPipeline same(RenderPipeline pipeline) {
		return pipeline;
	}

	public static boolean isClosed(RenderPipeline pipeline) {
		return false;
	}

	public static void close(RenderPipeline pipeline) {
	}

	/** Na 26.2, textura não é um tipo de uniforme. O vazio avisa {@link #uniform} para criar uma. */
	public static @Nullable UniformType sampler() {
		return null;
	}

	public static BindGroupLayout.Builder uniform(BindGroupLayout.Builder layout, String name, @Nullable UniformType type) {
		return type == null ? layout.withSampler(name) : layout.withUniform(name, type);
	}

	public static List<ColorTargetState> colorTargets(RenderPipeline pipeline) {
		return Stream.of(pipeline.getColorTargetStates()).toList();
	}

	public static List<VertexFormat> vertexFormats(RenderPipeline pipeline) {
		return new ArrayList<>(Arrays.asList(pipeline.getVertexFormatBindings()));
	}

	public static Map<ShaderType, Identifier> shaders(RenderPipeline pipeline) {
		return Map.of(ShaderType.VERTEX, pipeline.getVertexShader(), ShaderType.FRAGMENT, pipeline.getFragmentShader());
	}

	public static List<RenderPipeline> noPipelines() {
		return List.of();
	}

	public static RenderPipeline layerPipeline(ChunkSectionLayer layer, boolean oit) {
		return layer.pipeline();
	}

	public static RenderPipeline.Builder toBuilder(VfxPlatform platform, RenderPipeline pipeline) {
		RenderPipeline.Builder builder = RenderPipeline.builder()
				.withLocation(pipeline.getLocation())
				.withVertexShader(pipeline.getVertexShader())
				.withFragmentShader(pipeline.getFragmentShader())
				.withCull(pipeline.isCull())
				.withPolygonMode(pipeline.getPolygonMode())
				.withPrimitiveTopology(pipeline.getPrimitiveTopology())
				.withDepthStencilState(Optional.ofNullable(pipeline.getDepthStencilState()));

		// O Sodium só põe esta opção ao compilar, e a cópia sairia sem névoa.
		if (pipeline.getVertexShader().getNamespace().equals("sodium")) {
			builder.withShaderDefine("USE_FOG");
		}

		pipeline.getBindGroupLayouts().forEach(builder::withBindGroupLayout);
		pipeline.getShaderDefines().flags().forEach(builder::withShaderDefine);
		pipeline.getShaderDefines().values().forEach((name, value) -> {
			if (value.contains(".")) {
				builder.withShaderDefine(name, Float.parseFloat(value));
			} else {
				builder.withShaderDefine(name, Integer.parseInt(value));
			}
		});

		ColorTargetState[] targets = pipeline.getColorTargetStates();

		for (int i = 0; i < targets.length; i++) {
			if (targets[i] != null) {
				builder.withColorTargetState(i, targets[i]);
			}
		}

		VertexFormat[] formats = pipeline.getVertexFormatBindings();

		for (int i = 0; i < formats.length; i++) {
			if (formats[i] != null) {
				builder.withVertexBinding(i, formats[i]);
			}
		}

		return builder;
	}

	public static BindGroupLayout terrainLayout() {
		return TERRAIN_LAYOUT;
	}

	public static int terrainSize() {
		return TERRAIN_SIZE;
	}

	/** Na 26.3 a quantidade é pedida antes. Na 26.2 ela vai junto com o pedido do buffer. */
	public static void requestIndices(RenderSystem.AutoStorageIndexBuffer buffer, int count) {
		requestedIndices = Math.max(requestedIndices, count);
	}

	public static GpuBuffer indexBuffer(RenderSystem.AutoStorageIndexBuffer buffer) {
		return buffer.getBuffer(requestedIndices);
	}

	public static float partialTicks(LevelRenderState state) {
		return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
	}

	public static Vector3fc skyColor(SkyRenderState state) {
		return new Vector3f(ARGB.redFloat(state.skyColor), ARGB.greenFloat(state.skyColor), ARGB.blueFloat(state.skyColor));
	}

	public static RenderSetup.RenderSetupBuilder withoutOit(RenderSetup.RenderSetupBuilder setup, OitPipelineSet pipelines) {
		return setup;
	}

	public static RenderPipeline.Snippet emptySnippet() {
		return RenderPipeline.builder().buildSnippet();
	}

	public static @Nullable OitPipelineSet noOit(SingleQuadParticle.Layer layer) {
		return null;
	}

	/** Jogadores e mobs ainda não entram no mapa de sombras. */
	public static boolean isEmpty(FeatureRenderDispatcher.PreparedFrame frame) {
		return false;
	}

	public static void skipFeatures(FeatureRenderDispatcher.PreparedFrame frame, RenderPass pass) {
	}

	public static int key(KeyEvent event) {
		return event.key();
	}

	public static BlendFunction maxBlend() {
		return new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.MAX);
	}

	public static void rotateDegrees(PoseStack pose, Axis axis, float degrees) {
		pose.mulPose(axis.rotationDegrees(degrees));
	}

	public static void rotate(PoseStack pose, Axis axis, float radians) {
		pose.mulPose(axis.rotation(radians));
	}

	public static EnvironmentAttributeSystem.Builder defaultLayers(EnvironmentAttributeSystem.Builder builder, LevelAccessor accessor) {
		return accessor instanceof Level level ? builder.addDefaultLayers(level) : builder;
	}

	public static Map<Identifier, Resource> listResources(ResourceManager resources, String folder, ResourceSelector selector) {
		return resources.listResources(folder, selector::isIncluded);
	}
}
