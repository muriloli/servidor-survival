package com.khaojee05.kjgrass;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.opengl.GlBuffer;
import com.mojang.blaze3d.opengl.GlTexture;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Shader-pack mode: the wind and the trample of the grass and the plants on the GPU (round 30). The pack draws the grass with ITS OWN program, so our vertex shader cannot bend
 * it; the CPU copy of the wind (PackWind) could not keep up (every column needs one job of 4 to 6 ms several times a second, so the grass moved at 10 to 20 frames a second).
 * What 1.21.1 does (GrassCompute / PlantCompute) is done here too: a vertex shader with transform feedback reads the rest pose of a column and writes the moved vertices straight
 * into the vertex buffer that the pack then draws. 26.3 has no compute and no transform feedback in its own API, but the OpenGL backend gives out the ids of its objects
 * ({@code GlBuffer.handle()}, {@code GlTexture.glId()}), so this runs raw OpenGL calls OUTSIDE a render pass, with every piece of state it touches put back as it was found (the
 * program, the vertex array, the array buffer, the texture unit and sampler it uses, the rasterizer discard switch), so the game's own state tracking stays true.
 * <p>
 * Everything is guarded: when the programs do not compile or link, when a buffer is not an OpenGL buffer, or when OpenGL reports errors, the GPU wind switches itself off
 * ({@link #failed}) and the columns are rebuilt for the CPU wind of PackWind, which is still there. {@code /kjgrass gpuwind true|false} switches it.
 */
final class PackGpu {
    /** the wish of the player (/kjgrass gpuwind, not saved) */
    static volatile boolean wanted = true;
    /** set when something went wrong (a shader did not build, OpenGL errors): the GPU wind stays off until /kjgrass gpuwind true */
    static volatile boolean failed = false;
    /** why it is not working, or "ok" (shown by /kjgrass status) */
    static volatile String state = "not tried yet";
    static volatile int glErrors = 0;
    static volatile long passes = 0L;

    private static boolean tried = false;
    private static volatile boolean ready = false;
    private static Prog grass;
    private static Prog plant;
    private static int sampler = 0;
    /** the texture unit the trail map is bound to while we run (a high one, the game and the pack use the low ones); everything on it is put back */
    private static final int UNIT = 15;
    private static final int CLAMP_TO_EDGE = 0x812F;

    private PackGpu() {
    }

    /** true when the GPU wind is built and switched on (any thread) */
    static boolean active() {
        return wanted && ready && !failed;
    }

    // ------------------------------------------------------------------------------------------------ the shaders

    private static final String GRASS_VERTEX = """
#version 150
#define KJ_PACK 1

in vec3 Position;
in vec4 Col;          // rgb = colour, a = the seed of the tuft
in vec2 FH;           // UV0 of the rest vertex: (f + 2 x edge + 4 x region, blade height + 4 x rank)
in uint LightIn;

uniform vec3 ChunkOrigin;
uniform vec3 ChunkRel;
uniform vec4 WindParams;    // x = time (s), y = wind strength, z = trample on/off, w = wind speed
uniform vec4 StyleParams;   // y = rest lean, zw = horizontal look direction (length = cos pitch)
uniform vec4 FadeParams;    // x,y,z,w = distances where the dropped tufts of each level are gone
uniform vec4 LodParams;     // x = rank-0 tufts gone / imposter, y,z = far-edge fade, w = where the wind detail fades (52)
uniform vec4 WfWind;          // Windfall link: xy = wind direction, z = on / off
uniform vec4 WfWave0;         // Windfall gusts (3 waves, 2 vec4 each): origin xz, direction xz
uniform vec4 WfWave1;         //   front position, half width, centre across, strength
uniform vec4 WfWave2;
uniform vec4 WfWave3;
uniform vec4 WfWave4;
uniform vec4 WfWave5;
uniform vec2 AtlasUV;
uniform vec4 TuftAtlas;     // where the tuft sprite sits in the block atlas: minU, minV, width, height
uniform sampler2D Trail;

out vec3 oPos;
flat out uint oCol;
out vec2 oUV;
flat out uint oLight;
flat out uint oNormal;
#ifdef KJ_IRIS
flat out uint oEntity;     // mc_Entity of the terrain format of Iris (-1, 0)
out vec2 oMid;             // mc_midTexCoord
flat out uint oTan;        // at_tangent
flat out uint oMidBlock;   // at_midBlock
#endif

@@TUFT@@

@@IMPACT@@

void main() {
                float F = FH.x;
                float BladeH = FH.y;
    // F = f + 2 * (0 / 1 = left / right edge of the sheet) + 4 * tuft texture region (0 = untextured)
    float tuftRegion = floor(F * 0.25);
    float tuftRem = F - tuftRegion * 4.0;
    float tuftEdge = floor(tuftRem * 0.5);
    float f = tuftRem - tuftEdge * 2.0;
    float rankQ = floor(BladeH * 0.25);          // keep rank (0..15) is packed above the blade height
    float H = BladeH - rankQ * 4.0;
    float rank = (rankQ + 0.5) * (1.0 / 16.0);
    float seed = Col.a;
    vec3 p = Position;
    // light word: low byte of each short = light, bits 8..14 = tuft centre inside the chunk
    vec2 centre = vec2(float((LightIn >> 8u) & 127u), float((LightIn >> 24u) & 127u)) * (17.0 / 127.0) - 0.5;
    vec2 absXZ = ChunkOrigin.xz + centre;
    float t = WindParams.x * WindParams.w * 0.28;
    float u = f * H;
    float rootY = p.y - u;

@@FADE@@

    float lie = 0.0;
    vec2 pushDir = vec2(0.0);
    float cutH = 2.0;                                           // cut height of the blades here (blocks; 2 = not cut)
    if (WindParams.z > 0.5) {
        vec2 rel = ChunkRel.xz + centre;
        float rl = length(rel);
        float win = 1.0 - smoothstep(22.0, 28.0, rl);
        float cwin = 1.0 - smoothstep(50.0, 58.0, rl);   // the cut is read much further than the trample (round 15e: the map is 128 blocks wide)
        if (cwin > 0.0) {
            vec4 tr = textureLod(Trail, fract(absXZ / 128.0), 0.0);
            // (round 24) the map holds how far a footprint is on its way back (1 = just stepped on, 0 = up again) and the shader reads it as a STAGE drawn in advance:
            // pressed flat onto the ground, kept there, then lifted back to the pose of the wind. Every tuft has a stage of its own at which it lies fully flat (0.32 .. 0.78), so
            // the middle of a footprint lies flat for long, the rim is only pushed over, and the tufts get up one after the other, not all at once.
            vec3 hq = fract(vec3(absXZ.xyx) * 0.1031);
            hq += dot(hq, hq.yzx + 33.33);
            float thr = 0.32 + 0.46 * fract((hq.x + hq.y) * hq.z);
            lie = smoothstep(0.05, thr, tr.r) * win;
            vec2 d = tr.gb * 2.0 - 1.0;
            float dl = length(d);
            pushDir = dl > 0.001 ? d / dl : vec2(0.0);
            cutH = mix(2.0, tr.a * 2.0, cwin);               // (the alpha of the map: the cut height / 2)
        }
// @@IMPACT_USE@@
    }
        // ---------------- cut (a sword swung over the grass, see TrailField.swordCut): the tuft is made SHORT (cutH blocks): a whole, smaller plant
        // with the tips of its leaves (1.1.0: it used to be sliced off flat, which was not pretty). The position is squashed (u), the texture row (fTex) and the bend still follow the whole sheet, and
        // the sheet gets a little narrower, so the short plant keeps its proportions. Textured tufts and the untextured blades (regions 0..192); the imposters (far) and the ground cover
        // (clover, ferns, carpet, lawn blades: regions 193 and up, low anyway) are left alone.
        float fTex = f;
        if (cutH < 1.995 && tuftRegion < 192.5 && rankQ < 16.0) {
            float ck = clamp(cutH / max(H, 0.02), 0.0, 1.0);
            u *= ck;
            p.xz = centre + (p.xz - centre) * mix(1.0, ck, 0.55);
        }


@@WIND@@

    vec3 c = Col.rgb * sheenMul;
    uint cr = uint(clamp(c.r, 0.0, 1.0) * 255.0 + 0.5);
    uint cg = uint(clamp(c.g, 0.0, 1.0) * 255.0 + 0.5);
    uint cb = uint(clamp(c.b, 0.0, 1.0) * 255.0 + 0.5);

    oPos = p;
    oCol = cr | (cg << 8) | (cb << 16) | (255u << 24);
    oUV = tuftRegion > 0.5 ? tuftUV(tuftRegion, tuftEdge, fTex, TuftAtlas) : AtlasUV;
    oLight = LightIn & 0x00FF00FFu;     // the pack must see plain light values
    // (round 13) in the rain the tuft's normal leans away from straight up, in a direction of its own (the tuft seed): to a shader pack a wet,
    // flat, upward-facing surface is a puddle, and every tuft was a perfectly flat 'ground', so the rain pooled in a shiny layer ON TOP of the grass.
    // A leaning normal (up to ~41 degrees at full wetness, StyleParams.x) keeps most packs' puddle / ripple / mirror effects off the blades and leaves a
    // light wet look. Dry weather: exactly (0, 1, 0) as before.
    float wetT = clamp(StyleParams.x, 0.0, 1.0);
    float nTa = 0.7853982;   // (round 15g: ONE direction for every tuft and plant. A direction of each tuft's own made the light fall differently on every tuft in the rain: "the grass has different angles to the light")
    float nSn = 0.75 * wetT;
    // (1.1.0) the carpet (regions 229..258) is ONE flat sheet a block: a normal of its own per block made every block a different brightness in the rain (squares of light and
    // shadow with straight edges). All carpet sheets get the SAME lean in the SAME direction (smaller: the ground stays a ground), so neighbours always shade alike.
    if (tuftRegion > 228.5 && tuftRegion < 258.5) {
        nTa = 0.7853982;
        nSn = 0.40 * wetT;
    }
    int nXi = int(cos(nTa) * nSn * 127.0);
    int nZi = int(sin(nTa) * nSn * 127.0);
    int nYi = int(sqrt(1.0 - nSn * nSn) * 127.0);
    oNormal = uint(nXi & 255) | (uint(nYi & 255) << 8) | (uint(nZi & 255) << 16);
    #ifdef KJ_IRIS
                oEntity = 0x0000FFFFu;
                oMid = oUV;
                oTan = 0x7F00007Fu;
                oMidBlock = 0u;
#endif
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
}""";

    private static final String PLANT_VERTEX = """
#version 150
#define KJ_PACK 1

in vec3 Position;
in vec4 Col;
in vec2 UVIn;
in uint LightIn;
in float F;
in float PH;
in float Seed;
in float Amp;
in vec2 MidIn;   // mc_midTexCoord (the mean of the UV of the quad: made by the mesh upload)

uniform vec3 ChunkOrigin;
uniform vec3 ChunkRel;
uniform vec4 WindParams;    // x = time (s), y = wind strength, z = trample on / off, w = wind speed
uniform vec4 StyleParams;   // y = rest lean (always 0 for plants)
uniform vec4 LodParams;     // w = where the wind detail fades (52)
uniform vec4 PlantParams;   // x = 1: put the plant in its rest pose (no wind)
uniform sampler2D Trail;    // the trail the player leaves (same texture as the grass): plants are pushed aside too
uniform vec4 WfWind;          // Windfall link: xy = wind direction, z = on / off
uniform vec4 WfWave0;
uniform vec4 WfWave1;
uniform vec4 WfWave2;
uniform vec4 WfWave3;
uniform vec4 WfWave4;
uniform vec4 WfWave5;

out vec3 oPos;
flat out uint oCol;
out vec2 oUV;
flat out uint oLight;
flat out uint oNormal;
#ifdef KJ_IRIS
flat out uint oEntity;     // mc_Entity of the terrain format of Iris (-1, 0)
out vec2 oMid;             // mc_midTexCoord
flat out uint oTan;        // at_tangent
flat out uint oMidBlock;   // at_midBlock
#endif

@@IMPACT@@

void main() {
    float f = F;
    float H = PH;
    float seed = Seed;
    float tuftRegion = 0.0;   // (the wind code asks for the region of a tuft atlas sprite: a plant has none)
    vec3 p0 = Position;
    vec3 p = p0;
    // light word: low byte of each short = light, bits 8..14 = plant centre inside the chunk
    vec2 centre = vec2(float((LightIn >> 8u) & 127u), float((LightIn >> 24u) & 127u)) * (17.0 / 127.0) - 0.5;
    vec2 absXZ = ChunkOrigin.xz + centre;
    float t = WindParams.x * WindParams.w * 0.28;
    float u = f * H;
    float rootY = p.y - u;
    float lie = 0.0;
    vec2 pushDir = vec2(0.0);
    if (WindParams.z > 0.5) {
        // the player (and mobs) push the plants aside like the grass: the same trail, looked up at the centre of the plant. The stiffness below scales the push,
        // so a flower is bent about two thirds as far as a tuft and a mushroom hardly at all.
        vec2 rel = ChunkRel.xz + centre;
        float win = 1.0 - smoothstep(22.0, 28.0, length(rel));
        if (win > 0.0) {
            vec4 tr = textureLod(Trail, fract(absXZ / 128.0), 0.0);
            // (round 24) the map holds how far a footprint is on its way back (1 = just stepped on, 0 = up again) and the shader reads it as a STAGE drawn in advance:
            // pressed flat onto the ground, kept there, then lifted back to the pose of the wind. Every tuft has a stage of its own at which it lies fully flat (0.32 .. 0.78), so
            // the middle of a footprint lies flat for long, the rim is only pushed over, and the tufts get up one after the other, not all at once.
            vec3 hq = fract(vec3(absXZ.xyx) * 0.1031);
            hq += dot(hq, hq.yzx + 33.33);
            float thr = 0.32 + 0.46 * fract((hq.x + hq.y) * hq.z);
            lie = smoothstep(0.05, thr, tr.r) * win;
            vec2 d = tr.gb * 2.0 - 1.0;
            float dl = length(d);
            pushDir = dl > 0.001 ? d / dl : vec2(0.0);
        }
// @@IMPACT_USE@@
    }

@@WIND@@

    // the stiffness of the plant: a fraction of the grass bend (the same for every vertex of a plant, so nothing tears)
    float k = PlantParams.x > 0.5 ? 0.0 : Amp;
    p = p0 + (p - p0) * k;
    vec3 c = Col.rgb * mix(vec3(1.0), sheenMul, k);
    uint cr = uint(clamp(c.r, 0.0, 1.0) * 255.0 + 0.5);
    uint cg = uint(clamp(c.g, 0.0, 1.0) * 255.0 + 0.5);
    uint cb = uint(clamp(c.b, 0.0, 1.0) * 255.0 + 0.5);

    oPos = p;
    oCol = cr | (cg << 8) | (cb << 16) | (255u << 24);
    oUV = UVIn;
    oLight = LightIn & 0x00FF00FFu;     // the pack must see plain light values
    // (round 13) in the rain the tuft's normal leans away from straight up, in a direction of its own (the tuft seed): to a shader pack a wet,
    // flat, upward-facing surface is a puddle, and every tuft was a perfectly flat 'ground', so the rain pooled in a shiny layer ON TOP of the grass.
    // A leaning normal (up to ~41 degrees at full wetness, StyleParams.x) keeps most packs' puddle / ripple / mirror effects off the blades and leaves a
    // light wet look. Dry weather: exactly (0, 1, 0) as before.
    float wetT = clamp(StyleParams.x, 0.0, 1.0);
    float nTa = 0.7853982;   // (round 15g: ONE direction for every tuft and plant. A direction of each tuft's own made the light fall differently on every tuft in the rain: "the grass has different angles to the light")
    float nSn = 0.75 * wetT;
    int nXi = int(cos(nTa) * nSn * 127.0);
    int nZi = int(sin(nTa) * nSn * 127.0);
    int nYi = int(sqrt(1.0 - nSn * nSn) * 127.0);
    oNormal = uint(nXi & 255) | (uint(nYi & 255) << 8) | (uint(nZi & 255) << 16);
    #ifdef KJ_IRIS
                oEntity = 0x0000FFFFu;
                oMid = MidIn;
                oTan = 0x7F00007Fu;
                oMidBlock = 0u;
#endif
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
}""";

    private static final String FRAGMENT = """
#version 150
out vec4 fragColor;
void main() {
    fragColor = vec4(0.0);
}""";

    /** a plant bends straight with the wind: the one line of the grass wind that bends a tuft across its flat sheet only is left out */
    private static final String SHEET_LINE = "W = pnr * dot(W, pnr) + pax * (dot(W, pax) * 0.35);";

    private static String grassSource() {
        String s = GRASS_VERTEX.replace("@@WIND@@", WindCode.GLSL).replace("// @@CURL@@", WindCode.CURL).replace("@@FADE@@", WindCode.FADE)
                .replace("@@TUFT@@", TuftData.gpuGlsl()).replace("@@IMPACT@@", ImpactCode.GLSL).replace("// @@IMPACT_USE@@", ImpactCode.USE);
        return KjGpu.PACK_IRIS_LAYOUT ? s.replace("#define KJ_PACK 1", "#define KJ_PACK 1\n#define KJ_IRIS 1") : s;
    }

    private static String plantSource() {
        String s = PLANT_VERTEX.replace("@@IMPACT@@", ImpactCode.GLSL).replace("// @@IMPACT_USE@@", ImpactCode.USE)
                .replace("@@WIND@@", WindCode.GLSL.replace(SHEET_LINE, "// (a plant bends straight with the wind: no flat sheet)"));
        return KjGpu.PACK_IRIS_LAYOUT ? s.replace("#define KJ_PACK 1", "#define KJ_PACK 1\n#define KJ_IRIS 1") : s;
    }

    /** a linked program with the places of its uniforms (-1 = the shader has none of that name: set calls with -1 do nothing) */
    private static final class Prog {
        int id;
        int origin;
        int rel;
        int wind;
        int style;
        int fade;
        int lod;
        int atlas;
        int tuft;
        int trail;
        int plant;
        final int[] wf = new int[WindfallBridge.NAMES.length];
        final int[] impact = new int[ImpactField.MAX];
    }

    /**
     * Builds the two programs (once, on the render thread, the first time the pack mode wants them). Returns true when the GPU wind can be used.
     */
    static boolean ensure() {
        if (!wanted || failed) {
            return false;
        }
        if (tried) {
            return ready;
        }
        tried = true;
        try {
            KjGpu.packFormat();   // the vertex layout (32 or 52 bytes) must be known before the varyings are chosen
            grass = link("grass", grassSource(), new String[]{"Position", "Col", "FH", "LightIn"});
            plant = grass == null ? null : link("plant", plantSource(), new String[]{"Position", "Col", "UVIn", "LightIn", "F", "PH", "Seed", "Amp", "MidIn"});
            if (grass == null || plant == null) {
                failed = true;
                ready = false;
                return false;
            }
            sampler = GL33.glGenSamplers();
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_WRAP_S, CLAMP_TO_EDGE);   // (as the core path binds the trail map: linear, clamp to edge)
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_WRAP_T, CLAMP_TO_EDGE);
            drainErrors();
            ready = true;
            state = "ok (transform feedback, " + (KjGpu.PACK_IRIS_LAYOUT ? "52" : "32") + " byte vertices)";
            KJGrassClient.LOGGER.info("KJ Foliage: the GPU wind of the shader pack mode is ready ({})", state);
        } catch (Throwable t) {
            state = "setup exception: " + t;
            KJGrassClient.LOGGER.warn("KJ Foliage: the GPU wind could not be set up, the CPU wind is used", t);
            failed = true;
            ready = false;
        }
        return ready;
    }

    private static Prog link(String name, String source, String[] attribs) {
        int vs = compile(GL20.GL_VERTEX_SHADER, source, name);
        int fs = compile(GL20.GL_FRAGMENT_SHADER, FRAGMENT, name);
        if (vs == 0 || fs == 0) {
            return null;
        }
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vs);
        GL20.glAttachShader(program, fs);
        for (int i = 0; i < attribs.length; i++) {
            GL20.glBindAttribLocation(program, i, attribs[i]);
        }
        // the varyings are written in the order of the vertex layout of the pack: position, colour, UV0, light, normal (32 bytes) and, with the terrain format of Iris, mc_Entity,
        // mc_midTexCoord, at_tangent, at_midBlock (52 bytes)
        final CharSequence[] varyings = KjGpu.PACK_IRIS_LAYOUT
                ? new CharSequence[]{"oPos", "oCol", "oUV", "oLight", "oNormal", "oEntity", "oMid", "oTan", "oMidBlock"}
                : new CharSequence[]{"oPos", "oCol", "oUV", "oLight", "oNormal"};
        GL30.glTransformFeedbackVaryings(program, varyings, GL30.GL_INTERLEAVED_ATTRIBS);
        GL20.glLinkProgram(program);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
            String log = GL20.glGetProgramInfoLog(program, 4096);
            state = name + " animator: link error: " + log.replace('\n', ' ');
            KJGrassClient.LOGGER.warn("KJ Foliage: the {} animator failed to link: {}", name, log);
            GL20.glDeleteProgram(program);
            return null;
        }
        Prog p = new Prog();
        p.id = program;
        p.origin = GL20.glGetUniformLocation(program, "ChunkOrigin");
        p.rel = GL20.glGetUniformLocation(program, "ChunkRel");
        p.wind = GL20.glGetUniformLocation(program, "WindParams");
        p.style = GL20.glGetUniformLocation(program, "StyleParams");
        p.fade = GL20.glGetUniformLocation(program, "FadeParams");
        p.lod = GL20.glGetUniformLocation(program, "LodParams");
        p.atlas = GL20.glGetUniformLocation(program, "AtlasUV");
        p.tuft = GL20.glGetUniformLocation(program, "TuftAtlas");
        p.trail = GL20.glGetUniformLocation(program, "Trail");
        p.plant = GL20.glGetUniformLocation(program, "PlantParams");
        for (int i = 0; i < p.wf.length; i++) {
            p.wf[i] = GL20.glGetUniformLocation(program, WindfallBridge.NAMES[i]);
        }
        for (int i = 0; i < p.impact.length; i++) {
            p.impact[i] = GL20.glGetUniformLocation(program, "Impact" + i);
        }
        return p;
    }

    private static int compile(int type, String source, String name) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GL20.glGetShaderInfoLog(shader, 4096);
            state = name + " animator: shader compile error: " + log.replace('\n', ' ');
            KJGrassClient.LOGGER.warn("KJ Foliage: the {} animator shader failed to compile: {}", name, log);
            GL20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    // ------------------------------------------------------------------------------------------------ the buffers of a column

    /** the rest pose of one column in OpenGL objects: the vertex buffer the animator reads and the vertex array that describes it */
    static final class Src {
        int vbo;
        int vao;
        int count;
        boolean plants;

        void close() {
            if (vao != 0) {
                GL30.glDeleteVertexArrays(vao);
                vao = 0;
            }
            if (vbo != 0) {
                GL15.glDeleteBuffers(vbo);
                vbo = 0;
            }
        }
    }

    /** the id of the OpenGL buffer behind a buffer of the game, or 0 when it is not one (then the GPU wind is not used for it) */
    static int handleOf(GpuBuffer b) {
        try {
            if (b instanceof GlBuffer g) {
                return g.handle();
            }
        } catch (Throwable t) {
            // fall through
        }
        return 0;
    }

    /** the id of the OpenGL texture behind a texture view of the game, or 0 */
    private static int textureOf(GpuTextureView v) {
        try {
            if (v != null && v.texture() instanceof GlTexture g) {
                return g.glId();
            }
        } catch (Throwable t) {
            // fall through
        }
        return 0;
    }

    /** a column of grass: rest = the 28 byte vertices of KjGpu.GRASS_FORMAT (position, colour (alpha = seed), UV0, UV2). Render thread. */
    static Src sourceGrass(ByteBuffer rest, int count) {
        try {
            ByteBuffer d = rest.duplicate().order(ByteOrder.nativeOrder());
            d.position(0);
            d.limit(count * KjGpu.GRASS_STRIDE);
            return create(d, count, false, KjGpu.GRASS_STRIDE);
        } catch (Throwable t) {
            noteFailure("grass source: " + t);
            return null;
        }
    }

    /**
     * A column of plants: rest = the 44 byte vertices of PlantMeshBuilder. The terrain format of Iris wants mc_midTexCoord, the mean of the UV of the four corners of the quad
     * (see PackConvert.toPackPlants); it is made here and goes behind every vertex (52 bytes). Render thread.
     */
    static Src sourcePlants(ByteBuffer rest, int count) {
        try {
            final int in = KjGpu.PLANT_STRIDE;
            final int stride = in + 8;
            ByteBuffer src = rest.duplicate().order(ByteOrder.nativeOrder());
            ByteBuffer d = ByteBuffer.allocateDirect(count * stride).order(ByteOrder.nativeOrder());
            for (int q = 0; q + 3 < count; q += 4) {
                float mu = 0.0f;
                float mv = 0.0f;
                for (int k = 0; k < 4; k++) {
                    int b = (q + k) * in;
                    mu += src.getFloat(b + 16);
                    mv += src.getFloat(b + 20);
                }
                mu *= 0.25f;
                mv *= 0.25f;
                for (int k = 0; k < 4; k++) {
                    int b = (q + k) * in;
                    for (int o = 0; o < in; o += 4) {
                        d.putInt(src.getInt(b + o));
                    }
                    d.putFloat(mu).putFloat(mv);
                }
            }
            d.position(0);
            d.limit(count / 4 * 4 * stride);
            return create(d, count / 4 * 4, true, stride);
        } catch (Throwable t) {
            noteFailure("plant source: " + t);
            return null;
        }
    }

    private static Src create(ByteBuffer data, int count, boolean plants, int stride) {
        final int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        final int prevArray = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        Src s = new Src();
        s.count = count;
        s.plants = plants;
        s.vbo = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, s.vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        s.vao = GL30.glGenVertexArrays();
        GL30.glBindVertexArray(s.vao);
        GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, stride, 0L);              // Position
        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(1, 4, GL11.GL_UNSIGNED_BYTE, true, stride, 12L);      // Col (alpha = the seed of the tuft)
        GL20.glEnableVertexAttribArray(1);
        GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, stride, 16L);             // FH (grass) / UVIn (plants)
        GL20.glEnableVertexAttribArray(2);
        GL30.glVertexAttribIPointer(3, 1, GL11.GL_UNSIGNED_INT, stride, 24L);            // LightIn (the light word: UV2 as one number)
        GL20.glEnableVertexAttribArray(3);
        if (plants) {
            GL20.glVertexAttribPointer(4, 1, GL11.GL_FLOAT, false, stride, 28L);         // F
            GL20.glEnableVertexAttribArray(4);
            GL20.glVertexAttribPointer(5, 1, GL11.GL_FLOAT, false, stride, 32L);         // PH
            GL20.glEnableVertexAttribArray(5);
            GL20.glVertexAttribPointer(6, 1, GL11.GL_FLOAT, false, stride, 36L);         // Seed
            GL20.glEnableVertexAttribArray(6);
            GL20.glVertexAttribPointer(7, 1, GL11.GL_FLOAT, false, stride, 40L);         // Amp
            GL20.glEnableVertexAttribArray(7);
            GL20.glVertexAttribPointer(8, 2, GL11.GL_FLOAT, false, stride, 44L);         // MidIn
            GL20.glEnableVertexAttribArray(8);
        }
        GL30.glBindVertexArray(prevVao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevArray);
        if (drainErrors() > 0) {
            s.close();
            noteFailure("OpenGL reported an error while a column was uploaded");
            return null;
        }
        return s;
    }

    // ------------------------------------------------------------------------------------------------ one pass over the columns

    private static Prog cur;
    private static int prevProgram;
    private static int prevVao;
    private static int prevArray;
    private static int prevActive;
    private static int prevTexture;
    private static int prevSampler;
    private static boolean prevDiscard;
    private static boolean inPass = false;

    /**
     * Starts a pass: saves the OpenGL state we touch, binds the program and sets what is the same for every column. Call {@link #run} for each column and {@link #end} at last.
     * Outside a render pass only. Returns false when nothing can be run (then do not call end).
     */
    static boolean begin(boolean plants, GrassConfig cfg, float seconds, float strength, float wet, float lookX, float lookZ, float whiteU, float whiteV, GpuTextureView trailView) {
        if (!ready || failed || inPass) {
            return false;
        }
        final int trailTex = textureOf(trailView);
        if (trailTex == 0) {
            noteFailure("the trail map is not an OpenGL texture");
            return false;
        }
        drainErrors();
        inPass = true;
        cur = plants ? plant : grass;
        prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        prevArray = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        prevDiscard = GL11.glIsEnabled(GL30.GL_RASTERIZER_DISCARD);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
        prevTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        prevSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, trailTex);
        GL33.glBindSampler(UNIT, sampler);
        GL11.glEnable(GL30.GL_RASTERIZER_DISCARD);
        final Prog p = cur;
        GL20.glUseProgram(p.id);
        GL20.glUniform1i(p.trail, UNIT);
        if (plants) {
            GL20.glUniform4f(p.wind, seconds, strength, cfg.trample ? 1.0f : 0.0f, 1.0f);
            GL20.glUniform4f(p.style, wet, 0.0f, lookX, lookZ);   // lean 0: a plant stands upright when there is no wind
            GL20.glUniform4f(p.lod, (float) cfg.tierBoundary(4), (float) cfg.fadeStart(), (float) cfg.fadeEnd(), GrassConfig.WIND_LOD);
            GL20.glUniform4f(p.plant, 0.0f, 0.0f, 0.0f, 0.0f);
        } else {
            GL20.glUniform4f(p.wind, seconds, strength, cfg.windFlag(), 1.0f);   // (z = trail on / off + 0.1 x the grass twist)
            GL20.glUniform4f(p.style, wet, cfg.lean, lookX, lookZ);
            GL20.glUniform4f(p.fade, (float) cfg.tierBoundary(0), (float) cfg.tierBoundary(1), (float) cfg.tierBoundary(2), (float) cfg.tierBoundary(3));
            GL20.glUniform4f(p.lod, (float) cfg.tierBoundary(4), (float) cfg.fadeStart(), (float) cfg.fadeEnd(), cfg.lodFlag());   // (w = 52 + 0.2 x Lean variety)
            GL20.glUniform2f(p.atlas, whiteU, whiteV);
            GL20.glUniform4f(p.tuft, TuftData.atlasU, TuftData.atlasV, TuftData.atlasDU, TuftData.atlasDV);
        }
        final float[] w = WindfallBridge.U;
        for (int i = 0; i < p.wf.length; i++) {
            GL20.glUniform4f(p.wf[i], w[i * 4], w[i * 4 + 1], w[i * 4 + 2], w[i * 4 + 3]);
        }
        final float[] u = ImpactField.U;
        for (int i = 0; i < p.impact.length; i++) {
            GL20.glUniform4f(p.impact[i], u[i * 4], u[i * 4 + 1], u[i * 4 + 2], u[i * 4 + 3]);
        }
        return true;
    }

    /** one column: the animated vertices go into the buffer of the game (out = its OpenGL id), which the pack draws. origin = the chunk origin wrapped to 4096, rel = chunk origin - camera. */
    static void run(Src s, int out, float originX, float originZ, float relX, float relY, float relZ) {
        final Prog p = cur;
        GL20.glUniform3f(p.origin, originX, 0.0f, originZ);
        GL20.glUniform3f(p.rel, relX, relY, relZ);
        GL30.glBindVertexArray(s.vao);
        GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, out);
        GL30.glBeginTransformFeedback(GL11.GL_POINTS);
        GL11.glDrawArrays(GL11.GL_POINTS, 0, s.count);
        GL30.glEndTransformFeedback();
        passes++;
    }

    /** ends the pass: everything is put back as it was; OpenGL errors raised in between are counted (and switch the GPU wind off when they keep coming) */
    static void end() {
        if (!inPass) {
            return;
        }
        GL30.glBindBufferBase(GL30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, 0);
        GL30.glBindVertexArray(prevVao);
        GL20.glUseProgram(GL20.glIsProgram(prevProgram) ? prevProgram : 0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevArray);
        if (!prevDiscard) {
            GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + UNIT);
        GL33.glBindSampler(UNIT, prevSampler);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTexture);
        GL13.glActiveTexture(prevActive);
        inPass = false;
        final int errors = drainErrors();
        if (errors > 0) {
            badPasses++;
            if (badPasses >= 3) {
                noteFailure("OpenGL reported errors in " + badPasses + " passes (the last: " + errors + " errors)");
            }
        } else {
            badPasses = 0;
        }
    }

    private static int badPasses = 0;

    private static int drainErrors() {
        int n = 0;
        while (GL11.glGetError() != GL11.GL_NO_ERROR && n < 32) {
            n++;
        }
        glErrors += n;
        return n;
    }

    private static void noteFailure(String why) {
        if (!failed) {
            KJGrassClient.LOGGER.warn("KJ Foliage: the GPU wind is switched off ({}), the CPU wind is used", why);
        }
        state = "off: " + why;
        failed = true;
    }
}
