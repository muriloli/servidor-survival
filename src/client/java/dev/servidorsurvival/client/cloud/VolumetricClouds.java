package dev.servidorsurvival.client.cloud;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.compat.DistantHorizonsClouds;
import dev.servidorsurvival.client.mixin.ClientLevelAccessor;
import dev.servidorsurvival.vfx.VfxAdapter;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Nuvens em volume. Cada nuvem é desenhada em duas passadas: um miolo opaco, um pouco encolhido, e por cima uma casca que some nas bordas.
 * O miolo evita que uma parte da nuvem apareça através da outra, e a casca deixa o contorno macio.
 * O teto de chuva só tem o miolo, porque não tem contorno.
 */
public final class VolumetricClouds {
	/** Guardadas até o visual ser refeito: por enquanto o céu é do ImmersiveVFX. O clima continua valendo para a chuva. */
	private static final boolean ENABLED = Boolean.getBoolean("servidorsurvival.nuvens");
	private static final int MAX_CLOUDS = 640;
	private static final int INSTANCE_SIZE = 32;
	private static final int UNIFORMS_SIZE = new Std140SizeCalculator().putVec4().putVec4().putVec4().putVec4().putVec4().putVec4().get();
	/** Compensa parte do escurecimento que o jogo dá ao céu quando chove. */
	private static final float SKY_GLOW = 1.3F;
	/** Onde o shader começa a apagar as nuvens, perto da câmera em blocos e no fim do alcance em fração dele. */
	private static final float NEAR_FADE = 50;
	private static final float FAR_FADE = 0.82F;
	/** O quanto as nuvens descem ao longe com céu limpo. Com o teto de chuva, elas chegam ao horizonte. */
	private static final float CLEAR_DROP = 0.5F;
	/** O máximo que as ondas do teto descem. */
	private static final float CEILING_SWELL = 90;
	/** Precisa ser igual a WRAP em clouds.vsh. */
	private static final int CEILING_WRAP = 65536;
	private static final float FULL_DETAIL_DISTANCE = 1.5F;
	/** Daqui em diante, em blocos, a névoa já esconde os detalhes, até das nuvens gigantes. */
	private static final float MISTY_DISTANCE = 750;
	private static final float MEDIUM_DETAIL_DISTANCE = 4.5F;

	// A posição vai em duas partes porque, na 26.2 com OpenGL, o jogo não converte RGBA16_SNORM para a faixa de -1 a 1.
	private static final VertexFormat VERTEX = VertexFormat.builder(0)
			.addAttribute("PositionXY", GpuFormat.RG16_SNORM)
			.addAttribute("PositionZ", GpuFormat.RG16_SNORM)
			.addAttribute("Normal", GpuFormat.RGBA8_SNORM)
			.addAttribute("SunLight", GpuFormat.RGBA8_UNORM)
			.addAttribute("SkyLight", GpuFormat.RGBA8_UNORM)
			.build();
	private static final VertexFormat INSTANCE = VertexFormat.builder(1)
			.addAttribute("CloudPlace", GpuFormat.RGBA32_FLOAT)
			.addAttribute("CloudSize", GpuFormat.RGBA32_FLOAT)
			.build();
	private static final BindGroupLayout UNIFORMS = BindGroupLayout.builder().withUniform("CloudSky", UniformType.UNIFORM_BUFFER).build();
	private static final RenderPipeline CORE = pipeline("cloud_core").withShaderDefine("CORE").build();
	private static final RenderPipeline SHELL = pipeline("cloud_shell")
			.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
			.build();

	private static final CloudSky SKY = new CloudSky();
	private static @Nullable CompletableFuture<CloudModels> loading;
	private static @Nullable Gpu gpu;

	/** O que fica na placa de vídeo. */
	private record Gpu(CloudField field, int indexCount, GpuBuffer vertices, GpuBuffer indices, MappableRingBuffer instances, MappableRingBuffer uniforms) {
	}

	private VolumetricClouds() {
	}

