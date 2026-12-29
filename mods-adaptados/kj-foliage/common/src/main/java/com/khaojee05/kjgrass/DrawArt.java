package com.khaojee05.kjgrass;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * DRAW STYLE (DEMO, round 55): the player draws his own grass in the game and it becomes the grass.
 *
 * What is here (the same file in all three versions, nothing of the game in it except the logger):
 * - the CANVAS the player paints on (96 x 64 cells, a plain MASK: brush, eraser, undo; the player only draws the shape),
 * - ONE drawing that is the grass: it is put in every sprite of the Stylized grass (the tall, the medium and the short grass, the moss, near and far),
 * - the SHEETS made from a drawing: the drawing is a tuft of blades standing on the bottom edge; the light and shade (light tip, dark foot) is added by the code, the drawing is only the
 *   shape; every variant of the sprites gets its own shift / size (round 61: no mirror) and (Dense) a second, smaller, darker layer behind it, so the field is not one tuft copied over and over; the sheets are
 *   written over the Stylized sprites of the tuft atlas (a texel is a pure grey, the game puts the grass colour of the biome on it like on every other sheet), with the brightness of the sprite they replace. Round 57: the light is WARM and the shadow COOL (see tone): a texel is not a grey any more but a colour that is multiplied into the grass colour of the biome, so the grass
 *   keeps the colour of the game's own grass and the lit tips lean yellow, the shaded feet lean blue-green. The LOOK of the sheets is Stylized (soft leaf edges) or Pixel (a coarse grid of hard blocks, pixelate),
 * - saving the drawing in config/kjgrass_draw/ (a PNG mask), loading it again when the game starts.
 * The upload of the finished sprite into the block atlas is DrawUpload (one per game version).
 *
 * ROUND 59, MANY TUFTS ON ONE PAPER: the drawing may hold several tufts side by side (separated by at least TUFT_GAP empty columns). The game finds them (findTufts), measures each one's HEIGHT as a part of the paper
 * (rows / 64) and, for every tuft of grass it builds, takes the drawn tuft whose height is nearest to the height of that grass (pickVariant: nearly the whole paper = tall grass, a low tuft = short grass; neighbours
 * in height are mixed a little). The atlas variants 0..7 are shared out among the drawn tufts (variant v shows tuft v * N / 8, sorted from the lowest), each with its own shift / size (round 61: not mirrored).
 *
 * Which tuft uses the art: all the Stylized sprites of the tuft atlas (variants 0..7 of every kind) are made from the drawing, so every tuft of the grass, the short grass and the moss is a drawn tuft (shifted
 * and sized a little differently per variant). NOT verified in the game.
 *
 * ROUND 68, PRESET 2 = READY-MADE ART: when the drawing is exactly Preset 2 the sprites are not made from its cells but copied from assets/kjgrass/draw/preset2_art.png (the clumps of the author's blades, tools/gen_grass2.py): the Style look
 * takes the Stylized sprites, the Pixel look the Pixel sprites of the same clumps (see preset2Art, paintArt). Any other drawing, and Preset 1, is made as below.
 *
 * ROUND 60, THE SAME COLOUR AS THE MOD'S GRASS: every copy of the drawing (the one behind it with Dense too) is one flat shape and the light is one gradient by height over the whole shape (heightLight = the rule of
 * tools/tone_tufts.py), no darker layer behind it (it made the grass look layered and bulging). The density comes from the mesh builder (an even spread of the tufts), not from more copies of the drawing.
 */
public final class DrawArt {
    public static final int CW = 96;
    public static final int CH = 64;
    /** brush sizes (the diameter in cells) the Brush button goes through */
    public static final int[] BRUSHES = {1, 2, 3, 4, 6, 8, 12};

    /** a Pixel block is this many cells wide and high (96 x 64 cells = 24 x 16 blocks, the size of the Pixel grass) */
    private static final int PIX = 4;
    /**
     * THE TONE of the light (round 57, 58): the texel of a drawing is not a grey, it is a tone times the light, and the game multiplies the colour of the grass of the biome into it. So the shadow is COOL (a little more blue-green), the middle is
     * the grass colour itself, and the light is WARM (a little more yellow): a gradient of hue and not only of black and white. The tones are factors of the grass colour, MEASURED on the picture the author called the right gradient (the mean
     * colour of its darkest, middle and lightest green pixels: shadow (41, 63, 39), middle (54, 74, 42), light (66, 91, 38); shadow / middle = (0.90, 1.03, 1.11), light / middle = (1.02, 1.03, 0.77) after the luma is taken out), and then pushed
     * TONE_STRENGTH times as far from the middle: 1 = exactly the measured picture, 0 = no tone (the old grey). Round 57 had 1.5; the author found it a little too vivid beside the grass blocks, so round 58 has 1.
     * Every tone has luma 1, so the light of the sheet (shade) keeps its own job. The SAME tone is baked into the grass tufts that come with the mod (tools/tone_tufts.py, the same numbers: keep them in step).
     */
    private static final float TONE_STRENGTH = 1.0f;
    /**
     * The warm side has its own, lower strength (round 58): the author found the warm tone of the tips too vivid, orange-ish ("the rest is OK"), so the light is pushed only about half as far as the picture shows
     * (blue x0.87 instead of x0.76 at the very tip); the cool shade stays as measured.
     */
    private static final float WARM_STRENGTH = 0.55f;
    private static final float[] TONE_COOL = boost(0.90f, 1.03f, 1.11f, TONE_STRENGTH);
    private static final float[] TONE_MID = {1.0f, 1.0f, 1.0f};
    private static final float[] TONE_WARM = boost(1.02f, 1.03f, 0.77f, WARM_STRENGTH);

    /** a measured tone pushed `strength` times as far from 1 (in the log), then scaled to luma 1 */
    private static float[] boost(float r, float g, float b, float strength) {
        float[] t = {(float) Math.pow(r, strength), (float) Math.pow(g, strength), (float) Math.pow(b, strength)};
        float y = 0.30f * t[0] + 0.59f * t[1] + 0.11f * t[2];
        return new float[] {t[0] / y, t[1] / y, t[2] / y};
    }
    /** the shade (see heightLight) where the tone is fully cool (the foot) and fully warm (the tip): the tone is the one of the light at a height */
    private static final float SHADE_FOOT = 0.78f;
    private static final float SHADE_TIP = 1.18f;

    /** the canvas the player paints on: the same one every time the screen is opened */
    public static final Canvas canvas = new Canvas();
    /** the drawing that is the grass (cells as on the canvas), null = no drawing: the game keeps the generated grass */
    private static byte[] drawing;
    /** the sprite of the atlas with the player's art in it is what the game has now */
    public static boolean active = false;
    private static int lastToken = 0;
    private static boolean failedForToken = false;
    private static boolean loaded = false;
    private static int[] original;
    /** the status line of the screen */
    public static String status = "";

    private DrawArt() {
    }

