#ifdef GRASS_LIT
#include <immersivevfx:vfx_held_light.glsl>
#include <immersivevfx:vfx_shadow_sky.glsl>

out vec3 grassPosition;
out vec2 grassLevels;
out vec4 grassLit;
out vec4 grassShaded;

/** Entrega a cor da folha sem luz. A luz é calculada por pixel, como no chão. */
vec4 grass_light(vec3 position) {
    ivec2 levels = vfx_held_uv(UV2, position);
    grassPosition = position;
    grassLevels = clamp(vec2(levels) / 240.0, 0.0, 1.0);
    grassLit = sample_lightmap(Sampler2, levels);
    grassShaded = sample_lightmap(Sampler2, vfx_shadow_sky(levels));
    return vec4(Color.rgb, 1.0);
}
#endif
