package com.khaojee05.kjgrass;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Ground colour" (built in since round 48, no switch; a feature of the Pixel and of the Stylized style; before round 44 the third style "Minecraft (demo)"): the grass takes the colour of the ground block it grows on (ground blending, as in the terrain materials of big engines).
 * <p>
 * The colour is not read from a name list: the game is asked for the baked model of the ground block, the quad of its top face gives the texture AND the way the
 * game turned it (a grass block is rotated at random, per position), so the texel under a blade is the texel the player sees on the ground, with every resource pack and
 * every mod block that has a model. The picture is read once with ImageIO (like PackTint reads the grass of the pack) and kept until the next resource reload.
 * What goes into a vertex colour is the ratio texel / average of the texture: the colour of the tuft (biome x pack) stays as it is on average, it only follows the pattern of the ground.
 * Nothing here touches the game: any failure only means "no ground blending for this block".
 */
final class GroundBlend {
    /** one ground texture: texels in 0..1 and their average (a picture taller than wide is read as its first frame) */
    static final class Tex {
        final int w;
        final int h;
        final float[] r;
        final float[] g;
        final float[] b;
        final float mr;
        final float mg;
        final float mb;
        /** how hard the texture's own pattern is followed: a flat ground gets more, a very mottled one less, so every ground gives patches of about the same strength */
        final float gain;

        Tex(int w, int h, float[] r, float[] g, float[] b, float mr, float mg, float mb) {
            this.w = w;
            this.h = h;
            this.r = r;
            this.g = g;
            this.b = b;
            this.mr = mr;
            this.mg = mg;
            this.mb = mb;
            double s2 = 0.0;
            final int nn = w * h;
            for (int i = 0; i < nn; i++) {
                final double d = 0.30 * r[i] / mr + 0.59 * g[i] / mg + 0.11 * b[i] / mb - 1.0;
                s2 += d * d;
            }
            final double sd = Math.sqrt(s2 / Math.max(1, nn)) * 0.8;   // (the 5 taps of ratio smooth it a little)
            this.gain = (float) Math.max(GAIN, Math.min(GAIN_MAX, TARGET_SD / Math.max(0.03, sd)));
        }
    }

    /** the top of one ground block: its texture and the map from the place on the block (fx, fz in 0..1) to the place in the texture (u, v in 0..1) */
    static final class Face {
        Tex tex;
        /** the same picture as the vanilla (the lowest) resource pack has it, NONE / null when the game has none (see level) */
        Tex van;
        /** the model of the ground block tints the top face (the grass block: yes, with the biome colour) */
        boolean tinted;
        float a0;
        float a1;
        float a2;
        float b0;
        float b1;
        float b2;
    }

    /** how far the colour of the texel is allowed to leave the average: the pattern of a ground texture is a few tens of percent, a pack with a lively one more */
    private static final float MIN = 0.50f;
    private static final float MAX = 1.70f;
    /** 0 = only the brightness of the texel is followed (grey pattern), 1 = its colour too */
    private static final float CHROMA = 0.65f;
    /** the pattern of the vanilla grass block is gentle (0.86 .. 1.18 of its average) and a vertex colour is smoothed over the whole blade: a little more contrast, so it can be seen */
    private static final float GAIN = 1.6f;
    /** how much the hue follows the brightness of the texel (see the end of ratio) */
    private static final float WARM = 1.0f;
    /** the strength of a ground texture is measured (Tex.gain): the pattern of the ground is followed so that the grass gets patches of about this spread (the ratio), whatever the ground is; GAIN is the least, GAIN_MAX the most */
    private static final float TARGET_SD = 0.26f;
    private static final float GAIN_MAX = 3.4f;

    private static final Tex NONE = new Tex(0, 0, null, null, null, 1.0f, 1.0f, 1.0f);
    private static final ConcurrentHashMap<Object, Tex> TEX = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Object, Tex> TEXV = new ConcurrentHashMap<>();
    private static volatile String state = "not used";
    private static volatile boolean warned = false;

    static String state() {
        return state;
    }

    /** called on every resource reload (a new pack may have another ground texture) */
    static void reload() {
        TEX.clear();
        TEXV.clear();
        state = "not used";
        warned = false;
    }

    // ------------------------------------------------------------------ the model of the ground block (version specific)

