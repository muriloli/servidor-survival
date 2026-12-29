#version 330

#moj_import <minecraft:fog.glsl>
#moj_import <servidorsurvival:clouds.glsl>

in vec3 viewPos;
in vec3 modelPos;
in vec3 surfaceNormal;
in float light;
in float thickness;
in float cloudAlpha;
flat in float through;

out vec4 fragColor;

const float MIDDLE_AT = 0.38;
const vec3 FLASH_COLOR = vec3(0.82, 0.86, 1.0);
const float SOFT_START = 0.08;
const float SOFT_END = 0.60;
const float SOFT_NOISE = 0.35;

float softEdge(float facing, float dist) {
    float amount = SOFT_NOISE * (1.0 - smoothstep(600.0, 1000.0, dist));

    if (facing > SOFT_END + amount) {
        return 1.0;
    }

    if (amount == 0.0) {
        return smoothstep(SOFT_START, SOFT_END, facing);
    }

    float puffs = noise(modelPos * 0.045) * 0.60 + noise(modelPos * 0.11) * 0.28 + noise(modelPos * 0.27) * 0.12;
    return smoothstep(SOFT_START, SOFT_END, facing + (puffs * 2.0 - 1.0) * amount);
}

void main() {
    float dist = length(viewPos);
    vec3 view = viewPos / dist;
    float facing = dot(normalize(surfaceNormal), -view);
    float range = min(LightAndRange.a, FogCloudsEnd);
    float alpha = cloudAlpha * (1.0 - smoothstep(0.82, 1.0, dist / range)) * smoothstep(8.0, 50.0, dist);

    // O miolo nunca descarta pontos: assim a placa de vídeo pula de graça o que está escondido atrás dele.
#ifndef CORE
    alpha *= softEdge(facing, dist);

    if (alpha < 0.004) {
        discard;
    }
#endif

    float level = clamp(light, 0.0, 1.0);
    vec3 color = level < MIDDLE_AT
        ? mix(ShadowAndFlash.rgb, MiddleAndHaze.rgb, level / MIDDLE_AT)
        : mix(MiddleAndHaze.rgb, LightAndRange.rgb, (level - MIDDLE_AT) / (1.0 - MIDDLE_AT));

    // Contra o sol, a luz atravessa as bordas finas, mas não na chuva.
    float against = pow(max(dot(view, SunDirectionAndDrop.xyz), 0.0), 3.0);
    float edge = 1.0 - clamp(facing, 0.0, 1.0);
    color = mix(color, LightAndRange.rgb, against * through * (edge * edge * 0.7 + (1.0 - thickness) * 0.5));
    color = mix(color, FLASH_COLOR, ShadowAndFlash.a * (0.25 + 0.4 * level));

    float haze = smoothstep(0.20, 1.0, dist / range) * MiddleAndHaze.a;

    // Ao longe, a base das nuvens se desfaz na névoa do horizonte.
    haze = max(haze, smoothstep(0.30, 0.48, dist / range) * (1.0 - smoothstep(-0.02, 0.09, view.y)));
    fragColor = vec4(mix(color, FogColor.rgb, haze), alpha);
}