    // ------------------------------------------------------------------------------------------------------------------------------------ the canvas
    public static final class Canvas {
        public final byte[] px = new byte[CW * CH];
        private final ArrayDeque<byte[]> undo = new ArrayDeque<>();

        public boolean get(int x, int y) {
            return x >= 0 && y >= 0 && x < CW && y < CH && px[y * CW + x] != 0;
        }

        /** call when the mouse goes down: keeps what is there, so Undo can bring it back */
        public void beginStroke() {
            undo.addLast(px.clone());
            while (undo.size() > 40) {
                undo.removeFirst();
            }
        }

        /** call when the mouse goes up: a stroke that changed nothing is not an undo step */
        public void endStroke() {
            if (!undo.isEmpty() && java.util.Arrays.equals(undo.peekLast(), px)) {
                undo.removeLast();
            }
        }

        public void dab(float cx, float cy, float diameter, boolean erase) {
            float r = Math.max(0.5f, diameter * 0.5f);
            int x0 = (int) Math.floor(cx - r), x1 = (int) Math.ceil(cx + r);
            int y0 = (int) Math.floor(cy - r), y1 = (int) Math.ceil(cy + r);
            for (int y = Math.max(0, y0); y <= Math.min(CH - 1, y1); y++) {
                for (int x = Math.max(0, x0); x <= Math.min(CW - 1, x1); x++) {
                    float dx = x + 0.5f - cx, dy = y + 0.5f - cy;
                    if (dx * dx + dy * dy <= r * r || (diameter <= 1.5f && x == (int) Math.floor(cx) && y == (int) Math.floor(cy))) {
                        px[y * CW + x] = erase ? 0 : (byte) 255;
                    }
                }
            }
        }

        public void line(float x0, float y0, float x1, float y1, float diameter, boolean erase) {
            float len = (float) Math.hypot(x1 - x0, y1 - y0);
            int n = Math.max(1, (int) Math.ceil(len / 0.5f));
            for (int i = 0; i <= n; i++) {
                float t = i / (float) n;
                dab(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, diameter, erase);
            }
        }

        public boolean undo() {
            if (undo.isEmpty()) {
                return false;
            }
            System.arraycopy(undo.removeLast(), 0, px, 0, px.length);
            return true;
        }

        public void clear() {
            beginStroke();
            java.util.Arrays.fill(px, (byte) 0);
            endStroke();
        }

        public boolean isEmpty() {
            for (byte b : px) {
                if (b != 0) {
                    return false;
                }
            }
            return true;
        }
    }

    /** true when there is a drawing: only then is the atlas touched */
    public static boolean hasDrawing() {
        loadOnce();
        return drawing != null;
    }

    // ------------------------------------------------------------------------------------------------------------------------------------ files
    private static Path dir() {
        return KJGrassClient.platform.configDir().resolve("kjgrass_draw");
    }

    private static final String FILE = "grass.png";
    /** the files of the first versions (a drawing per class): read when there is no grass.png, and deleted with it */
    private static final String[] OLD_FILES = {"tall.png", "medium.png", "short.png"};

    private static void writeMask(Path p, byte[] m) throws IOException {
        BufferedImage bi = new BufferedImage(CW, CH, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < CH; y++) {
            for (int x = 0; x < CW; x++) {
                bi.setRGB(x, y, m[y * CW + x] != 0 ? 0xFFFFFFFF : 0x00000000);
            }
        }
        Files.createDirectories(p.getParent());
        ImageIO.write(bi, "png", p.toFile());
    }

    private static byte[] readMask(Path p) {
        try {
            if (!Files.exists(p)) {
                return null;
            }
            BufferedImage bi = ImageIO.read(p.toFile());
            if (bi == null || bi.getWidth() != CW || bi.getHeight() != CH) {
                return null;
            }
            byte[] m = new byte[CW * CH];
            boolean any = false;
            for (int y = 0; y < CH; y++) {
                for (int x = 0; x < CW; x++) {
                    boolean on = ((bi.getRGB(x, y) >>> 24) & 255) >= 128;   // (a drawing of the first version of round 57 had colours: any solid pixel is a painted cell)
                    m[y * CW + x] = on ? (byte) 255 : 0;
                    any |= on;
                }
            }
            return any ? m : null;
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not read {}", p, t);
            return null;
        }
    }

    private static void setDrawing(byte[] m) {
        drawing = m;
    }

    /** the drawing the player has now: his file (grass.png, or a file of the first versions), else the preset named in the config (round 58), else null */
    private static byte[] readCurrentDrawing() {
        byte[] d = readMask(dir().resolve(FILE));
        for (int i = 0; d == null && i < OLD_FILES.length; i++) {
            d = readMask(dir().resolve(OLD_FILES[i]));
        }
        GrassConfig cfg = KJGrassClient.config;
        if (d == null && cfg != null && cfg.drawPreset > 0) {
            d = DrawPresets.mask(cfg.drawPreset);
        }
        return d;
    }

    /** reads the drawings of the last time (once) */
    public static void loadOnce() {
        if (loaded) {
            return;
        }
        if (KJGrassClient.config == null) {
            return;   // the config is not read yet: the preset to use is in it, try again later
        }
        loaded = true;
        try {
            byte[] d = readCurrentDrawing();
            setDrawing(d);
            byte[] cv = readMask(dir().resolve("canvas.png"));
            if (cv != null) {
                System.arraycopy(cv, 0, canvas.px, 0, cv.length);
            } else if (d != null) {
                System.arraycopy(d, 0, canvas.px, 0, d.length);   // nothing saved on the canvas: it shows the grass the game has (the preset, for a new player), so it can be drawn on
            }
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not load the drawings", t);
        }
    }

    /** "Reset to defaults": the drawing is read again (his file if he has one, else the preset the config names) */
    public static void reloadDrawing() {
        try {
            setDrawing(readCurrentDrawing());
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not read the drawing again", t);
        }
        failedForToken = false;
    }

    /** puts preset n on the canvas (Undo brings the old canvas back); the game keeps its grass until Apply. Returns a line for the screen. */
    public static String presetToCanvas(int n) {
        byte[] m = DrawPresets.mask(n);
        if (m == null) {
            return "There is no preset " + n + ".";
        }
        canvas.beginStroke();
        System.arraycopy(m, 0, canvas.px, 0, m.length);
        canvas.endStroke();
        return "Preset " + n + " is on the canvas: press Apply to make it the grass.";
    }

    public static void saveCanvas() {
        try {
            writeMask(dir().resolve("canvas.png"), canvas.px);
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not save the canvas", t);
        }
    }

