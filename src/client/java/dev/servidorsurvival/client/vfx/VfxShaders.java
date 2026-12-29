package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.shaders.ShaderType;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Reescreve os shaders do ImmersiveVFX, feitos para a 26.3, na forma que a 26.2 compila. */
public final class VfxShaders {
	private static final Pattern INCLUDE = Pattern.compile("(?m)^[ \\t]*#include[ \\t]*[<\"]([^>\"]+)[>\"].*$");
	private static final Pattern VERSION = Pattern.compile("(?m)^[ \\t]*#version.*$");
	private static final String HEADER = "#version 330\n#extension GL_ARB_separate_shader_objects : enable\n";
	private static final String TEXTURE_SAMPLING = "minecraft:texture_sampling.glsl";
	/** Só o mapa de sombras recebe estes dados separados. No resto, eles já chegam pelo terreno da 26.2. */
	private static final Map<String, String> SHADOW_MAP_BLOCKS = Map.of(
			"minecraft:terrainglobals.glsl", "layout(std140) uniform TerrainUniform { mat4 ModelViewMat; ivec2 TextureSize; };",
			"minecraft:chunksection.glsl", "layout(std140) uniform ChunkSection { ivec3 ChunkPosition; float ChunkVisibility; };");
	private static final Set<String> MISSING = Set.of("minecraft:terrainglobals.glsl", "minecraft:oit.glsl");

	private VfxShaders() {
	}

	/** Os nossos que aproveitam a luz do ImmersiveVFX também passam pela tradução. */
	public static boolean isForNewerGame(Identifier id, String source) {
		return id.getNamespace().equals("immersivevfx") || GrassLight.isGrass(id) || source.contains("#include <immersivevfx:");
	}

	public static String translate(Identifier id, String source, ShaderType type) {
		boolean shadowMap = id.getPath().contains("shadow_caster");
		String complete = GrassLight.isGrass(id) ? GrassLight.rewrite(source, type) : source;
		String translated = VERSION.matcher(join(complete, shadowMap)).replaceAll("");

		// O Sodium da 26.2 guarda a posição da câmera separada, e a da 26.3 já vem descontada.
		if (id.getPath().endsWith("vfx_sodium_terrain")) {
			translated = translated.replace("_vert_position + translation;", "_vert_position + translation - u_CameraOffset;");
		}

		return HEADER + translated.replace("gl_VertexIndex", "gl_VertexID").replace("gl_InstanceIndex", "gl_InstanceID");
	}

	private static String join(String source, boolean shadowMap) {
		return INCLUDE.matcher(source).replaceAll(match -> {
			String name = match.group(1);
			String guard = "VFX_" + name.replaceAll("\\W", "_").toUpperCase(Locale.ROOT);
			return Matcher.quoteReplacement("#ifndef " + guard + "\n#define " + guard + "\n" + included(name, shadowMap) + "\n#endif\n");
		});
	}

	private static String included(String name, boolean shadowMap) {
		if (name.equals(TEXTURE_SAMPLING)) {
			return textureSampling();
		}

		if (shadowMap && SHADOW_MAP_BLOCKS.containsKey(name)) {
			return SHADOW_MAP_BLOCKS.get(name);
		}

		if (MISSING.contains(name)) {
			return "";
		}

		String source = join(read(Identifier.parse(name).withPrefix("shaders/include/")), shadowMap);

		return switch (name) {
			case "immersivevfx:vfx_shadow.glsl" -> clearWater(source);
			case "immersivevfx:vfx_fog.glsl" -> shortHaze(source);
			default -> source;
		};
	}

	/** Deixa ver o fundo de cima da superfície. No original a água rasa já nasce 60% opaca. */
	private static String clearWater(String source) {
		return source.replace("0.98 * (0.6 + 0.4 * waterFog)", "0.98 * (0.28 + 0.72 * waterFog)").replace("length(floorPos)) * 0.075)", "length(floorPos)) * 0.05)");
	}

	/** A névoa do ar foi medida para o terreno próximo. Sem limite, ela cobre por inteiro o do Distant Horizons. */
	private static String shortHaze(String source) {
		return source.replace("dist * VFX_FOG_PARAMS.w", "min(dist, renderDistance) * VFX_FOG_PARAMS.w");
	}

	/** Na 26.2 estas funções moram dentro do shader do terreno. */
	private static String textureSampling() {
		String terrain = read(Identifier.withDefaultNamespace("shaders/core/terrain.fsh"));
		return terrain.substring(terrain.indexOf("vec4 sampleNearest("), terrain.indexOf("void main("));
	}

	private static String read(Identifier id) {
		try (InputStream in = Minecraft.getInstance().getResourceManager().open(id)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("Falta o shader " + id, e);
		}
	}
}
