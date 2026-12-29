package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.ShaderType;
import com.shinyflvres.immersivevfx.client.VfxColoredLight;
import com.shinyflvres.immersivevfx.client.VfxShadows;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.Identifier;

/** Dá à grama do Grassier Grass a mesma luz e a mesma sombra que o ImmersiveVFX põe no chão. */
public final class GrassLight {
	private static final String LIT = "GRASS_LIT";
	private static final Map<RenderPipeline, RenderPipeline> PIPELINES = new WeakHashMap<>();

	private GrassLight() {
	}

	public static boolean isGrass(Identifier shader) {
		return shader.getNamespace().equals("grassiergrass") && shader.getPath().startsWith("core/grass_");
	}

	public static RenderPipeline light(RenderPipeline pipeline) {
		return VfxShadows.get().swapped() ? PIPELINES.computeIfAbsent(pipeline, GrassLight::copy) : pipeline;
	}

	private static RenderPipeline copy(RenderPipeline pipeline) {
		return VfxBridge.toBuilder(null, pipeline)
				.withLocation(pipeline.getLocation().withSuffix("_lit"))
				.withBindGroupLayout(VfxShadows.SHADOW_LAYOUT)
				.withBindGroupLayout(VfxColoredLight.LAYOUT)
				.withShaderDefine(LIT)
				.build();
	}

	static String rewrite(String source, ShaderType type) {
		boolean vertex = type == ShaderType.VERTEX;
		String include = vertex ? "grass_vertex" : "grass_fragment";
		// O Polytone muda a conta da luz desta linha. A nossa entra depois dela, sem depender de como ficou.
		String changed = vertex
				? source.replaceFirst("vertexColor = [^;]*Sampler2[^;]*;", "$0\n#ifdef " + LIT + "\nvertexColor = grass_light(pos);\n#endif")
				: source.replaceFirst("apply_fog\\(\\s*color,", "apply_fog(grass_shade(color),");
		return changed.replaceFirst("(?m)^void main\\(", "#include <servidorsurvival:" + include + ".glsl>\nvoid main(");
	}
}
