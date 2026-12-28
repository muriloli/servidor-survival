package com.khaojee05.kjgrass;

import java.nio.ByteBuffer;

/**
 * Shader-pack mode wind. The pack's own program draws the grass, so the mod's vertex shader (kj_grass.vsh) cannot bend it, and 26.3 has no compute / transform
 * feedback. So the near columns are bent on the CPU instead: this is a Java copy of the wind part of kj_grass.vsh (without the trample, the Windfall gusts and the distance
 * fades), run on a worker thread over the rest pose, and the result is written to the column's vertex buffer a few times a second.
 * The wind of a tuft is evaluated once per tuft (the vertices of a tuft share the centre and the seed), the bend of every vertex is then a few multiplications.
 */
final class PackWind {
    private PackWind() {
    }

    /** one snapshot of everything the wind depends on */
    record Params(float seconds, float strength, float lean, float wdx, float wdz, boolean dirGiven, float kAlong, float kAcross,
                  float originX, float originZ, float relX, float relZ, float lodWind, byte[] trail, float curl, float scatter,
                  float[] imp) {
    }

    /** what one tuft needs for the bend of its vertices */
    private static final class Tuft {
        long key = -1L;
        int epoch = -1;
        float m, ldx, ldy, swayA, breathe, bCap, invCap, pnrx, pnry;
        float lie, lieK, pdx, pdz;   // trample: how flat (0..1), the smoothed share of the flap, the push direction
        float wdx, wdz;              // the steady wind direction (round 53: the side of the fall is read from it, not from the swinging lean)
        float dist;                  // the distance of the tuft centre from the camera (the Grass twist fades out with it)
        float cutH = 2.0f;           // the height (blocks) a sword has cut the blades of this tuft off at (2 = not cut), from the alpha of the trail map
        final float[] impAcc = new float[2];   // the push of the shock waves (landings, explosions) on this tuft, see impactPush
    }

    private static final int CACHE = 8192;
    private static final int FE_CACHE = 1024;

    /** what a worker thread keeps between two jobs (nothing in it depends on the wind of the moment except through the epoch) */
    private static final class State {
        final Tuft[] cache = new Tuft[CACHE];
        final long[] feKey = new long[FE_CACHE];
        final float[] feVal = new float[FE_CACHE];
        final float[] feF = new float[FE_CACHE];
        final float[] feH = new float[FE_CACHE];
        final long[] plKey = new long[FE_CACHE];     // the plants: fe by (f, H)
        final float[] plVal = new float[FE_CACHE];
        int epoch = 0;

        State() {
            java.util.Arrays.fill(feKey, -1L);
            java.util.Arrays.fill(plKey, -1L);
        }
    }

    private static final ThreadLocal<State> STATE = ThreadLocal.withInitial(State::new);

    // sin / cos from a table with linear interpolation (error < 3e-7): the wind of a tuft needs ~80 of them, every vertex 4 more, and Math.sin is ~5x slower
    private static final int TS = 4096;
    private static final float[] SIN_TABLE = new float[TS + 2];
    private static final float TS_PER_RAD = (float) (TS / (2.0 * Math.PI));

    static {
        for (int i = 0; i < SIN_TABLE.length; i++) {
            SIN_TABLE[i] = (float) Math.sin(i * (2.0 * Math.PI / TS));
        }
    }

    private static float fsin(float x) {
        float p = x * TS_PER_RAD;
        int i = (int) p;
        if (p < i) {
            i--;   // floor
        }
        float f = p - i;
        int k = i & (TS - 1);
        float a = SIN_TABLE[k];
        return a + (SIN_TABLE[k + 1] - a) * f;
    }

    private static float fcos(float x) {
        return fsin(x + 1.5707964f);
    }

