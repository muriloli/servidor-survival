#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <servidorsurvival:clouds.glsl>

in vec2 PositionXY;
in vec2 PositionZ;
in vec4 Normal;
in vec4 SunLight;
in vec4 SkyLight;
in vec4 CloudPlace;
in vec4 CloudSize;

out vec3 viewPos;
out vec3 modelPos;
out vec3 surfaceNormal;
out float light;
out float thickness;
out float cloudAlpha;
flat out float through;

const float CORE_INSET = 0.030;
const float RELIEF = 0.30;
const float WRAP = 65536.0;
const float SWELL = 46.0;
const float SLOPE_STEP = 9.0;

float puffs(vec3 at) {
    return noise(at * 0.045) * 0.60 + noise(at * 0.11) * 0.28;
}

// Ruído que se repete a cada WRAP blocos. O tamanho precisa ser potência de dois.
float tiled(vec2 at, float size) {
    at /= size;
    vec2 cell = floor(at);
    vec2 f = at - cell;
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float count = WRAP / size;
    vec2 a = mod(cell, count);
    vec2 b = mod(cell + 1.0, count);
    return mix(
        mix(hash(vec3(a, size)), hash(vec3(b.x, a.y, size)), f.x),
        mix(hash(vec3(a.x, b.y, size)), hash(vec3(b, size)), f.x),
        f.y);
}

// Gomos largos e redondos, com vincos macios entre eles.
float billow(float value) {
    value = value * 2.0 - 1.0;
    return sqrt(value * value + 0.02);
}

float swell(vec2 at, float detail) {
    vec2 bent = at + (vec2(tiled(at, 256.0), tiled(at + 9000.0, 256.0)) - 0.5) * 190.0;
    return tiled(bent, 256.0) * 0.45 + billow(tiled(bent + 5000.0, 128.0)) * 0.40 + billow(tiled(bent, 64.0)) * 0.15 * detail;
}

// O teto de chuva é uma superfície só: o relevo e a luz saem da posição no céu, então não há emenda entre as placas.
void shapeCeiling(float side) {
    vec2 at = viewPos.xz + LastSunWeightAndField.zw;
    float detail = 1.0 - smoothstep(500.0, 1100.0, length(viewPos.xz));
    float amount = SWELL * LastSunWeightAndField.y;
    float here = swell(at, detail);
    vec2 slope = (vec2(swell(at + vec2(SLOPE_STEP, 0.0), detail), swell(at + vec2(0.0, SLOPE_STEP), detail)) - here) * amount / SLOPE_STEP;

    viewPos.y += side * here * amount;
    surfaceNormal = normalize(vec3(-slope.x, side, -slope.y));
    float lit = dot(surfaceNormal.xz, vec2(SunDirectionAndDrop.x, 0.6)) * 0.55;
    float patches = tiled(at, 1024.0) * 0.6 + tiled(at, 512.0) * 0.4 - 0.5;
    light = side < 0.0 ? mix(0.70, 0.16, smoothstep(0.15, 0.75, here)) + lit + patches * 0.45 : 0.65 + here * 0.35 + lit;
}

void main() {
    // O sinal diz se a nuvem está girada. O valor é o tipo: 1 comum, 2 teto de chuva e 3 nuvem baixa de chuva.
    float kind = abs(CloudPlace.w);
    vec3 turn = vec3(sign(CloudPlace.w), 1.0, sign(CloudPlace.w));
    vec3 local = vec3(PositionXY, PositionZ.x) * CloudSize.xyz;
    vec3 normal = normalize(Normal.xyz);
    thickness = SkyLight.z;
    modelPos = local * turn;
    cloudAlpha = CloudSize.w;

    if (kind == 2.0) {
        viewPos = modelPos + CloudPlace.xyz;
        shapeCeiling(clamp(normal.y * 3.0, -1.0, 1.0));
    } else {
        // Girada em 180 graus, a nuvem recebe do oeste a luz calculada para o leste.
        vec4 weights = CloudPlace.w > 0.0 ? SunWeights : vec4(LastSunWeightAndField.x, SunWeights.wzy);
        float last = CloudPlace.w > 0.0 ? LastSunWeightAndField.x : SunWeights.x;
        light = dot(weights, SunLight) + last * SkyLight.x;

        // O lado do relevo virado para o sol clareia e o outro escurece.
        light += (puffs(modelPos) - puffs(modelPos + SunDirectionAndDrop.xyz * 7.0)) * RELIEF;

#ifdef CORE
        local -= normal * CloudSize.x * CORE_INSET * (0.25 + thickness);
#endif

        viewPos = local * turn + CloudPlace.xyz;
        surfaceNormal = normal * turn;
    }

    through = kind == 1.0 ? 1.0 : 0.0;

    // O céu desce ao longe, para encostar no horizonte.
    float far = length(viewPos.xz) / LightAndRange.a;
    viewPos.y -= SunDirectionAndDrop.w * far * far;
    gl_Position = ProjMat * ModelViewMat * vec4(viewPos, 1.0);
}
