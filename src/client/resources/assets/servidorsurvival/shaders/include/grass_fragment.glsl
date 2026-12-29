#ifdef GRASS_LIT
#include <immersivevfx:vfx_shadow.glsl>
#include <immersivevfx:vfx_colored_light.glsl>

in vec3 grassPosition;
in vec2 grassLevels;
in vec4 grassLit;
in vec4 grassShaded;

/** A folha usa a luz de quem olha para cima, como o topo do bloco. Pela face dela, a grama destoaria do chão. */
vec4 grass_shade(vec4 color) {
    vec3 up = vec3(0.0, 1.0, 0.0);
    float shade = vfx_shadow_amount(grassPosition, grassPosition, up, false);
    vec3 lit;

    if (ShadowSun.w > 0.5) {
        vfx_water_shadow(grassPosition, false);
        lit = vfx_enhanced_color(color.rgb, grassLevels, up, shade);
    } else {
        lit = color.rgb * vfx_shadow_light(grassLit, grassShaded, shade, 0.0).rgb;
    }

    return vec4(vfx_colored_light(lit, grassPosition, up), color.a);
}
#else
vec4 grass_shade(vec4 color) {
    return color;
}
#endif
