#version 330

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};

uniform sampler2D DistantDepth;
uniform sampler2D SceneDepth;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DistantDepth, pixel, 0).r;

    if (depth <= 0.0 || texelFetch(SceneDepth, pixel, 0).r > 0.0) {
        discard;
    }

    vec4 point = ModelViewMat * vec4(texCoord * 2.0 - 1.0, depth, 1.0);
    // O Distant Horizons enxerga mais longe do que o jogo. O que passa do limite continua contando como terreno, e não como céu.
    gl_FragDepth = max(point.z / point.w, 1.0e-6);
    fragColor = vec4(0.0);
}