	private static RenderPipeline.Builder pipeline(String name) {
		return RenderPipeline.builder()
				.withLocation(ServidorSurvival.id("pipeline/" + name))
				.withVertexShader(ServidorSurvival.id("core/clouds"))
				.withFragmentShader(ServidorSurvival.id("core/clouds"))
				.withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
				.withBindGroupLayout(BindGroupLayouts.FOG)
				.withBindGroupLayout(UNIFORMS)
				.withVertexBinding(0, VERTEX)
				.withVertexBinding(1, INSTANCE)
				.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
				.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
				.withDepthStencilState(DepthStencilState.DEFAULT);
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			SKY.tick(client);
			DistantHorizonsClouds.setHidden(replacesClouds());
		});

		if (ENABLED) {
			loading = CompletableFuture.supplyAsync(CloudModels::load);
		}

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> CloudCommand.register(dispatcher));
	}

	/** Se as nuvens do céu são as nossas ou as do ImmersiveVFX, e não as do jogo. */
	public static boolean replacesClouds() {
		CloudStatus status = Minecraft.getInstance().options.getCloudStatus();
		return ENABLED ? status == CloudStatus.FANCY : VfxAdapter.active() && status != CloudStatus.OFF;
	}

	private static boolean isShown() {
		return ENABLED && Minecraft.getInstance().options.getCloudStatus() == CloudStatus.FANCY;
	}

	/** Mostra o céu de um clima sem mudar o clima do mundo. Nulo volta ao normal. */
	public static void preview(@Nullable CloudWeather weather) {
		SKY.force(weather);
	}

	public static void skipTransition() {
		SKY.settle(Minecraft.getInstance());
	}

	public static CloudWeather weather() {
		return SKY.strongest();
	}

	/** A média de um valor de cada clima, pelo peso de cada um no céu agora. */
	public static float blend(ToDoubleFunction<CloudWeather> value) {
		return SKY.blend(value);
	}

	/** A cor da parte clara das nuvens, sem a hora do dia. */
	public static Vector3f lightColor() {
		return new Vector3f(SKY.look(1).light());
	}

	/** A cor média das nuvens, a mesma do horizonte com o céu fechado, sem a hora do dia. */
	public static Vector3f middleColor() {
		return new Vector3f(SKY.look(1).middle());
	}

	/** Puxa a cor do céu ou do horizonte para a do clima. Com o céu fechado, vira a cor média das nuvens, para elas sumirem no horizonte. */
	public static int tintSky(int color, Camera camera, float partialTicks) {
		if (!isShown()) {
			return color;
		}

		CloudLook look = SKY.look(partialTicks);
		Vector3f original = CloudLook.color(color);
		float brightness = Math.min(original.get(original.maxComponent()) * SKY_GLOW, 1);
		Vector3f target = new Vector3f(look.sky()).mul(brightness).lerp(CloudLight.of(look, sunAngle(camera, partialTicks)).middle(), look.ceiling());
		original.lerp(target, look.skyTint());
		return ARGB.colorFromFloat(ARGB.alphaFloat(color), original.x, original.y, original.z);
	}

	/** O brilho do nascer e do pôr do sol some atrás do teto de chuva. */
	public static int fadeSunset(int color, float partialTicks) {
		return isShown()
				? ARGB.multiplyAlpha(color, 1 - Math.min(SKY.look(partialTicks).ceiling(), 1)) : color;
	}

	private static float sunAngle(Camera camera, float partialTicks) {
		return camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partialTicks) * Mth.DEG_TO_RAD;
	}

	/** @return falso enquanto as malhas não carregaram, para o jogo desenhar as nuvens originais */
	public static boolean render(int color, float baseY, int range, Vec3 camera, long gameTime, float partialTicks) {
		if (gpu == null) {
			if (loading == null || !loading.isDone()) {
				return false;
			}

			gpu = upload();
			loading = null;

			if (gpu == null) {
				return false;
			}
		} else if (gpu.vertices.isClosed()) {
			return false;
		}

		Minecraft client = Minecraft.getInstance();
		Camera view = client.gameRenderer.mainCamera();
		CloudLook look = SKY.look(partialTicks);
		double time = gameTime + (double) partialTicks;
		int distance = range * 16;
		float drop = Mth.lerp(look.ceiling(), CLEAR_DROP, 1) * Math.max((float) (baseY - camera.y), 0);
		List<CloudField.Cloud> clouds = gpu.field.around(camera, baseY, distance, look, time).stream()
				.filter(cloud -> isVisible(cloud, camera, drop, view.getCullFrustum()))
				.toList();
		clouds = clouds.subList(Math.max(0, clouds.size() - MAX_CLOUDS), clouds.size());

		if (clouds.isEmpty()) {
			return true;
		}

		boolean flash = client.level != null && ((ClientLevelAccessor) client.level).servidorsurvival$skyFlashTime() > 0
				&& !client.options.hideLightningFlash().get();
		writeUniforms(look, CloudLight.of(look, sunAngle(view, partialTicks)), flash, distance, drop,
				(float) Mth.positiveModulo(CloudField.fieldX(camera.x, time), CEILING_WRAP), (float) Mth.positiveModulo(camera.z, CEILING_WRAP));
		writeInstances(clouds, ARGB.alpha(color) > 0 ? 1 : 0);
		draw(client, clouds, look, distance);
		gpu.instances.rotate();
		gpu.uniforms.rotate();
		return true;
	}

	private static @Nullable Gpu upload() {
		try {
			CloudModels models = loading.join();
			return new Gpu(new CloudField(models.models()), models.indexCount(), models.uploadVertices(), models.uploadIndices(),
					new MappableRingBuffer(() -> "Survival cloud instances", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE, MAX_CLOUDS * INSTANCE_SIZE),
					new MappableRingBuffer(() -> "Survival cloud sky", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, UNIFORMS_SIZE));
		} catch (RuntimeException exception) {
			ServidorSurvival.LOGGER.error("As nuvens em volume não carregaram. O jogo vai usar as originais.", exception);
			return null;
		}
	}

	private static boolean isVisible(CloudField.Cloud cloud, Vec3 camera, float drop, Frustum frustum) {
		double x = camera.x + cloud.x();
		double y = camera.y + cloud.y();
		double z = camera.z + cloud.z();
		return frustum.isVisible(new AABB(x - cloud.halfWidth(), y - drop - CEILING_SWELL, z - cloud.halfDepth(), x + cloud.halfWidth(), y + cloud.height(), z + cloud.halfDepth()));
	}

	private static void writeUniforms(CloudLook look, CloudLight light, boolean flash, float range, float drop,
			float fieldX, float fieldZ) {
		float[] weights = light.weights();

		try (GpuBufferSlice.MappedView view = gpu.uniforms.currentBuffer().map(false, true)) {
			Std140Builder.intoBuffer(view.data())
					.putVec4(light.shadow().x, light.shadow().y, light.shadow().z, flash ? 1 : 0)
					.putVec4(light.middle().x, light.middle().y, light.middle().z, look.haze())
					.putVec4(light.light().x, light.light().y, light.light().z, range)
					.putVec4(light.direction().x, light.direction().y, light.direction().z, drop)
					.putVec4(weights[0], weights[1], weights[2], weights[3])
					.putVec4(weights[4], look.tallness(), fieldX, fieldZ);
		}
	}

	private static void writeInstances(List<CloudField.Cloud> clouds, float alpha) {
		try (GpuBufferSlice.MappedView view = gpu.instances.currentBuffer().map(false, true)) {
			ByteBuffer data = view.data();

			for (CloudField.Cloud cloud : clouds) {
				data.putFloat(cloud.x()).putFloat(cloud.y()).putFloat(cloud.z()).putFloat((cloud.turned() ? -1 : 1) * (cloud.model().kind().ordinal() + 1));
				data.putFloat(cloud.halfWidth()).putFloat(cloud.height()).putFloat(cloud.halfDepth()).putFloat(cloud.alpha() * alpha);
			}
		}
	}

	private static void draw(Minecraft client, List<CloudField.Cloud> clouds, CloudLook look, float range) {
		RenderTarget separate = client.levelRenderer.cloudsTarget();
		RenderTarget target = separate != null ? separate : client.gameRenderer.mainRenderTarget();
		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());

		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Survival clouds",
				target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
			start(pass, CORE, transforms);

			// Os miolos opacos vão da frente para trás, para esconder logo o que não aparece. O que é transparente vai ao contrário, para deixar ver o que está atrás.
			for (int i = clouds.size() - 1; i >= 0; i--) {
				if (!isFading(clouds.get(i), range)) {
					draw(pass, clouds.get(i), i, look, 1);
				}
			}

			for (int i = 0; i < clouds.size(); i++) {
				if (isFading(clouds.get(i), range)) {
					draw(pass, clouds.get(i), i, look, -1);
				}
			}

			start(pass, SHELL, transforms);

			for (int i = 0; i < clouds.size(); i++) {
				if (clouds.get(i).model().kind() != CloudModels.Kind.CEILING) {
					draw(pass, clouds.get(i), i, look, 1);
				}
			}
		}
	}

	private static void start(RenderPass pass, RenderPipeline pipeline, GpuBufferSlice transforms) {
		pass.setPipeline(pipeline);
		RenderSystem.bindDefaultUniforms(pass);
		pass.setUniform("DynamicTransforms", transforms);
		pass.setUniform("CloudSky", gpu.uniforms.currentBuffer());
		pass.setVertexBuffer(0, gpu.vertices.slice());
		pass.setIndexBuffer(gpu.indices, IndexType.SHORT);
	}

	/** @param order 1 desenha os triângulos da nuvem de trás para a frente, e -1 ao contrário: num miolo transparente, só a frente dele aparece */
	private static void draw(RenderPass pass, CloudField.Cloud cloud, int instance, CloudLook look, int order) {
		CloudModels.Level level = cloud.model().levels().get(detail(cloud, look));
		float side = cloud.turned() ? -order : order;
		int view = CloudModels.view(cloud.x() * side, cloud.y() * order, cloud.z() * side);
		pass.setVertexBuffer(1, gpu.instances.currentBuffer().slice((long) instance * INSTANCE_SIZE, INSTANCE_SIZE));
		pass.drawIndexed(level.indexCount(), 1, view * gpu.indexCount + level.firstIndex(), level.firstVertex(), 0);
	}

	private static boolean isFading(CloudField.Cloud cloud, float range) {
		float radius = Math.max(cloud.halfWidth(), cloud.halfDepth());
		boolean near = cloud.y() < NEAR_FADE && cloud.y() + cloud.height() > -NEAR_FADE && cloud.distance() - radius < NEAR_FADE;
		return cloud.alpha() < 1 || near || cloud.distance() + radius > range * FAR_FADE;
	}

	/** Com o céu fechado, as nuvens se encobrem e os detalhes somem: as malhas simples entram mais cedo. */
	private static int detail(CloudField.Cloud cloud, CloudLook look) {
		float widths = cloud.distance() / Math.max(cloud.halfWidth(), cloud.halfDepth()) / 2 * (1 + look.ceiling());
		return widths < FULL_DETAIL_DISTANCE && cloud.distance() < MISTY_DISTANCE ? 0 : widths < MEDIUM_DETAIL_DISTANCE ? 1 : 2;
	}
}
