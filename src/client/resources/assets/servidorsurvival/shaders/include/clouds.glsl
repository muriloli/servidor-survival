layout(std140) uniform CloudSky {
    vec4 ShadowAndFlash;
    vec4 MiddleAndHaze;
    vec4 LightAndRange;
    vec4 SunDirectionAndDrop;
    vec4 SunWeights;
    vec4 LastSunWeightAndField;
};

float hash(vec3 cell) {
    cell = fract(cell * 0.1031);
    cell += dot(cell, cell.zyx + 31.32);
    return fract((cell.x + cell.y) * cell.z);
}

float noise(vec3 at) {
    vec3 cell = floor(at);
    vec3 f = at - cell;
    f = f * f * (3.0 - 2.0 * f);
    vec4 x = mix(
        vec4(hash(cell), hash(cell + vec3(0, 1, 0)), hash(cell + vec3(0, 0, 1)), hash(cell + vec3(0, 1, 1))),
        vec4(hash(cell + vec3(1, 0, 0)), hash(cell + vec3(1, 1, 0)), hash(cell + vec3(1, 0, 1)), hash(cell + vec3(1, 1, 1))),
        f.x);
    vec2 y = mix(x.xz, x.yw, f.y);
    return mix(y.x, y.y, f.z);
}
