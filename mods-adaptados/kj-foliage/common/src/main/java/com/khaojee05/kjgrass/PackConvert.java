package com.khaojee05.kjgrass;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Shader-pack mode: the rest pose of a column (28 byte tuft vertices, see KjGpu.GRASS_FORMAT) in the game's block vertex layout
 * (KjGpu.PACK_FORMAT: position, colour, UV0, UV2, normal = 32 bytes), which the shader pack's own terrain program draws. No wind yet:
 * the tufts stand in their rest pose. Same conversion as PackMesh.staticLayout of the 1.21.1 build.
 */
final class PackConvert {
    private PackConvert() {
    }

    /**
     * The plants of a column (rest pose, 44 byte vertices, see PlantMeshBuilder) in the vertex layout of the pack mode. The vertices come in quads: the middle of the
     * texture of a quad (mc_midTexCoord) is the mean of its four corners. mc_Entity stays -1 (not in the block.properties of the pack): the pack does not put its own wind
     * on top of ours, and the plant is lit like any block.
     */
    static ByteBuffer toPackPlants(ByteBuffer rest, int count) {
        final int stride = KjGpu.PACK_STRIDE;
        final boolean iris = KjGpu.PACK_IRIS_LAYOUT;
        ByteBuffer out = ByteBuffer.allocateDirect(count * stride).order(ByteOrder.nativeOrder());
        ByteBuffer in = rest.duplicate().order(ByteOrder.nativeOrder());
        int base = in.position();
        for (int q = 0; q + 3 < count; q += 4) {
            float mu = 0.0f;
            float mv = 0.0f;
            for (int k = 0; k < 4; k++) {
                int b = base + (q + k) * KjGpu.PLANT_STRIDE;
                mu += in.getFloat(b + 16);
                mv += in.getFloat(b + 20);
            }
            mu *= 0.25f;
            mv *= 0.25f;
            for (int k = 0; k < 4; k++) {
                int b = base + (q + k) * KjGpu.PLANT_STRIDE;
                out.putFloat(in.getFloat(b)).putFloat(in.getFloat(b + 4)).putFloat(in.getFloat(b + 8));
                out.putInt(in.getInt(b + 12) | 0xFF000000);
                out.putFloat(in.getFloat(b + 16)).putFloat(in.getFloat(b + 20));
                out.putInt(in.getInt(b + 24) & 0x00FF00FF);              // light word: block light / sky light bytes only (the plant centre bits are for the wind)
                out.putInt(127 << 8);                                    // normal: up
                if (iris) {
                    out.putShort((short) -1).putShort((short) 0);
                    out.putFloat(mu).putFloat(mv);
                    out.putInt(127 | (127 << 24));
                    out.putInt(0);
                }
            }
        }
        out.position(count * stride);
        out.flip();
        return out;
    }

    static ByteBuffer toPack(ByteBuffer rest, int count, float whiteU, float whiteV) {
        final int stride = KjGpu.PACK_STRIDE;
        final boolean iris = KjGpu.PACK_IRIS_LAYOUT;
        ByteBuffer out = ByteBuffer.allocateDirect(count * stride).order(ByteOrder.nativeOrder());
        ByteBuffer in = rest.duplicate().order(ByteOrder.nativeOrder());
        int base = in.position();
        float[] uv = new float[2];
        for (int i = 0; i < count; i++) {
            int b = base + i * KjGpu.GRASS_STRIDE;
            out.putFloat(in.getFloat(b)).putFloat(in.getFloat(b + 4)).putFloat(in.getFloat(b + 8));
            float tu;
            float tv;
            out.putInt(in.getInt(b + 12) | 0xFF000000);              // the rest pose keeps the tuft seed in the alpha: the pack must see an opaque vertex
            if (TuftData.uvOfCode(in.getFloat(b + 16), uv)) {
                tu = uv[0];                                          // a tuft strip: its place in the tuft texture
                tv = uv[1];
            } else {
                tu = whiteU;                                         // no texture: the middle of the white concrete sprite (a flat colour)
                tv = whiteV;
            }
            out.putFloat(tu).putFloat(tv);
            out.putInt(in.getInt(b + 24) & 0x00FF00FF);              // light word: block light / sky light bytes only
            out.putInt(127 << 8);                                    // normal: up
            if (iris) {
                // the extra attributes of Iris' terrain format, which the packs read: mc_Entity (block id -1 = not in block.properties, render type 0),
                // mc_midTexCoord (the middle of the quad's texture: the vertex's own place is the best we know), at_tangent (+X, handedness +1), at_midBlock (0)
                out.putShort((short) -1).putShort((short) 0);
                out.putFloat(tu).putFloat(tv);
                out.putInt(127 | (127 << 24));
                out.putInt(0);
            }
        }
        out.flip();
        return out;
    }
}
