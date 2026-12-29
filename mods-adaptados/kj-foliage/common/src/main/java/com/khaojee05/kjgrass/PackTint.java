package com.khaojee05.kjgrass;

import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.InputStream;
import java.util.Optional;

/**
 * Takes the colour of the grass from the ACTIVE resource pack. In the game a grass tuft is "texture x biome colour"; the grass
 * of this mod used only the biome colour, so a pack with a brighter, darker or differently coloured grass texture
 * (or a pack that painted the colour into the texture) made no difference. Now the average colour of the pack's
 * {@code block/short_grass} texture, relative to the vanilla one (neutral grey, 145.6 of 255), multiplies the biome colour:
 * vanilla gives exactly x1, a bluish-green pack shifts the tufts bluish-green, a bright one makes them brighter. The biome
 * colour map ({@code colormap/grass.png}) of a pack is already honoured by the biome colour itself.
 * The texture is read once per resource reload (never per block); no Minecraft texture classes are used, only ImageIO.
 */
final class PackTint {
    /** average grey of the vanilla short_grass texture, measured on the 1.21.1 file (opaque pixels) */
    private static final float VANILLA = 145.6f / 255.0f;
    private static final float MIN = 0.55f;
    private static final float MAX = 1.60f;

    /** vanilla texture: the bottom third / the top third of the opaque pixels relative to the whole texture (measured, 1.21.1) */
    private static final float VAN_ROOT = 135.0f / 145.6f;
    private static final float VAN_TIP = 168.0f / 145.6f;

    /** colour of the root / the tip of a tuft relative to the vanilla one (x1 = like vanilla): how the PACK shades its grass up the blade */
    static volatile float rootR = 1.0f, rootG = 1.0f, rootB = 1.0f, tipR = 1.0f, tipG = 1.0f, tipB = 1.0f;

    /** the factor of the pack's grass texture over vanilla that apply() puts into the tuft colour (1 = vanilla); GroundBlend.level takes it out again where the ground decides */
    static volatile float fr = 1.0f;
    static volatile float fg = 1.0f;
    static volatile float fb = 1.0f;
    private static volatile String state = "not read";

    static String state() {
        return state;
    }

    /** Reads the texture of the pack on top (called on every resource reload, on the main thread). */
    static void reload(ResourceManager rm) {
        fr = 1.0f;
        fg = 1.0f;
        fb = 1.0f;
        rootR = rootG = rootB = tipR = tipG = tipB = 1.0f;
        try {
            Optional<Resource> res = rm.getResource(Identifier.fromNamespaceAndPath("minecraft", "textures/block/short_grass.png"));
            if (res.isEmpty()) {
                state = "no short_grass texture";
                return;
            }
            BufferedImage img;
            try (InputStream in = res.get().open()) {
                img = ImageIO.read(in);
            }
            if (img == null) {
                state = "texture not readable";
                return;
            }
            double[] avg = average(img);
            if (avg == null) {
                state = "texture almost empty";
                return;
            }
            // how the pack shades its grass up the blade: bottom third and top third of the texture vs the whole one, relative to vanilla
            rootR = clamp((float) (avg[3] / avg[0]) / VAN_ROOT);
            rootG = clamp((float) (avg[4] / avg[1]) / VAN_ROOT);
            rootB = clamp((float) (avg[5] / avg[2]) / VAN_ROOT);
            tipR = clamp((float) (avg[6] / avg[0]) / VAN_TIP);
            tipG = clamp((float) (avg[7] / avg[1]) / VAN_TIP);
            tipB = clamp((float) (avg[8] / avg[2]) / VAN_TIP);
            fr = clamp((float) (avg[0] / 255.0) / VANILLA);
            fg = clamp((float) (avg[1] / 255.0) / VANILLA);
            fb = clamp((float) (avg[2] / 255.0) / VANILLA);
            state = String.format(java.util.Locale.ROOT, "x%.2f %.2f %.2f, root x%.2f %.2f %.2f, tip x%.2f %.2f %.2f",
                    fr, fg, fb, rootR, rootG, rootB, tipR, tipG, tipB);
        } catch (Throwable t) {
            state = "error: " + t;
            KJGrassClient.LOGGER.warn("Could not read the grass texture of the resource pack", t);
        }
    }

