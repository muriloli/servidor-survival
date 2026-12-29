#version 330

#include <minecraft:dynamictransforms.glsl>
#include <immersivevfx:vfx_shadow.glsl>

const int STEPS = 20;
const float REACH = 160.0;

uniform sampler2D DistantColor;
uniform sampler2D DistantDepth;
uniform sampler2D GameLight;

in vec2 texCoord;

out vec4 fragColor;

vec3 place(ivec2 pixel, float depth) {
    vec4 point = ModelViewMat * vec4((vec2(pixel) + 0.5) / vec2(textureSize(DistantDepth, 0)) * 2.0 - 1.0, depth, 1.0);
    return point.xyz / point.w;
}

/** A diferença até o vizinho mais perto. Nas quinas, o outro lado já é de outro bloco. */
vec3 along(ivec2 pixel, ivec2 offset, vec3 position) {
    float next = texelFetch(DistantDepth, pixel + offset, 0).r;
    float last = texelFetch(DistantDepth, pixel - offset, 0).r;
    vec3 forward = next > 0.0 ? place(pixel + offset, next) - position : vec3(1.0e6);
    vec3 backward = last > 0.0 ? position - place(pixel - offset, last) : vec3(1.0e6);
    return dot(forward, forward) < dot(backward, backward) ? forward : backward;
}

vec3 faceOf(ivec2 pixel, vec3 position) {
    vec3 normal = cross(along(pixel, ivec2(1, 0), position), along(pixel, ivec2(0, 1), position));
    vec3 size = abs(normal);

    if (size.y >= max(size.x, size.z)) {
        return vec3(0.0, position.y > 0.0 ? -1.0 : 1.0, 0.0);
    }

    return size.x > size.z ? vec3(-sign(position.x), 0.0, 0.0) : vec3(0.0, 0.0, -sign(position.z));
}

/** O mapa de sombras do mod só tem o terreno próximo. No distante, o caminho até o sol é procurado na própria tela. */
float hidden(vec3 position, vec3 normal) {
    vec3 start = position + normal * (0.5 + length(position) * 0.004);
    float travelled = 0.0;
    float stride = 1.0;

    for (int i = 0; i < STEPS && travelled < REACH; i++) {
        travelled += stride;
        vec3 probe = start + ShadowLight.xyz * travelled;
        vec4 screen = TextureMat * vec4(probe, 1.0);
        vec2 uv = screen.xy / screen.w * 0.5 + 0.5;

        if (screen.w <= 0.0 || any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
            return 0.0;
        }

        ivec2 pixel = ivec2(uv * vec2(textureSize(DistantDepth, 0)));
        float depth = texelFetch(DistantDepth, pixel, 0).r;

        if (depth > 0.0) {
            float gap = length(probe) - length(place(pixel, depth));

            if (gap > 0.3 + travelled * 0.02 && gap < 4.0 + stride * 3.0) {
                return 1.0 - smoothstep(0.6, 1.0, travelled / REACH);
            }
        }

        stride *= 1.22;
    }

    return 0.0;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 source = texelFetch(DistantColor, pixel, 0);
    float depth = texelFetch(DistantDepth, pixel, 0).r;
    fragColor = source;

    if (depth <= 0.0) {
        return;
    }

    vec3 position = place(pixel, depth);
    vec3 normal = faceOf(pixel, position);
    vec3 base = source.rgb / max(texelFetch(GameLight, ivec2(0, 15), 0).rgb, vec3(0.02));
    float shade = vfx_shadow_amount(position, position, normal, false);

    if (dot(normal, ShadowLight.xyz) > 0.0) {
        shade = max(shade, ShadowLight.w * hidden(position, normal));
        vfxCastShade = max(vfxCastShade, shade);
    }

    vec3 lit = vfx_enhanced_color(min(base, vec3(1.0)) * vfx_vanilla_unshade(normal), vec2(0.0, 1.0), normal, shade);
    // Mais claro do que a luz do céu permite só pode ser tocha ou lava.
    float glow = smoothstep(1.05, 1.8, max(base.r, max(base.g, base.b)));
    fragColor.rgb = mix(lit, source.rgb, glow);
}