    /**
     * rest = 28 byte vertices (KjGpu.GRASS_FORMAT, as the mesh builder wrote them), out = 32 byte pack vertices (KjGpu.PACK_FORMAT): only the position of every
     * vertex is written. Returns nothing; the caller uploads out.
     */
    static void animate(ByteBuffer rest, ByteBuffer out, int count, Params pr) {
        final State st = STATE.get();
        final Tuft[] cache = st.cache;
        final int epoch = ++st.epoch;
        final long[] feKey = st.feKey;
        final float[] feVal = st.feVal;
        final float[] feF = st.feF;
        final float[] feH = st.feH;
        long lastKey = -1L;
        Tuft lastTuft = null;
        final float t = pr.seconds * 1.0f * 0.28f;
        for (int i = 0; i < count; i++) {
            int b = i * KjGpu.GRASS_STRIDE;
            float px = rest.getFloat(b);
            float py = rest.getFloat(b + 4);
            float pz = rest.getFloat(b + 8);
            int seedByte = rest.get(b + 15) & 0xFF;
            float uvx = rest.getFloat(b + 16);
            float uvy = rest.getFloat(b + 20);
            int lo = rest.getShort(b + 24) & 0xFFFF;
            int hi = rest.getShort(b + 26) & 0xFFFF;
            int qx = (lo >> 8) & 127;
            int qz = (hi >> 8) & 127;

            // f, H (decoded from the uv) and fe = f ^ (0.55 .. 1.2 by H) depend on the rest pose only, and there are few different (uvx, uvy): a small table
            long fk = ((long) Float.floatToRawIntBits(uvx) << 32) | (Float.floatToRawIntBits(uvy) & 0xFFFFFFFFL);
            int fs = (int) ((fk * 0x9E3779B97F4A7C15L) >>> 54);
            float f;
            float H;
            float fe;
            if (feKey[fs] == fk) {
                f = feF[fs];
                H = feH[fs];
                fe = feVal[fs];
            } else {
                float tuftRegion = (float) Math.floor(uvx * 0.25f);
                float tuftRem = uvx - tuftRegion * 4.0f;
                float tuftEdge = (float) Math.floor(tuftRem * 0.5f);
                f = tuftRem - tuftEdge * 2.0f;
                float rankQ = (float) Math.floor(uvy * 0.25f);
                H = uvy - rankQ * 4.0f;
                fe = (f <= 0.0f || H <= 0.0f) ? 0.0f : (float) Math.pow(f, mix(0.55f, 1.2f, smoothstep(0.40f, 0.70f, H)));
                feKey[fs] = fk;
                feF[fs] = f;
                feH[fs] = H;
                feVal[fs] = fe;
            }

            if (f <= 0.0f || H <= 0.0f) {   // the root of a blade does not move
                int o0 = i * KjGpu.PACK_STRIDE;
                out.putFloat(o0, px).putFloat(o0 + 4, py).putFloat(o0 + 8, pz);
                continue;
            }
            long key = qx | ((long) qz << 7) | ((long) seedByte << 14);
            Tuft tf;
            if (key == lastKey && lastTuft != null) {
                tf = lastTuft;   // the vertices of a tuft come one after the other
            } else {
                int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 51) & (CACHE - 1);
                tf = cache[slot];
                if (tf == null) {
                    tf = new Tuft();
                    cache[slot] = tf;
                }
                if (tf.epoch != epoch || tf.key != key) {
                    tuft(tf, key, seedByte / 255.0f, qx, qz, t, pr);
                    tf.epoch = epoch;
                }
                lastKey = key;
                lastTuft = tf;
            }

            float u = f * H;
            float rootY = py - u;
            if (tf.cutH < 1.995f && (int) (uvx * 0.25f) <= 192 && (int) (uvy * 0.25f) < 16) {
                // cut by a sword (TrailField.swordCut): the blade is cut off at cutH blocks. The pack's own program draws the tufts with the texture rows baked into the vertices, so here the
                // tuft is made shorter (the same height as the cut in kj_grass.vsh) rather than shown with a flat top
                float ck = clamp(tf.cutH / Math.max(H, 0.02f), 0.0f, 1.0f);
                f *= ck;
                u *= ck;
                // ... and a little narrower, like kj_grass.vsh (the short plant keeps its proportions)
                float wk = mix(1.0f, ck, 0.55f);
                float ccx0 = qx * (17.0f / 127.0f) - 0.5f;
                float ccz0 = qz * (17.0f / 127.0f) - 0.5f;
                px = ccx0 + (px - ccx0) * wk;
                pz = ccz0 + (pz - ccz0) * wk;
                fe = (float) Math.pow(f, mix(0.55f, 1.2f, smoothstep(0.40f, 0.70f, H)));
            }
            // round 29 (the same as kj_grass.vsh): the MUSHROOMS (regions 336 .. 371) do not move at all (a bend about a root that differs from vertex to vertex tore their pieces apart) and are not
            // trampled; the REEDS (regions 396 and up since round 63) stand in the water: the foot does not move (f^2.4) and the bend never goes past about 24 degrees
            final int plRegion = (int) (uvx * 0.25f);
            final boolean mush = plRegion >= 336 && plRegion <= 371;
            final boolean reed = plRegion >= 396;
            if (reed) {
                fe = (float) Math.pow(f, 2.4f);
            }
            float bx = tf.m * fe * 0.50f;
            float r = bx * tf.invCap;
            float r2 = r * r;
            // bx * (1 + r^4) ^ -0.25
            float bend = bx * (float) (1.0 / Math.sqrt(Math.sqrt(1.0 + (double) (r2 * r2))));
            bend = clamp(bend + tf.breathe * fe, 0.0f, 1.50f);
            if (mush) {
                bend = 0.0f;
            } else if (reed) {
                bend = Math.min(bend, 0.42f);
            }
            float swC = fcos(tf.swayA * fe);
            float swS = fsin(tf.swayA * fe);
            float dx = tf.ldx * swC - tf.ldy * swS;
            float dz = tf.ldx * swS + tf.ldy * swC;
            if (tf.lie > 0.0f && !mush) {
                // trampled (round 24, the same as the shader): the blade is pressed FLAT and stays there while the footprint is fresh, then gets up from the ROOT (the tip last)
                float lieD = 0.45f * (1.0f - clamp(f, 0.0f, 1.0f));
                float lieX = clamp((tf.lie - lieD) / (1.0f - lieD), 0.0f, 1.0f);
                bend = mix(bend, Math.max(bend, 1.52f), lieX * lieX * (3.0f - 2.0f * lieX));
                // round 53 (the same as kj_grass.vsh): the side is read from the steady directions (the wind, the push of the footprint) and the direction turns from the lean to the fall along an arc
                float side = clamp((tf.pnrx * (tf.wdx * 0.5f + tf.pdx * 0.5f) + tf.pnry * (tf.wdz * 0.5f + tf.pdz * 0.5f)) * 9.0f, -1.0f, 1.0f);
                float sq = (float) Math.sqrt(Math.max(0.0f, 1.0f - side * side));
                float aV = (float) Math.atan2(tf.pnry * side + tf.pnrx * sq, tf.pnrx * side - tf.pnry * sq);   // lv = pnr * side - pax * sq, pax = (pnry, -pnrx)
                float aW = (float) Math.atan2(tf.wdz, tf.wdx);
                float dRef = aW - aV;
                dRef -= 6.2831853f * (float) Math.floor((dRef + 3.14159265f) / 6.2831853f);
                float dLd = (float) Math.atan2(dz, dx) - aW;
                dLd -= 6.2831853f * (float) Math.floor((dLd + 3.14159265f) / 6.2831853f);
                float aD = aV + (dRef + dLd) * (1.0f - tf.lieK);
                dx = fcos(aD);
                dz = fsin(aD);
            }
            float dl = (float) Math.sqrt(dx * dx + dz * dz);
            if (dl > 0.001f) {
                dx /= dl;
                dz /= dl;
            } else {
                dx = tf.pnrx;
                dz = tf.pnry;
            }
            float sa = fsin(bend);
            float ca = fcos(bend);
            // Grass twist (the same as kj_grass.vsh): the sheet twists about the vertical axis through the tuft centre, more the higher the vertex, to a side of its own; the roots stay.
            // Only the textured grass tufts (regions 1..192: the clover, ferns, carpet and flowers are 193 and up; the imposters are rank 16).
            float tx = px;
            float tz = pz;
            if (pr.curl > 0.01f) {
                int region = (int) (uvx * 0.25f);
                if (region >= 1 && region <= 192 && (int) (uvy * 0.25f) < 16) {
                    float cseed = seedByte / 255.0f;
                    float cMag = 0.55f + 0.45f * fract(cseed * 23.9f + 0.43f);
                    float cDir = fract(cseed * 61.7f + 0.17f) < 0.5f ? -1.0f : 1.0f;
                    float cA = cDir * cMag * 0.50f * pr.curl * f * (float) Math.sqrt(Math.sqrt((double) f)) * (1.0f - smoothstep(40.0f, 90.0f, tf.dist));   // f ^ 1.25
                    float cC = fcos(cA);
                    float cS = fsin(cA);
                    float ccx = qx * (17.0f / 127.0f) - 0.5f;
                    float ccz = qz * (17.0f / 127.0f) - 0.5f;
                    float cox = px - ccx;
                    float coz = pz - ccz;
                    tx = ccx + cox * cC - coz * cS;
                    tz = ccz + cox * cS + coz * cC;
                }
            }
            int o = i * KjGpu.PACK_STRIDE;
            out.putFloat(o, tx + dx * (u * sa));
            out.putFloat(o + 4, rootY + u * ca);
            out.putFloat(o + 8, tz + dz * (u * sa));
        }
    }

    /**
     * The plants (flowers, ferns, crops ... of PlantMeshBuilder, 44 byte rest vertices) in shader-pack mode: the same wind and the same bend as the tufts (kj_plant.vsh does
     * the same on the GPU without a pack), scaled by the stiffness of the plant; only the position of every vertex of out (the pack layout) is written.
     */
    static void animatePlants(ByteBuffer rest, ByteBuffer out, int count, Params pr) {
        final State st = STATE.get();
        final Tuft[] cache = st.cache;
        final int epoch = ++st.epoch;
        final long[] plKey = st.plKey;
        final float[] plVal = st.plVal;
        long lastKey = -1L;
        Tuft lastTuft = null;
        final float t = pr.seconds * 0.28f;
        for (int i = 0; i < count; i++) {
            int b = i * KjGpu.PLANT_STRIDE;
            float px = rest.getFloat(b);
            float py = rest.getFloat(b + 4);
            float pz = rest.getFloat(b + 8);
            int lo = rest.getShort(b + 24) & 0xFFFF;
            int hi = rest.getShort(b + 26) & 0xFFFF;
            float f = rest.getFloat(b + 28);
            float H = rest.getFloat(b + 32);
            float seed = rest.getFloat(b + 36);
            float amp = rest.getFloat(b + 40);
            int o = i * KjGpu.PACK_STRIDE;
            if (f <= 0.0f || H <= 0.0f || amp <= 0.0f) {   // the root of a plant does not move
                out.putFloat(o, px).putFloat(o + 4, py).putFloat(o + 8, pz);
                continue;
            }
            int qx = (lo >> 8) & 127;
            int qz = (hi >> 8) & 127;
            long fk = ((long) Float.floatToRawIntBits(f) << 32) | (Float.floatToRawIntBits(H) & 0xFFFFFFFFL);
            int fs = (int) ((fk * 0x9E3779B97F4A7C15L) >>> 54);
            float fe;
            if (plKey[fs] == fk) {
                fe = plVal[fs];
            } else {
                fe = (float) Math.pow(f, mix(0.55f, 1.2f, smoothstep(0.40f, 0.70f, H)));
                plKey[fs] = fk;
                plVal[fs] = fe;
            }
            int seedByte = Math.max(0, Math.min(255, (int) (seed * 255.0f + 0.5f)));
            long key = qx | ((long) qz << 7) | ((long) seedByte << 14);
            Tuft tf;
            if (key == lastKey && lastTuft != null) {
                tf = lastTuft;   // the vertices of a plant come one after the other
            } else {
                int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 51) & (CACHE - 1);
                tf = cache[slot];
                if (tf == null) {
                    tf = new Tuft();
                    cache[slot] = tf;
                }
                if (tf.epoch != epoch || tf.key != key) {
                    tuft(tf, key, seedByte / 255.0f, qx, qz, t, pr);
                    tf.epoch = epoch;
                }
                lastKey = key;
                lastTuft = tf;
            }
            float u = f * H;
            float rootY = py - u;
            float bx = tf.m * fe * 0.50f;
            float r = bx * tf.invCap;
            float r2 = r * r;
            float bend = bx * (float) (1.0 / Math.sqrt(Math.sqrt(1.0 + (double) (r2 * r2))));
            bend = clamp(bend + tf.breathe * fe, 0.0f, 1.50f);
            float swC = fcos(tf.swayA * fe);
            float swS = fsin(tf.swayA * fe);
            float dx = tf.ldx * swC - tf.ldy * swS;
            float dz = tf.ldx * swS + tf.ldy * swC;
            if (tf.lie > 0.0f) {
                float lieD = 0.45f * (1.0f - clamp(f, 0.0f, 1.0f));
                float lieX = clamp((tf.lie - lieD) / (1.0f - lieD), 0.0f, 1.0f);
                bend = mix(bend, Math.max(bend, 1.52f), lieX * lieX * (3.0f - 2.0f * lieX));
                // round 53 (the same as kj_grass.vsh): the side is read from the steady directions (the wind, the push of the footprint) and the direction turns from the lean to the fall along an arc
                float side = clamp((tf.pnrx * (tf.wdx * 0.5f + tf.pdx * 0.5f) + tf.pnry * (tf.wdz * 0.5f + tf.pdz * 0.5f)) * 9.0f, -1.0f, 1.0f);
                float sq = (float) Math.sqrt(Math.max(0.0f, 1.0f - side * side));
                float aV = (float) Math.atan2(tf.pnry * side + tf.pnrx * sq, tf.pnrx * side - tf.pnry * sq);   // lv = pnr * side - pax * sq, pax = (pnry, -pnrx)
                float aW = (float) Math.atan2(tf.wdz, tf.wdx);
                float dRef = aW - aV;
                dRef -= 6.2831853f * (float) Math.floor((dRef + 3.14159265f) / 6.2831853f);
                float dLd = (float) Math.atan2(dz, dx) - aW;
                dLd -= 6.2831853f * (float) Math.floor((dLd + 3.14159265f) / 6.2831853f);
                float aD = aV + (dRef + dLd) * (1.0f - tf.lieK);
                dx = fcos(aD);
                dz = fsin(aD);
            }
            float dl = (float) Math.sqrt(dx * dx + dz * dz);
            if (dl > 0.001f) {
                dx /= dl;
                dz /= dl;
            } else {
                dx = tf.pnrx;
                dz = tf.pnry;
            }
            float sa = fsin(bend);
            float ca = fcos(bend);
            // the stiffness of the plant: a fraction of the bend of a tuft (the same for every vertex of a plant, so nothing tears)
            out.putFloat(o, px + dx * (u * sa) * amp);
            out.putFloat(o + 4, py + (rootY + u * ca - py) * amp);
            out.putFloat(o + 8, pz + dz * (u * sa) * amp);
        }
    }

    /** the wind of one tuft (the part of kj_grass.vsh between WIND_BEGIN and the bend, evaluated at the tuft centre) */
    private static void tuft(Tuft tf, long key, float seed, int qx, int qz, float t, Params pr) {
        tf.key = key;
        float cx = qx * (17.0f / 127.0f) - 0.5f;
        float cz = qz * (17.0f / 127.0f) - 0.5f;
        float ax = pr.originX + cx;          // absXZ
        float az = pr.originZ + cz;
        float strength = pr.strength;

        float wdx = pr.dirGiven ? pr.wdx : 1.0f;
        float wdz = pr.dirGiven ? pr.wdz : 0.0f;
        float sdx = -wdz;
        float sdz = wdx;
        float along = ax * wdx + az * wdz + pr.kAlong;      // (round 45: the offsets of the pivot of the pattern, WfWave5.xy in the shaders)
        float across = ax * sdx + az * sdz + pr.kAcross;

        float rr = along + 12.0f * sin(across * 0.014f + 0.9f) + 4.0f * sin(across * 0.031f - 1.3f);
        float wn = sin(ax * 0.093f + az * 0.071f + t * 0.19f + 1.1f * sin(az * 0.047f - t * 0.12f))
                * sin(ax * -0.057f + az * 0.088f - t * 0.13f + 0.9f * sin(ax * 0.039f + t * 0.10f));
        float wp = 1.1f * sin(across * 0.050f + along * 0.022f + t * 0.22f + 1.2f * sin(along * 0.035f - across * 0.018f + t * 0.15f))
                + 0.45f * sin(across * 0.080f - along * 0.040f - t * 0.33f);
        float axT = along - t * 3.0f;
        float cw1 = sin(across * 0.16f + axT * 0.07f + t * 0.35f + 1.4f * sin(axT * 0.10f - across * 0.09f + t * 0.21f));
        float cw2 = sin(across * -0.11f + axT * 0.13f - t * 0.28f + 1.1f * sin(across * 0.15f + axT * 0.08f + 1.7f));
        float cw = 0.7f * (cw1 + 0.7f * cw2);
        float cm1 = sin(across * 0.13f + axT * 0.05f + t * 0.30f + 1.5f * sin(across * 0.07f - axT * 0.11f - t * 0.17f));
        float cm2 = sin(across * -0.09f + axT * 0.11f - t * 0.23f + 1.2f * sin(across * 0.12f + axT * 0.06f + 2.0f));
        float cmask = smoothstep(-0.55f, 0.75f, 0.6f * cm1 + 0.4f * cm2);
        float g1 = sin(rr * 0.36f - t * 8.0f + wp + 1.5f * wn + cw);
        float g2 = sin(rr * 0.60f - t * 8.0f + across * 0.08f);
        float g3 = sin(rr * 0.25f - t * 5.6f - 0.6f * wp - 1.2f * wn + 0.7f * cw);
        float gmix = 0.65f * g1 + 0.35f * g3;
        float g4 = sin(rr * 0.11f - t * 3.4f + 0.7f * wp + 0.9f * wn);
        float g5 = sin(rr * 0.95f - t * 10.5f + 2.4f * wn + 2.2f * cw + across * 0.12f);
        float sa = 0.5f + 0.5f * sin(across * 0.045f - axT * 0.035f + t * 0.09f + 1.3f * sin(across * 0.03f + axT * 0.05f - t * 0.07f + 0.6f));
        float sb = 0.5f + 0.5f * sin(across * -0.052f + axT * 0.041f - t * 0.11f + 1.2f * sin(axT * 0.036f + across * 0.022f + 2.1f));
        float sizeW = 0.85f * smoothstep(0.40f, 0.85f, sa);
        float sizeF = 0.60f * smoothstep(0.50f, 0.92f, sb);
        float sizeB = Math.max(0.2f, 1.0f - sizeW - sizeF);
        gmix = (sizeB * gmix + sizeW * g4 + sizeF * g5) / (sizeB + sizeW + sizeF);
        float gust = (0.5f + 0.40f * sin(gmix * 1.35f)) * (0.70f + 0.60f * cmask);
        float env = 0.5f + 0.5f * sin(t * 0.37f + along * 0.018f + 2.0f * sin(t * 0.11f + across * 0.012f));
        float env2 = 0.5f + 0.5f * sin(t * 0.83f - along * 0.04f + 1.3f * sin(across * 0.03f + t * 0.29f));
        float gAmp = 0.55f + 0.75f * env * (0.55f + 0.45f * env2);
        float pat = 0.5f + 0.5f * sin(across * 0.075f + along * 0.034f - t * 0.45f + 1.3f * sin(across * 0.031f - along * 0.020f + t * 0.17f));
        float zA = sin(across * 0.046f + 1.5f * sin(along * 0.011f + t * 0.07f + across * 0.009f) + t * 0.11f + 0.6f);
        float zB = sin(across * 0.081f + along * 0.019f - t * 0.14f + 1.2f * sin(along * 0.027f - across * 0.021f + t * 0.09f) + 2.3f);
        float zC = sin(across * 0.021f - along * 0.012f + t * 0.05f + 1.0f * sin(across * 0.034f + along * 0.016f + 4.0f));
        float zone = mix(0.30f, 1.75f, smoothstep(0.12f, 0.88f, 0.5f + 0.5f * (0.45f * zA + 0.30f * zB + 0.25f * zC)));
        gust = gust * gAmp * (0.85f + 0.30f * pat) * zone * (0.88f + 0.24f * (0.5f + 0.5f * wn));
        gust = 0.16f + 0.84f * gust;
        float dLod = (float) Math.sqrt((pr.relX + cx) * (pr.relX + cx) + (pr.relZ + cz) * (pr.relZ + cz));
        tf.dist = dLod;
        float lod0 = Math.max(pr.lodWind, 16.0f);
        float stK = 0.0f;
        if (dLod < 150.0f) {
            float stU = across + 3.5f * sin(along * 0.22f + t * 0.9f) + 1.8f * sin(along * 0.47f - t * 1.7f + across * 0.05f);
            float stV = along * 0.055f - t * 0.8f;
            stK = (0.46f * sin(stU * 0.62f + 1.7f * sin(stV * 0.9f + 1.3f))
                    + 0.32f * sin(stU * 1.07f + 2.3f + 1.9f * sin(stV * 0.6f + 4.0f))
                    + 0.22f * sin(stU * 1.83f + 5.1f + 1.2f * sin(stV * 1.3f + 0.7f))) * (1.0f - smoothstep(90.0f, 150.0f, dLod));
        }
        gust = clamp(gust * (1.0f + 0.26f * stK), 0.0f, 1.3f);
        float wl = 1.0f - 0.9f * smoothstep(lod0, lod0 * 2.2f, dLod);
        float turb = 0.5f + 0.5f * g2;
        float breeze = 0.22f + 0.07f * sin(t * 2.2f + along * 0.4f);
        float push = (breeze + 0.95f * gust * (0.80f + 0.20f * turb)) * strength * 1.25f * (1.0f - 0.30f * smoothstep(lod0 * 3.0f, lod0 * 9.0f, dLod));
        float wi = clamp((zone * (0.55f + 0.45f * env) - 0.35f) / 0.9f, 0.0f, 1.0f);
        float ph = seed * 6.2831853f;
        float swayA = 0.0f;
        float breathe = 0.0f;
        if (wl > 0.101f && strength > 0.001f) {   // (wind 0 / "Wind" off: nothing sways)
            float s1 = sin(t * (2.0f + 1.5f * fract(seed * 7.31f)) + ph + along * 0.45f);
            float s2 = sin(t * (0.9f + 0.6f * fract(seed * 3.7f)) + ph * 1.7f + along * 0.20f);
            float s3 = sin(t * (1.5f + 1.1f * fract(seed * 5.1f)) + ph * 0.7f + along * 0.35f);
            float sq = clamp(strength * 0.30f, 0.2f, 1.6f);
            float wv = wl * sq * (0.85f + 0.30f * env2) * (0.75f + 0.55f * wi) * 0.85f;
            float wa = 0.85f + 0.25f * env;
            swayA = (0.55f * s1 + 0.45f * s2) * 0.36f * wa * wv;   // (round 60: x0.64, less swaying left and right)
            breathe = (0.55f * s3 + 0.45f * s2) * 0.28f * wa * wv;
            float rmask = 0.65f + 0.70f * smoothstep(-0.6f, 0.6f, 0.55f * sin(across * 0.17f - along * 0.06f - t * 0.27f + 1.3f * sin(across * 0.09f + along * 0.13f + t * 0.14f))
                    + 0.45f * sin(across * -0.10f + along * 0.12f + t * 0.22f + 1.1f * sin(along * 0.08f - across * 0.11f + 0.9f)));
            float roll = (0.6f * sin(t * 5.2f - along * 0.55f + 0.8f * wp + 1.3f * wn + 0.8f * cw)
                    + 0.4f * sin(t * 3.3f - along * 0.33f + 1.7f - 0.6f * wp - 1.0f * wn - 0.6f * cw)) * rmask;
            float rq = wl * (sq / 0.64f);
            swayA += 0.38f * roll * rq * (0.75f + 0.55f * wi) * 0.70f;   // (round 60: was x1.1)
            breathe += 0.12f * roll * rq;
        }
        final float scat = clamp(pr.scatter, 0.0f, 2.0f);   // Lean variety (0 for the plants)
        swayA += (fract(seed * 53.7f) - 0.5f) * 2.0f * (1.3f + 0.5f * scat) * (1.0f - 0.35f * env) * (0.4f + 0.6f * wl) * (1.0f - clamp(0.6f - 0.45f * scat, 0.0f, 0.6f) * wi);
        float yawS = seed * 3.14159265f;
        float paxx = fcos(yawS);
        float paxy = fsin(yawS);
        float pnrx = -paxy;
        float pnry = paxx;
        float Wx = wdx * push;
        float Wy = wdz * push;
        float dn = Wx * pnrx + Wy * pnry;
        float da = Wx * paxx + Wy * paxy;
        Wx = pnrx * dn + paxx * (da * 0.35f);
        Wy = pnry * dn + paxy * (da * 0.35f);
        float wresp = Math.max(mix(1.0f, 0.40f + 1.2f * fract(seed * 43.7f + 0.61f), scat), 0.2f);   // (Lean variety: its own answer to the wind)
        Wx *= wresp;
        Wy *= wresp;
        float restSide = clamp((wdx * pnrx + wdz * pnry) * 4.0f, -1.0f, 1.0f);
        float rest = (0.45f + 0.65f * fract(seed * 91.7f)) * pr.lean * (0.60f + 0.40f * wi);
        float leanA = fract(seed * 37.13f + 0.31f) * 6.2831853f;
        float rx = fcos(leanA);
        float ry = fsin(leanA);
        float rdw = Math.min(rx * wdx + ry * wdz, 0.0f);
        float rsup = clamp(0.7f - 0.55f * scat, 0.0f, 0.7f);
        rx -= wdx * rdw * rsup;
        ry -= wdz * rdw * rsup;
        float fall = fract(seed * 29.3f + 0.11f) >= 0.88f ? 1.0f : 0.0f;   // one sheet in eight lies over
        float ownM = (0.55f + 0.30f * scat) * rest * (1.0f - 0.5f * wi) + fall * scat * 0.9f * rest;
        float stiff = Math.max(mix(1.0f, 0.12f + 2.15f * (float) Math.pow(fract(seed * 71.9f + 0.27f), 1.5), scat), 0.04f);
        float Lx = (Wx + pnrx * (restSide * rest * 0.22f) + rx * ownM) * stiff;
        float Ly = (Wy + pnry * (restSide * rest * 0.22f) + ry * ownM) * stiff;
        float leanX = Math.max(pr.lean - 2.0f, 0.0f);
        float m = (float) Math.sqrt(Lx * Lx + Ly * Ly);
        tf.m = m;
        tf.ldx = m > 0.0001f ? Lx / m : pnrx;
        tf.ldy = m > 0.0001f ? Ly / m : pnry;
        tf.swayA = swayA;
        tf.breathe = breathe;
        tf.bCap = Math.min(0.95f + 0.25f * leanX, 1.50f);
        tf.invCap = 1.0f / tf.bCap;
        tf.pnrx = pnrx;
        tf.pnry = pnry;
        tf.wdx = wdx;
        tf.wdz = wdz;
        tf.lie = 0.0f;
        tf.lieK = 0.0f;
        tf.cutH = 2.0f;
        if (pr.trail != null) {
            final float dist = (float) Math.sqrt((pr.relX + cx) * (pr.relX + cx) + (pr.relZ + cz) * (pr.relZ + cz));
            float win = 1.0f - smoothstep(22.0f, 28.0f, dist);
            float cwin = 1.0f - smoothstep(50.0f, 58.0f, dist);   // the cut is read much further than the trample (round 15e)
            if (cwin > 0.0f) {
                // the trail map (TrailField): 256 x 256 cells of half a block, wrapping every 128 blocks; the shader reads it with a linear sampler
                float u = fract(ax / 128.0f) * 256.0f - 0.5f;
                float v = fract(az / 128.0f) * 256.0f - 0.5f;
                float r = sample(pr.trail, u, v, 0);
                // (round 24) the map holds how far a footprint is on its way back (1 = just stepped on, 0 = up again), read as a STAGE drawn in advance; every tuft has a stage of its
                // own at which it lies fully flat (0.32 .. 0.78): the same hash as the shader
                float h1 = fract(ax * 0.1031f);
                float h2 = fract(az * 0.1031f);
                float h3 = h1;
                float hd = h1 * (h2 + 33.33f) + h2 * (h3 + 33.33f) + h3 * (h1 + 33.33f);
                h1 += hd;
                h2 += hd;
                h3 += hd;
                float thr = 0.32f + 0.46f * fract((h1 + h2) * h3);
                tf.lie = smoothstep(0.05f, thr, r) * win;
                tf.lieK = smoothstep(0.0f, 0.5f, tf.lie);
                float gx = sample(pr.trail, u, v, 1) * 2.0f - 1.0f;
                float gz = sample(pr.trail, u, v, 2) * 2.0f - 1.0f;
                float gl = (float) Math.sqrt(gx * gx + gz * gz);
                tf.pdx = gl > 0.001f ? gx / gl : 0.0f;
                tf.pdz = gl > 0.001f ? gz / gl : 0.0f;
                tf.cutH = mix(2.0f, sample(pr.trail, u, v, 3) * 2.0f, cwin);
            }
            // shock waves (hard landings, explosions): the same as the end of the trample block of kj_grass.vsh (ImpactField, kjImpactPush)
            if (pr.imp != null) {
                final float[] acc = tf.impAcc;
                acc[0] = 0.0f;
                acc[1] = 0.0f;
                final float relx = pr.relX + cx;
                final float relz = pr.relZ + cz;
                for (int i = 0; i < ImpactField.MAX; i++) {
                    impactPush(pr.imp, i, relx, relz, seed, acc);
                }
                final float impL = (float) Math.sqrt(acc[0] * acc[0] + acc[1] * acc[1]);
                if (impL > 0.001f) {
                    final float impLie = 1.0f - (float) Math.exp(-1.5f * impL);
                    final float sx = tf.pdx * tf.lie + (acc[0] / impL) * impLie;
                    final float sz = tf.pdz * tf.lie + (acc[1] / impL) * impLie;
                    final float sl = (float) Math.sqrt(sx * sx + sz * sz);
                    if (sl > 0.001f) {
                        tf.pdx = sx / sl;
                        tf.pdz = sz / sl;
                    }
                    tf.lie = 1.0f - (1.0f - tf.lie) * (1.0f - impLie);
                    tf.lieK = smoothstep(0.0f, 0.5f, tf.lie);
                }
            }
        }
    }

    /** how far a wave of this kind reaches (blocks), how fast its front runs (blocks / s) and how much of the push stays: the table kjImpactShape of the shaders */
    private static float shapeReach(int kind) {
        switch (kind) {
            case 0: return 4.0f;
            case 1: return 8.0f;
            case 2: return 12.0f;
            case 3: return 12.0f;
            case 4: return 28.0f;
            case 5: return 42.0f;
            case 6: return 60.0f;
            default: return 3.0f;
        }
    }

    private static float shapeSpeed(int kind) {
        switch (kind) {
            case 0: return 3.2f;
            case 1: return 4.5f;
            case 2: return 6.0f;
            case 3: return 8.0f;
            case 4: return 10.0f;
            case 5: return 12.0f;
            case 6: return 14.0f;
            default: return 2.4f;
        }
    }

    private static float shapeStay(int kind) {
        switch (kind) {
            case 0: return 0.20f;
            case 1: return 0.25f;
            case 2: return 0.35f;
            case 3: return 0.15f;
            case 4: return 0.25f;
            case 5: return 0.35f;
            case 6: return 0.45f;
            default: return 0.15f;
        }
    }

    /**
     * Event i of u (x, z relative to the camera, age in seconds (< 0 = none), kind + strength) pushes the blade at (relx, relz): a Java copy of kjImpactPush of kj_grass.vsh. The
     * push is ADDED to acc (x, z). Nothing is allocated; only events that are alive and reach the tuft cost more than a few comparisons.
     */
    private static void impactPush(float[] u, int i, float relx, float relz, float seed, float[] acc) {
        final float evx = u[i * 4];
        final float evz = u[i * 4 + 1];
        final float age = u[i * 4 + 2];
        if (age < 0.0f) {
            return;
        }
        final float evw = u[i * 4 + 3];
        final int kind = (int) Math.floor(evw);
        final float amp = evw - kind;
        final float reach = shapeReach(kind);
        final float speed = shapeSpeed(kind);
        final float dx = relx - evx;
        final float dz = relz - evz;
        final float r = (float) Math.sqrt(dx * dx + dz * dz);
        if (r >= reach * 1.2f) {
            return;   // (the ring is bent by at most 10 % of r, so nothing beyond 1.2 x the reach can be inside it)
        }
        final float ang = r > 0.05f ? (float) Math.atan2(dz, dx) : 0.0f;
        final float p1 = 6.2832f * fract(amp * 91.7f + kind * 0.37f);
        final float p2 = 6.2832f * fract(amp * 53.3f + kind * 0.61f);
        final float p3 = 6.2832f * fract(amp * 17.9f + kind * 0.13f);
        final float lobes = 0.05f * sin(2.0f * ang + p1) + 0.03f * sin(3.0f * ang + p2) + 0.02f * sin(5.0f * ang + p3);
        final float rWob = 0.03f * sin(dx * 0.45f + p2) * sin(dz * 0.38f + p3);
        final float rrad = r * (1.0f + lobes + rWob);
        if (rrad >= reach) {
            return;
        }
        final float tau = age - Math.max(rrad - 0.14f * reach, 0.0f) / speed;
        if (tau <= 0.0f) {
            return;
        }
        final float easeIn = smoothstep(0.0f, 0.04f, tau);
        final float rate = 7.0f + 3.0f * fract(seed * 17.3f);
        final float whip = (float) Math.exp(-5.0f * tau) * sin(rate * tau) * 2.2f;
        final float stay = shapeStay(kind) * (float) Math.exp(-0.9f * tau);
        final float fr = 1.0f - smoothstep(0.0f, reach, rrad);
        final float nearK = fr * (0.4f + 0.6f * fr);
        final float endA = Math.max(2.6f, reach / speed + 0.8f);
        final float endK = 1.0f - smoothstep(endA, endA + 1.6f, age);
        final float dirK = 1.0f + 0.08f * sin(3.0f * ang + p3 + 0.9f);
        final float push = amp * 1.5f * dirK * nearK * easeIn * endK * (0.8f * whip + stay);
        if (r > 0.05f) {
            acc[0] += dx / r * push;
            acc[1] += dz / r * push;
        } else {
            acc[0] += push;
        }
    }

    private static final int TN = 256;

    /** bilinear read of one channel (0..1) of the wrapping 256 x 256 RGBA map */
    private static float sample(byte[] px, float u, float v, int ch) {
        int x0 = (int) Math.floor(u);
        int y0 = (int) Math.floor(v);
        float fx = u - x0;
        float fy = v - y0;
        int xa = Math.floorMod(x0, TN);
        int xb = Math.floorMod(x0 + 1, TN);
        int ya = Math.floorMod(y0, TN);
        int yb = Math.floorMod(y0 + 1, TN);
        float a = (px[(ya * TN + xa) * 4 + ch] & 0xFF) * (1.0f / 255.0f);
        float b = (px[(ya * TN + xb) * 4 + ch] & 0xFF) * (1.0f / 255.0f);
        float c = (px[(yb * TN + xa) * 4 + ch] & 0xFF) * (1.0f / 255.0f);
        float d = (px[(yb * TN + xb) * 4 + ch] & 0xFF) * (1.0f / 255.0f);
        return mix(mix(a, b, fx), mix(c, d, fx), fy);
    }

    private static float sin(float x) {
        return fsin(x);
    }

    private static float fract(float x) {
        return x - (float) Math.floor(x);
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = clamp((x - e0) / (e1 - e0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }
}