    private static float clamp(float v) {
        return Math.max(MIN, Math.min(MAX, v));
    }

    /**
     * Average r, g, b (0..255) of the pixels that are at least half opaque: [0..2] the whole texture, [3..5] the bottom third
     * (the root), [6..8] the top third (the tip); or null when there are too few. A texture taller than wide (an animation)
     * is read as its first frame.
     */
    private static double[] average(BufferedImage img) {
        int w = img.getWidth();
        int h = Math.min(img.getHeight(), w);
        boolean gray = img.getColorModel().getNumColorComponents() == 1 && !(img.getColorModel() instanceof IndexColorModel);
        Raster raster = img.getRaster();
        boolean hasAlpha = img.getColorModel().hasAlpha();
        double[] sum = new double[9];
        long[] cnt = new long[3];
        int third = Math.max(1, h / 3);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double r;
                double g;
                double b;
                double a;
                if (gray) {
                    // a grey PNG: take the raw sample (getRGB would run it through a colour conversion and brighten it)
                    int bits = Math.max(1, img.getColorModel().getComponentSize(0));
                    double v = raster.getSample(x, y, 0) * 255.0 / ((1L << bits) - 1);
                    r = v;
                    g = v;
                    b = v;
                    a = hasAlpha ? raster.getSample(x, y, 1) * 255.0 / ((1L << Math.max(1, img.getColorModel().getComponentSize(1))) - 1) : 255.0;
                } else {
                    int argb = img.getRGB(x, y);
                    a = (argb >>> 24) & 255;
                    r = (argb >> 16) & 255;
                    g = (argb >> 8) & 255;
                    b = argb & 255;
                }
                if (a < 128.0) {
                    continue;
                }
                sum[0] += r;
                sum[1] += g;
                sum[2] += b;
                cnt[0]++;
                if (y >= h - third) {          // image row 0 is the top of the texture, the last rows are the root
                    sum[3] += r;
                    sum[4] += g;
                    sum[5] += b;
                    cnt[1]++;
                } else if (y < third) {
                    sum[6] += r;
                    sum[7] += g;
                    sum[8] += b;
                    cnt[2]++;
                }
            }
        }
        if (cnt[0] < 8) {
            return null;
        }
        double[] out = new double[9];
        for (int c = 0; c < 3; c++) {
            out[c] = sum[c] / cnt[0];
            // a third with no (or very few) opaque pixels: no gradient information, use the overall colour
            out[3 + c] = cnt[1] >= 4 ? sum[3 + c] / cnt[1] : out[c];
            out[6 + c] = cnt[2] >= 4 ? sum[6 + c] / cnt[2] : out[c];
        }
        return out;
    }

    /** The biome colour x the pack's texture colour (rgb = 0xRRGGBB). Called while meshes are built, on any thread. */
    static int apply(int rgb, boolean on) {
        if (!on) {
            return rgb;
        }
        int r = Math.min(255, Math.round(((rgb >> 16) & 255) * fr));
        int g = Math.min(255, Math.round(((rgb >> 8) & 255) * fg));
        int b = Math.min(255, Math.round((rgb & 255) * fb));
        return (r << 16) | (g << 8) | b;
    }

    /** x factor for the red / green / blue of a tuft at height fraction f (0 root .. 1 tip), when the pack colour is on */
    static float gradR(float f) {
        return rootR + (tipR - rootR) * f;
    }

    static float gradG(float f) {
        return rootG + (tipG - rootG) * f;
    }

    static float gradB(float f) {
        return rootB + (tipB - rootB) * f;
    }

    private PackTint() {
    }
}