    // ------------------------------------------------------------------------------------------------------------------------------------ the tufts of a drawing (round 59)
    /** two tufts are apart when at least this many empty columns lie between them (blades that touch at the foot, or are one or two columns apart, are one tuft) */
    public static final int TUFT_GAP = 3;
    /** fewer cells than this is a speck, not a tuft: it is left out */
    private static final int TUFT_MIN_CELLS = 8;
    /** the tip of a tuft is shown this far up the height of its sheet (the rest is empty paper): the 52 rows of preset 1 in the 64 rows of the old sheet were 0.81, and the author liked it in the game */
    private static final float TUFT_FILL = 0.85f;
    /** the height in blocks of a tuft that fills the whole paper: grass of 1.24 blocks (the tall grass) wants a tuft of nearly the whole paper, medium grass (0.62) wants half of it */
    private static final float PAPER_BLOCKS = 1.10f;
    /** how far in height (a part of the paper) a tuft may be from the wanted height and still be mixed in: the nearest has weight 1, one SIGMA farther about 0.6, two about 0.14 */
    private static final float PICK_SIGMA = 0.10f;
    /** the sheet of a tuft is at most this wide (x its height) and at least this wide: a one row speck or a single thin blade does not make a hair-thin or a huge sheet */
    private static final float ASPECT_MAX = 4.0f;
    private static final float ASPECT_MIN = 0.30f;
    /** the drawn tufts are shown at most this many (there are 8 variants in the atlas) */
    public static final int MAX_TUFTS = TuftData.VARIANTS;

    /** one tuft of a drawing: its columns x0..x1, its rows top..bottom (inclusive) and how many cells it has */
    public static final class Tuft {
        public final int x0;
        public final int x1;
        public final int top;
        public final int bottom;
        public final int cells;

        Tuft(int x0, int x1, int top, int bottom, int cells) {
            this.x0 = x0;
            this.x1 = x1;
            this.top = top;
            this.bottom = bottom;
            this.cells = cells;
        }

        /** the height of the tuft in rows (from its lowest cell to its tip) */
        public int rows() {
            return bottom - top + 1;
        }

        public int width() {
            return x1 - x0 + 1;
        }

        /** the height as a part of the paper: 1 = the tip reaches the top of the 64 rows */
        public float fraction() {
            return rows() / (float) CH;
        }

        /** a name for the height: how the game will use the tuft (short: the low grass and the moss, medium: the normal grass, tall: the tall grass) */
        public String kind() {
            float f = fraction();
            return f >= 0.70f ? "tall" : (f >= 0.35f ? "medium" : "short");
        }
    }

    /** the tufts of a drawing from left to right (specks of fewer than TUFT_MIN_CELLS cells are left out; if that leaves nothing, the whole drawing is one tuft) */
    public static List<Tuft> findTufts(byte[] m) {
        ArrayList<Tuft> out = new ArrayList<>();
        if (m == null) {
            return out;
        }
        boolean[] col = new boolean[CW];
        for (int y = 0; y < CH; y++) {
            for (int x = 0; x < CW; x++) {
                if (m[y * CW + x] != 0) {
                    col[x] = true;
                }
            }
        }
        int x = 0;
        while (x < CW) {
            if (!col[x]) {
                x++;
                continue;
            }
            int e = x;
            for (int j = x + 1; j < CW; j++) {
                if (col[j]) {
                    e = j;
                } else if (j - e >= TUFT_GAP) {
                    break;
                }
            }
            int top = CH;
            int bottom = -1;
            int cells = 0;
            for (int yy = 0; yy < CH; yy++) {
                for (int xx = x; xx <= e; xx++) {
                    if (m[yy * CW + xx] != 0) {
                        top = Math.min(top, yy);
                        bottom = Math.max(bottom, yy);
                        cells++;
                    }
                }
            }
            if (cells >= TUFT_MIN_CELLS) {
                out.add(new Tuft(x, e, top, bottom, cells));
            }
            x = e + 1;
        }
        if (out.isEmpty()) {
            int x0 = CW, x1 = -1, top = CH, bottom = -1, cells = 0;
            for (int yy = 0; yy < CH; yy++) {
                for (int xx = 0; xx < CW; xx++) {
                    if (m[yy * CW + xx] != 0) {
                        x0 = Math.min(x0, xx);
                        x1 = Math.max(x1, xx);
                        top = Math.min(top, yy);
                        bottom = Math.max(bottom, yy);
                        cells++;
                    }
                }
            }
            if (cells > 0) {
                out.add(new Tuft(x0, x1, top, bottom, cells));
            }
        }
        return out;
    }

    /** the tufts the game uses: the lowest first, at most MAX_TUFTS (when there are more, a spread over the heights is kept) */
    static List<Tuft> tuftsForGame(byte[] m) {
        ArrayList<Tuft> all = new ArrayList<>(findTufts(m));
        all.sort((a, b) -> a.rows() != b.rows() ? Integer.compare(a.rows(), b.rows()) : Integer.compare(a.x0, b.x0));
        if (all.size() <= MAX_TUFTS) {
            return all;
        }
        ArrayList<Tuft> keep = new ArrayList<>();
        for (int i = 0; i < MAX_TUFTS; i++) {
            keep.add(all.get(Math.round(i * (all.size() - 1) / (float) (MAX_TUFTS - 1))));
        }
        return keep;
    }

    /** what the game works from: the heights of the tufts (lowest first), the variants that show each one, and the width : height of the sheet of every variant */
    private static final class Plan {
        final float[] f;
        final int[][] variantsOf;
        final float[] aspect;

        Plan(float[] f, int[][] variantsOf, float[] aspect) {
            this.f = f;
            this.variantsOf = variantsOf;
            this.aspect = aspect;
        }
    }

    /** null = the generated grass is in the game (or a plan is not made yet): the builder then picks the variants as always */
    private static volatile Plan plan;
    /** made by buildSprite, goes live (plan) when the sprite is in the game */
    private static Plan pendingPlan;

