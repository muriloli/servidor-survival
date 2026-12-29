package com.khaojee05.kjgrass;

import java.nio.ByteBuffer;
import java.util.Base64;

/**
 * The models of the new plants (Purslane, Wild Ginger, Dwarf Yucca, Jungle leaf, Alocasia, Reed). They are made by tools/gen_plants.py and ship as PlantBlob (text), so there is no resource file to find.
 * <p>
 * Every plant has 9 models: 3 sizes (small, middle, large) x 3 variants (a different arrangement of the same leaves). A model is a set of PIECES (a leaf, a blade, a stem, a card of reeds);
 * a piece is N rows x 3 columns (left edge, rib, right edge) of real vertices, like the fronds of the fern, with the sprite it shows and its length H (the wind bends it by that length).
 * The rows go from the foot (f = 0) to the tip (f = 1) and f is also the row of the sprite (root at the bottom). The pieces are sorted: the largest / tallest first, so a lower level of detail
 * keeps the first ones.
 * <p>
 * Format of the blob (big endian): "KJPM", int version, int plants; per plant: int models; per model: float height, float radius, int pieces; per piece: short sprite, byte rows, float H;
 * per row: u16 f (/ 65535), then 9 x s16 (/ 16384): the left, the middle and the right vertex (x, y, z each).
 */
final class PlantModels {
    static final int PURSLANE = 0;
    static final int GINGER = 1;
    static final int YUCCA = 2;
    static final int JUNGLE = 3;
    /** round 63: the alocasia (the model of the jungle leaf with its own leaf); the reed and the mushrooms are one number higher than before */
    static final int ALOCASIA = 4;
    static final int REED = 5;
    /** round 16 / 17: the mushrooms. Models: 0..5 = caps on the ground (size * 2 + 0 red / 1 brown), 6..17 = bracket fungi, ONE 4-sided plate each, on a wall (6 + size * 4 + shape; the plate grows out along +x), 18..41 = box caps with a hanging stem on a wall (MUSH_BOXCAP0) */
    static final int MUSHROOM = 6;
    static final int KINDS = 7;
    /** the first bracket plate among the models of the mushroom kind */
    static final int MUSH_PLATE0 = 6;
    /** round 18: the box caps (red / brown) that grow out of a trunk: 18 + colour * 12 + size * 4 + shape (colour 0 red, 1 brown) */
    static final int MUSH_BOXCAP0 = 18;
    /** models per plant: size (0 small, 1 middle, 2 large) * 3 + variant (the mushrooms have 18, see MUSHROOM) */
    static final int PER_KIND = 9;

    static final class Piece {
        int sprite;
        int rows;
        float h;
        /** f of every row, ascending */
        float[] f;
        /** per row 9 floats: left x y z, middle x y z, right x y z (blocks, the foot of the plant at the origin) */
        float[] pos;
        /** the horizontal direction (x, z, unit) from the left to the right vertex of the middle row, for the wind axis and the light */
        float acrossX;
        float acrossZ;
        /** the surface normal (unit, pointing up) at the middle row, for the light on the piece */
        float nx;
        float ny;
        float nz;
    }

    static final class Model {
        float height;
        float radius;
        Piece[] pieces;
    }

    private static Model[][] models;

    /** the models of a plant (PER_KIND of them); decoded on first use */
    static synchronized Model[] of(int kind) {
        if (models == null) {
            models = decode();
        }
        return models[kind];
    }

    private static Model[][] decode() {
        StringBuilder sb = new StringBuilder();
        for (String c : PlantBlob.CHUNKS) {
            sb.append(c);
        }
        ByteBuffer b = ByteBuffer.wrap(Base64.getDecoder().decode(sb.toString()));
        if (b.getInt() != 0x4B4A504D) {   // "KJPM"
            throw new IllegalStateException("plant models: bad magic");
        }
        b.getInt();   // version
        int np = b.getInt();
        Model[][] out = new Model[np][];
        for (int p = 0; p < np; p++) {
            int nm = b.getInt();
            out[p] = new Model[nm];
            for (int m = 0; m < nm; m++) {
                Model md = new Model();
                md.height = b.getFloat();
                md.radius = b.getFloat();
                int pc = b.getInt();
                md.pieces = new Piece[pc];
                for (int i = 0; i < pc; i++) {
                    Piece pi = new Piece();
                    pi.sprite = b.getShort();
                    pi.rows = b.get();
                    pi.h = b.getFloat();
                    pi.f = new float[pi.rows];
                    pi.pos = new float[pi.rows * 9];
                    for (int r = 0; r < pi.rows; r++) {
                        pi.f[r] = (b.getShort() & 0xFFFF) / 65535.0f;
                        for (int k = 0; k < 9; k++) {
                            pi.pos[r * 9 + k] = b.getShort() / 16384.0f;
                        }
                    }
                    derive(pi);
                    md.pieces[i] = pi;
                }
                out[p][m] = md;
            }
        }
        return out;
    }

    /** the wind axis (across the piece, horizontal) and the normal of the piece, from the middle row */
    private static void derive(Piece p) {
        int r = p.rows / 2;
        int a = Math.max(0, r - 1);
        int c = Math.min(p.rows - 1, r + 1);
        float ax = p.pos[r * 9 + 6] - p.pos[r * 9];
        float ay = p.pos[r * 9 + 7] - p.pos[r * 9 + 1];
        float az = p.pos[r * 9 + 8] - p.pos[r * 9 + 2];
        float tx = p.pos[c * 9 + 3] - p.pos[a * 9 + 3];
        float ty = p.pos[c * 9 + 4] - p.pos[a * 9 + 4];
        float tz = p.pos[c * 9 + 5] - p.pos[a * 9 + 5];
        float hl = (float) Math.sqrt(ax * ax + az * az);
        if (hl > 0.02f) {
            p.acrossX = ax / hl;
            p.acrossZ = az / hl;
        } else {
            // the piece is a sheet seen edge-on from above (a leaf standing along the wind axis): across = turned a quarter from the way it leans
            float tl = (float) Math.sqrt(tx * tx + tz * tz);
            if (tl > 1.0e-4f) {
                p.acrossX = -tz / tl;
                p.acrossZ = tx / tl;
            } else {
                p.acrossX = 1.0f;
                p.acrossZ = 0.0f;
            }
        }
        float nx = ay * tz - az * ty;
        float ny = az * tx - ax * tz;
        float nz = ax * ty - ay * tx;
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1.0e-9f) {
            nx = 0.0f;
            ny = 1.0f;
            nz = 0.0f;
        } else {
            nx /= nl;
            ny /= nl;
            nz /= nl;
            if (ny < 0.0f) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
        }
        p.nx = nx;
        p.ny = ny;
        p.nz = nz;
    }

    private PlantModels() {
    }
}