    /** fills {@code out} with the top face of the ground block {@code st} at {@code pos}; false = no usable top face / texture (the grass keeps its plain colour) */
    static boolean faceOf(BlockState st, BlockPos pos, Face out) {
        try {
            BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(st);
            if (model == null) {
                return false;
            }
            RandomSource rnd = RandomSource.create(st.getSeed(pos));      // the seed the block renderer uses: the same turn of the picture as on the screen
            List<BlockStateModelPart> parts = new ArrayList<>();
            model.collectParts(rnd, parts);
            BakedQuad q = null;
            for (BlockStateModelPart part : parts) {
                List<BakedQuad> quads = part.getQuads(Direction.UP);
                if (quads != null && !quads.isEmpty()) {
                    q = quads.get(0);
                    break;
                }
            }
            if (q == null) {
                return false;
            }
            float[] x = new float[4];
            float[] z = new float[4];
            float[] u = new float[4];
            float[] v = new float[4];
            for (int i = 0; i < 4; i++) {
                org.joml.Vector3fc p = q.position(i);
                x[i] = p.x();
                z[i] = p.z();
                long uv = q.packedUV(i);
                u[i] = UVPair.unpackU(uv);
                v[i] = UVPair.unpackV(uv);
            }
            TextureAtlasSprite sprite = q.materialInfo().sprite();
            Tex tex = texOf(sprite.contents().name());
            out.van = vanillaOf(sprite.contents().name());
            out.tinted = q.materialInfo().isTinted();
            return fill(out, tex, x, z, u, v, sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1());
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                state = "error: " + t;
                KJGrassClient.LOGGER.warn("Ground colour: could not read the top face of a ground block", t);
            }
            return false;
        }
    }

    /** the picture of a sprite (block atlas name, e.g. minecraft:block/grass_block_top), read once */
    private static Tex texOf(Identifier name) {
        Tex t = TEX.get(name);
        if (t == null) {
            t = read(Minecraft.getInstance().getResourceManager().getResource(Identifier.fromNamespaceAndPath(name.getNamespace(), "textures/" + name.getPath() + ".png")));
            TEX.put(name, t);
            state = "read " + name + (t == NONE ? " (not readable)" : "");
        }
        return t;
    }

    /** the same picture as the vanilla pack of the game has it (the first of the stack of that file, lowest priority first), read once; NONE when the game itself has no such file */
    private static Tex vanillaOf(Identifier name) {
        Tex t = TEXV.get(name);
        if (t == null) {
            List<Resource> stack = Minecraft.getInstance().getResourceManager().getResourceStack(Identifier.fromNamespaceAndPath(name.getNamespace(), "textures/" + name.getPath() + ".png"));
            t = stack.isEmpty() ? NONE : read(Optional.of(stack.get(0)));
            TEXV.put(name, t);
        }
        return t;
    }

    // ------------------------------------------------------------------ the common part

    /**
     * The map block place -> texture place from the corners of the top quad: x, z in 0..1 of the block, u, v in the texture atlas, which are made 0..1 of the sprite with
     * the rectangle su0..su1, sv0..sv1. Any turn or flip of the picture is in it.
     */
    private static boolean fill(Face out, Tex tex, float[] x, float[] z, float[] u, float[] v, float su0, float su1, float sv0, float sv1) {
        if (tex == null || tex == NONE || su1 == su0 || sv1 == sv0) {
            return false;
        }
        final float ku = 1.0f / (su1 - su0);
        final float kv = 1.0f / (sv1 - sv0);
        float best = 0.0f;
        int bi = -1;
        int bj = -1;
        for (int i = 1; i < 4; i++) {
            for (int j = i + 1; j < 4; j++) {
                float det = (x[i] - x[0]) * (z[j] - z[0]) - (z[i] - z[0]) * (x[j] - x[0]);
                if (Math.abs(det) > Math.abs(best)) {
                    best = det;
                    bi = i;
                    bj = j;
                }
            }
        }
        if (bi < 0 || Math.abs(best) < 1.0e-4f) {
            return false;
        }
        final float dxi = x[bi] - x[0];
        final float dzi = z[bi] - z[0];
        final float dxj = x[bj] - x[0];
        final float dzj = z[bj] - z[0];
        final float u0 = (u[0] - su0) * ku;
        final float v0 = (v[0] - sv0) * kv;
        final float dui = (u[bi] - su0) * ku - u0;
        final float duj = (u[bj] - su0) * ku - u0;
        final float dvi = (v[bi] - sv0) * kv - v0;
        final float dvj = (v[bj] - sv0) * kv - v0;
        // [dxi dzi; dxj dzj] * [a1; a2] = [dui; duj]
        out.a1 = (dui * dzj - duj * dzi) / best;
        out.a2 = (dxi * duj - dxj * dui) / best;
        out.a0 = u0 - out.a1 * x[0] - out.a2 * z[0];
        out.b1 = (dvi * dzj - dvj * dzi) / best;
        out.b2 = (dxi * dvj - dxj * dvi) / best;
        out.b0 = v0 - out.b1 * x[0] - out.b2 * z[0];
        out.tex = tex;
        return true;
    }

    /** reads the picture; NONE when it cannot be read */
    private static Tex read(Optional<Resource> res) {
        try {
            if (res.isEmpty()) {
                return NONE;
            }
            BufferedImage img;
            try (InputStream in = res.get().open()) {
                img = ImageIO.read(in);
            }
            if (img == null) {
                return NONE;
            }
            int w = img.getWidth();
            int h = Math.min(img.getHeight(), w);
            if (w < 2 || h < 2) {
                return NONE;
            }
            boolean gray = img.getColorModel().getNumColorComponents() == 1 && !(img.getColorModel() instanceof IndexColorModel);
            Raster raster = img.getRaster();
            boolean hasAlpha = img.getColorModel().hasAlpha();
            float[] r = new float[w * h];
            float[] g = new float[w * h];
            float[] b = new float[w * h];
            double sr = 0.0;
            double sg = 0.0;
            double sb = 0.0;
            long n = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    double cr;
                    double cg;
                    double cb;
                    double ca;
                    if (gray) {
                        // a grey PNG (the grass block of the game is one): take the raw sample, getRGB would run it through a colour conversion and brighten it
                        int bits = Math.max(1, img.getColorModel().getComponentSize(0));
                        double gv = raster.getSample(x, y, 0) / (double) ((1L << bits) - 1);
                        cr = gv;
                        cg = gv;
                        cb = gv;
                        ca = hasAlpha ? raster.getSample(x, y, 1) / (double) ((1L << Math.max(1, img.getColorModel().getComponentSize(1))) - 1) : 1.0;
                    } else {
                        int argb = img.getRGB(x, y);
                        ca = ((argb >>> 24) & 255) / 255.0;
                        cr = ((argb >> 16) & 255) / 255.0;
                        cg = ((argb >> 8) & 255) / 255.0;
                        cb = (argb & 255) / 255.0;
                    }
                    int k = y * w + x;
                    r[k] = (float) cr;
                    g[k] = (float) cg;
                    b[k] = (float) cb;
                    if (ca >= 0.5) {
                        sr += cr;
                        sg += cg;
                        sb += cb;
                        n++;
                    }
                }
            }
            if (n < 4) {
                return NONE;
            }
            float mr = (float) (sr / n);
            float mg = (float) (sg / n);
            float mb = (float) (sb / n);
            if (mr < 0.02f || mg < 0.02f || mb < 0.02f) {
                return NONE;       // (a near black texture has no pattern worth following, and its ratios would explode)
            }
            return new Tex(w, h, r, g, b, mr, mg, mb);
        } catch (Throwable t) {
            return NONE;
        }
    }

    /** a texture made to be tinted by the biome is grey (and not white: snow, concrete are not) */
    private static boolean greyTinted(Tex t) {
        final float mx = Math.max(t.mr, Math.max(t.mg, t.mb));
        final float mn = Math.min(t.mr, Math.min(t.mg, t.mb));
        return mx - mn < 0.05f && (0.30f * t.mr + 0.59f * t.mg + 0.11f * t.mb) < 0.80f;
    }

    /** how much of the colour (not only the brightness) of the level is kept, and how far it may go */
    private static final float LEVEL_CHROMA = 0.5f;
    private static final float LEVEL_MIN = 0.35f;
    private static final float LEVEL_MAX = 1.40f;

    /**
     * Round 45 (the author: 'some resource packs: the grass is much brighter than the ground'): the factors (red, green, blue) for the plain colour of the tufts of one ground block, so that the grass
     * keeps the relation to the ground that it has in vanilla. The grass of the mod is calibrated against the ground of vanilla (a grey texture x the biome colour); a pack changes the ground texture AND the colour
     * of the grass (PackTint: pf), and the two do not have to agree, so the grass was too bright or too dark for the ground of that pack. The colour of the ground as it is seen = the average of its texture (x the biome
     * colour when the model tints it); the same for vanilla; the factor is  seen(pack) / (seen(vanilla) x pf).  It is 1 in vanilla and for a ground only the pack (or a mod) has, and it takes the grass colour of
     * the pack out again (the ground decides). gr, gg, gb = the biome grass colour of the block (0..255), pfr, pfg, pfb = the factor PackTint put into the tuft colour. The brightness is followed fully, the colour half.
     */
    static void level(Face f, int gr, int gg, int gb, float pfr, float pfg, float pfb, float[] out) {
        out[0] = 1.0f;
        out[1] = 1.0f;
        out[2] = 1.0f;
        final Tex t = f.tex;
        final Tex v = f.van;
        if (t == null || v == null || t == NONE || v == NONE) {
            return;
        }
        final float g0 = Math.max(0.02f, gr / 255.0f);
        final float g1 = Math.max(0.02f, gg / 255.0f);
        final float g2 = Math.max(0.02f, gb / 255.0f);
        final boolean vanTinted = (t == v) ? f.tinted : greyTinted(v);   // (the same picture as vanilla: the model is the one of vanilla too)
        final float l0 = t.mr * (f.tinted ? g0 : 1.0f) / (Math.max(0.02f, v.mr * (vanTinted ? g0 : 1.0f)) * Math.max(0.2f, pfr));
        final float l1 = t.mg * (f.tinted ? g1 : 1.0f) / (Math.max(0.02f, v.mg * (vanTinted ? g1 : 1.0f)) * Math.max(0.2f, pfg));
        final float l2 = t.mb * (f.tinted ? g2 : 1.0f) / (Math.max(0.02f, v.mb * (vanTinted ? g2 : 1.0f)) * Math.max(0.2f, pfb));
        final float lum = Math.max(0.05f, 0.30f * l0 + 0.59f * l1 + 0.11f * l2);
        out[0] = Math.max(LEVEL_MIN, Math.min(LEVEL_MAX, lum * (float) Math.pow(l0 / lum, LEVEL_CHROMA)));
        out[1] = Math.max(LEVEL_MIN, Math.min(LEVEL_MAX, lum * (float) Math.pow(l1 / lum, LEVEL_CHROMA)));
        out[2] = Math.max(LEVEL_MIN, Math.min(LEVEL_MAX, lum * (float) Math.pow(l2 / lum, LEVEL_CHROMA)));
    }

    /**
     * The factors (red, green, blue) for the colour of a blade at the place (fx, fz) of its ground block: the texel there (and a little of its four neighbours, so a
     * single pixel does not make a dot) divided by the average of the texture. 1.0 = no change.
     */
    static void ratio(Face f, float fx, float fz, float[] out) {
        final Tex t = f.tex;
        fx = Math.max(0.001f, Math.min(0.999f, fx));
        fz = Math.max(0.001f, Math.min(0.999f, fz));
        float u = f.a0 + f.a1 * fx + f.a2 * fz;
        float v = f.b0 + f.b1 * fx + f.b2 * fz;
        u -= (float) Math.floor(u);
        v -= (float) Math.floor(v);
        final int w = t.w;
        final int h = t.h;
        final int tx = Math.min(w - 1, (int) (u * w));
        final int tz = Math.min(h - 1, (int) (v * h));
        final int xl = tx == 0 ? w - 1 : tx - 1;
        final int xr = tx == w - 1 ? 0 : tx + 1;
        final int zu = tz == 0 ? h - 1 : tz - 1;
        final int zd = tz == h - 1 ? 0 : tz + 1;
        final int c = tz * w + tx;
        final int l = tz * w + xl;
        final int r = tz * w + xr;
        final int up = zu * w + tx;
        final int dn = zd * w + tx;
        final float cr = (t.r[c] * 0.5f + (t.r[l] + t.r[r] + t.r[up] + t.r[dn]) * 0.125f) / t.mr;
        final float cg = (t.g[c] * 0.5f + (t.g[l] + t.g[r] + t.g[up] + t.g[dn]) * 0.125f) / t.mg;
        final float cb = (t.b[c] * 0.5f + (t.b[l] + t.b[r] + t.b[up] + t.b[dn]) * 0.125f) / t.mb;
        final float lum = 0.30f * cr + 0.59f * cg + 0.11f * cb;
        out[0] = Math.max(MIN, Math.min(MAX, 1.0f + (lum + (cr - lum) * CHROMA - 1.0f) * t.gain));
        out[1] = Math.max(MIN, Math.min(MAX, 1.0f + (lum + (cg - lum) * CHROMA - 1.0f) * t.gain));
        out[2] = Math.max(MIN, Math.min(MAX, 1.0f + (lum + (cb - lum) * CHROMA - 1.0f) * t.gain));
        final float wm = WARM * (lum - 1.0f);   // a light texel leans a little yellow, a dark one a little blue-green (a lit and a shaded patch of real grass): a plain grey ground texture gets a hue to follow too
        out[0] = Math.max(MIN, Math.min(MAX, out[0] * (1.0f + wm)));
        out[2] = Math.max(MIN, Math.min(MAX, out[2] * (1.0f - wm)));
    }

    private GroundBlend() {
    }
}