    /**
     * Called by the mesh builder for every tuft of grass it makes (a worker thread): the variant to show for a sheet of height ph (blocks). With one drawn tuft (or no drawing) it is the variant the builder
     * picked itself (fallback, random). With several, a drawn tuft is chosen by its height: the one nearest to the height wanted, the others a little less likely; u is a random number 0..1, fallback the random variant.
     */
    static int pickVariant(float ph, float u, int fallback) {
        Plan p = plan;
        if (p == null || p.f.length < 2) {
            return fallback;
        }
        float want = Math.max(0.05f, Math.min(1.0f, ph * TUFT_FILL / PAPER_BLOCKS));
        int n = p.f.length;
        float dmin = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            dmin = Math.min(dmin, Math.abs(p.f[i] - want));
        }
        float inv = 1.0f / (2.0f * PICK_SIGMA * PICK_SIGMA);
        float sum = 0.0f;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(p.f[i] - want);
            sum += (float) Math.exp(-(d * d - dmin * dmin) * inv);
        }
        float r = Math.max(0.0f, Math.min(0.9999f, u)) * sum;
        int t = n - 1;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(p.f[i] - want);
            r -= (float) Math.exp(-(d * d - dmin * dmin) * inv);
            if (r < 0.0f) {
                t = i;
                break;
            }
        }
        int[] vs = p.variantsOf[t];
        float u2 = u * 61.37f + 0.137f;
        u2 -= (float) Math.floor(u2);
        return vs[Math.min(vs.length - 1, (int) (u2 * vs.length))];
    }

    /** true when several tufts are drawn: each has its own proportions and the sheet of a low one is not widened to the width of a normal tuft (see the builder) */
    static boolean ownProportions() {
        Plan p = plan;
        return p != null && p.f.length > 1;
    }

    /** the width : height of the sheet of this variant (the sheet is made as wide as the drawn tuft is, so its pixels stay square); the builder's own aspect when there is no plan */
    static float aspectOf(int variant, float fallback) {
        Plan p = plan;
        if (p == null || variant < 0 || variant >= p.aspect.length) {
            return fallback;
        }
        return p.aspect[variant];
    }

    /** a line for the screen: what the game found in the drawing */
    public static String tuftInfo(byte[] m) {
        List<Tuft> ts = findTufts(m);
        if (ts.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(ts.size()).append(ts.size() == 1 ? " tuft: " : " tufts: ");
        for (int i = 0; i < ts.size(); i++) {
            sb.append(i == 0 ? "" : ", ").append(ts.get(i).kind()).append(' ').append(ts.get(i).rows());
        }
        sb.append(" rows");
        if (ts.size() > MAX_TUFTS) {
            sb.append(" (only ").append(MAX_TUFTS).append(" are used)");
        }
        return sb.toString();
    }

    /** the tuft alone, moved so that its lowest cell is on the bottom edge and it is in the middle of the paper (the sheets are made about the middle of the bottom edge) */
    private static byte[] tuftMask(byte[] m, Tuft t) {
        byte[] o = new byte[CW * CH];
        int sx = Math.round((CW - 1) * 0.5f - (t.x0 + t.x1) * 0.5f);
        int dy = (CH - 1) - t.bottom;
        for (int y = t.top; y <= t.bottom; y++) {
            for (int x = t.x0; x <= t.x1; x++) {
                if (m[y * CW + x] != 0) {
                    int nx = x + sx;
                    int ny = y + dy;
                    if (nx >= 0 && nx < CW && ny >= 0 && ny < CH) {
                        o[ny * CW + nx] = (byte) 255;
                    }
                }
            }
        }
        return o;
    }

    /** the size of a Pixel block (cells) for a tuft: PIX for a tuft that fills the paper, smaller for a low one (it is shown bigger, so its blocks would be huge), never below 1 */
    private static int blockFor(float[] fr) {
        return Math.max(1, Math.min(PIX, Math.round(PIX * fr[3] / CH)));
    }

    /** the part of the paper the sprite of a tuft is made from: {x, y, width, height} in cells. The tuft stands TUFT_FILL of the way up it; a margin at the sides keeps the soft edge and the variants' shifts */
    private static float[] frameOf(Tuft t) {
        int ht = Math.max(6, Math.min(CH, (int) Math.ceil(t.rows() / TUFT_FILL)));
        int wt = Math.min(CW, t.width() + 14);
        if (wt > ASPECT_MAX * ht) {
            ht = Math.min(CH, (int) Math.ceil(wt / ASPECT_MAX));   // (a very low tuft: the sheet is not made flatter than this, the tuft stands lower in it)
        }
        if (wt < ASPECT_MIN * ht) {
            wt = Math.min(CW, (int) Math.ceil(ht * ASPECT_MIN));   // (a very thin tuft: the sheet is not made thinner than this)
        }
        return new float[] {(CW - wt) * 0.5f, CH - ht, wt, ht};
    }

    // ------------------------------------------------------------------------------------------------------------------------------------ the sheets
    private static float smooth(float t) {
        t = Math.max(0.0f, Math.min(1.0f, t));
        return t * t * (3.0f - 2.0f * t);
    }

    /** the soft alpha of a mask: a 3 x 3 blur, then a short ramp, so the edge is smooth like the Stylized sheets but the shape keeps its size */
    private static float[] alphaOf(byte[] m) {
        float[] a = new float[CW * CH];
        float[] t = new float[CW * CH];
        for (int y = 0; y < CH; y++) {
            for (int x = 0; x < CW; x++) {
                float s = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = Math.max(0, Math.min(CW - 1, x + dx));
                        int yy = Math.max(0, Math.min(CH - 1, y + dy));
                        s += (m[yy * CW + xx] != 0 ? 1.0f : 0.0f) * (dx == 0 ? 2 : 1) * (dy == 0 ? 2 : 1);
                    }
                }
                t[y * CW + x] = s / 16.0f;
            }
        }
        for (int i = 0; i < a.length; i++) {
            a[i] = smooth((t[i] - 0.25f) / 0.50f);
        }
        return a;
    }

    /** a tuft whose sheet is lower than this many rows is made bigger in the game: its cells are not blurred first (the blur would melt the thin blades of a few rows into a mound), the resize smooths the edge */
    private static final float SOFT_MIN_ROWS = 38.0f;

    /** the alpha of a mask as it is (1 / 0): the sheet is smoothed later, when it is made into the sprite */
    private static float[] hardAlpha(byte[] m) {
        float[] a = new float[CW * CH];
        for (int i = 0; i < a.length; i++) {
            a[i] = m[i] != 0 ? 1.0f : 0.0f;
        }
        return a;
    }

    /** the light of the foot and of the tip of a tuft (the same numbers as GRAD_FOOT / GRAD_TIP in tools/tone_tufts.py: keep them in step) */
    private static final float GRAD_FOOT = 0.76f;
    private static final float GRAD_TIP = 1.32f;

    /**
     * The light of a sheet by HEIGHT only, THE SAME RULE AS THE GRASS OF THE MOD (tools/tone_tufts.py, flatten): one light per row, from GRAD_FOOT at the lowest solid row to GRAD_TIP at the highest, eased (grad); every cell of a row has
     * the same light whatever is drawn there, so there is no shading inside a blade and no darker or lighter layer (round 60: the darker layers behind made the grass look layered and bulging).
     * A = the alpha of the sheet.
     */
    private static float[] heightLight(float[] A) {
        return heightLight(A, CW, CH);
    }

    private static float[] heightLight(float[] A, int w, int h) {
        int top = h;
        int bottom = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (A[y * w + x] >= 0.5f) {
                    top = Math.min(top, y);
                    bottom = Math.max(bottom, y);
                    break;
                }
            }
        }
        if (bottom < 0) {
            top = 0;
            bottom = h - 1;
        }
        final int n = bottom - top + 1;
        float[] s = new float[w * h];
        for (int y = 0; y < h; y++) {
            float t = Math.max(0.0f, Math.min(1.0f, (bottom - y + 0.5f) / n));
            float v = GRAD_FOOT + (GRAD_TIP - GRAD_FOOT) * smooth(t);
            for (int x = 0; x < w; x++) {
                s[y * w + x] = v;
            }
        }
        return s;
    }

    private static float bil(float[] a, float x, float y) {
        return bil(a, x, y, CW, CH);
    }

    /** the same on an array of w x h (round 65: the high resolution copy of a picture has HI_K x HI_K values to a cell) */
    private static float bil(float[] a, float x, float y, int w, int h) {
        if (x < 0 || y < 0 || x > w - 1 || y > h - 1) {
            int xi = Math.round(x), yi = Math.round(y);
            return xi < 0 || yi < 0 || xi >= w || yi >= h ? 0.0f : a[yi * w + xi];
        }
        int x0 = (int) x, y0 = (int) y, x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
        float fx = x - x0, fy = y - y0;
        return (a[y0 * w + x0] * (1 - fx) + a[y0 * w + x1] * fx) * (1 - fy) + (a[y1 * w + x0] * (1 - fx) + a[y1 * w + x1] * fx) * fy;
    }

    /** puts one copy of the tuft (shifted / scaled about the middle of the bottom edge, never mirrored) into the alpha A of the sheet: a union, the colour is made later (heightLight) */
    private static void layer(float[] A, float[] a0, float dx, float scale) {
        layer(A, a0, dx, scale, CW, CH);
    }

    /** the same on a sheet of w x h (dx in the units of that sheet) */
    private static void layer(float[] A, float[] a0, float dx, float scale, int w, int h) {
        float cx = (w - 1) * 0.5f;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float sx = cx + (x - cx - dx) / scale;
                float sy = (h - 1) + (y - (h - 1)) / scale;
                float a = bil(a0, sx, sy, w, h);
                if (a <= 0.0f) {
                    continue;
                }
                int i = y * w + x;
                A[i] = a + A[i] * (1 - a);
            }
        }
    }

    /**
     * one variant of a drawing: {shade, alpha}, CW x CH (pixel = the Pixel look: see pixelate). The alpha is the drawn shape (every variant shifted / sized a little differently, never mirrored, and with Dense a second, smaller copy
     * behind it); the light is one gradient by height over the whole shape (heightLight): a flat shape with a gradient, as the grass of the mod, no darker or lighter layer.
     */
    private static float[][] variantSheet(byte[] m, int v, boolean dense, boolean pixel, int blk, boolean soft) {
        float[] a0 = soft ? alphaOf(m) : hardAlpha(m);
        float[] A = new float[CW * CH];
        // round 61: NO MIRROR. Every variant (and the copy behind it with Dense) leans the way the author drew it; the variants differ only by their shift and size
        if (dense) {
            layer(A, a0, ((v * 7 + 3) % 11) - 5, 0.80f + 0.04f * ((v >> 1) & 3));
        }
        layer(A, a0, ((v * 5) % 7) - 3, 0.94f + 0.04f * ((v >> 1) % 3));
        float[][] out = {heightLight(A), A};
        if (pixel) {
            pixelate(out, blk);
        }
        return out;
    }

    /**
     * ROUND 65, THE STYLIZED SHEET FROM THE PICTURE AT FULL RESOLUTION (Preset 2, see DrawPresets.hiAlphaFor): the same as variantSheet (the same shifts and sizes per variant, never mirrored, one light by height, but NO copy behind it:
     * Dense would fill the gaps between the blades) but on a sheet of (CW x HI_K) x (CH x HI_K) values: the soft alpha of the picture itself, not its cells, so the blades keep their gaps (no blur, no staircase of cells).
     */
    private static float[][] variantSheetHi(float[] hiTuft, int v, boolean dense) {
        final int k = DrawPresets.HI_K;
        final int w = CW * k;
        final int h = CH * k;
        float[] A = new float[w * h];
        // ONE copy of the picture, whatever Dense says: the smaller copy behind it (Dense) fills the gaps between the blades, and the picture's whole point is that the blades stand apart (the author: 'it is still stuck together')
        layer(A, hiTuft, (((v * 5) % 7) - 3) * k, 0.94f + 0.04f * ((v >> 1) % 3), w, h);
        return new float[][] {heightLight(A, w, h), A};
    }

    /** tuftMask for the high resolution copy: the tuft alone, moved so that its lowest cell is on the bottom edge and it is in the middle of the paper (the same shift in cells as tuftMask, HI_K times as many values) */
    private static float[] tuftMaskHi(float[] hi, Tuft t) {
        final int k = DrawPresets.HI_K;
        final int w = CW * k;
        final int h = CH * k;
        float[] o = new float[w * h];
        final int sx = Math.round((CW - 1) * 0.5f - (t.x0 + t.x1) * 0.5f) * k;
        final int dy = ((CH - 1) - t.bottom) * k;
        final int xa = Math.max(0, (t.x0 - 1) * k);
        final int xb = Math.min(w, (t.x1 + 2) * k);   // (one cell of margin: the soft edge of the picture is a little wider than its cells)
        final int ya = Math.max(0, (t.top - 1) * k);
        final int yb = Math.min(h, (t.bottom + 2) * k);
        for (int y = ya; y < yb; y++) {
            for (int x = xa; x < xb; x++) {
                float a = hi[y * w + x];
                if (a <= 0.0f) {
                    continue;
                }
                int nx = x + sx;
                int ny = y + dy;
                if (nx >= 0 && nx < w && ny >= 0 && ny < h) {
                    o[ny * w + nx] = Math.min(1.0f, a * 1.2f);   // (a thin blade that covers a third of a texel is kept: the game cuts the texture at one half)
                }
            }
        }
        return o;
    }

    /**
     * The Pixel look: the sheet is cut into blocks of blk x blk cells (PIX = 4: 24 x 16 blocks; a small tuft, made bigger in the game, gets smaller blocks, see blockFor); a block is solid when 40% of it is covered and has one of a few steps of light, so the edge is a hard staircase and the shade goes in
     * bands like the Pixel grass. A blade thinner than one block is lost (draw the blades 2 cells thick or more for the Pixel look).
     */
    private static void pixelate(float[][] sh, int blk) {
        for (int by = 0; by < CH; by += blk) {
            for (int bx = 0; bx < CW; bx += blk) {
                double sa = 0, ss = 0;
                int n = 0;
                for (int yy = by; yy < Math.min(CH, by + blk); yy++) {
                    for (int xx = bx; xx < Math.min(CW, bx + blk); xx++) {
                        int i = yy * CW + xx;
                        float a = sh[1][i];
                        sa += a;
                        ss += sh[0][i] * a;
                        n++;
                    }
                }
                boolean solid = sa / n >= 0.40;
                float shade = sa > 1e-6 ? (float) (ss / sa) : 1.0f;
                shade = Math.round(shade / 0.12f) * 0.12f;
                for (int yy = by; yy < Math.min(CH, by + blk); yy++) {
                    for (int xx = bx; xx < Math.min(CW, bx + blk); xx++) {
                        int i = yy * CW + xx;
                        sh[0][i] = shade;
                        sh[1][i] = solid ? 1.0f : 0.0f;
                    }
                }
            }
        }
    }

    /**
     * The part fr = {x, y, w, h} (cells) of a sheet {shade, alpha} made into (dw x dh) texels: every texel takes the average of a few bilinear samples spread over the box it covers (one sample when the texel is smaller than a cell,
     * so a small tuft stays smooth when it is made bigger; the whole box when it is bigger).
     */
    private static float[][] resizeFrame(float[][] sheet, float[] fr, int dw, int dh) {
        return resizeFrame(sheet, fr, dw, dh, CW, CH);
    }

    /** the same for a sheet of w x h whose frame fr is in the units of that sheet (round 65) */
    private static float[][] resizeFrame(float[][] sheet, float[] fr, int dw, int dh, int w, int h) {
        final float[] a = sheet[1];
        final float[] ps = new float[a.length];
        for (int i = 0; i < ps.length; i++) {
            ps[i] = sheet[0][i] * a[i];
        }
        final float sx = fr[2] / dw;
        final float sy = fr[3] / dh;
        final float k = (float) Math.min(4.0, Math.sqrt(Math.max(1.0f, 1.0f / sx) * Math.max(1.0f, 1.0f / sy)));
        final int nx = Math.max(1, (int) Math.ceil(sx));
        final int ny = Math.max(1, (int) Math.ceil(sy));
        float[] sh = new float[dw * dh];
        float[] al = new float[dw * dh];
        for (int j = 0; j < dh; j++) {
            for (int i = 0; i < dw; i++) {
                double sa = 0;
                double sp = 0;
                for (int b = 0; b < ny; b++) {
                    float v = fr[1] + (j + (b + 0.5f) / ny) * sy - 0.5f;
                    for (int c = 0; c < nx; c++) {
                        float u = fr[0] + (i + (c + 0.5f) / nx) * sx - 0.5f;
                        sa += bil(a, u, v, w, h);
                        sp += bil(ps, u, v, w, h);
                    }
                }
                float av = (float) (sa / (nx * ny));
                if (k > 1.1f) {
                    av = smooth((av - 0.5f) * k + 0.5f);   // (made bigger, the soft edge of a cell would be many texels wide: it is drawn as sharp as it is at the size of the paper)
                }
                al[j * dw + i] = av;
                sh[j * dw + i] = sa > 1e-6 ? (float) (sp / sa) : 1.0f;
            }
        }
        return new float[][] {sh, al};
    }

    /** the tone (red, green, blue factors) of a light 0 (the foot: cool) .. 1 (the tip: warm): cool -> the grass colour -> warm, each step eased */
    static float[] toneAt(float shade) {
        float t = Math.max(0.0f, Math.min(1.0f, (shade - SHADE_FOOT) / (SHADE_TIP - SHADE_FOOT)));
        float[] a;
        float[] b;
        float u;
        if (t < 0.5f) {
            a = TONE_COOL;
            b = TONE_MID;
            u = smooth(t / 0.5f);
        } else {
            a = TONE_MID;
            b = TONE_WARM;
            u = smooth((t - 0.5f) / 0.5f);
        }
        return new float[] {a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u};
    }

    private static int[] original() throws IOException {
        if (original == null) {
            try (InputStream in = DrawArt.class.getResourceAsStream("/assets/kjgrass/textures/tuft_atlas.png")) {
                if (in == null) {
                    throw new IOException("tuft_atlas.png is not in the mod");
                }
                BufferedImage bi = ImageIO.read(in);
                if (bi == null || bi.getWidth() != TuftData.W || bi.getHeight() != TuftData.H) {
                    throw new IOException("tuft_atlas.png has an unexpected size");
                }
                original = bi.getRGB(0, 0, TuftData.W, TuftData.H, null, 0, TuftData.W);
            }
        }
        return original;
    }

    // ------------------------------------------------------------------------------------------------------------------------------------ Preset 2: the ready-made art (round 68)
    private static int[] preset2Art;
    private static boolean preset2ArtTried;

    /**
     * ROUND 68, PRESET 2 IS THE NEW GRASS OF THE AUTHOR'S BLADES AS READY-MADE SPRITES (tools/gen_grass2.py writes assets/kjgrass/draw/preset2_art.png: the same layout as the tuft atlas, only the new sprites in it).
     * The author: 'I like these grasses very much ... use them as Preset 2' - the blades of his picture arranged into clumps (every variant its own arrangement), the colour the mod's own (one light by height, then the
     * warm / cool tone), blades apart, and much finer texels than the cells of the paper can give (the Stylized sheets 288 x 192, the Pixel ones 72 x 48 / 144 x 96, the little and far ones finer too).
     * null when the file is not in the mod or has another size: Preset 2 is then made from its cells (and the picture at full resolution) as in round 65.
     */
    private static synchronized int[] preset2Art() {
        if (!preset2ArtTried) {
            preset2ArtTried = true;
            try (InputStream in = DrawArt.class.getResourceAsStream("/assets/kjgrass/draw/preset2_art.png")) {
                if (in != null) {
                    BufferedImage bi = ImageIO.read(in);
                    if (bi != null && bi.getWidth() == TuftData.W && bi.getHeight() == TuftData.H) {
                        preset2Art = bi.getRGB(0, 0, TuftData.W, TuftData.H, null, 0, TuftData.W);
                    } else {
                        KJGrassClient.LOGGER.warn("Draw: preset2_art.png has an unexpected size: Preset 2 is made from its cells");
                    }
                }
            } catch (Throwable t) {
                KJGrassClient.LOGGER.warn("Draw: could not read preset2_art.png: Preset 2 is made from its cells", t);
            }
        }
        return preset2Art;
    }

    /** the kinds the art paints: {the Stylized kind it is painted into, the kind of the art for the Stylized look, the kind of the art for the Pixel look}; the moss (S_CROP + 3) keeps the mod's own sprite */
    private static final int[][] ART_KINDS = {
            {TuftData.S_FULL, TuftData.S_FULL, TuftData.K_FULL},
            {TuftData.S_MID, TuftData.S_MID, TuftData.K_MID},
            {TuftData.S_FAR, TuftData.S_FAR, TuftData.K_FAR},
            {TuftData.S_CROP, TuftData.S_CROP, TuftData.K_CROP},               // 5 rows
            {TuftData.S_CROP + 1, TuftData.S_CROP + 1, TuftData.K_CROP + 2},   // 7 rows
            {TuftData.S_CROP + 2, TuftData.S_CROP + 2, TuftData.K_CROP + 5},   // 10 rows
            {TuftData.S_MIDS, TuftData.S_MIDS, TuftData.K_MIDS}};

    /** every sprite of ART_KINDS (all 8 variants) = the art of its kind (the Pixel look takes the Pixel sprites: a texel of them is a block of the Stylized sprite, the sizes are whole multiples), texel by texel (nearest) */
    private static void paintArt(int[] out, int[] art, boolean pixel) {
        for (int[] k : ART_KINDS) {
            for (int v = 0; v < TuftData.VARIANTS; v++) {
                int[] d = TuftData.PX[TuftData.region(v, k[0])];
                int[] s = TuftData.PX[TuftData.region(v, pixel ? k[2] : k[1])];
                for (int y = 0; y < d[3]; y++) {
                    int sy = Math.min(s[3] - 1, y * s[3] / d[3]);
                    for (int x = 0; x < d[2]; x++) {
                        int sx = Math.min(s[2] - 1, x * s[2] / d[2]);
                        out[(d[1] + y) * TuftData.W + d[0] + x] = art[(s[1] + sy) * TuftData.W + s[0] + sx];
                    }
                }
            }
        }
    }

    /** the mean light (shade = grey / 255 x SMAX) of the solid texels of a kind, over some variants of the ORIGINAL sprite */
    private static double meanShade(int[] sprite, int kind, int v0, int nv) {
        double s = 0;
        long n = 0;
        for (int v = v0; v < v0 + nv; v++) {
            int[] r = TuftData.PX[TuftData.region(v, kind)];
            for (int y = r[1]; y < r[1] + r[3]; y++) {
                for (int x = r[0]; x < r[0] + r[2]; x++) {
                    int p = sprite[y * TuftData.W + x];
                    if (((p >>> 24) & 255) >= 128) {
                        // (the luma: the tufts of the atlas carry a tone since round 58, so the red channel alone is no longer the light)
                        s += (0.30 * ((p >> 16) & 255) + 0.59 * ((p >> 8) & 255) + 0.11 * (p & 255)) / 255.0 * TuftData.SMAX;
                        n++;
                    }
                }
            }
        }
        return n > 0 ? s / n : 0.8;
    }

    /**
     * the whole tuft sprite (TuftData.W x H, ARGB) with the drawing painted into it (the generated sprite when there is no drawing). Round 59: every drawn tuft (findTufts) has its own sheet: it is moved to the
     * middle of the bottom edge, made into the 8 variants and the part of the paper around it (frameOf) is made into the sprite of every kind. The plan the builder works from (pickVariant, aspectOf) is made here too
     * and goes live when the sprite is in the game.
     */
    public static int[] buildSprite(boolean dense, boolean pixel) throws IOException {
        int[] base = original();
        int[] out = base.clone();
        final byte[] m = drawing;
        pendingPlan = null;
        if (m != null) {
            // round 68: the drawing IS Preset 2 (not one cell changed): the ready-made art of the author's blades, no plan (the builder picks the variants and the proportions as it always does)
            if (DrawPresets.isPreset(m, 2)) {
                final int[] art = preset2Art();
                if (art != null) {
                    paintArt(out, art, pixel);
                    return out;
                }
            }
            List<Tuft> ts = tuftsForGame(m);
            final int nt = ts.size();
            if (nt == 0) {
                return out;
            }
            int[] kinds = {TuftData.S_FULL, TuftData.S_MID, TuftData.S_FAR, TuftData.S_CROP, TuftData.S_CROP + 1, TuftData.S_CROP + 2, TuftData.S_CROP + 3, TuftData.S_MIDS};
            final int v0 = 0;
            final int nv = TuftData.VARIANTS;
            final int[] tuftOf = new int[nv];
            final byte[][] tm = new byte[nt][];
            final float[][] fr = new float[nt][];
            // round 65: the Stylized look of Preset 2 (the drawing is exactly that preset) is made from the picture at full resolution
            final float[] hiAll = pixel ? null : DrawPresets.hiAlphaFor(m, 2);
            final float[][] tmHi = hiAll != null ? new float[nt][] : null;
            for (int t = 0; t < nt; t++) {
                tm[t] = tuftMask(m, ts.get(t));
                fr[t] = frameOf(ts.get(t));
                if (tmHi != null) {
                    tmHi[t] = tuftMaskHi(hiAll, ts.get(t));
                }
            }
            final int hk = hiAll != null ? DrawPresets.HI_K : 1;
            float[][][] sheets = new float[nv][][];
            float[] aspect = new float[nv];
            for (int i = 0; i < nv; i++) {
                tuftOf[i] = Math.min(nt - 1, i * nt / nv);
                sheets[i] = tmHi != null ? variantSheetHi(tmHi[tuftOf[i]], v0 + i, dense)
                        : variantSheet(tm[tuftOf[i]], v0 + i, dense, pixel, blockFor(fr[tuftOf[i]]), fr[tuftOf[i]][3] >= SOFT_MIN_ROWS);
                aspect[i] = fr[tuftOf[i]][2] / fr[tuftOf[i]][3];
            }
            float[] fh = new float[nt];
            int[][] variantsOf = new int[nt][];
            for (int t = 0; t < nt; t++) {
                fh[t] = ts.get(t).fraction();
                int cnt = 0;
                for (int i = 0; i < nv; i++) {
                    cnt += tuftOf[i] == t ? 1 : 0;
                }
                variantsOf[t] = new int[Math.max(1, cnt)];
                int k = 0;
                for (int i = 0; i < nv; i++) {
                    if (tuftOf[i] == t) {
                        variantsOf[t][k++] = v0 + i;
                    }
                }
                if (cnt == 0) {
                    variantsOf[t][0] = Math.min(nv - 1, t * nv / nt);   // (cannot happen: nt <= nv gives every tuft a variant)
                }
            }
            pendingPlan = new Plan(fh, variantsOf, aspect);
            for (int kind : kinds) {
                int[] r0 = TuftData.PX[TuftData.region(v0, kind)];
                float[][][] rs = new float[nv][][];
                double mine = 0;
                long n = 0;
                for (int i = 0; i < nv; i++) {
                    final float[] f0 = fr[tuftOf[i]];
                    rs[i] = tmHi != null ? resizeFrame(sheets[i], new float[] {f0[0] * hk, f0[1] * hk, f0[2] * hk, f0[3] * hk}, r0[2], r0[3], CW * hk, CH * hk)
                            : resizeFrame(sheets[i], f0, r0[2], r0[3]);
                    if (pixel) {
                        for (int j = 0; j < rs[i][1].length; j++) {
                            rs[i][1][j] = rs[i][1][j] >= 0.5f ? 1.0f : 0.0f;   // (the Pixel look: a texel is solid or empty, no soft edge)
                        }
                    }
                    for (int j = 0; j < rs[i][0].length; j++) {
                        if (rs[i][1][j] >= 0.5f) {
                            mine += rs[i][0][j];
                            n++;
                        }
                    }
                }
                if (n == 0) {
                    continue;
                }
                float k = (float) (meanShade(base, kind, v0, nv) / (mine / n));
                for (int i = 0; i < nv; i++) {
                    int[] r = TuftData.PX[TuftData.region(v0 + i, kind)];
                    for (int y = 0; y < r[3]; y++) {
                        for (int x = 0; x < r[2]; x++) {
                            int idx = y * r[2] + x;
                            float a = rs[i][1][idx];
                            int ai = Math.max(0, Math.min(255, Math.round(a * 255.0f)));
                            float gf = rs[i][0][idx] * k / TuftData.SMAX;   // the light of the texel, about 0 .. 1 (the grey of the sprite it replaces)
                            int rr, gg, bb;
                            if (ai < 2) {
                                rr = gg = bb = 128;
                            } else {
                                // warm light, cool shade: the texel is the tone of its light times the light (the game multiplies the grass colour of the biome into it)
                                float[] tn = toneAt(rs[i][0][idx]);
                                rr = Math.max(0, Math.min(255, Math.round(gf * tn[0] * 255.0f)));
                                gg = Math.max(0, Math.min(255, Math.round(gf * tn[1] * 255.0f)));
                                bb = Math.max(0, Math.min(255, Math.round(gf * tn[2] * 255.0f)));
                            }
                            out[(r[1] + y) * TuftData.W + r[0] + x] = (ai << 24) | (rr << 16) | (gg << 8) | bb;
                        }
                    }
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------------------------------ the game
    /** true when Draw is the style the player chose (it is drawn with the Stylized sheets) */
    public static boolean wanted() {
        GrassConfig cfg = KJGrassClient.config;
        return cfg != null && cfg.drawStyle && !cfg.pixelStyle;
    }

    /**
     * Makes the drawing on the canvas THE grass and puts the art in the game: the style is switched to Draw, the sprite of the atlas is patched. Returns a line for the screen.
     * Must be called on the render thread (the upload).
     */
    public static String assign(boolean dense, boolean pixel) {
        loadOnce();
        if (canvas.isEmpty()) {
            return "The canvas is empty: draw a tuft of grass first (blades standing on the bottom edge).";
        }
        setDrawing(canvas.px.clone());
        try {
            writeMask(dir().resolve(FILE), drawing);
            for (String f : OLD_FILES) {
                Files.deleteIfExists(dir().resolve(f));
            }
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not save {}", FILE, t);
        }
        saveCanvas();
        KJGrassClient.LOGGER.info("Draw: Apply: the drawing is the grass now");
        GrassConfig cfg = KJGrassClient.config;
        cfg.pixelStyle = false;
        cfg.drawStyle = true;
        cfg.drawDense = dense;
        cfg.drawPixel = pixel;
        cfg.save();
        failedForToken = false;
        boolean ok = applyToGame();
        KJGrassClient.manager.markAllDirty();
        String info = tuftInfo(drawing);
        return ok ? "Applied: the grass now uses your drawing (" + (info.isEmpty() ? "Draw style" : info) + ")." : "Could not put the drawing into the game's texture (see logs/latest.log). The game's own grass is unchanged.";
    }

    /** the Look and Dense buttons of the panel: remembers them and, when drawings are in the game, makes the sprite again with them */
    public static void restyle(boolean dense, boolean pixel) {
        GrassConfig cfg = KJGrassClient.config;
        cfg.drawDense = dense;
        cfg.drawPixel = pixel;
        cfg.save();
        loadOnce();
        if (wanted()) {
            failedForToken = false;
            if (hasDrawing()) {
                applyToGame();
            }
            KJGrassClient.manager.markAllDirty();   // (the clover, ferns, ginger ... follow the Look too, so the chunks are built again even when there is no drawing)
        }
    }

    /** removes the drawing (the grass goes back to the generated look): his file AND the preset (drawPreset = 0), and the style goes back to Stylized (Draw has nothing to show) */
    public static String remove() {
        loadOnce();
        setDrawing(null);
        GrassConfig cfg = KJGrassClient.config;
        cfg.drawPreset = 0;
        cfg.drawStyle = false;
        cfg.pixelStyle = false;
        cfg.save();
        try {
            Files.deleteIfExists(dir().resolve(FILE));
            for (String f : OLD_FILES) {
                Files.deleteIfExists(dir().resolve(f));
            }
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not delete the drawing", t);
        }
        failedForToken = false;
        KJGrassClient.LOGGER.info("Draw: removed the drawing");
        tick();
        KJGrassClient.manager.markAllDirty();
        return "Removed: the grass is the normal Stylized grass again (the game reloads its resources once, like F3+T). Preset 1 / 2 and Apply bring a drawing back.";
    }

    public static boolean applyToGame() {
        try {
            loadOnce();
            int[] sprite = buildSprite(KJGrassClient.config.drawDense, KJGrassClient.config.drawPixel);
            boolean ok = DrawUpload.upload(sprite, TuftData.W, TuftData.H);
            plan = ok ? pendingPlan : null;   // (the builder picks the tufts by their height only while their sprite is in the game)
            active = ok;
            lastToken = DrawUpload.token();
            failedForToken = !ok;
            KJGrassClient.LOGGER.info("Draw: the drawing is {} the game's atlas (dense {}; look {})", ok ? "now in" : "NOT put into", KJGrassClient.config.drawDense, KJGrassClient.config.drawPixel ? "Pixel" : "Stylized");
            return ok;
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not apply the drawings", t);
            plan = null;
            failedForToken = true;
            lastToken = DrawUpload.token();
            return false;
        }
    }

    /**
     * ROUND 71, LEAVING THE DRAW STYLE: the generated sprite used to be uploaded into the atlas again (its own mip levels), and the grass then showed dark edges that were gone after F3+T (the author tested it): the atlas
     * made this way was not the one the game makes. Now the game makes its atlas again itself, the way F3+T does (one resource reload), so the grass is exactly the grass of a fresh start. The reload also makes a new
     * sprite object, so tick() sees a new token afterwards and everything (meshes, plan) starts clean. NOT verified in the game.
     */
    private static void revertGame() {
        active = false;
        plan = null;
        try {
            DrawUpload.reloadResources();
            KJGrassClient.LOGGER.info("Draw: left the Draw style: the game builds its atlas again itself (one resource reload, like F3+T)");
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: could not reload the resources (F3+T does the same by hand)", t);
        }
    }

    /**
     * Called every few ticks by the grass manager and when the style button is pressed: puts the player's art in the atlas while the Draw style is on, and when it is switched off the game rebuilds its own atlas (one resource reload, like F3+T).
     * A resource reload makes a fresh atlas (the sprite is a new object): the art is put in again.
     */
    public static void tick() {
        try {
            int tok = DrawUpload.token();
            if (tok == 0) {
                return;   // the tuft sprite is not found (yet)
            }
            if (wanted() && hasDrawing()) {
                if (tok != lastToken) {
                    failedForToken = false;
                    active = false;
                    plan = null;
                }
                if (!active && !failedForToken) {
                    applyToGame();
                }
            } else {
                // not the Draw style, or Draw without any drawing: the atlas keeps the generated sprite (or the game rebuilds it: revertGame)
                if (tok != lastToken) {
                    active = false;   // a fresh atlas: it has the generated sprite
                    plan = null;
                    lastToken = tok;
                }
                if (active) {
                    revertGame();
                }
            }
        } catch (Throwable t) {
            KJGrassClient.LOGGER.warn("Draw: tick failed", t);
        }
    }
}
