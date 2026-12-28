package com.khaojee05.kjgrass;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Builds the grass blades of one 16x16 chunk column. Runs on a worker thread.
 * <p>
 * Blades are thin tapered strips with random yaw / lean / height, rooted on the top face of every grass block
 * (and a little over the edge onto neighbouring solid blocks, like grass growing along road seams).
 * Height follows how open to the sky the spot is: forest floor = short ground grass, open field = tall.
 * Vertex layout: POSITION (relative to the chunk origin), COLOR (biome grass colour with variation),
 * UV0 = (height fraction along the blade 0..1, blade height in blocks + 4 * keep rank), UV2 = lightmap coordinates.
 */
public final class GrassMeshBuilder {
    /**
     * Detail levels LOD0..LOD4 + imposter. Every level keeps the first KEEP[tier] of the 16 keep ranks of a tuft (the tufts are
     * the same ones at every level, so nothing moves when a column changes level: the shader shrinks the dropped ranks away,
     * slowly and far from the player, before that happens). LOD0..LOD2 keep every tuft: near the player nothing is ever removed.
     * Distances: see GrassConfig.tierBoundary.
     */
    public static final int TIER_NEAR = 0;     // LOD0: 24x16 mask (finer for tall tufts), all 16 ranks, two crossed sheets (ranks 0..7)
    public static final int TIER_LITE = 1;     // LOD1: 12x8 mask, all 16 ranks, two sheets for ranks 0..7
    public static final int TIER_MID = 2;      // LOD2: 6x4 mask, all 16 ranks, one sheet
    public static final int TIER_MIDFAR = 3;   // LOD3: 6x4 mask, ranks 0..9, tufts 1.2x wider
    public static final int TIER_FAR = 4;      // LOD4: 6x4 mask, ranks 0..4, 1.6x wider (+ imposters that grow in at the far end)
    public static final int TIER_IMP = 5;      // imposter: one flat tapered quad on every few blocks, no pixels
    /** how many of the 16 ranks each level keeps (must match the rank classes in WindCode.FADE) */
    static final int[] KEEP = {16, 16, 16, 10, 5, 0};
    /** fewer tufts: the ones that are kept get wider, so the ground does not look bare (planes and tufts are fewer too) */
    private static final float[] WMUL = {1.0f, 1.0f, 1.0f, 1.2f, 1.6f, 1.0f};

    /** the finished column: 28 byte vertices (KjGpu.GRASS_FORMAT), position 0 .. limit; give it back with {@link #release} once it is uploaded */
    public record Result(ByteBuffer data, int minY, int maxY, int vertices, ByteBuffer rest) {
        Result(ByteBuffer data, int minY, int maxY, int vertices) {
            this(data, minY, maxY, vertices, null);
        }
    }

    // vertex buffers are big and rebuilt often: reuse them instead of allocating fresh direct memory every time
    private static final java.util.concurrent.ConcurrentLinkedQueue<ByteBuffer> POOL = new java.util.concurrent.ConcurrentLinkedQueue<>();

    private static ByteBuffer acquire() {
        ByteBuffer b = POOL.poll();
        if (b == null) {
            b = ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.nativeOrder());
        }
        b.clear();
        return b;
    }

    /** gives a finished rest-pose buffer back (call once it has been uploaded or thrown away) */
    static void release(ByteBuffer b) {
        if (b != null && b.capacity() >= (1 << 20) && b.capacity() <= (96 << 20) && POOL.size() < 6) {   // (the exact-size buffers of the pack mode stay out of the pool)
            b.clear();
            POOL.offer(b);
        }
    }

    private static final class Rng {
        int s;

        Rng(int seed) {
            s = seed == 0 ? 0x9E3779B9 : seed;
            next();
            next();
        }

        float next() {
            s ^= s << 13;
            s ^= s >>> 17;
            s ^= s << 5;
            return (s >>> 8) * (1.0f / 16777216.0f);
        }
    }


    // The tuft silhouette (drawn by hand as an alpha mask), turned into pixel geometry. '#' = solid pixel.
    private static final String[] MASK_NEAR = {
            ".........#..............",
            ".........##.............",
            ".....##...##......#.....",
            "......##..##.....##.....",
            ".......#..##.....##.....",
            ".......#..##......#.....",
            "#......#..##.#....##..#.",
            "#..#...#..##..#...##..#.",
            "#..#.#.#..##..##..##..##",
            ".#.#.###..##..##...#.###",
            ".#.#.##..###.###...#.###",
            ".###.##.####.###..#####.",
            "..####.#####.###.######.",
            "..##########.###.#####..",
            "...#############.####...",
            ".....##########.###.....",
    };
    private static final String[] MASK_MID = {
            "............",
            "...#.#......",
            "...#.#...#..",
            "...#.#...#..",
            "...#.#.#.#.#",
            ".#######.###",
            ".##########.",
            ".##########.",
    };
    private static final String[] MASK_FAR = {
            "......",
            "......",
            ".###.#",
            ".####.",
    };
    /** average blade height in blocks: under trees / in the open */
    private static final float HEIGHT_SHADE = 0.30f;
    private static final float HEIGHT_OPEN = 0.58f;
    private static final float BRIGHTNESS = 0.684f;   // (1.1.0 round 15e: 0.72 x 0.95, the grass was a little too bright; round 18 tried 0.6156 and it was too dark: back to 0.684)
    /**
     * shader packs light the grass themselves (sun, shadows, ambient), so the colour must not be pre-darkened as well. It is as bright as the
     * game's own grass block (the same number as BRIGHTNESS): 1.0 was a good third brighter than the block, and the biggest channel clipped at 255.
     */
    private static final float PACK_BRIGHTNESS = 0.684f;
    /** pixel-art colour ramp: dark at the root, up to the tip (as a smooth function of height, see rampAt) */
    private static final float[] PIXEL_RAMP = {0.50f, 0.60f, 0.72f, 0.85f, 0.97f, 1.07f};
    private static final float[] BAND_EDGE = {0.0f, 0.10f, 0.22f, 0.36f, 0.52f, 0.72f, 1.0f};
    /** every tuft picks one of these differently coloured copies of the mask */
    private static final int VARIANTS = 8;
    /**
     * Round 54, BOTH styles (the author's reference picture: a carpet of small leaf FANS with saw-edged leaves, stacked in tiers like shingles; "put many of them in ONE mesh, not many meshes"; "the tall ones stay as
     * they were"): the small tufts, the lower medium tufts (and the moss tufts far away) are CLUMP CARDS: a tuft = two crossed plates, each plate one sheet of 2.4 : 1 that carries many fans in 3 .. 5 tiers (the atlas
     * sheets Stylized S_CROP + 2 / S_MIDS, Pixel K_CROP + 5 / K_MIDS, drawn by tools/paint_fans.py), 0.34 .. 0.68 high. A tuft (by its own height) lower than GROUND_PH_LO is a card, one taller than GROUND_PH_HI is a
     * tall tuft (the generated sheet, as before round 54), between them by chance, so the tall grass grows out of the cards little by little. The moss tufts NEAR are the old moss (see MOSS_OLD_SHARE).
     */
    private static final float GROUND_PH_LO = 0.70f;
    /** round 54 (the author's reference: a carpet of small leaf FANS in tiers, 'many in ONE mesh', 'the grass was too short'): a clump card is ONE plate of 2.4 : 1 that carries many fans (the sheet is drawn by tools/paint_fans.py), 0.34 .. 0.68 high by the height of its tuft */
    private static final float GROUND_ASPECT = 2.4f;
    /** round 54: MASTER SWITCH of the clump cards (the small tufts, the lower medium tufts, the far moss, the grass on dirt). FALSE = the grass is exactly as before round 54 (the generated sheets, the old moss, nothing on dirt): the
     *  looks tried in round 54 (blades of the author in tiers, saw-edged fans) were not what the author wanted, so the cards wait for a tile the author paints (see CHANGELOG). The code stays. */
    private static final boolean GROUND_CARDS = false;
    private static final float GROUND_H0 = 0.34f;
    private static final float GROUND_H1 = 0.34f;
    private static final float GROUND_PH_HI = 1.00f;
    /** pixel style: colour is snapped to this step, so the shading stays pixel-art (a limited palette) */
    private static final float SHADE_STEP = 0.16f;
    /** extra brightness at the very tip of a leaf (only the top 1-2 pixel rows of a leaf, and only in the upper half: every palette change costs quads) */
    private static final float TIP_HIGHLIGHT = 0.20f;

    // (the tables are declared after the constants above: they are needed while these are built)
    /** per tier and colour variant: the mask cut into pixel quads */
    private static final float[][][][] RUNS_NEAR = runTable(MASK_NEAR, 2);
    private static final float[][][][] RUNS_MID = runTable(MASK_MID, 2);
    private static final float[][][][] RUNS_FAR = runTable(MASK_FAR, 1);
    /** plane height (blocks) at which the mask gets one step finer: only the tall tufts pay for more pixels */
    private static final float REF_PH_NEAR = 0.62f;
    /**
     * Small tufts are not a cut-down big tuft (that was a wide card with a solid base) but a few separate little plants (see sproutMask),
     * drawn with the same pixel size as the reference tuft. A tuft lower than SMALL_PH uses one of these: fewer pixels, and the pixels
     * are not finer than on the others.
     */
    private static final float SMALL_PH = 0.50f;
    /** round 50: the undergrowth between the tall tufts: how many small clumps per tuft of the block (x the share of tall grass of the place), where it starts / is full (the class of the place), and its height range (never moss, never a big tuft) */
    private static final float UNDER_K = 0.40f, UNDER_Q0 = 0.35f, UNDER_QW = 0.30f, UNDER_MIN = 0.31f, UNDER_MAX = 0.46f;
    /** Stylized style: a tuft lower than this keeps the width it would have at this height (the same plant, only shorter), and no tuft is lower than STYLE_MIN_PH */
    private static final float STYLE_REF_PH = 0.60f;
    private static final float STYLE_MIN_PH = 0.20f;
    /**
     * Pixel height of a small tuft in blocks (0.040: a quarter bigger than the 0.03125 it had, about the pixel of a normal 0.64 high tuft). The height of the tuft is the same as before
     * (it is rounded to whole pixel rows, 8 to 15 of them), so the pixels are chunkier, the plant has fewer of them, and the lowest ones are a little higher (8 rows = 0.32, was 0.25).
     */
    private static final float PIX_SMALL = 0.040f;
    /**
     * Rows of a small tuft (9..14 of PIX_SMALL = 0.36..0.56 block): a low tuft is a normal one a little shorter, not a tiny one; the lower it is the nearer to 9 rows.
     * Every level and every style draws a small tuft at this size (only the sprite gets coarser with the distance).
     */
    private static int smallRows(float ph) {
        float t = Math.max(0.0f, Math.min(1.0f, (ph - 0.26f) / 0.34f));
        return Math.round(8.0f + 7.0f * t);   // 1.1.0 round 14: 8..15 rows (0.32 .. 0.60 block) by the height of the tuft itself (a short tuft 0.26 = 8 rows, 0.5 = 14 rows); the 7 row sprite is the moss
    }

    /** Stylized 2: which of the four small sprites (5, 7, 10, 14 rows) is nearest to a tuft of `rows` rows (the sheet is stretched a little to the real height) */
    private static int smoothCrop(int rows) {
        return rows <= 6 ? 0 : (rows <= 8 ? 1 : (rows <= 12 ? 2 : 3));
    }
    /** a small tuft is this much wider than the sheet its pixel size gives (the height is not changed): bulkier little plants that cover the ground (width 24 x 0.040 x 1.12 = 1.08 blocks, was 1.01) */
    private static final float SMALL_WIDE = 1.12f;
    /**
     * round 15i: BIGGER, FEWER LEAVES. The tufts were all thin little blades (a field of fine straws that reads hard and stiff). Every tuft sheet (except the tiny moss clumps) is this much WIDER, so
     * every leaf is that much wider, and the tufts are fewer by about the same share (LEAF_COUNT_K at full effect from the short grass up), so the ground is covered as before.
     */
    /*
     * round 22: BACK TO THE SIZE OF v1.0.0 (the author: "the grass is bigger than in v1.0.0, make the SIZE the same, not the height"). Round 15i made every sheet 30 % wider and the tufts 22 % fewer; that
     * is undone: LEAF_SCALE 1.00 (the sheet and its leaves are as wide as in v1.0.0 for the same height: width = height x 1.5 x jitter, at most 1.5 blocks, x the Grass size slider) and LEAF_COUNT_K 1.00 (as
     * many tufts as v1.0.0). The short grass keeps SMALL_COUNT_K 0.80, because the dense short grass (DENS_K 1.35 at the short class) would otherwise be 35 % denser than in v1.0.0.
     */
    private static final float LEAF_SCALE = 1.00f;
    private static final float LEAF_COUNT_K = 1.00f;
    /**
     * round 15j: THE TINY AND THE SMALL GRASS GET LEAVES AS THICK AS THE NORMAL TUFT'S, AND A LITTLE SHORTER ONES. The moss used the 7 row sprite (thin separate leaves, 0.067 of the sheet wide against 0.104 of a
     * normal tuft) on a sheet of 0.5 .. 0.8 block: a leaf 0.04 block thick against 0.14 of a normal tuft. Now the moss clump is the 9 row sprite (0.102 of the sheet, the same leaves as a normal tuft) on a sheet
     * of MOSS_W0 .. MOSS_W0 + MOSS_W1 blocks (before the jitters; about 1.2 blocks, a leaf about 0.12 thick), and the clumps are fewer (MOSS_COUNT_K at the heart of the moss, SMALL_COUNT_K in the short grass, LEAF_COUNT_K
     * from the medium grass up). The small tufts are SMALL_EXTRA_W wider than the others. The leaves of the moss and of the small tufts are SHORT_LEN_K as long as they were (only the height; the width is not touched).
     */
    private static final int MOSS_ROWS = 9;
    private static final float MOSS_W0 = 0.90f, MOSS_W1 = 0.40f;       // (round 18: 10% thinner than 15j: 1.00 / 0.45)
    private static final float MOSS_COUNT_K = 0.60f, SMALL_COUNT_K = 0.80f;   // (round 22: the short grass 0.80, see LEAF_SCALE; the moss 0.60 x its DENS_K 1.8 is about the cover of v1.0.0's low tufts)
    private static final float SMALL_EXTRA_W = 1.00f;                   // (round 18: back to 1.00, the small clumps are as wide as before round 15j)
    private static final float SHORT_LEN_K = 1.00f;                     // (round 18: back to 1.00, the moss and the small clumps are not shorter any more)
    /**
     * round 18: THE SMALL CLUMPS RISE IN COLOUR SOFTER. The colour is not made by a shader: it is worked out ONCE when the mesh of the column is built and stored in the vertices, so a finer colour costs
     * nothing per frame (only the vertices of the extra bands cost something). A small clump has few pixel rows in its sprite, so the same ramp from the foot to the tip showed as a few hard steps next to
     * the big sheets: it is stiff. So the small clumps (the moss and the small tufts) get (1) a deeper foot (SOFT_BASE instead of GRAD_BASE), (2) a ramp that is SOFT_LIN of the way a straight line
     * (the S-curve of the big sheets keeps the foot and the tip flat and puts all the change in the middle: with a short clump that is one step), (3) more bands near (MOSS_BANDS / SMALL_BANDS instead
     * of 2): every band edge is a vertex row that carries its own colour (and its own bend of the wind), so the ramp and the bend are smoother.
     */
    private static final float SOFT_BASE = 0.60f;   // (round 18b: 0.62 -> 0.52; round 19: 0.60, the foot was too dark)
    private static final float SOFT_TIP = 1.10f;    // (round 18b: new; the big tufts keep GRAD_TIP 1.06)
    private static final float SOFT_LIN = 0.70f;    // (round 18b: 0.60 -> 0.70)
    /**
     * round 18b: MORE PIXEL ROWS IN THE LEAF. A leaf of the moss was 4 .. 5 pixel rows tall (the 9 row sprite squeezed into 0.1 .. 0.3 block): it showed as one square of 2 flat tones, not as a ramp like the
     * leaf of a big tuft (the colour of the pixels comes from the sprite: a row = a step of the ramp). Now the moss takes the sprite with MOSS_TEX_ROWS rows (the most there is: a leaf of about 10 rows),
     * and a small tuft the sprite with SMALL_TEX_EXTRA more rows than its height needs, both squeezed into the same height as before (the clump is not taller, only the pixels are finer).
     */
    private static final int MOSS_TEX_ROWS = 15;
    private static final int SMALL_TEX_EXTRA = 3;
    private static final int MOSS_BANDS = 3;
    private static final int SMALL_BANDS = 4;
    private boolean gradSoft = false;
    /**
     * round 15i: THE COLOUR FOLLOWS THE HEIGHT FROM THE BASE. On top of the shade painted into every sprite, the vertex colour of a tuft gets a gradient up its own height (f: 0 at the foot of the
     * tuft, 1 at its tip, whatever its height or crop is): dark and a little cool at the foot, full and a little warm from GRAD_TOP_AT of the way up. The imposters have had such a ramp all the time (shade 0.58 .. 1.02).
     */
    private static final float GRAD_BASE = 0.74f;   // (round 19: 0.70 -> 0.74)
    /** round 19: the ramp rises quicker from the foot (t ^ GRAD_RISE before the S-curve): the dark stays near the ground, the rest of the blade is already light. 1 = as before */
    private static final float GRAD_RISE = 0.65f;
    private static final float GRAD_TIP = 1.06f;
    private static final float GRAD_TOP_AT = 0.92f;
    /**
     * how far the hue drifts with the height: red x(1 - GRAD_HUE .. 1 + GRAD_HUE), blue the other way. Round 58: 0 = off. The warm light and the cool shade are IN the grass texture now (tools/tone_tufts.py),
     * measured on the author's reference picture, and the drift here pointed the same way: with both the tips were too vivid.
     */
    private static final float GRAD_HUE = 0.0f;
    /** true while the tufts of the grass are built (addTufts): only they get that gradient, not the clover, the bush, the carpet, the ferns or the flowers */
    private boolean gradOn = false;
    // ---- the Ground colour (built in since round 48): the colour of the ground block under the grass (see GroundBlend). curGround != null while the ground block of the block being built has a top face to read;
    // blendNow is true only while the grass tufts and the carpet are built (the flowers, the clover ... keep their own colours)
    private GroundBlend.Face groundFace;
    private GroundBlend.Face curGround;
    private boolean blendNow = false;
    private float blendF = 0.0f;      // the height fraction of the last packCol (the ground colour counts less towards the tip)
    private float blendK = 1.0f;      // by level of detail
    private float curGx;
    private float curGz;
    private final float[] groundRat = new float[3];
    private final float[] groundLvl = {1.0f, 1.0f, 1.0f};   // GroundBlend.level of the ground block being built: how light / dark the ground of the pack is next to vanilla (x the colour of the tufts)
    private static final int CROP_MIN = 5;
    private static final int CROP_MAX = 15;
    private static final float[][][][] RUNS_CROP = cropTable();
    /** the small tufts of LOD1 (12 x 8): [variant] */
    private static final float[][][] RUNS_MID_SPROUT = sproutTable();
    private static float[][][][] runTable(String[] mask, int maxN) {
        float[][][][] t = new float[VARIANTS][maxN + 1][][];
        for (int v = 0; v < VARIANTS; v++) {
            for (int n = 1; n <= maxN; n++) {
                t[v][n] = runs(mask, n, v);
            }
        }
        return t;
    }

    /** pixel sheet for a tuft: small tufts use the mask as drawn, tall ones a finer copy (same shape, more pixels) */
    private float[][] runsFor(float ph, int variant) {
        if (tier == TIER_NEAR) {
            return RUNS_NEAR[variant][Math.max(1, Math.min(2, Math.round(ph / REF_PH_NEAR)))];
        }
        if (tier == TIER_LITE) {
            return ph < SMALL_PH ? RUNS_MID_SPROUT[variant] : RUNS_MID[variant][1];
        }
        return RUNS_FAR[variant][1];
    }

    /** the hand-drawn mask resampled n times finer: bilinear + threshold keeps the shape, the edges get finer steps */
    private static boolean[][] upsample(String[] mask, int n) {
        int rows = mask.length;
        int cols = 0;
        for (String row : mask) {
            cols = Math.max(cols, row.length());
        }
        boolean[][] out = new boolean[rows * n][cols * n];
        for (int r = 0; r < rows * n; r++) {
            for (int c = 0; c < cols * n; c++) {
                if (n == 1) {
                    out[r][c] = solid(mask, r, c);
                    continue;
                }
                float sr = (r + 0.5f) / n - 0.5f;
                float sc = (c + 0.5f) / n - 0.5f;
                int r0 = (int) Math.floor(sr);
                int c0 = (int) Math.floor(sc);
                float fr = sr - r0;
                float fc = sc - c0;
                float v = 0.0f;
                for (int dr = 0; dr < 2; dr++) {
                    for (int dc = 0; dc < 2; dc++) {
                        // clamp at the bottom row: the root keeps its width
                        if (solid(mask, Math.min(rows - 1, r0 + dr), c0 + dc)) {
                            v += (dr == 0 ? 1.0f - fr : fr) * (dc == 0 ? 1.0f - fc : fc);
                        }
                    }
                }
                float thr = 0.5f + (hash2(r, c, n) - 0.5f) * 0.16f;   // only decides the exact diagonal cases
                out[r][c] = v > thr;
            }
        }
        return out;
    }

    /**
     * A small tuft is ONE clump of leaves (1.1.0: it used to be three or four little separate plants with bare ground between them, which the game drew as a flat strip of tape): a fan
     * of CURVED leaves that leave a narrow root, the tall ones in the middle, a short one behind every two tall ones. Every leaf stands up steep at the root and bends out more and more
     * towards its tip (a fountain: the outer ones arch over, the middle ones sway a little, a few of the short ones lean the other way and cross their neighbours), so the outline has
     * bends and hollows between the leaves, not the straight spikes of a star. A clump about a block wide; the game stands three of them crossed at one place (see addTufts).
     * -> per blade {root x (pixels, the centre), root width (pixels), height (rows), lean at the root (pixels per row), bend (pixels per row, per row), tone offset, sway (pixels)};
     * the short blades first (behind), the tall ones last (on top). The centre line is bladeX.
     */
    private static float[][] clumpBlades(int variant, int rows, int cols) {
        boolean wide = cols >= 20;
        final boolean moss = rows <= 7;                                          // the ground cover (5 to 7 rows): a few separate little leaves, no short ones behind and no base
        int nTall = moss ? 5 : (wide ? (rows >= 10 ? 5 : 4) : 3);
        int n = moss ? nTall : nTall * 2 - 1;                                    // a short blade behind between every two tall ones
        float cx = cols * 0.5f;
        float lean = (hash2(variant * 53, rows, 61) - 0.5f) * 0.5f;            // the whole clump leans a little to one side
        float[][] b = new float[n][];
        for (int i = 0; i < n; i++) {
            float u = ((float) i / (n - 1) - 0.5f) * 2.0f * 0.92f;             // -0.92 .. 0.92 across the clump
            float au = Math.abs(u);
            boolean tall = moss || (i & 1) == 0;
            float jh = hash2(variant * 31 + i, rows, 41);
            float jx = hash2(variant * 37 + i, rows, 43);
            float jc = hash2(variant * 41 + i, rows, 47);
            float jw = hash2(variant * 43 + i, rows, 53);
            float dir = u < 0.0f ? -1.0f : 1.0f;
            float h = rows * (0.86f + 0.14f * (1.0f - au * au)) * (0.92f + 0.08f * jh);          // the leaves are long: they reach up the whole sheet
            if (moss) {
                h *= 0.70f + 0.30f * jh;                                        // (the leaves of the ground cover are of different lengths)
            }
            if (!tall) {
                h *= 0.15f + 0.08f * jx;                                        // the short ones stay right down at the root: the hollows between the tall leaves reach almost to the ground
            }
            int hp = Math.max(3, Math.min(rows, Math.round(h)));
            float rootX = cx + u * (moss ? 7.0f : Math.min(cols * 0.31f, 1.8f + rows * 0.45f)) + (jx - 0.5f) * 0.9f;   // (a low clump is narrower, so its leaves are long compared with it)
            float ts = (0.10f + 0.72f * au) * (0.80f + 0.40f * jc);              // slope of the tip (pixels sideways per row up)
            if (!tall) {
                ts *= 0.8f;
                if (jc < 0.30f) {
                    dir = -dir;                                                 // a short leaf that leans back over its neighbour
                }
            }
            ts = Math.min(ts, 0.95f);
            if (moss) {
                ts = Math.min(1.0f, ts * 1.3f + 0.10f);                         // (the leaves of the ground cover fan out and lean over)
            }
            float total = 0.52f * ts * hp;                                      // how far the tip ends up sideways of the root
            float room = Math.max(0.5f, cols * 0.5f - 1.2f - Math.abs(rootX - cx));   // (the tip stays on the sheet)
            if (dir * (rootX - cx) > 0.0f && total > room) {
                ts *= room / total;
            }
            float s1 = dir * ts * 0.04f + lean * 0.4f;
            float s2 = dir * ts * 0.48f / hp;
            float sway = (jw - 0.5f) * 1.6f * Math.min(1.0f, hp / 8.0f);
            float width = moss ? 2.1f : (tall ? 3.0f : 2.1f);
            float tone = (tall ? 0.02f : -0.10f) + (hash2(variant * 41 + i, rows, 59) - 0.5f) * 0.10f;
            b[i] = new float[]{rootX, width, hp, s1, s2, tone, sway};
        }
        java.util.Arrays.sort(b, (p, q) -> Float.compare(p[2], q[2]));
        return b;
    }

    /** the centre line of a blade of clumpBlades, k pixel rows above its root (x in mask pixels): steep at the root, bending out more and more, with a slight sway */
    private static float bladeX(float[] bl, float k) {
        return bl[0] + bl[3] * k + bl[4] * k * k + bl[6] * (float) Math.sin(1.4 * Math.PI * k / Math.max(1.0f, bl[2]));
    }

    /** the width of a blade of clumpBlades k pixel rows above its root: a leaf outline (widest at the root, tapering all the way to the tip: so the hollows between the leaves open low down), wider where the leaf lies over so it keeps its thickness */
    private static float bladeW(float[] bl, float k) {
        float t = Math.min(1.0f, k / bl[2]);
        float sl = (bladeX(bl, k + 0.25f) - bladeX(bl, Math.max(0.0f, k - 0.25f))) * 2.0f;   // sideways pixels per row here
        return bl[1] * (float) Math.pow(Math.max(0.0f, 1.0f - t), 0.62f) * Math.min(1.8f, (float) Math.sqrt(1.0f + sl * sl));
    }

    /**
     * The mask of a small tuft (rows x cols, '#' = solid): the clump of clumpBlades drawn as pixels (a pixel is solid where the leaves cover half of it, so a leaf is two pixels wide for most
     * of its length and one at the tip, and it bends in whole steps), and the lower part is one solid mound between the outer roots, so nothing hangs in the air.
     */
    private static String[] sproutMask(int variant, int rows, int cols) {
        boolean[][] g = new boolean[rows][cols];   // [row from the top][column]
        float[][] blades = clumpBlades(variant, rows, cols);
        float lo = cols;
        float hi = 0.0f;
        for (float[] bl : blades) {
            lo = Math.min(lo, bl[0]);
            hi = Math.max(hi, bl[0]);
        }
        final int ss = 4;   // sub samples per pixel and axis: a pixel is solid where the leaves cover at least half of it
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int hit = 0;
                for (int sy = 0; sy < ss; sy++) {
                    float k = (rows - 1 - r) + (sy + 0.5f) / ss;
                    for (int sx = 0; sx < ss; sx++) {
                        float x = c + (sx + 0.5f) / ss;
                        for (float[] bl : blades) {
                            if (k <= bl[2] && Math.abs(x - bladeX(bl, k)) <= Math.max(bladeW(bl, k), 0.8f) * 0.5f) {
                                hit++;
                                break;
                            }
                        }
                    }
                }
                g[r][c] = hit >= 8;
            }
        }
        int base = rows <= 7 ? 0 : Math.max(1, Math.round(rows * 0.09f));   // the lower part is a thin solid mound (one or two rows, narrower towards the top), the leaves above it
        for (int k = 0; k < Math.min(base, rows); k++) {
            float ext = 1.0f - 0.7f * k / base;
            for (int x = (int) Math.floor(lo - ext + 0.5f); x <= (int) Math.floor(hi + ext + 0.5f); x++) {
                if (x >= 0 && x < cols) {
                    g[rows - 1 - k][x] = true;
                }
            }
        }
        // 1.1.0 round 10: the base is NOT a straight slab. (1) rounded ends: the bottom row is shorter than the one above it (2 or 3 pixels off each end, a different amount on each side), the next row one pixel;
        // (2) the bottom edge has a notch or two; (3) a few thin cracks run down from the hollows between the leaves into the base, one of them now and then right through, so a leaf stands apart
        // from the others: the leaves are separate plants that only meet at the roots
        if (rows >= 8) {
            for (int k = 0; k < 2; k++) {
                int rr = rows - 1 - k;
                int inL = k == 0 ? 1 + (hash2(variant * 59, rows, 71) < (rows >= 10 ? 0.5f : 0.2f) ? 1 : 0) : (rows >= 10 && hash2(variant * 61, rows, 73) < 0.5f ? 1 : 0);
                int inR = k == 0 ? 1 + (hash2(variant * 67, rows, 79) < (rows >= 10 ? 0.5f : 0.2f) ? 1 : 0) : (rows >= 10 && hash2(variant * 71, rows, 83) < 0.5f ? 1 : 0);
                int c0 = 0;
                while (c0 < cols - 1 && !g[rr][c0]) {
                    c0++;
                }
                if (k == 0 || g[rr][Math.min(cols - 1, c0 + 1)]) {
                    for (int t = 0; t < inL && c0 + t < cols; t++) {
                        g[rr][c0 + t] = false;
                    }
                }
                int c1 = cols - 1;
                while (c1 > 0 && !g[rr][c1]) {
                    c1--;
                }
                if (k == 0 || g[rr][Math.max(0, c1 - 1)]) {
                    for (int t = 0; t < inR && c1 - t >= 0; t++) {
                        g[rr][c1 - t] = false;
                    }
                }
            }
            int bl = 0;
            while (bl < cols - 1 && !g[rows - 1][bl]) {
                bl++;
            }
            int br = cols - 1;
            while (br > 0 && !g[rows - 1][br]) {
                br--;
            }
            for (int nn = 0; nn < (rows >= 14 ? 2 : (rows >= 12 ? 1 : 0)) && br - bl > 7; nn++) {
                int nc = bl + 3 + (int) (hash2(variant * 73 + nn, rows, 83) * (br - bl - 6));
                if (g[rows - 1][nc - 1] && g[rows - 1][nc + 1]) {
                    g[rows - 1][nc] = false;
                }
            }
        }
        if (cols >= 20 && rows >= 8) {
            java.util.ArrayList<int[]> hol = new java.util.ArrayList<>();   // {row, col} of the bottom of a hollow between two leaves
            for (int c = 2; c < cols - 2; c++) {
                for (int r = rows - 3; r >= Math.max(1, rows - 8); r--) {
                    if (!g[r][c] && g[r + 1][c] && (g[r][c - 1] || g[r][c + 1])) {
                        hol.add(new int[]{r, c});
                        break;
                    }
                }
            }
            int carved = 0;
            int lastC = -9;
            int through = rows >= 12 && hash2(variant * 83, rows, 103) < 0.50f && hol.size() > 0 ? (int) (hash2(variant * 89, rows, 107) * hol.size()) : -1;
            for (int hi2 = 0; hi2 < hol.size() && carved < 4; hi2++) {
                int r = hol.get(hi2)[0];
                int c = hol.get(hi2)[1];
                boolean thru = hi2 == through;
                if (!thru && (hash2(variant * 79 + c, rows, 97) >= 0.45f || Math.abs(c - lastC) < 3)) {
                    continue;
                }
                int dc = hash2(variant * 97 + c, rows, 109) < 0.5f ? -1 : 1;
                int len = thru ? rows : 2 + (hash2(variant * 101 + c, rows, 113) < 0.4f ? 1 : 0);
                for (int sI = 0; sI < len; sI++) {
                    int rr = r + 1 + sI;
                    int cc = c + dc * (sI / 2);
                    if (rr > (thru ? rows - 1 : rows - 2) || cc < 0 || cc >= cols) {
                        break;
                    }
                    g[rr][cc] = false;
                }
                carved++;
                lastC = c;
            }
        }
        String[] out = new String[rows];
        for (int r = 0; r < rows; r++) {
            StringBuilder sb = new StringBuilder(cols);
            for (int c = 0; c < cols; c++) {
                sb.append(g[r][c] ? '#' : '.');
            }
            out[r] = sb.toString();
        }
        return out;
    }

    /** [variant] the small tuft of LOD1 */
    private static float[][][] sproutTable() {
        float[][][] t = new float[VARIANTS][][];
        for (int v = 0; v < VARIANTS; v++) {
            t[v] = runs(sproutMask(v, 8, 12), 1, v);
        }
        return t;
    }

    /** [variant][rows kept - CROP_MIN] */
    private static float[][][][] cropTable() {
        float[][][][] t = new float[VARIANTS][CROP_MAX - CROP_MIN + 1][][];
        for (int v = 0; v < VARIANTS; v++) {
            for (int r = CROP_MIN; r <= CROP_MAX; r++) {
                t[v][r - CROP_MIN] = runs(sproutMask(v, r, 24), 1, v);
            }
        }
        return t;
    }

    private static float hash2(int a, int b, int c) {
        int h = a * 374761393 + b * 668265263 + c * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / 16777216.0f;
    }

    /** smooth 2D value noise 0..1 */
    private static float vn2(float x, float y, int seed) {
        int xi = (int) Math.floor(x);
        int yi = (int) Math.floor(y);
        float fx = x - xi;
        float fy = y - yi;
        fx = fx * fx * (3.0f - 2.0f * fx);
        fy = fy * fy * (3.0f - 2.0f * fy);
        float a = hash2(xi, yi, seed);
        float b = hash2(xi + 1, yi, seed);
        float c = hash2(xi, yi + 1, seed);
        float d = hash2(xi + 1, yi + 1, seed);
        float lo = a + (b - a) * fx;
        float hi = c + (d - c) * fx;
        return lo + (hi - lo) * fy;
    }

    /** the vertical dark-root ramp as a smooth function of the height fraction f (0 root .. 1 tip) */
    private static float rampAt(float f) {
        int b = 0;
        while (b < 5 && f >= BAND_EDGE[b + 1]) {
            b++;
        }
        float p = b + (f - BAND_EDGE[b]) / (BAND_EDGE[b + 1] - BAND_EDGE[b]);
        float pc = Math.max(0.0f, Math.min(5.0f, p - 0.5f));
        int i = Math.min(4, (int) Math.floor(pc));
        float t = pc - i;
        return PIXEL_RAMP[i] * (1.0f - t) + PIXEL_RAMP[i + 1] * t;
    }

    /**
     * Brightness factor at position u (0..1 across the sheet) and height f (0..1): the vertical ramp (dark root), a
     * random 2D field - leaf-shaped streaks, soft blotches and a gradient in a random direction (a different one per
     * variant) - and a highlight on the tip of each leaf (kTip = pixel rows below the leaf tip, 0 = the tip itself; the highlight covers 0..2).
     * Pixel style snaps this to a limited palette; Stylized style uses it as it is (smooth).
     */
    private static float shadeField(float u, float f, float kTip, int variant, int srcCols, int srcRows) {
        return shadeField(u, f, kTip, variant, srcCols, srcRows, 1);
    }

    private static float shadeField(float u, float f, float kTip, int variant, int srcCols, int srcRows, int n) {
        float x = u * srcCols;
        float y = f * srcRows;
        float streak = vn2(x * 0.55f, y * 0.20f, 11 + variant * 7) * 2.0f - 1.0f;
        float blotch = vn2(x * 0.22f + y * 0.16f, y * 0.24f - x * 0.05f, 29 + variant * 13) * 2.0f - 1.0f;
        float th = (variant * 2.399963f) + 0.6f;          // golden-angle spread of gradient directions
        float grad = ((u - 0.5f) * (float) Math.cos(th) + (f - 0.5f) * (float) Math.sin(th)) * 1.6f;
        float field = 0.50f * streak + 0.35f * blotch + 0.35f * grad;
        if (n > 1) {   // finer masks get an extra, finer layer of colour variation
            field += 0.30f * (vn2(x * 1.1f * n, y * 0.45f * n, 53 + variant * 5) * 2.0f - 1.0f);
        }
        // the stem near the root keeps the dark ramp, the leaf varies more
        float w = 0.30f + 0.70f * smooth((f - 0.05f) / 0.45f);
        float tip = f < 0.5f ? 0.0f : TIP_HIGHLIGHT * Math.max(0.0f, 1.0f - kTip / 2.0f);
        return rampAt(f) + 0.28f * field * w + tip;
    }

    /**
     * Pixel style: horizontal runs of solid pixels -> {x0, x1, y0, y1, palette index, shade}, x / y in 0..1 (y = 0 at
     * the bottom). n = how many times finer than the drawn mask. Every pixel gets its own colour from the 2D field
     * (taken at the pixel's centre), snapped to a limited palette (SHADE_STEP); neighbouring pixels of a row with the
     * same palette entry form one run, and runs on top of each other with the same width and entry merge into one
     * quad. The top rows of a leaf (the pixels with fewer than 2 source pixels above them) get the tip highlight.
     */
    private static float[][] runs(String[] mask, int n, int variant) {
        boolean[][] g = upsample(mask, n);
        int rows = g.length;
        int cols = g[0].length;
        int srcRows = rows / n;
        int srcCols = cols / n;
        java.util.ArrayList<float[]> out = new java.util.ArrayList<>();
        java.util.HashMap<String, float[]> open = new java.util.HashMap<>();
        for (int r = 0; r < rows; r++) {
            float y0 = (rows - 1 - r) / (float) rows;
            float y1 = (rows - r) / (float) rows;
            float fm = (y0 + y1) * 0.5f;
            int c = 0;
            while (c < cols) {
                if (!g[r][c]) {
                    c++;
                    continue;
                }
                int runStart = c;
                int pal = cellPalette(g, r, c, fm, cols, rows, n, variant, srcCols, srcRows);
                c++;
                while (c < cols && g[r][c]
                        && cellPalette(g, r, c, fm, cols, rows, n, variant, srcCols, srcRows) == pal) {
                    c++;
                }
                String key = runStart + "," + c + "," + pal;
                float[] prev = open.get(key);
                if (prev != null && Math.abs(prev[2] - y1) < 1.0e-4f) {
                    prev[2] = y0;   // extend the quad above downwards
                } else {
                    prev = new float[]{runStart / (float) cols, c / (float) cols, y0, y1, pal, pal * SHADE_STEP};
                    out.add(prev);
                    open.put(key, prev);
                }
            }
        }
        return out.toArray(new float[0][]);
    }

    private static int cellPalette(boolean[][] g, int r, int c, float fm, int cols, int rows, int n, int variant,
                                   int srcCols, int srcRows) {
        int k = 0;   // solid pixels directly above this one in the same column
        while (r - 1 - k >= 0 && g[r - 1 - k][c]) {
            k++;
        }
        // the colour is sampled on cells of n pixels = one mask pixel: the silhouette gets finer on big tufts, the colour pixels keep their size
        int cc = n;
        float u = ((c / cc) * cc + cc * 0.5f) / cols;
        int rb = rows - 1 - r;
        float f = ((rb / cc) * cc + cc * 0.5f) / rows;
        return Math.round(shadeField(u, f, k / (float) n, variant, srcCols, srcRows, n) / SHADE_STEP);
    }

    private static boolean solid(String[] mask, int r, int c) {
        return r >= 0 && r < mask.length && c >= 0 && c < mask[r].length() && mask[r].charAt(c) == '#';
    }

    // ------------------------------------------------------------------ Windfall layers (windfall:*_layer, 1/STEPS of a block high)
    // Found by name, so KJ Grass has no dependency on Windfall: without it there is simply no such block.
    private static volatile Block grassLayer;
    private static volatile boolean layerLooked;
    private static final java.util.concurrent.ConcurrentHashMap<Block, java.util.Optional<IntegerProperty>> LAYER_PROPS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static void lookupLayer() {
        if (layerLooked) {
            return;
        }
        try {
            Identifier id = Identifier.fromNamespaceAndPath("windfall", "grass_layer");
            if (BuiltInRegistries.BLOCK.containsKey(id)) {
                grassLayer = BuiltInRegistries.BLOCK.getValue(id);
            }
        } catch (Throwable t) {
            grassLayer = null;
        }
        layerLooked = true;
    }

    private static IntegerProperty layerProp(Block b) {
        return LAYER_PROPS.computeIfAbsent(b, bl -> {
            Identifier id = BuiltInRegistries.BLOCK.getKey(bl);
            if ("windfall".equals(id.getNamespace()) && id.getPath().endsWith("_layer")
                    && bl.getStateDefinition().getProperty("layers") instanceof IntegerProperty ip) {
                return java.util.Optional.of(ip);
            }
            return java.util.Optional.empty();
        }).orElse(null);
    }

    /** Height of a Windfall layer block as a fraction of a block (layers / steps), -1 when it is not one. */
    private static float layerFrac(BlockState s) {
        IntegerProperty p = layerProp(s.getBlock());
        if (p == null) {
            return -1.0f;
        }
        return s.getValue(p) / (float) (p.getPossibleValues().size() + 1);   // the property runs 1 .. STEPS-1
    }

    /** Surface height of a grass slab: 0.5 on a bottom slab, 1 on a top slab or a double one, -1 when it is waterlogged (the water lies over it). */
    private static float slabTop(BlockState s) {
        if (!s.getFluidState().isEmpty()) {
            return -1.0f;
        }
        return s.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM ? 0.5f : 1.0f;
    }

    /** Height of the part of a block that the grass of its neighbour follows: a Windfall layer, or a bottom slab (of a terrain-slab mod, or any other); -1 when it is neither. */
    static float partialFrac(BlockState s) {
        float t = layerFrac(s);
        if (t > 0.0f) {
            return t;
        }
        if (s.hasProperty(BlockStateProperties.SLAB_TYPE) && s.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM && s.getFluidState().isEmpty()) {
            return 0.5f;
        }
        return -1.0f;
    }

    /**
     * True for a block the grass grows on (grass block, the grass layer of Windfall) and for the soil next to it. The trail uses it: only an
     * entity that stands on such a block leaves a trail (the map is flat, so one in a cave, on a roof or in a tree would else leave a
     * trail in the grass above or below it that nobody walks on).
     */
    static boolean isGrassGround(BlockState s) {
        return grassTop(s) >= 0.0f || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.PODZOL);
    }

    /**
     * Surface height (fraction of the block) of a block that carries grass: 1 for a grass block, layers/steps for the grass
     * layer of Windfall (not when snow lies on it), -1 for everything else.
     */
    private static float grassTop(BlockState s) {
        if (s.is(Blocks.GRASS_BLOCK)) {
            return 1.0f;
        }
        Block gl = grassLayer;
        if (gl == null || !s.is(gl)) {
            if (GrassBlocks.isModGrass(s)) {
                return 1.0f;   // the grass blocks that biome mods add
            }
            return GrassBlocks.isSlabGrass(s) ? slabTop(s) : -1.0f;   // the grass slabs of the terrain-slab mods
        }
        Property<?> cover = gl.getStateDefinition().getProperty("cover");
        if (cover != null) {
            Object v = s.getValue(cover);
            if (v instanceof StringRepresentable si && "snow".equals(si.getSerializedName())) {
                return -1.0f;
            }
        }
        return layerFrac(s);
    }

    private final ClientLevel world;
    private final GrassConfig cfg;
    private final int tier;
    /** the vertices written so far */
    private ByteBuffer out;
    private final boolean packMode;
    /** pixel tufts as texture strips (TuftData / assets/kjgrass/textures/tuft_atlas.png) instead of one quad per pixel run */
    private final boolean tex;
    /** ground cover (clover leaves, fern) is drawn too: the sprites are in the tuft atlas and the settings ask for it */
    private final boolean decorOn;
    private final float atlasU;
    private final float atlasV;
    private final float originX;
    private final float originZ;
    private int light;
    // colour state of the tuft / plane being built (see tone())
    private float tuftBias, planeSeedF, cvNow;
    /** the colour cast of the tuft's generation (see setAge): old grass is darker and olive, young grass lighter and fresh yellow-green */
    private float tintR = 1.0f, tintG = 1.0f, tintB = 1.0f;
    /** flowering grass: 0 = none, else how strongly the tip of the tuft turns cream / white (see packCol); colour of the flower head in 0..255 */
    private float flowerAmt, flowerR, flowerG, flowerB;
    /** /kjgrass debugdecor true: the ground elements get loud colours so that they can be told apart (grass bush = orange, clover = blue, every flower = yellow); not saved */
    static volatile boolean debugDecor = false;
    /** 0..1: how far the grass of this place has gone to seed (a slow noise of about 10 blocks): fresh white / cream heads ... straw ... brown old seed heads (pickFlower) */
    private float curSeedAge;
    /** the flower tint is spread over the top band(s) of the sheet; a sheet with fewer bands has a coarser top band, so it gets less of it */
    private float flowerBand = 1.0f;
    /** 0..15: the keep rank of this tuft (dropped by lower levels, shrunk away by the shader); 16 = imposter */
    private int curRank;
    private int minYSeen = Integer.MAX_VALUE;
    private int maxYSeen = Integer.MIN_VALUE;
    private int vertexCount = 0;

    private GrassMeshBuilder(ClientLevel world, GrassConfig cfg, int tier, int cx, int cz,
                             float atlasU, float atlasV, boolean packMode) {
        this.packMode = packMode;
        this.world = world;
        this.cfg = cfg;
        this.tier = tier;
        this.tex = cfg.texMesh && TuftData.ready;
        this.decorOn = this.tex;
        this.atlasU = atlasU;
        this.atlasV = atlasV;
        this.originX = cx << 4;
        this.originZ = cz << 4;
    }

    public static Result build(ClientLevel world, int cx, int cz, int tier, GrassConfig cfg) {
        return build(world, cx, cz, tier, cfg, false, 0.5f, 0.5f);
    }

    /**
     * pack = shader-pack mode: the tufts are built with the colours of the pack look (shade baked in), without the far imposters that the shader
     * would grow in, and the result is converted to the game's block vertex layout (PackConvert), which the pack's own program draws.
     */
    public static Result build(ClientLevel world, int cx, int cz, int tier, GrassConfig cfg, boolean pack, float whiteU, float whiteV) {
        LevelChunk chunk = (world.hasChunk(cx, cz) ? world.getChunk(cx, cz) : null);
        if (chunk == null) {
            return null;
        }
        GrassMeshBuilder builder = new GrassMeshBuilder(world, cfg, tier, cx, cz, whiteU, whiteV, pack);
        builder.out = acquire();
        try {
            builder.buildColumn(chunk, cx, cz);
        } catch (Throwable t) {
            release(builder.out);
            throw t;
        }
        if (builder.vertexCount == 0) {
            release(builder.out);
            return null;
        }
        builder.out.flip();
        if (pack) {
            ByteBuffer packed = PackConvert.toPack(builder.out, builder.vertexCount, whiteU, whiteV);
            if (tier <= TIER_LITE) {
                // the near columns keep their rest pose: PackWind bends them on the CPU (the pack's program cannot)
                return new Result(packed, builder.minYSeen, builder.maxYSeen, builder.vertexCount, builder.out);
            }
            release(builder.out);
            return new Result(packed, builder.minYSeen, builder.maxYSeen, builder.vertexCount);
        }
        return new Result(builder.out, builder.minYSeen, builder.maxYSeen, builder.vertexCount);
    }

    private void buildColumn(LevelChunk chunk, int cx, int cz) {
        int minX = cx << 4;
        int minZ = cz << 4;

        // height map of the 16 x 16 blocks with a 4 block border (TOP_B): the sky exposure (3x3 around a block: smooths tall / short grass
        // transitions) and the terrain conditions for the height of the grass (water near by, hollow or ridge: see growthOf)
        final int tb = TOP_B;
        final int ts = 16 + 2 * TOP_B;
        int[] top = new int[ts * ts];
        boolean[] wet = new boolean[ts * ts];
        boolean anyWet = false;
        // what the ground around is (near levels only): 0 = grass / trees / nothing, 1 = bare ground or a building (path, sand, dirt, stone, planks ...), 2 = water.
        // The grass thins out towards 1 and 2 (see edgeOf).
        final byte[] ground = tier <= TIER_MID ? new byte[ts * ts] : null;
        boolean anyBare = false;
        // what the player built around (near levels only): 0 = nothing, 1 = a built block / thing (BuiltBlocks.MADE), 2 = something flat on the ground (a rail ...)
        final byte[] man = tier <= TIER_MID ? new byte[ts * ts] : null;
        boolean anyMan = false;
        lookupLayer();
        final Block gl0 = grassLayer;
        BlockPos.MutableBlockPos wetPos = new BlockPos.MutableBlockPos();
        for (int dz = 0; dz < ts; dz++) {
            for (int dx = 0; dx < ts; dx++) {
                int ty = world.getHeight(Heightmap.Types.MOTION_BLOCKING, minX + dx - tb, minZ + dz - tb);
                top[dz * ts + dx] = ty;
                if (ty > world.getMinY() + 1) {
                    wetPos.set(minX + dx - tb, ty - 1, minZ + dz - tb);   // MOTION_BLOCKING counts fluids: the block under the top is the water
                    BlockState surf = world.getBlockState(wetPos);
                    if (!surf.getFluidState().isEmpty()) {
                        wet[dz * ts + dx] = true;
                        anyWet = true;
                        if (ground != null) {
                            ground[dz * ts + dx] = 2;
                        }
                    } else if (ground != null && !surf.isAir() && !GrassBlocks.is(surf) && !(gl0 != null && surf.is(gl0))
                            && !surf.is(BlockTags.LEAVES) && !surf.is(BlockTags.LOGS)) {
                        ground[dz * ts + dx] = 1;
                        anyBare = true;
                    }
                    if (man != null && surf.getFluidState().isEmpty()) {
                        byte mk = BuiltBlocks.kind(surf) != BuiltBlocks.NONE ? BuiltBlocks.MADE : BuiltBlocks.NONE;
                        wetPos.set(minX + dx - tb, ty, minZ + dz - tb);   // the block ON the surface (a rail, a plate, a torch ...)
                        byte tk = BuiltBlocks.kind(world.getBlockState(wetPos));
                        if (tk == BuiltBlocks.FLAT) {
                            mk = BuiltBlocks.FLAT;
                        } else if (tk != BuiltBlocks.NONE) {
                            mk = BuiltBlocks.MADE;
                        }
                        if (mk != BuiltBlocks.NONE) {
                            man[dz * ts + dx] = mk;
                            anyMan = true;
                        }
                    }
                }
            }
        }

        // distance (blocks) from each block of the column to the nearest thing the player built, BUILT_R at most (see BuiltBlocks): one table per column instead of a scan per block
        float[] builtD = null;
        if (man != null && anyMan) {
            builtD = new float[256];
            for (int lz = 0; lz < 16; lz++) {
                for (int lx = 0; lx < 16; lx++) {
                    int best = 999;
                    for (int mz = -BUILT_R; mz <= BUILT_R; mz++) {
                        int row = (lz + tb + mz) * ts + lx + tb;
                        for (int mx = -BUILT_R; mx <= BUILT_R; mx++) {
                            if (man[row + mx] != 0) {
                                int d2 = mx * mx + mz * mz;
                                if (d2 < best) {
                                    best = d2;
                                }
                            }
                        }
                    }
                    builtD[lz * 16 + lx] = best == 999 ? 99.0f : (float) Math.sqrt(best);
                }
            }
        }

        // the plants of the biomes (before the grass: the clover, ferns and flowers keep out of the blocks they lie on)
        planPlants(minX, minZ, top, wet, anyWet, ts, tb);

        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        boolean[] nOk = new boolean[9];

        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection section = sections[si];
            lookupLayer();
            final Block gl = grassLayer;
            if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> GrassBlocks.is(s) || (gl != null && s.is(gl)))) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(si) << 4;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState gst = section.getBlockState(lx, ly, lz);
                        float gtop = grassTop(gst);
                        if (gtop <= 0.0f) {
                            continue;
                        }
                        curTop = gtop;
                        curSlab = gtop < 1.0f && GrassBlocks.isSlabGrass(gst);
                        int x = minX + lx;
                        int y = baseY + ly;
                        int z = minZ + lz;
                        blkImp = false;
                        blkTufts = true;
                        if (tier >= TIER_MIDFAR) {
                            // far levels keep very few tufts: skip the block (and the world look-ups below) when none of them is kept
                            float patch0 = vnoise(x * 0.11f, z * 0.11f, 11);
                            blkImp = (tier == TIER_IMP || (tier == TIER_FAR && !packMode)) && hash(x, z, 5151) < impChance(patch0);
                            blkTufts = tier != TIER_IMP && anyKept(x, y, z, patch0);
                            if (!blkImp && !blkTufts) {
                                continue;
                            }
                        }
                        pos.set(x, y, z);
                        above.set(x, y + 1, z);
                        BlockState up = world.getBlockState(above);
                        curShelter = false;
                        curRoom = 99.0f;
                        if (!up.getFluidState().isEmpty()) {
                            continue;
                        }
                        VoxelShape upShape = up.getCollisionShape(world, above);
                        if (!upShape.isEmpty()) {
                            // a block on top that is not a full block (slab, stairs, fence, wall, trapdoor ...): the grass is NOT dropped, it becomes low dense grass under / around it
                            float room = shelterRoom(upShape);
                            if (room < 0.0f) {
                                continue;   // it covers the whole ground (a full block, a bottom slab, stairs, a carpet): the grass would be inside it, nothing to see
                            }
                            curShelter = true;
                            curRoom = room >= 90.0f ? 99.0f : room + (1.0f - gtop);
                        }
                        curFlat = BuiltBlocks.kind(up) == BuiltBlocks.FLAT;
                        curBuilt = 0.0f;
                        if (builtD != null) {
                            float bdv = builtD[lz * 16 + lx];
                            if (bdv < BUILT_END) {
                                float bt = Math.min(1.0f, (BUILT_END - bdv) / (BUILT_END - BUILT_FULL));
                                curBuilt = bt * bt * (3.0f - 2.0f * bt);   // smooth: full within BUILT_FULL blocks of what was built, none from BUILT_END on
                            }
                        }
                        if (curFlat) {
                            curBuilt = 1.0f;
                        }
                        if (up.is(Blocks.SNOW) || up.is(Blocks.POWDER_SNOW)) {
                            continue;   // snow lies on it (a thin layer has no collision, so the check above lets it through): the grass is buried, no blades through the snow
                        }

                        // openness 0..1 from the (2 x OPEN_R + 1) squared neighbourhood: 1 = open sky above, 0 = roofed / under canopy
                        int covered = 0;
                        for (int ddz = -OPEN_R; ddz <= OPEN_R; ddz++) {
                            for (int ddx = -OPEN_R; ddx <= OPEN_R; ddx++) {
                                int w = (OPEN_R + 1 - Math.abs(ddx)) * (OPEN_R + 1 - Math.abs(ddz));   // (round 51: a wide triangle, was 3x3: the canopy gaps no longer step the height of the grass from block to block)
                                if (top[(lz + tb + ddz) * ts + (lx + tb + ddx)] > y + 1) {
                                    covered += w;
                                }
                            }
                        }
                        float open = 1.0f - covered / (float) ((OPEN_R + 1) * (OPEN_R + 1) * (OPEN_R + 1) * (OPEN_R + 1));
                        open = open * open * (3.0f - 2.0f * open);

                        // terrain conditions: how near is water (0..1), and is the block in a hollow (<0) or on a ridge / hilltop (>0)
                        curMoist = 0.0f;
                        if (anyWet) {
                            int best = 99;
                            for (int ddz = -4; ddz <= 4; ddz++) {
                                for (int ddx = -4; ddx <= 4; ddx++) {
                                    if (wet[(lz + tb + ddz) * ts + (lx + tb + ddx)]) {
                                        best = Math.min(best, ddx * ddx + ddz * ddz);
                                    }
                                }
                            }
                            if (best <= 25) {
                                curMoist = 1.0f - (float) Math.sqrt(best) / 5.0f;
                            }
                        }
                        curConv = convexity(top, lx, lz, y + 1);
                        curEdge = (ground != null && (anyBare || anyWet)) ? edgeOf(ground, lx, lz, x, z) : 1.0f;
                        curFrost = frostOf(pos);
                        if (curShelter) {
                            curEdge = 1.0f;   // sheltered grass is never thinned out: not one block without grass
                        }
                        curEdge += (Math.max(curEdge, 0.8f) - curEdge) * curBuilt;   // (and the less thinned out the nearer to what the player built)

                        light = LightCoordsUtil.getLightCoords(world, above);
                        final int grassRaw = GrassBlocks.color(world, pos);
                        int rgb = PackTint.apply(grassRaw, true);   // biome colour x the pack's grass texture

                        boolean crossEdges = tier <= TIER_MID;
                        // neighbour support flags are computed lazily, only when a blade wants to leave the block
                        nOkKnown = 0;
                        gKnown = 0;
                        frN = 0;
                        if (ground != null && anyBare && !curShelter) {
                            gatherFringe(ground, lx, lz);
                        }
                        curGround = null;
                        if (tier <= TIER_MID) {   // (round 48: the Ground colour is built in, there is no switch)
                            if (groundFace == null) {
                                groundFace = new GroundBlend.Face();
                            }
                            if (GroundBlend.faceOf(gst, pos, groundFace)) {
                                curGround = groundFace;
                                GroundBlend.level(groundFace, (grassRaw >> 16) & 255, (grassRaw >> 8) & 255, grassRaw & 255, PackTint.fr, PackTint.fg, PackTint.fb, groundLvl);
                                curGx = x;
                                curGz = z;
                                blendK = tier == TIER_MID ? 0.6f : 1.0f;
                            }
                        }
                        addBlock(x, y, z, rgb, open, crossEdges ? nOk : null);
                        curGround = null;
                    }
                }
            }
        }
        if (decorOn && tier <= TIER_MID) {
            addDirtDecor(chunk, minX, minZ, top, ts, tb);
            addCeilingClover(chunk, minX, minZ);
        }
        if (decorOn && tier <= TIER_MID && PlantSet.fernsReplaced()) {
            addReplacedFerns(chunk, minX, minZ);
        }
        if (plN > 0) {
            emitPlanned();
        }
    }

    private static boolean isDecorGround(BlockState s) {
        return s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.MOSS_BLOCK);   // (round 48: and the moss block)
    }

    /**
     * Clover and ferns also grow on dirt, coarse dirt, rooted dirt and podzol (not only on grass blocks): the same patches, the same plants (addDecor with `dirt`), on the blocks of the
     * surface that have open air above and some sky light (no caves). The green they get is the grass colour of the biome.
     */
    private void addDirtDecor(LevelChunk chunk, int minX, int minZ, int[] top, int ts, int tb) {
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection section = sections[si];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(GrassMeshBuilder::isDecorGround)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(si) << 4;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState st = section.getBlockState(lx, ly, lz);
                        if (!isDecorGround(st)) {
                            continue;
                        }
                        int x = minX + lx;
                        int y = baseY + ly;
                        int z = minZ + lz;
                        above.set(x, y + 1, z);
                        BlockState up = world.getBlockState(above);
                        if (!up.getFluidState().isEmpty() || !up.getCollisionShape(world, above).isEmpty() || up.is(Blocks.SNOW) || up.is(Blocks.POWDER_SNOW)) {
                            continue;
                        }
                        if (!st.is(Blocks.MOSS_BLOCK) && world.getBrightness(LightLayer.SKY, above) < 7) {
                            continue;   // caves and dark hollows: nothing grows (round 48d: except on a moss block, which people lay indoors and in caves as a floor to decorate)
                        }
                        pos.set(x, y, z);
                        curTop = 1.0f;
                        curSlab = false;
                        curSteps = 0;
                        curEdge = 1.0f;
                        curBuilt = 0.0f;   // (1.1.0: addDecor reads it; dirt is not part of the lawn around a build)
                        curFrost = frostOf(pos);
                        curMoist = st.is(Blocks.MOSS_BLOCK) ? 0.90f : (st.is(Blocks.PODZOL) ? 0.75f : 0.30f);
                        int covered = 0;
                        for (int ddz = -OPEN_R; ddz <= OPEN_R; ddz++) {
                            for (int ddx = -OPEN_R; ddx <= OPEN_R; ddx++) {
                                int w = (OPEN_R + 1 - Math.abs(ddx)) * (OPEN_R + 1 - Math.abs(ddz));   // (round 51: a wide triangle, was 3x3: the canopy gaps no longer step the height of the grass from block to block)
                                if (top[(lz + tb + ddz) * ts + (lx + tb + ddx)] > y + 1) {
                                    covered += w;
                                }
                            }
                        }
                        float open = 1.0f - covered / (float) ((OPEN_R + 1) * (OPEN_R + 1) * (OPEN_R + 1) * (OPEN_R + 1));
                        open = open * open * (3.0f - 2.0f * open);
                        light = LightCoordsUtil.getLightCoords(world, above);
                        // round 22: the clover (and the ferns, flowers) on dirt is GREEN: dirt has no colour provider, so GrassBlocks.color gave the colour dirt has on a map (brown); a plant takes the colour
                        // of the grass of the biome (what a fern gets there), as on a grass block
                        int rgb = PackTint.apply(GrassBlocks.plantColor(world, pos), true);
                        decorThick = st.is(Blocks.MOSS_BLOCK) ? mossThick(x, z, 4801) : 1.0f;
                        addDecor(x, y, z, rgb, open, vnoise(x * 0.07f, z * 0.07f, 23), true);
                        decorThick = 1.0f;
                        if (!st.is(Blocks.MOSS_BLOCK)) {
                            addGroundBlades(x, y, z, rgb);   // round 54: the ground element on dirt (dormant: GROUND_CARDS is false)
                            addMossOnDirt(x, y, z, rgb);     // round 56: the moss on dirt, here and there, random like the clover (both styles)
                        }
                    }
                }
            }
        }
    }

    /**
     * Round 54: THE GROUND ELEMENT ON DIRT (the author: "the ground grass on the dirt blocks, some blocks have it and some do not, random like the clover"). Dirt, coarse dirt, rooted dirt and
     * podzol (not the moss block: it has its clover) get a few small CLUMPS of the ground element (three crossed plates of the clump sheets, the same ones the small tufts and the moss are made of), each leaning its own way. WHICH blocks get them is random like the clover: a hash of the block against a chance that
     * follows slow patches of about 7 blocks (a place with many blocks and a place with hardly one: about 3 blocks in 10 in the thinnest places, 9 in 10 in the thickest), and a block that
     * has them has more or fewer. The Pixel style has the same clumps (K_CROP + 5: the same sheet on the pixel grid). Nothing on a block with a step or a drop beside it, in the snow, or on a block where a plant of the
     * plan lies. Same ranks as the lawn blades (10..15: the shader shrinks them away before LOD3), same colour model as the clover on dirt (the grass colour of the biome, never the brown of the dirt).
     */
    private void addGroundBlades(int x, int y, int z, int rgb) {
        if (!GROUND_CARDS || plantClaimed(x, z)) {
            return;
        }
        if (hardSteps(curSteps) != 0 || curFrost > 0.35f || curEdge < 0.25f) {
            return;
        }
        final int bs = blockSeedOf(x, y, z) * 0x2C1B3C6D + 0x6A09E667;
        final float patch = smooth((vnoise(x * 0.15f + 11.3f, z * 0.15f + 4.7f, 5407) - 0.30f) / 0.40f);   // 0 .. 1, patches of about 7 blocks
        if (hash(bs, 1, 8801) >= 0.30f + 0.62f * patch) {
            return;   // this block has none (random, like the clover)
        }
        final int br = (rgb >> 16) & 255;
        final int bg = (rgb >> 8) & 255;
        final int bbl = rgb & 255;
        cvNow = cfg.colorVariation * COLOR_VAR_K * 0.8f;
        setAge(0.8f * (vnoise(x * 0.13f, z * 0.13f, 77) - 0.5f) * 2.0f, 0.0f, warmPatch(x, z), 0.0f);
        frostNow = 0.0f;
        flowerAmt = 0.0f;
        blendNow = false;
        lvlNow = false;
        // round 54: CLUMPS (the author: 'not thin sheets, separate clumps'): every one is three crossed plates of the clump sheets (Stylized S_CROP + 2, Pixel K_CROP + 5), leaning outwards like the small tufts
        float want = (tier == TIER_NEAR ? 1.7f : (tier == TIER_LITE ? 1.1f : 0.7f)) * (0.55f + 0.90f * patch) * (0.7f + 0.6f * hash(bs, 2, 8802));
        int ns = (int) want;
        if (hash(bs, 3, 8803) < want - ns) {
            ns++;
        }
        final float rootY = y + curTop - 0.03f;
        final boolean smoothTex = !cfg.pixelStyle;
        final float asp = GROUND_ASPECT;
        for (int k = 0; k < ns; k++) {
            int v = Math.min(TuftData.VARIANTS - 1, (int) (hash(bs, k, 8812) * TuftData.VARIANTS));
            int rg = TuftData.region(v, tier == TIER_NEAR ? (smoothTex ? TuftData.S_CROP + 2 : TuftData.K_CROP + 5) : (smoothTex ? TuftData.S_MIDS : TuftData.K_MIDS));
            float cx = x + 0.12f + 0.76f * hash(bs, k, 8813);
            float cz = z + 0.12f + 0.76f * hash(bs, k, 8814);
            float yaw0 = hash(bs, k, 8815) * 3.14159265f;
            float ph = (0.18f + 0.14f * hash(bs, k, 8816)) * cfg.clumpSize;
            float width = ph * asp * (0.90f + 0.25f * hash(bs, k, 8817));
            curRank = 10 + Math.min(5, (int) (hash(bs, k, 8818) * 6.0f));
            planeSeedF = hash(bs, k, 8819);
            for (int m = 0; m < 2; m++) {
                float yaw = yaw0 + m * (3.14159265f / 2.0f);
                float ax = (float) Math.cos(yaw);
                float az = (float) Math.sin(yaw);
                float lean = 0.25f + 0.45f * hash(bs, k * 4 + m, 8819);
                float side = (m & 1) == 0 ? 1.0f : -1.0f;
                decorLeaf(rg, br, bg, bbl, cx, cz, ax, az, -az * side, ax * side, ph * (float) Math.sin(lean), width, rootY, ph * (float) Math.cos(lean), ph, yawSeed(yaw));
            }
        }
    }

    /**
     * Round 56 (the author: "make the moss grass grow on the dirt too, at random like the clover"): THE MOSS ON DIRT. Dirt, coarse dirt, rooted dirt and podzol (the blocks addDirtDecor looks at; the moss block has its clover) get
     * little clumps of the MOSS, the very short dense grass of the clover fields: the same sprite as the moss of a grass block (Stylized S_CROP + 3, Pixel K_CROP + 10; the moss of the far level is the small far sheet), the same
     * size (MOSS_W0 .. MOSS_W1 wide, 0.10 .. 0.26 high), lying over like a carpet (the sheets lean), in the grass colour of the biome (never the brown of the dirt). WHICH blocks get it is random like the clover: a hash of the block
     * against a chance that follows slow patches of about 8 blocks (about 2 blocks in 10 in the thinnest places, 8 in 10 in the thickest), and a block that has it has more or fewer clumps. Nothing in the snow, on a block with a step
     * or a drop beside it, or where a plant of the plan lies. The far levels (LOD2 on) draw none: the shader shrinks the ranks 10 .. 15 away before LOD3 like it does for the clover. In the Draw style the moss is the drawing too.
     */
    private void addMossOnDirt(int x, int y, int z, int rgb) {
        if (!tex || tier > TIER_LITE || plantClaimed(x, z)) {
            return;
        }
        if (hardSteps(curSteps) != 0 || curFrost > 0.35f || curEdge < 0.25f) {
            return;
        }
        final int bs = blockSeedOf(x, y, z) * 0x2C1B3C6D + 0x1F83D9AB;
        final float patch = smooth((vnoise(x * 0.12f + 3.1f, z * 0.12f + 8.9f, 5471) - 0.30f) / 0.40f);   // 0 .. 1, patches of about 8 blocks
        if (hash(bs, 1, 8861) >= 0.22f + 0.60f * patch) {
            return;   // this block has none (random, like the clover)
        }
        final float want = (tier == TIER_NEAR ? 3.0f : 1.3f) * (0.55f + 0.90f * patch) * (0.7f + 0.6f * hash(bs, 2, 8862));
        drawMossClumps(x, y, z, rgb, bs, want, false);
    }

    /**
     * Round 57 (the author: "some of the grass still has empty places, the moss is not everywhere, but it has to be, it is what covers the ground"): THE GROUND MOSS. Every grass block gets a thin cover of little moss clumps
     * (the same clumps as the moss on dirt, spread evenly over the block like the small tufts so there are no bare spots and no heaps), under the tall and the medium grass too: before, the moss only grew where the class of
     * the place was moss or short, and between the tufts of a tall field the ground showed. The amount follows the Ground moss slider (1 = default, 0 = off); less under a clover patch (the clover is the cover there) and towards the
     * edge of the grass; none in the snow, on a block with a step or a drop beside it, over a rail, or where a plant of the plan lies. LOD0 and LOD1 only (the far levels have no ranks 10 .. 15).
     */
    private void addMossCover(int x, int y, int z, int rgb) {
        final float k = cfg.groundMoss;
        if (k <= 0.01f || !tex || tier > TIER_LITE || curFlat || curFrost > 0.35f || curEdge < 0.15f || hardSteps(curSteps) != 0 || plantClaimed(x, z)) {
            return;
        }
        final int bs = blockSeedOf(x, y, z) * 0x2C1B3C6D + 0x3C6EF372;
        final float want = (tier == TIER_NEAR ? 4.0f : 1.6f) * k * (1.0f - 0.85f * curCc) * Math.min(1.0f, curEdge) * (0.85f + 0.30f * hash(bs, 2, 8962));
        drawMossClumps(x, y, z, rgb, bs, want, true);
    }

    /**
     * The clumps of moss of one block (addMossOnDirt and addMossCover): about 'want' of them, each two crossed sheets near (one at LOD1), 0.10 .. 0.26 high, lying over like a carpet, in the grass colour of the biome.
     * spread = the ground moss of a grass block: the places come from an even sequence, the colour blends with the ground like the tufts, a clump keeps off a clover patch or a bush now and then, and it is never higher than the room
     * under a block on top. In the Draw style the moss is the drawing too.
     */
    private void drawMossClumps(int x, int y, int z, int rgb, int bs, float want, boolean spread) {
        final int br = (rgb >> 16) & 255;
        final int bg = (rgb >> 8) & 255;
        final int bbl = rgb & 255;
        final boolean smoothTex = !cfg.pixelStyle;
        cvNow = cfg.colorVariation * COLOR_VAR_K * 0.8f;
        setAge(0.8f * (vnoise(x * 0.13f, z * 0.13f, 77) - 0.5f) * 2.0f, 0.0f, warmPatch(x, z), 0.0f);
        frostNow = 0.0f;
        flowerAmt = 0.0f;
        blendNow = spread && curGround != null;
        lvlNow = false;
        gradOn = true;
        gradSoft = true;
        int ns = (int) want;
        if (hash(bs, 3, 8863) < want - ns) {
            ns++;
        }
        final int rowsTex = Math.min(CROP_MAX, MOSS_TEX_ROWS);
        final float rootY = y + curTop - 0.03f;
        final float r2u = hash(bs, 11, 8880);
        final float r2v = hash(bs, 12, 8881);
        for (int c = 0; c < ns; c++) {
            curRank = 10 + Math.min(5, (int) (hash(bs, c, 8864) * 6.0f));
            if (curRank >= KEEP[tier]) {
                continue;
            }
            float cpx = 0.08f + 0.84f * hash(bs, c, 8865);
            float cpz = 0.08f + 0.84f * hash(bs, c, 8866);
            if (spread) {
                final float qu = r2u + c * 0.7548776662f;
                final float qv = r2v + c * 0.5698402910f;
                cpx = 0.06f + 0.88f * (qu - (float) Math.floor(qu));
                cpz = 0.06f + 0.88f * (qv - (float) Math.floor(qv));
            }
            final float yaw0 = hash(bs, c, 8867) * 6.2831855f;
            final float h = (spread ? 0.12f : 0.10f) + 0.16f * hash(bs, c, 8868);   // (the ground moss is a little taller, so one clump covers more)
            if (spread && clrN > 0 && onDecor(x + cpx, z + cpz, h, hash(bs, c, 8882))) {
                continue;
            }
            final int variant = Math.min(TuftData.VARIANTS - 1, (int) (hash(bs, c, 8869) * TuftData.VARIANTS));
            final int planes = tier == TIER_NEAR ? 2 : 1;
            for (int k = 0; k < planes; k++) {
                final float yaw = yaw0 + k * (3.14159265f / 3.0f) + (hash(bs, c * 4 + k, 8870) - 0.5f) * 0.35f;
                final float ax = (float) Math.cos(yaw);
                final float az = (float) Math.sin(yaw);
                final float off = (hash(bs, c * 4 + k, 8871) - 0.5f) * 0.08f;
                final float cx = x + cpx - az * off;
                final float cz = z + cpz + ax * off;
                float ph = h * (0.88f + 0.24f * hash(bs, c * 4 + k, 8872)) * SHORT_LEN_K;
                if (spread && curShelter) {
                    ph = Math.min(ph, Math.max(0.05f, curRoom - 0.03f));
                }
                final float width0 = Math.max(0.12f, (MOSS_W0 + MOSS_W1 * hash(bs, c, 8873)) * (0.85f + 0.40f * hash(bs, c, 8874)) * (0.78f + 0.22f * Math.min(1.0f, (MOSS_ROWS - 6) / 5.0f))) * cfg.clumpSize * (spread ? 1.25f : 1.0f);   // (the ground moss: wider clumps)
                final float width = Math.min(width0 * WMUL[tier], Math.max(width0, 2.6f));
                final int region;
                final int bands;
                if (tier == TIER_NEAR) {
                    region = TuftData.region(variant, smoothTex ? TuftData.S_CROP + smoothCrop(rowsTex) : TuftData.K_CROP + rowsTex - CROP_MIN);
                    bands = MOSS_BANDS;
                } else {
                    region = TuftData.region(variant, smoothTex ? TuftData.S_MIDS : TuftData.K_MIDS);
                    bands = 2;
                }
                final float lean = (((k & 1) == 0) ? 1.0f : -1.0f) * (0.90f + 0.90f * hash(bs, c * 4 + k, 8875));   // (the moss sheets lie over, so they cover the ground seen from above)
                planeSeedF = hash(bs, c * 4 + k, 8876);
                addTexturedSheet(region, bands, cx, cz, ax, az, width, rootY, ph, yawSeed(yaw), br, bg, bbl, lean);
                minYSeen = Math.min(minYSeen, y);
                maxYSeen = Math.max(maxYSeen, (int) Math.ceil(rootY + ph) + 1);
            }
        }
        gradOn = false;
        gradSoft = false;
        blendNow = false;
    }

    /**
     * Round 48d: the clover on a MOSS BLOCK (a floor or a ceiling people decorate with) is a little thicker here and thinner there, so it looks hand-placed and not like a flat even carpet:
     * decorThick multiplies the chance that a plant of a patch stays in this block (1.0 everywhere else), and goes from about 0.6 (a thin place) to 1.1 (full) in slow noise of a few blocks.
     */
    private float decorThick = 1.0f;

    private static float mossThick(int x, int z, int seed) {
        return 0.62f + 0.50f * vnoise(x * 0.45f + 3.1f, z * 0.45f + 7.7f, seed);
    }

    /** round 48b: true while the clover of a CEILING is built (the root at the underside of the block, the leaves reach sideways and down) */
    private boolean decorFlip = false;

    /**
     * Round 48b: clover also hangs UNDER a moss block (the ceiling of a lush cave): a moss block with plain air under it. The same patches as on a floor (cloverPatchOf goes by x, z), the leaves
     * mirrored: the root at the underside of the block, the leaves reaching sideways and DOWN. Only the clover (no ferns, bushes or flowers), only under the moss block, only with air right under it
     * (no cave vines or spore blossoms in the way), and no sky-light test (a cave is dark; the light of the air block under it lights the leaves).
     */
    private void addCeilingClover(LevelChunk chunk, int minX, int minZ) {
        final LevelChunkSection[] sections = chunk.getSections();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        final boolean smoothTex = !cfg.plantsPixel();
        final float dens = Math.max(0.05f, cfg.density / GrassConfig.DENSITY_BASE);
        for (int si = 0; si < sections.length; si++) {
            final LevelChunkSection section = sections[si];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(st -> st.is(Blocks.MOSS_BLOCK))) {
                continue;
            }
            final int baseY = chunk.getSectionYFromSectionIndex(si) << 4;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        if (!section.getBlockState(lx, ly, lz).is(Blocks.MOSS_BLOCK)) {
                            continue;
                        }
                        final int x = minX + lx;
                        final int y = baseY + ly;
                        final int z = minZ + lz;
                        below.set(x, y - 1, z);
                        if (!world.getBlockState(below).isAir()) {
                            continue;
                        }
                        pos.set(x, y, z);
                        curTop = 1.0f;
                        curSlab = false;
                        curSteps = 0;
                        curEdge = 1.0f;
                        curBuilt = 0.0f;
                        curFrost = 0.0f;
                        curCool = 0.0f;
                        curMoist = 0.90f;
                        curGround = null;
                        lvlNow = false;
                        light = LightCoordsUtil.getLightCoords(world, below);
                        final int rgb = PackTint.apply(GrassBlocks.plantColor(world, pos), true);
                        decorFlip = true;
                        decorThick = mossThick(x, z, 4802);
                        addCloverPatches(x, y, z, (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, true, 0.0f, 0.5f, dens, smoothTex);
                        decorFlip = false;
                        decorThick = 1.0f;
                    }
                }
            }
        }
    }

    /** frost of a block from the base temperature of its biome: none from 0.28 (taiga 0.25 only a hint), full at about -0.02 and below (snowy plains / taiga, grove ...) */
    private float frostOf(BlockPos p) {
        float t = world.getBiome(p).value().getBaseTemperature();
        final float frost = Math.max(0.0f, Math.min(1.0f, (0.28f - t) / 0.30f));
        curCool = frost > 0.35f ? 0.0f : Math.max(0.0f, Math.min(1.0f, (0.45f - t) / 0.25f));   // (round 73)
        return frost;
    }

    /** border (blocks) of the height map of a column */
    private static final int TOP_B = 6;   // (4 before 'built' grass: the border must reach BUILT_R, or the lawn around a house would end on the chunk line)
    /** the lawn around what the player built: full within BUILT_FULL blocks, fading out to nothing at BUILT_END (BUILT_R is the reach of the scan, <= TOP_B) */
    private static final int BUILT_R = 6;
    private static final float BUILT_FULL = 2.0f, BUILT_END = 6.5f;
    private static final int[] RING_DX = {3, -3, 0, 0, 2, -2, 2, -2};
    private static final int[] RING_DZ = {0, 0, 3, -3, 2, 2, -2, -2};
    private final int[] ringBuf = new int[8];

    /** the block's surface minus the median surface of a ring of 8 blocks 3 blocks around it: > 0 = ridge / hilltop, < 0 = hollow, about +-4 at most (the median ignores a tree or two) */
    private float convexity(int[] top, int lx, int lz, int ownTop) {
        int n = 0;
        int bottom = world.getMinY() + 1;
        for (int i = 0; i < 8; i++) {
            int t = top[(lz + TOP_B + RING_DZ[i]) * (16 + 2 * TOP_B) + (lx + TOP_B + RING_DX[i])];
            if (t > bottom) {
                int j = n++;
                while (j > 0 && ringBuf[j - 1] > t) {
                    ringBuf[j] = ringBuf[j - 1];
                    j--;
                }
                ringBuf[j] = t;
            }
        }
        if (n < 4) {
            return 0.0f;
        }
        float median = 0.5f * (ringBuf[n / 2] + ringBuf[(n - 1) / 2]);
        return Math.max(-4.0f, Math.min(4.0f, ownTop - median));
    }

    /**
     * How far the block is from the edge of the grass: 1 = well inside the field, down to 0.30 right next to bare ground (a path, sand, a house wall ...) and 0.55 next to water.
     * It is the share of the tufts that grow there (and they are lower too): the field thins out over about 3 blocks instead of ending at the block edge.
     * The distance gets a little noise, so the edge is ragged, not a straight line. Looks 3 blocks around (the height map has a 4 block border).
     */
    private float edgeOf(byte[] ground, int lx, int lz, int x, int z) {
        final int ts = 16 + 2 * TOP_B;
        int bare2 = 99;
        int water2 = 99;
        for (int dz = -3; dz <= 3; dz++) {
            for (int dx = -3; dx <= 3; dx++) {
                int k = ground[(lz + TOP_B + dz) * ts + (lx + TOP_B + dx)];
                if (k == 0) {
                    continue;
                }
                int d2 = dx * dx + dz * dz;
                if (d2 > 10) {
                    continue;
                }
                if (k == 1) {
                    bare2 = Math.min(bare2, d2);
                } else {
                    water2 = Math.min(water2, d2);
                }
            }
        }
        if (bare2 == 99 && water2 == 99) {
            return 1.0f;
        }
        float n = (vnoise(x * 0.37f, z * 0.37f, 41) - 0.5f) * 1.8f;   // ragged edge (+-0.4 block)
        float e = 1.0f;
        if (bare2 != 99) {
            float d = (float) Math.sqrt(bare2) + n;
            e = Math.min(e, 0.30f + 0.70f * smooth((d - 1.0f) / 2.5f));
        }
        if (water2 != 99) {
            float d = (float) Math.sqrt(water2) + n;
            e = Math.min(e, 0.55f + 0.45f * smooth((d - 1.0f) / 2.0f));
        }
        return e;
    }

    // ------------------------------------------------------------------ the fringe of the field (1.1.0 round 21)
    /** blocks from the edge of a block that is not grass (dirt, a path, stone, planks ...) to where the grass is whole again */
    private static final float FRINGE_W = 1.7f;
    /** the height factor right at that edge: the tufts run down to tiny moss clumps before they reach a block that is not grass */
    private static final float FRINGE_MIN = 0.14f;
    /** the blocks within 2 of the block being built that are not grass (offsets), gathered by gatherFringe */
    private final int[] frX = new int[25];
    private final int[] frZ = new int[25];
    private int frN = 0;

    private void gatherFringe(byte[] ground, int lx, int lz) {
        frN = 0;
        final int ts = 16 + 2 * TOP_B;
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                if (ground[(lz + TOP_B + dz) * ts + (lx + TOP_B + dx)] == 1) {
                    frX[frN] = dx;
                    frZ[frN] = dz;
                    frN++;
                }
            }
        }
    }

    /** 0 .. 1: how whole the grass is at (fx, fz), in block coordinates (0 .. 1 is the block being built): 0 on a block that is not grass, 1 from FRINGE_W blocks away from it (smooth in between) */
    private float fringeAt(float fx, float fz) {
        float best = FRINGE_W * FRINGE_W;
        for (int i = 0; i < frN; i++) {
            float ddx = Math.max(Math.max(frX[i] - fx, fx - (frX[i] + 1)), 0.0f);
            float ddz = Math.max(Math.max(frZ[i] - fz, fz - (frZ[i] + 1)), 0.0f);
            best = Math.min(best, ddx * ddx + ddz * ddz);
        }
        return smooth((float) Math.sqrt(best) / FRINGE_W);
    }

    // terrain conditions of the block being built (set by buildColumn / addBlock)
    private float curMoist, curConv;
    /** how far inside the grass field the block is, 1 = inside, 0.3 = next to a path (see edgeOf) */
    private float curEdge = 1.0f;
    /** a block that is not a full block (a slab on top, a fence post, a wall, a lantern ...) stands on this grass block: the grass under it is low and dense (see shelterRoom) */
    private boolean curShelter;
    /** the tiny flowers on the moss clumps of the block being built (positions and seeds, drawn at the end of addTufts) */
    private final float[] mossFx = new float[12];
    private final float[] mossFz = new float[12];
    private final int[] mossFs = new int[12];
    private int mossFn;
    /** the free height (blocks) above the grass surface when curShelter */
    private float curRoom = 99.0f;
    /** 0..1: how close the grass block is to what the player built (a house, a fence, a path, a railway ...): 1 within about a block of it, 0 beyond three blocks. The grass there is short and fluffy */
    private float curBuilt;
    /** a rail, a pressure plate or a wire lies on this grass block: no tufts over it */
    private boolean curFlat;
    /** how cold the biome of the block is, 0..1 (0 = not at all, 1 = snowy): the tips of the tufts get a dusting of frost (see packCol) */
    private float curFrost = 0.0f;
    /** round 73: how cool the biome of the block is, without snow on the ground: 0 from a base temperature of 0.45 up (forest, birch, plains ...), 1 at 0.20 and below (windswept hills, taiga 0.8); 0 where the snow lies (curFrost > 0.35); set by frostOf. More clover patches and ferns grow in the cool biomes. */
    private float curCool = 0.0f;
    /** frost on the tuft being built: curFrost x a random share of its own */
    private float frostNow = 0.0f;
    /** the height factor and the chance factor for tall tufts that come from those conditions (growthOf) */
    private float curGrowth = 1.0f, curTallCond = 1.0f;
    /** bit 0 = -x, 1 = +x, 2 = -z, 3 = +z: that side of the block is a step (a wall = a higher block, or a drop = a lower block / water); 0 on flat ground */
    private int curSteps = 0;
    /** 0..1: how much of this block lies under a clover patch ON a lawn (round 8: the clover takes the place of the short grass there: the carpet and the cut blades thin out, see cloverCoverAt) */
    private float curCc = 0.0f;
    private final BlockPos.MutableBlockPos sMp = new BlockPos.MutableBlockPos();
    private static final int[] SIDE_DX = {-1, 1, 0, 0};
    private static final int[] SIDE_DZ = {0, 0, -1, 1};

    /**
     * bit i (0..3) = side i has a step (the neighbour is lower, higher or not there); bit 4 + i = that step is SOFT: less than a block of difference (a bottom slab, a Windfall layer, a full block
     * next to a slab). Round 22: the thinning of the grass at the edge of a step (hardSteps) is for real drops and walls only; on terrain made of slabs or layers nearly every block has a soft step,
     * and it used to get no lawn, no clover, almost no tall grass: a flat dark top with a few lonely blades.
     */
    private int stepBits(int x, int y, int z) {
        int bits = 0;
        for (int i = 0; i < 4; i++) {
            int nx = x + SIDE_DX[i];
            int nz = z + SIDE_DZ[i];
            sMp.set(nx, y + 1, nz);
            VoxelShape wallShape = world.getBlockState(sMp).getCollisionShape(world, sMp);
            if (!wallShape.isEmpty()) {
                bits |= 1 << i;                                   // a wall: the neighbour is higher
                if (1.0f + (float) wallShape.max(Direction.Axis.Y) - curTop < 0.99f) {
                    bits |= 16 << i;                              // (soft: a slab or a layer, less than a block above our ground)
                }
                continue;
            }
            sMp.set(nx, y, nz);
            BlockState same = world.getBlockState(sMp);
            if (curSlab) {
                // our ground is a bottom slab (its top is at 0.5): a neighbour whose top is 0.5 too (a slab) is flat ground, a higher one (a full block, a top slab) is a wall, a lower one a drop
                if (same.isAir() || !same.getFluidState().isEmpty()) {
                    bits |= 1 << i;
                    if (same.getFluidState().isEmpty() && Math.abs(curTop - groundBelow(nx, y, nz)) < 0.99f) {
                        bits |= 16 << i;                          // (soft: a full block under the empty cell = half a block lower)
                    }
                } else {
                    VoxelShape ns = same.getCollisionShape(world, sMp);
                    double nt = ns.isEmpty() ? -1.0 : ns.max(Direction.Axis.Y);
                    if (nt > 0.52 || nt < 0.48) {
                        bits |= 1 << i;
                        if (nt >= 0.0 || Math.abs(curTop - groundBelow(nx, y, nz)) < 0.99f) {
                            bits |= 16 << i;                      // (soft: next to a slab the difference is never a whole block)
                        }
                    }
                }
                continue;
            }
            boolean sturdy = same.isFaceSturdy(world, sMp, Direction.UP);
            if (same.isAir() || !same.getFluidState().isEmpty() || !sturdy) {
                bits |= 1 << i;                                   // a drop: the neighbour is lower (or water)
                if (same.getFluidState().isEmpty()) {
                    float pf = partialFrac(same);
                    float nTop;
                    if (pf > 0.0f) {
                        nTop = pf;                                // a layer or a bottom slab in the cell next to ours
                    } else {
                        VoxelShape ns = same.getCollisionShape(world, sMp);
                        nTop = ns.isEmpty() ? groundBelow(nx, y, nz) : (float) ns.max(Direction.Axis.Y);
                    }
                    if (Math.abs(curTop - nTop) < 0.99f) {
                        bits |= 16 << i;                          // (soft: less than a block of difference)
                    }
                }
            }
        }
        return bits;
    }

    /** the height (blocks, relative to y) of the ground under the cell (x, y, z): the top of the block below it, or -9 when that is empty or water (a real drop) */
    private float groundBelow(int x, int y, int z) {
        sMp.set(x, y - 1, z);
        BlockState b = world.getBlockState(sMp);
        if (!b.getFluidState().isEmpty()) {
            return -9.0f;
        }
        VoxelShape sh = b.getCollisionShape(world, sMp);
        return sh.isEmpty() ? -9.0f : -1.0f + (float) sh.max(Direction.Axis.Y);
    }

    /** the steps of the block that thin its grass out: the hard ones (a drop or a wall of a whole block or more, water); the soft steps of slabs and layers only keep the sheets inside the block */
    private static int hardSteps(int steps) {
        return steps & 15 & ~(steps >> 4);
    }

    /**
     * Keeps a sheet inside the block on the sides that are steps (a wall would be poked through, a drop would be hung over). Only the sides in
     * `steps` are limited, so on flat ground nothing changes. The margin grows a little with the height (a taller tuft leans further out).
     * Returns {cx, cz, width}: the sheet gets narrower where the room is small and its centre moves in.
     */
    private static float[] fitToSteps(int x, int z, int steps, float cx, float cz, float ax, float az, float width, float ph, float taper) {
        if (taper <= 0.001f) {
            return new float[] {cx, cz, width};   // (round 45, "Wall tapering" 0: the sheet keeps its width and its place; it may reach into the wall)
        }
        float margin = 0.04f + 0.10f * Math.min(ph, 1.0f);
        float loX = (steps & 1) != 0 ? x + margin : x - 8.0f;
        float hiX = (steps & 2) != 0 ? x + 1.0f - margin : x + 9.0f;
        float loZ = (steps & 4) != 0 ? z + margin : z - 8.0f;
        float hiZ = (steps & 8) != 0 ? z + 1.0f - margin : z + 9.0f;
        float aax = Math.abs(ax);
        float aaz = Math.abs(az);
        float hw = 0.5f * width;
        if (aax > 0.02f) {
            hw = Math.min(hw, 0.5f * (hiX - loX) / aax);
        }
        if (aaz > 0.02f) {
            hw = Math.min(hw, 0.5f * (hiZ - loZ) / aaz);
        }
        hw = Math.max(0.06f, hw);
        float nx = Math.max(loX + aax * hw, Math.min(hiX - aax * hw, cx));
        float nz = Math.max(loZ + aaz * hw, Math.min(hiZ - aaz * hw, cz));
        if (taper < 0.999f) {
            return new float[] {cx + (nx - cx) * taper, cz + (nz - cz) * taper, width + (2.0f * hw - width) * taper};
        }
        return new float[] {nx, nz, 2.0f * hw};
    }

    /**
     * Conditions that decide how tall the grass of a block grows (everything below multiplies the random + noise parts, and is scaled by Height variation):
     * water within 4 blocks (+45% right at the water), hollows (up to +30%) and ridges / hilltops (down to -30%), the edge of a step (-20%, and
     * hardly any tall tufts), lush patches (+-12%). Tall tufts need open sky (not under trees) and like water and hollows.
     */
    private void growthOf(float open, float patch, int stepCount) {
        final float steps = stepCount * cfg.wallTaper;   // (round 45: "Wall tapering": how much a wall or a drop beside the block lowers its grass, 1 = as before, 0 = not at all)
        float hs = cfg.heightSpread();
        curGrowth = spread(1.0f + 0.45f * curMoist, hs)
                * spread(Math.max(0.70f, Math.min(1.30f, 1.0f - 0.15f * curConv)), hs)
                * spread(steps <= 0 ? 1.0f : Math.max(0.80f, 1.0f - 0.10f * steps), hs)
                * spread(0.88f + 0.24f * patch, hs)
                * spread(0.62f + 0.38f * curEdge, hs)
                * spread(1.0f - 0.45f * curFrost, hs);   // (cold biomes: the snow keeps the grass low, down to about 55% of the height)
        float hollow = Math.max(0.0f, Math.min(1.0f, 0.5f - 0.25f * curConv));
        curTallCond = 1.5f * open * open * (0.55f + 1.60f * curMoist) * (0.75f + 0.50f * hollow) * (steps <= 0 ? 1.0f : Math.max(0.30f, 1.0f - 0.25f * steps)) * curEdge * curEdge * (1.0f - 0.95f * curFrost);
    }

    // bit i set = neighbour i has been evaluated (index = (dx+1) + (dz+1)*3)
    private int nOkKnown = 0;
    /** surface of the block being built (1 = a full block, less = a Windfall layer) */
    private float curTop = 1.0f;
    /** the ground of the block being built is a bottom grass slab (a terrain-slab mod): its top is at 0.5 and the neighbours are compared with that */
    private boolean curSlab = false;
    /** ground height of the 3x3 blocks around the one being built (looked up when a sheet reaches over the edge) */
    private final float[] gnd = new float[9];
    private int gKnown = 0;
    private final BlockPos.MutableBlockPos gMp = new BlockPos.MutableBlockPos();

    /** Ground height (world y) where the point (wx, wz) is, as far as the 3x3 blocks around block (bx, by, bz) say. */
    private float groundAt(float wx, float wz, int bx, int by, int bz) {
        int dx = Math.max(-1, Math.min(1, (int) Math.floor(wx) - bx));
        int dz = Math.max(-1, Math.min(1, (int) Math.floor(wz) - bz));
        if (dx == 0 && dz == 0) {
            return by + curTop;
        }
        int idx = (dx + 1) + (dz + 1) * 3;
        if ((gKnown & (1 << idx)) == 0) {
            gKnown |= 1 << idx;
            gnd[idx] = neighbourSurface(bx + dx, by, bz + dz);
        }
        return gnd[idx];
    }

    /** The surface of a neighbouring column near height y (the block that carries our grass is at y). */
    private float neighbourSurface(int x, int y, int z) {
        gMp.set(x, y + 1, z);
        BlockState s = world.getBlockState(gMp);
        float t = partialFrac(s);
        if (t > 0.0f) {
            return y + 1 + t;                     // a layer one block up: higher than us
        }
        if (!s.isAir() && !s.getCollisionShape(world, gMp).isEmpty()) {
            return y + 1;                         // something solid: not ours to follow
        }
        gMp.set(x, y, z);
        s = world.getBlockState(gMp);
        t = partialFrac(s);
        if (t > 0.0f) {
            return y + t;
        }
        if (!s.isAir() && !s.getCollisionShape(world, gMp).isEmpty()) {
            return y + 1;
        }
        gMp.set(x, y - 1, z);
        s = world.getBlockState(gMp);
        t = partialFrac(s);
        if (t > 0.0f) {
            return y - 1 + t;
        }
        if (!s.isAir() && !s.getCollisionShape(world, gMp).isEmpty()) {
            return y;
        }
        return y - 1;
    }

    /**
     * How far the bottom of a sheet has to sink into the ground so that its ends touch the (lower) ground of the blocks next to
     * ours instead of hanging in the air: where Windfall layers meet, the neighbour is a few 1/16 lower. At most 0.32.
     */
    private float sinkFor(int x, int y, int z, float cx, float cz, float ax, float az, float width) {
        float hw = width * 0.5f;
        float e1x = cx - ax * hw;
        float e1z = cz - az * hw;
        float e2x = cx + ax * hw;
        float e2z = cz + az * hw;
        if ((int) Math.floor(e1x) == x && (int) Math.floor(e1z) == z && (int) Math.floor(e2x) == x && (int) Math.floor(e2z) == z) {
            return 0.0f;
        }
        float low = Math.min(groundAt(cx, cz, x, y, z), Math.min(groundAt(e1x, e1z, x, y, z), groundAt(e2x, e2z, x, y, z)));
        return Math.max(0.0f, Math.min(0.32f, y + curTop - low));
    }
    /** what the block being built gets: an imposter quad and / or its tufts */
    private boolean blkImp;
    private boolean blkTufts = true;

    private boolean neighbourOk(boolean[] nOk, int x, int y, int z, int dx, int dz) {
        int idx = (dx + 1) + (dz + 1) * 3;
        if ((nOkKnown & (1 << idx)) != 0) {
            return nOk[idx];
        }
        nOkKnown |= 1 << idx;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos(x + dx, y, z + dz);
        BlockState n = world.getBlockState(mp);
        boolean ok = false;
        if (!n.isAir() && !GrassBlocks.is(n) && n.isFaceSturdy(world, mp, Direction.UP)) {
            mp.set(x + dx, y + 1, z + dz);
            BlockState a = world.getBlockState(mp);
            ok = a.getCollisionShape(world, mp).isEmpty() && a.getFluidState().isEmpty();
        }
        nOk[idx] = ok;
        return ok;
    }

    private void addBlock(int x, int y, int z, int rgb, float open, boolean[] nOk) {
        Rng rng = new Rng(x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ 0x5bd1e995);
        float patch = vnoise(x * 0.11f, z * 0.11f, 11);          // lush / sparse patches
        float heightVar = vnoise(x * 0.07f, z * 0.07f, 23);      // slow height waves across the map
        curSteps = tier <= TIER_MID ? stepBits(x, y, z) : 0;    // (the far levels do not look: a few pixels, and the look-ups would cost more than they show)
        growthOf(open, patch, Integer.bitCount(hardSteps(curSteps)));
        curCc = (blkTufts && decorOn && tier <= TIER_MID) ? cloverCoverAt(x, z, open) : 0.0f;
        if (blkTufts && curCc < 0.80f && carpetClaimed(x, z)) {
            curCc = 0.80f;   // (round 10) the ginger and purslane carpets take the place of the short grass, like the clover does
        }
        gatherClear(x, z, open);   // (round 18: the clover patches and the bushes that this block stands on: the tufts keep off them, see onDecor)
        if (blkImp) {
            addImposter(x, y, z, rgb, open, heightVar);
        }
        if (blkTufts) {
            if (!curFlat) {
                addTufts(x, y, z, rgb, open, nOk, rng, patch, heightVar);   // (a rail / plate / wire on the block: no tufts over it, the lawn carpet only)
                addMossCover(x, y, z, rgb);   // round 57: the ground moss, on every grass block
            }
            if (tier <= TIER_MID && decorOn) {
                addLawnCover(x, y, z, rgb, open);
                if (!curShelter && !curFlat) {   // (1.1.0: every block, so the clover patches around a build have no holes; the ferns and the flowers of the wild field thin out by curBuilt inside addDecor. Never over a rail / plate / wire)
                    addDecor(x, y, z, rgb, open, heightVar, false);
                }
            }
        }
    }

    /**
     * 1.1.0 round 18: THE GRASS KEEPS OFF THE CLOVER AND THE BUSHES. A medium or tall tuft that stood on a clover patch or a bush hid it (the author: "it will not be seen, and not pretty"); before, only the short
     * tufts under a clover patch of the lawn gave way (curCc), and nothing gave way to the bushes. Now every tuft whose place lies on a patch is left out by chance: the patches (the same cells and shapes
     * as addCloverPatches and addBushPatches build them) that touch the block are collected once per block (gatherClear), and a tuft asks them (onDecor). The chance is 1 in the heart, falls towards the rim
     * (a bigger tuft reaches farther over the rim) and follows how much the patch really has there (a wild clover patch in the tall grass has fewer plants than one on the lawn). The same hash at every level of
     * detail, so nothing pops when a column switches level.
     */
    private static final int CLR_MAX = 20;
    /** the chance that a tuft in the heart of a clover patch is left out: BASE everywhere, + SHORT x (how short the grass of the place is, 0 .. 1), + COVER x (under the trees / round a build, 0 .. 1) */
    private static final float CLR_CLOVER_BASE = 0.12f, CLR_CLOVER_SHORT = 0.50f, CLR_CLOVER_COVER = 0.80f;
    /** how far from the middle (1 = the rim of the oval) the chance is still full: the chance is 1 x its strength up to RIM - width and falls to 0 at RIM (clover 0.90, bush 1.00) */
    private static final float CLR_CLOVER_RIM = 0.90f, CLR_BUSH_RIM = 1.00f;
    /** round 51: the skirt of a clover patch (see cloverSkirt): the grass reaches its full height SKIRT_W blocks from the rim; at the rim it keeps SKIRT_MIN of it */
    private static final float SKIRT_W = 1.7f, SKIRT_MIN = 0.28f;
    /** round 51: the reach (in blocks) of the openness of the sky above a block: a triangle of 2 x OPEN_R + 1 blocks (it was the 3 x 3 neighbourhood) */
    private static final int OPEN_R = 3;
    private final float[] clrX = new float[CLR_MAX];
    private final float[] clrZ = new float[CLR_MAX];
    private final float[] clrRX = new float[CLR_MAX];
    private final float[] clrRZ = new float[CLR_MAX];
    private final float[] clrC = new float[CLR_MAX];
    private final float[] clrS = new float[CLR_MAX];
    private final float[] clrStr = new float[CLR_MAX];
    private final boolean[] clrBush = new boolean[CLR_MAX];
    private int clrN = 0;

    private void gatherClear(int x, int z, float open) {
        clrN = 0;
        if (!(blkTufts && decorOn && tier <= TIER_MID) || hardSteps(curSteps) != 0 || curFrost > 0.35f || curEdge < 0.25f || curShelter || curFlat) {
            return;   // (the blocks where addDecor draws nothing: no clover and no bush there, so nothing to keep the grass off)
        }
        final float forest = smooth((0.60f - open) / 0.40f);
        final float cq = classAt(x, z);
        final float builtK = curBuilt * smooth(open / 0.15f);
        final float habShort = 1.0f - smooth((cq - 0.25f) / 0.35f);
        final int cix = Math.floorDiv(x, CP_CELL);
        final int ciz = Math.floorDiv(z, CP_CELL);
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                if (clrN >= CLR_MAX || !cloverPatchOf(cix + jx, ciz + jz, x, z, forest)) {
                    continue;
                }
                // where the clover is the cover of the ground (under the trees, round a build) the grass is low anyway and gives way strongly; in the open the clearing follows the SHORT grass only: the medium and
                // the tall grass of the wild field keep almost all their tufts (the clover plants are sprinkled between them there)
                final float cover = Math.max(0.95f * forest, builtK);
                if ((cpBuiltOnly || cpForestOnly) && cover * curEdge < 0.05f) {
                    continue;
                }
                clrX[clrN] = cpX;
                clrZ[clrN] = cpZ;
                clrRX[clrN] = cpRX;
                clrRZ[clrN] = cpRZ;
                clrC[clrN] = 1.0f;
                clrS[clrN] = 0.0f;
                clrStr[clrN] = Math.min(0.95f, (CLR_CLOVER_BASE + (cpBuiltOnly || cpForestOnly ? 0.0f : CLR_CLOVER_SHORT * habShort) + CLR_CLOVER_COVER * cover) * curEdge);
                clrBush[clrN] = false;
                clrN++;
            }
        }
        final float habC = smooth((cq - 0.04f) / 0.16f) * (1.0f - smooth((cq - 0.62f) / 0.20f));
        final float suitField = (0.65f + 0.35f * habC) * curEdge * (1.0f - smooth((cq - BP_CLASS_FIELD) / 0.12f));      // (round 19b: only as far as the grass of the block is low)
        final float suitForest = forest * curEdge * (1.0f - smooth((cq - BP_CLASS_FOREST) / 0.12f));
        if (Math.max(suitField, suitForest) < 0.03f) {
            return;
        }
        final int bix = Math.floorDiv(x, BP_CELL);
        final int biz = Math.floorDiv(z, BP_CELL);
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                if (clrN >= CLR_MAX || !bushPatchOf(bix + jx, biz + jz, x, z)) {
                    continue;
                }
                final BushP bp = bushRawOf(bix + jx, biz + jz);
                final float suitB = bp.forestOnly ? suitForest : suitField;
                if (suitB < 0.03f) {
                    continue;
                }
                clrX[clrN] = bp.cx;
                clrZ[clrN] = bp.cz;
                clrRX[clrN] = bp.rx;
                clrRZ[clrN] = bp.rz;
                clrC[clrN] = bp.cth;
                clrS[clrN] = bp.sth;
                clrStr[clrN] = Math.min(1.0f, 0.20f + 1.5f * suitB);
                clrBush[clrN] = true;
                clrN++;
            }
        }
    }

    /** round 51: how much of its height a tuft at (tx, tz) (world) keeps next to the clover patches collected by gatherClear: 1 far from them, SKIRT_MIN at the rim and inside (the bushes are tall plants: no skirt) */
    private float cloverSkirt(float tx, float tz) {
        float keep = 1.0f;
        for (int n = 0; n < clrN; n++) {
            if (clrBush[n]) {
                continue;
            }
            final float ex = (tx - clrX[n]) / clrRX[n];
            final float ez = (tz - clrZ[n]) / clrRZ[n];
            final float out = ((float) Math.sqrt(ex * ex + ez * ez) - 1.0f) * Math.min(clrRX[n], clrRZ[n]);   // blocks beyond the rim (negative inside)
            final float k = lerp(SKIRT_MIN, 1.0f, smooth(out / SKIRT_W));
            keep = Math.min(keep, lerp(1.0f, k, Math.min(1.0f, 1.25f * clrStr[n])));
        }
        return keep;
    }

    /** does the tuft at (tx, tz) (world) of height h stand on a patch collected by gatherClear, so that it is left out; rnd = its own random number 0..1 */
    private boolean onDecor(float tx, float tz, float h, float rnd) {
        final float mc = 0.10f * Math.min(1.0f, h);   // how far a tuft reaches over its own place (clover, bush)
        final float mb = 0.15f * Math.min(1.0f, h);
        final float tall = smooth((h - 0.15f) / 0.40f);   // 0 for the moss, 1 from about 0.55 up: a low tuft hides little, so the short grass stays in the heart of a patch more often (the heights step down to it)
        float pClear = 0.0f;
        for (int n = 0; n < clrN; n++) {
            final float dx = tx - clrX[n];
            final float dz = tz - clrZ[n];
            final float lx = dx * clrC[n] + dz * clrS[n];
            final float lz = -dx * clrS[n] + dz * clrC[n];
            final float len = (float) Math.sqrt(lx * lx + lz * lz);
            final float ex = lx / clrRX[n];
            final float ez = lz / clrRZ[n];
            final float dd0 = (float) Math.sqrt(ex * ex + ez * ez);              // 0 in the middle, 1 at the rim
            final float m = clrBush[n] ? mb : mc;
            final float dd = len > m ? dd0 * (1.0f - m / len) : 0.0f;            // (the rim comes m closer)
            final float core = clrBush[n] ? smooth((CLR_BUSH_RIM - dd) / 0.35f) : smooth((CLR_CLOVER_RIM - dd) / 0.60f);
            pClear = Math.max(pClear, core * clrStr[n] * (clrBush[n] ? 0.60f + 0.40f * tall : 0.30f + 0.70f * tall));
        }
        return rnd < pClear;
    }

    /** number of tufts of a block (the same at every level) */
    private int tuftTotal(Rng rng, float patch) {
        float full = 6.5f * cfg.density * (0.60f + 0.80f * patch);
        int total = (int) full;
        if (rng.next() < full - total) {
            total++;
        }
        return total;
    }

    /** keep rank 0..15 of tuft i of a block: random, so the tufts a level drops are spread evenly over the ground */
    private static int rankOf(int blockSeed, int i) {
        return Math.min(15, (int) (16.0f * hash(blockSeed, i + 1, 977)));
    }

    private static int blockSeedOf(int x, int y, int z) {
        return x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ 0x2545F491;
    }

    /** true when at least one tuft of this block survives the level (same random numbers as addBlock / addTufts) */
    private boolean anyKept(int x, int y, int z, float patch) {
        int total = tuftTotal(new Rng(x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ 0x5bd1e995), patch);
        int bs = blockSeedOf(x, y, z);
        int keep = KEEP[tier];
        for (int i = 0; i < total; i++) {
            if (rankOf(bs, i) < keep) {
                return true;
            }
        }
        return false;
    }

    /** chance that a grass block carries an imposter quad (about one per three blocks, more in lush patches) */
    private float impChance(float patch) {
        return Math.min(0.9f, 0.30f * cfg.density * (0.60f + 0.80f * patch));
    }

    /**
     * Imposter: one wide, low, tapered sheet (dark at the root, light at the tip, no pixels) standing in for the tufts of
     * a block. It is bent by the same wind as the tufts (the shader weakens that with the distance).
     */
    private void addImposter(int x, int y, int z, int rgb, float open, float heightVar) {
        Rng r = new Rng(x * 73856093 ^ y * 19349663 ^ z * 83492791 ^ 0x7A3B1C5D);
        float px = x + 0.1f + 0.8f * r.next();
        float pz = z + 0.1f + 0.8f * r.next();
        // 1.1.0 round 14: the height of the class of the place (see addTufts), so the far field has the same patches of low and tall grass
        final float cq = classAt(x, z) * biomeK(x, y, z);
        final float sv = cfg.heightRandom * HEIGHT_VAR_K;
        float hc = classHeight(cq, open);
        hc = hc >= HCLASS_MID ? HCLASS_MID * (float) Math.pow(hc / HCLASS_MID, sv) : HCLASS_MID * (float) Math.pow(hc / HCLASS_MID, Math.min(sv, 1.0f));
        final float wHigh = smooth((hc - 0.15f) / 0.30f);
        hc *= lerp(1.0f, lerp(HEIGHT_SHADE, HEIGHT_OPEN, open) / HEIGHT_OPEN, wHigh);
        hc *= lerp(1.0f, cfg.height, wHigh);
        hc *= lerp(1.0f, curGrowth, smooth((cq - 0.10f) / 0.25f));
        float ph = Math.max(0.14f, Math.min(1.6f, hc * (0.85f + 0.30f * r.next())));
        if (curShelter) {
            ph = Math.min(ph, Math.max(0.08f, curRoom - 0.03f));
        }
        float width = Math.min(2.6f, (1.4f + 1.0f * r.next()) * cfg.clumpSize);
        float yaw = r.next() * 3.14159265f;
        float ax = (float) Math.cos(yaw);
        float az = (float) Math.sin(yaw);
        float seed = yawSeed(yaw);
        float rootY = y + curTop - 0.03f;
        int br = (rgb >> 16) & 255;
        int bg = (rgb >> 8) & 255;
        int bbl = rgb & 255;
        cvNow = cfg.colorVariation * COLOR_VAR_K * 0.8f;   // (the slider is 0..2, 1 = the old default of 0.8)
        setAge(0.8f * (vnoise(x * 0.13f, z * 0.13f, 77) - 0.5f) * 2.0f, 0.0f, warmPatch(x, z), 0.0f);   // only the patch generation + golden patches: the far field keeps its mosaic
        flowerAmt = 0.0f;
        frostNow = curFrost * 0.5f;   // (the tufts of the same block have their tips frosted too, the imposter keeps half of it)
        planeSeedF = r.next();
        curRank = 16;   // 16.. = imposter (the shader grows it in where the tufts have shrunk away)
        if (curSteps != 0) {
            float[] fit = fitToSteps(x, z, curSteps, px, pz, ax, az, width, ph, cfg.wallTaper);
            px = fit[0];
            pz = fit[1];
            width = fit[2];
        }
        float topHalf = width * 0.22f;
        float botHalf = width * 0.5f;
        packCol(br, bg, bbl, 0.5f, 0.0f, 0.58f);
        int r0 = packR, g0 = packG, b0 = packB;
        packCol(br, bg, bbl, 0.5f, 1.0f, 1.02f);
        int r1 = packR, g1 = packG, b1 = packB;
        vert(px - ax * botHalf, rootY, pz - az * botHalf, r0, g0, b0, 0.0f, ph, seed, px, pz);
        vert(px + ax * botHalf, rootY, pz + az * botHalf, r0, g0, b0, 0.0f, ph, seed, px, pz);
        vert(px + ax * topHalf, rootY + ph, pz + az * topHalf, r1, g1, b1, 1.0f, ph, seed, px, pz);
        vert(px - ax * topHalf, rootY + ph, pz - az * topHalf, r1, g1, b1, 1.0f, ph, seed, px, pz);
        minYSeen = Math.min(minYSeen, y);
        maxYSeen = Math.max(maxYSeen, (int) Math.ceil(rootY + ph) + 1);
    }


    /** Pixel style: tufts made of several crossed planes, each plane = the hand-drawn alpha mask as pixel quads. */
    private void addTufts(int x, int y, int z, int rgb, float open, boolean[] nOk, Rng rng,
                          float patch, float heightVar) {
        // the same tufts exist at every detail level: a level keeps only the tufts whose rank is below KEEP[tier], and the
        // shader shrinks the dropped ranks away with distance, so nothing pops when a column switches level
        int total = tuftTotal(rng, patch);
        if (total <= 0) {
            return;
        }
        if (curBuilt > 0.0f) {
            // 1.1.0: around what was built the clumps stand closer, and in thick and thin patches of about 5 blocks (x0.55 .. x1.7 of the count; thin places are where the clover patches
            // come in, see cloverCoverAt). The far levels never get here: curBuilt is 0 there.
            float dn = Math.max(0.0f, Math.min(1.0f, (vnoise(x * 0.21f - 7.7f, z * 0.21f + 2.9f, 4650) - 0.5f) * 2.0f + 0.5f));
            float mult = 0.55f + 1.15f * dn;
            total = Math.max(3, Math.round(total * (1.0f + (mult - 1.0f) * curBuilt)));
        }
        float aspect = 24f / 16f;   // mask width / height (all three masks have the same shape), keeps the mask pixels square
        final int keep = KEEP[tier];
        // colour of the block below (biome grass colour); only small leaf-level variation is added on top
        int br = (rgb >> 16) & 255;
        int bg = (rgb >> 8) & 255;
        int bbl = rgb & 255;
        cvNow = cfg.colorVariation * COLOR_VAR_K * 0.8f;   // (the slider is 0..2, 1 = the old default of 0.8)
        // Stylized: the leaves as texture strips (smooth leaf shapes at 4x the resolution in the tuft atlas, as cheap as Pixel). Without the atlas (or with the textures
        // switched off) there are no smooth leaves to draw: the grass is drawn as Pixel quads then.
        final boolean smoothTex = !cfg.pixelStyle && tex;
        final boolean pixel = !smoothTex;
        int blockSeed = blockSeedOf(x, y, z);
        float areaN = (vnoise(x * 0.05f, z * 0.05f, 51) - 0.5f) * 2.0f;   // very slow, +-1
        float ageN = (vnoise(x * 0.13f, z * 0.13f, 77) - 0.5f) * 2.0f;   // generation patches of about 8 blocks, +-1
        float warmW = warmPatch(x, z);                                    // golden patches of the field (see setAge)
        // flower patches: about a quarter of the field (patches of ~20 blocks) has flowers at all, the rest of the field has none
        float flowerW = flowerPatch(x, z);
        curSeedAge = vnoise(x * 0.10f + 9.1f, z * 0.10f - 4.4f, 6301);
        // 1.1.0 round 14: HEIGHT CLASSES. One field decides the height of the grass of a place (classAt: 0 = the deepest moss ... 1 = the tallest), in patches: about 14% of the field is moss (very
        // short and dense, in the heart of the clover fields), 32% short, 41% medium, 13% tall, and the height changes little by little from one class to the next (moss -> short -> medium -> tall,
        // never moss next to tall). It replaces the lawn model of rounds 11..13, where the whole lawn and everything round a build was short and a quarter of all tufts were moss.
        final float cq = classAt(x, z) * biomeK(x, y, z);   // (round 51: the biome sets how tall the grass can grow: lower in the forests than in the open field)
        final float sv = cfg.heightRandom * HEIGHT_VAR_K;   // the slider "Height variation" 0..2: 1 = the classes as they are, 0 = every tuft the same height, 2 = the tall ones taller and every tuft more its own height
        float hc = classHeight(cq, open);
        hc = hc >= HCLASS_MID ? HCLASS_MID * (float) Math.pow(hc / HCLASS_MID, sv) : HCLASS_MID * (float) Math.pow(hc / HCLASS_MID, Math.min(sv, 1.0f));
        final float wHigh = smooth((hc - 0.15f) / 0.30f);   // (the moss does not follow the height slider, the shade or the terrain: it is the ground cover)
        hc *= lerp(1.0f, lerp(HEIGHT_SHADE, HEIGHT_OPEN, open) / HEIGHT_OPEN, wHigh);   // (under trees the grass is lower)
        hc *= lerp(1.0f, cfg.height, wHigh);
        hc *= lerp(1.0f, curGrowth, smooth((cq - 0.10f) / 0.25f));   // (water near, hollow / ridge, step edge ...: for the medium and the tall grass)
        final float jit = 0.20f * Math.min(sv, 2.0f);   // every tuft its own height: +-20% at the default
        // now and then a tuft of the medium and the tall grass grows taller than its neighbours (x1.25 .. 1.65): as in the first 1.1.0 builds, the chance follows the PLACE: open sky (not under trees), water near and hollows
        // make it likelier (curTallCond, 0.825 on plain open ground), a step edge and the cold make it rarer
        final float popChance = Math.min(0.50f, 0.06f * sv * smooth((cq - 0.45f) / 0.20f) * (curTallCond / 0.825f));
        // (the dense short grass: where the open sky has lifted the short class the grass is not crowded any more, only the moss of the clover's heart keeps its x1.8)
        float densK = pointsAt(DENS_Q, DENS_K, cq);
        densK += (1.0f - densK) * openLift(open) * smooth((cq - 0.10f) / 0.15f);
        // round 15i / 15j: fewer, bigger leaves (the moss of the clover's heart the fewest, then the short grass, then the rest)
        final float leafK = lerp(lerp(MOSS_COUNT_K, SMALL_COUNT_K, smooth((cq - 0.05f) / 0.15f)), LEAF_COUNT_K, smooth((cq - 0.25f) / 0.20f));
        total = Math.max(1, Math.round(total * densK * leafK));
        // round 50: UNDERGROWTH. Where the grass of the place is medium or tall, small clumps stand between the tall tufts (the author: 'in a clump of tall grass there are small plants too, drawn
        // over each other, small and tall alternating like a bush, so it is not empty and the density goes up'): they are tufts of their own (index >= mainTotal) with the same random numbers, ranks and
        // levels as every other tuft, so they thin out with the distance and nothing pops. Not on snow, not in the moss and the short grass (the ground is covered there already).
        final int mainTotal = total;
        if (curFrost <= 0.35f) {
            final float underF = mainTotal * UNDER_K * smooth((cq - UNDER_Q0) / UNDER_QW);
            int underN = (int) underF;
            if (hash(blockSeed, 0, 7801) < underF - underN) {
                underN++;
            }
            total += underN;
        }
        // round 15c: the tiny flowers of the moss stand in GROUPS (a clump about 1 .. 2 blocks across, one colour, a flower on 1 of 20 moss clumps inside it) and nowhere else. Before, every moss clump
        // had a 5 .. 18% chance of a flower: 1.5 .. 4 flowers a block over all the moss, scattered.
        final float mossFl = 0.05f * smooth((vnoise(x * 0.33f + 5.5f, z * 0.33f + 8.1f, 4709) - 0.70f) / 0.08f);
        final int mossGroup = Math.floorDiv(x * 5 + 2, 15) * 7919 + Math.floorDiv(z * 5 + 2, 15) * 104729;
        mossFn = 0;
        gradOn = true;
        blendNow = curGround != null;

        for (int i = 0; i < total; i++) {
            final boolean under = i >= mainTotal;   // (round 50: a small clump of the undergrowth)
            curRank = rankOf(blockSeed, i);
            if (curRank >= keep) {
                continue;   // this level does not draw that tuft (the next ones still use their own random numbers)
            }
            if (curEdge < 0.999f && hash(blockSeed, i, 7301) >= curEdge) {
                continue;   // thinned out at the edge of the grass (bare ground / water next to it)
            }
            if (curFrost > 0.0f && hash(blockSeed, i, 7311) < 0.50f * curFrost) {
                continue;   // snow keeps about half of the tufts at full cold (a carpet of dark blades on snow is a scribble)
            }
            // crossed sheets per tuft: two, but the filler tufts of LOD0 (ranks 8..15) and the coarse levels (LOD2 and further) only get one
            final int planes = (tier >= TIER_LITE || curRank >= 8) ? 1 : 2;   // (LOD1 starts 64 blocks out now: one sheet per tuft is enough there)
            Rng tr0 = new Rng(blockSeed + (i + 1) * 0x9E3779B1);
            float pu = tr0.next();
            float pv = tr0.next();
            // round 60: EVEN SPREAD (the author: the grass is not dense enough, there are holes): the tufts of a block stand where a low-discrepancy sequence puts them (golden-ratio steps in x and in z from a start of the
            // block's own, the same sequence the small tufts use below), with a quarter of a step of the old random place added so that it does not look like a grid. Fewer holes and fewer heaps with the SAME number of tufts:
            // nothing more to build or draw (the random numbers are still taken in the same order, so everything else of a tuft is as it was)
            {
                final float qa = hash(blockSeed, 0, 4413) + (i + 1) * 0.7548776662f + 0.25f * (pu - 0.5f);
                final float qb = hash(blockSeed, 0, 4414) + (i + 1) * 0.5698402910f + 0.25f * (pv - 0.5f);
                pu = qa - (float) Math.floor(qa);
                pv = qb - (float) Math.floor(qb);
            }
            // the height: the class of the tuft (round 22: its own, spread round the class of the place, see CLASS_MIX), every tuft its own on top (jit), now and then a taller one (popChance)
            float hcT = hc;
            final float mixQ = CLASS_MIX * Math.min(sv, 1.6f) * (1.0f - 0.45f * smooth((cq - 0.70f) / 0.30f));
            if (mixQ > 0.001f) {
                final float qj = hash(blockSeed, i, 4801) + hash(blockSeed, i, 4802) - 1.0f;   // -1 .. 1, most often near 0
                final float qFloor = lerp(0.0f, 0.22f, smooth((cq - 0.16f) / 0.10f));           // moss ground: down to the moss; from the short grass up: no pad of moss between the tufts
                final float qT = Math.max(qFloor, Math.min(1.0f, cq + qj * mixQ));
                hcT = tuftClassHeight(qT, open, sv);
            }
            float h = hcT * (1.0f - jit + 2.0f * jit * tr0.next());
            float tallRoll = tr0.next();
            float tallAmount = tr0.next();
            if (tallRoll < popChance) {
                h *= 1.25f + 0.40f * tallAmount;
            }
            float widthJitter = 0.85f + 0.30f * tr0.next();
            float tuftJ = tr0.next() * 2.0f - 1.0f;
            // tuft-level colour bias: tiny (a few %), so the field keeps the colour of the block below
            // generation: a patch of the field (about 8 blocks) is older or younger, and every tuft has its own age on top of that
            float age = Math.max(-1.0f, Math.min(1.0f, 1.5f * (0.8f * ageN + 0.2f * (tr0.next() * 2.0f - 1.0f))));   // (x1.5: the noise alone rarely reaches +-1; the colour part of it is weak, see setAge)
            setAge(age, 0.08f * areaN + 0.07f * tuftJ, warmW, hash(blockSeed, i, 6104) * 2.0f - 1.0f);   // + a few % of colour of its own
            h *= Math.max(0.30f, 1.0f + 0.35f * age * sv * wHigh);   // the AGE of the tuft: old ones are taller, young ones lower (x0.65 .. x1.35 at the default; generation patches of about 8 blocks, and every tuft its own age on top). Not for the moss.
            h = Math.max(0.09f, Math.min(h, 1.65f));
            if (under) {
                final float uBase = Math.max(UNDER_MIN, Math.min(UNDER_MAX, hc * 0.45f));
                h = Math.max(UNDER_MIN, Math.min(SMALL_PH - 0.02f, uBase * (0.85f + 0.30f * hash(blockSeed, i, 7802))));
            }
            if (frN > 0) {
                // 1.1.0 round 21: the grass runs down to tiny clumps before it reaches a block that is not grass (dirt, a path, stone, planks ...): the nearer to it the lower, so no tall or medium tuft
                // stands alone at the edge. Where the tuft stands is worked out here the way the placement below does it (a small one: the first point of its sequence; a bigger one: its own spot)
                float fx;
                float fz;
                if (h < SMALL_PH) {
                    float qa = hash(blockSeed, 0, 4411) + i * 0.7548776662f;
                    float qb = hash(blockSeed, 0, 4412) + i * 0.5698402910f;
                    fx = 0.06f + 0.88f * (qa - (float) Math.floor(qa));
                    fz = 0.06f + 0.88f * (qb - (float) Math.floor(qb));
                } else {
                    fx = -0.10f + 1.20f * pu;
                    fz = -0.10f + 1.20f * pv;
                }
                h = Math.max(0.09f, h * lerp(FRINGE_MIN, 1.0f, fringeAt(fx, fz)));
            }
            if (clrN > 0) {
                // round 51: THE GRASS RUNS DOWN TO A CLOVER PATCH. The tufts on a patch are left out (onDecor), but the grass round it kept its height, so a low patch stood in a ring of tall blades (the author:
                // 'the lerp from the small grass to the big grass is terrible'). Now a tuft next to a patch is lower the nearer it stands (SKIRT_W blocks out to the rim, SKIRT_MIN of its height at the rim),
                // as far as the patch has plants (clrStr), where the tuft stands is worked out as for the fringe above.
                float sx;
                float sz;
                if (h < SMALL_PH) {
                    float qa = hash(blockSeed, 0, 4411) + i * 0.7548776662f;
                    float qb = hash(blockSeed, 0, 4412) + i * 0.5698402910f;
                    sx = 0.06f + 0.88f * (qa - (float) Math.floor(qa));
                    sz = 0.06f + 0.88f * (qb - (float) Math.floor(qb));
                } else {
                    sx = -0.10f + 1.20f * pu;
                    sz = -0.10f + 1.20f * pv;
                }
                h = Math.max(0.09f, h * cloverSkirt(x + sx, z + sz));
            }
            if (curShelter) {
                h = Math.min(h, Math.max(0.10f, curRoom - 0.06f));   // never taller than the room under the block on top
            }
            if (curBuilt > 0.0f) {
                h = Math.min(h, lerp(1.65f, 0.46f, curBuilt));   // near what the player built: short grass
            }
            // a tuft lower than MOSS_H is moss: the 7 row sprite (leaves only), squeezed to its own height
            final boolean mossT = tex && tier <= TIER_LITE && curFrost <= 0.35f && h < MOSS_H;
            // round 8: under a clover patch the clover takes the place of the short grass: the short tufts mostly stay out of it, so the ground shows between the leaves
            if (curCc > 0.0f && h < SMALL_PH && hash(blockSeed, i, 7451) < (mossT ? 0.30f : 0.85f) * curCc) {
                continue;
            }
            pickFlower(blockSeed, i, h, flowerW);
            frostNow = curFrost > 0.0f ? curFrost * (0.45f + 0.55f * hash(blockSeed, i, 6201)) : 0.0f;   // some tufts are frostier than others

            // where the tuft stands. A big or medium tuft stands anywhere (a little over the edge of the block too, if the block next to it
            // is free), which spreads the big grass evenly over the field.
            // A small tuft (a few little plants) is drawn as several little separate tufts ("copies", each one plane and two bands: simple and cheap), and
            // the copies of all the small tufts of a block are spread evenly over the whole block (a low-discrepancy sequence from a random start of
            // the block), so a patch of small grass is a dense carpet with no bare spots and no clusters with gaps between them.
            final boolean small = h < SMALL_PH;
            // round 54: the MOSS stays the old moss near (the author: 'I like the old moss, the carpet: only change the other one to the new grass, or mix them'): a moss tuft near keeps its own sprite, lying over like a carpet
            final boolean mossOld = mossT && tier == TIER_NEAR && hash(blockSeed, i, 4724) < MOSS_OLD_SHARE;
            final boolean grd = GROUND_CARDS && tex && !mossOld && (small || hash(blockSeed, i, 4722) >= smooth((h - GROUND_PH_LO) / (GROUND_PH_HI - GROUND_PH_LO)));   // round 54: a clump of the ground element, not a tuft sheet
            gradSoft = small || grd;   // (round 18: the colour ramp of a small clump is the soft one, see SOFT_BASE)
            int copies = mossT ? (tier == TIER_NEAR ? (grd ? 1 : 3) : 1) : 1;   // (round 54: a tuft that is a clump card of the ground element is ONE card with many fans in it, not three clumps: fewer plates)   // (moss: tiny clumps, so several of them for one tuft of the block, very dense)
            final float hv = hash(blockSeed, i, 4431);   // (every clump its own height again, a little)
            // 1.1.0: a small tuft is ONE clump. The sprite is a whole fan of blades (clumpBlades), stood as three sheets crossed at one place (two for the filler tufts, one far away). It used to be
            // three or four single sheets spread over the block, each a flat strip with bare ground between its little plants: the tape. The clumps of a block overlap, so no bare spots either.
            final int planesUse = grd ? (tier == TIER_NEAR ? 2 : 1) : mossT ? (tier == TIER_NEAR ? 2 : 1) : ((small && tex) ? (tier == TIER_NEAR ? (curRank < 8 && !under ? 3 : 2) : (tier == TIER_LITE && curRank < 8 ? 2 : 1)) : (grd ? (tier == TIER_NEAR ? 3 : (tier == TIER_LITE ? 2 : 1)) : planes));
            float px = 0.5f;
            float pz = 0.5f;
            if (!small) {
                px = -0.10f + 1.20f * pu;
                pz = -0.10f + 1.20f * pv;
                if (px < 0f || px >= 1f || pz < 0f || pz >= 1f) {
                    int nx = px < 0f ? -1 : (px >= 1f ? 1 : 0);
                    int nz = pz < 0f ? -1 : (pz >= 1f ? 1 : 0);
                    if (nOk == null || !neighbourOk(nOk, x, y, z, nx, nz)) {
                        px = Math.max(0.05f, Math.min(0.95f, px));
                        pz = Math.max(0.05f, Math.min(0.95f, pz));
                    }
                }
            }

            if (clrN > 0 && !small && onDecor(x + px, z + pz, h, hash(blockSeed, i, 7477))) {
                continue;   // round 18: a medium / tall tuft does not stand on a clover patch or a bush (it would hide it)
            }
            final float blockRoot = y + curTop - 0.03f;
            float baseYaw = tr0.next() * 3.14159265f;
            final float r2u = hash(blockSeed, 0, 4411);
            final float r2v = hash(blockSeed, 0, 4412);
            for (int cp = 0; cp < copies; cp++) {
              float cpx = px;
              float cpz = pz;
              if (!small && cp > 0) {
                  cpx = Math.max(0.05f, Math.min(0.95f, px + (hash(blockSeed, i * 8 + cp, 4731) - 0.5f) * 0.8f));   // round 54: the second clump stands apart from the first
                  cpz = Math.max(0.05f, Math.min(0.95f, pz + (hash(blockSeed, i * 8 + cp, 4732) - 0.5f) * 0.8f));
              }
              if (small) {
                  int q = i + cp * 512;   // 1.1.0: consecutive i (the golden-ratio sequence is only even that way: with i * 4 the points of a block stood in one line, and the field got bare stripes)
                  float qu = r2u + q * 0.7548776662f;
                  float qv = r2v + q * 0.5698402910f;
                  cpx = 0.06f + 0.88f * (qu - (float) Math.floor(qu)) + (hash(blockSeed, q, 4413) - 0.5f) * 0.08f;
                  cpz = 0.06f + 0.88f * (qv - (float) Math.floor(qv)) + (hash(blockSeed, q, 4414) - 0.5f) * 0.08f;
              }
              if (clrN > 0 && small && onDecor(x + cpx, z + cpz, h, hash(blockSeed, i * 4 + cp, 7478))) {
                  continue;   // round 18: nor does a small clump / moss
              }
              float cpYaw = baseYaw + cp * 2.399963f;   // every copy is turned on its own (the golden angle)
              for (int k = 0; k < planesUse; k++) {
                Rng pr = new Rng(blockSeed * 31 + (i + 1) * 0x7F4A7C15 + (k + 1 + 8 * cp) * 0x85EBCA6B);
                float yaw = cpYaw + k * (3.14159265f / 3.0f) + (pr.next() - 0.5f) * 0.35f;
                float ax = (float) Math.cos(yaw);
                float az = (float) Math.sin(yaw);
                // planes sit slightly apart, so the tuft reads as several layers
                float off = (pr.next() - 0.5f) * (((small && tex) || grd) ? 0.08f : 0.20f);   // (the sheets of a small clump cross nearly at one point)
                float cx = x + cpx - az * off;
                float cz = z + cpz + ax * off;
                float ph = Math.min(1.7f, h * (0.82f + 0.30f * pr.next()));
                if (curShelter) {
                    ph = Math.min(ph, Math.max(0.08f, curRoom - 0.03f));
                }
                // a small tuft is a normal one a little shorter, with many little leaf clumps (24 pixels wide, the lower the denser): the same size at every level and in every style
                int rowsKept = 0;
                if (small && mossT) {
                    // moss: the 7 row sprite (only separate leaves, no base) squeezed to its own height, 0.5 .. 0.7 block wide: a tiny dense clump of leaves, not a flat strip
                    ph = h * (0.88f + 0.24f * hash(blockSeed, i * 4 + k, 4703)) * SHORT_LEN_K;
                    if (curShelter) {
                        ph = Math.min(ph, Math.max(0.05f, curRoom - 0.03f));
                    }
                    rowsKept = MOSS_ROWS;
                } else if (small) {
                    rowsKept = smallRows(Math.min(1.7f, h * (0.85f + 0.30f * hv)));   // (1.1.0 round 14: 8 .. 15 rows by the height of the tuft)
                    if (curShelter) {
                        rowsKept = Math.max(CROP_MIN, Math.min(rowsKept, (int) ((curRoom - 0.03f) / PIX_SMALL)));
                    }
                    ph = rowsKept * PIX_SMALL * SHORT_LEN_K;
                } else if (!pixel) {
                    ph = Math.max(ph, STYLE_MIN_PH);   // (a stylized tuft is never a flat strip)
                    if (curShelter) {
                        ph = Math.min(ph, Math.max(0.08f, curRoom - 0.03f));
                    }
                }
                // the sheet is as wide as it is tall (x mask aspect): pixels stay square. Stylized: a low normal tuft keeps the width of a tuft of STYLE_REF_PH (the same plant,
                // only its leaves are shorter)
                final int rowsTex = (small && mossT) ? Math.min(CROP_MAX, MOSS_TEX_ROWS) : (small ? Math.min(CROP_MAX, rowsKept + SMALL_TEX_EXTRA) : rowsKept);   // (the rows of the SPRITE; rowsKept is the height)
                float seed;
                float yawUse = yaw;
                seed = yawSeed(yawUse);
                planeSeedF = pr.next();
                final float variantRnd = pr.next();
                final int variant0 = Math.min(VARIANTS - 1, (int) (variantRnd * VARIANTS));
                // round 59: with several tufts drawn on the paper (DrawArt.findTufts) the tuft is chosen by its height: the drawn tuft nearest in height to this grass; else the random variant as always
                final int variant = (tex && smoothTex) ? DrawArt.pickVariant(ph, variantRnd, variant0) : variant0;
                final float aspectUse = (tex && smoothTex) ? DrawArt.aspectOf(variant, aspect) : aspect;   // (the sheet is as wide as the drawn tuft: its pixels stay square)
                float wph = pixel ? ph : ((tex && smoothTex && DrawArt.ownProportions()) ? ph : Math.max(ph, STYLE_REF_PH));   // (round 59: with several drawn tufts a low one keeps its own proportions)
                float width0 = small ? Math.max(0.12f, (mossT ? MOSS_W0 + MOSS_W1 * hash(blockSeed, i, 4706) : 24 * PIX_SMALL * SMALL_WIDE * SMALL_EXTRA_W * widthJitter) * (small ? (0.85f + 0.40f * hash(blockSeed, i, 4430)) * (0.78f + 0.22f * Math.min(1.0f, (rowsKept - 6) / 5.0f)) : 1.0f)) * cfg.clumpSize
                        : Math.max(0.16f, Math.min(1.5f, wph * aspectUse * widthJitter)) * cfg.clumpSize;
                if (!mossT) {
                    width0 *= LEAF_SCALE;   // round 15i: wider sheets, so wider leaves
                }
                float width = Math.min(width0 * WMUL[tier], Math.max(width0, 2.6f));
                if (grd) {
                    // round 54: A CLUMP CARD OF THE GROUND ELEMENT (2 crossed plates, many fans in each). 0.34 .. 0.68 high by the height of the tuft, 2.4 : 1
                    final float tg = Math.max(0.0f, Math.min(1.0f, (h - 0.15f) / 0.75f));
                    ph = (GROUND_H0 + GROUND_H1 * tg) * (0.88f + 0.24f * hash(blockSeed, i * 4 + k, 4721));
                    if (curShelter) {
                        ph = Math.min(ph, Math.max(0.05f, curRoom - 0.03f));
                    }
                    width0 = ph * GROUND_ASPECT * (0.90f + 0.25f * hash(blockSeed, i * 4 + k, 4723)) * cfg.clumpSize;
                    width = Math.min(width0 * WMUL[tier], Math.max(width0, 2.6f));
                }
                // the bottom of the sheet follows the ground: where it reaches over the edge of the block onto a lower neighbour
                // (a lower Windfall layer, a step) it sinks into our block a little, so its ends do not hang in the air
                float rootY = blockRoot;
                if (nOk != null) {
                    float sink = sinkFor(x, y, z, cx, cz, ax, az, width);
                    if (sink > 0.0f) {
                        rootY -= sink;
                        minYSeen = Math.min(minYSeen, y - 1);
                    }
                }
                if (curSteps != 0) {
                    float[] fit = fitToSteps(x, z, curSteps, cx, cz, ax, az, width, ph, cfg.wallTaper);
                    cx = fit[0];
                    cz = fit[1];
                    width = fit[2];
                    rootY = blockRoot;   // inside the block now: nothing hangs over a lower neighbour, no need to sink
                }
                if (tex) {
                    // texture strips: the pixels live in the texture (alpha = mask, grey = colour), the sheet is a few horizontal bands
                    // (the bands only exist so that the wind can bend the sheet: every band edge gets its own bend)
                    int region;
                    int bands;
                    if (grd) {
                        region = TuftData.region(variant, tier == TIER_NEAR ? (smoothTex ? TuftData.S_CROP + 2 : TuftData.K_CROP + 5) : (smoothTex ? TuftData.S_MIDS : TuftData.K_MIDS));
                        bands = tier == TIER_NEAR ? 3 : (tier == TIER_LITE ? 2 : 1);
                    } else if (tier == TIER_NEAR) {
                        if (small) {
                            region = TuftData.region(variant, smoothTex ? TuftData.S_CROP + smoothCrop(rowsTex) : TuftData.K_CROP + rowsTex - CROP_MIN);
                            bands = mossT ? MOSS_BANDS : SMALL_BANDS;   // (round 18: was 2. More bands = a softer colour ramp and a smoother bend; only the tier near)
                        } else if (Math.round(ph / REF_PH_NEAR) >= 2) {
                            region = TuftData.region(variant, smoothTex ? TuftData.S_FULL : TuftData.K_TALL);   // (smooth leaves need no finer copy: they are not pixels)
                            bands = 5;
                        } else {
                            region = TuftData.region(variant, smoothTex ? TuftData.S_FULL : TuftData.K_FULL);
                            bands = 4;
                        }
                    } else if (tier == TIER_LITE) {
                        region = TuftData.region(variant, smoothTex ? (small ? TuftData.S_MIDS : TuftData.S_MID) : (small ? TuftData.K_MIDS : TuftData.K_MID));
                        bands = 2;
                    } else {
                        region = TuftData.region(variant, smoothTex ? TuftData.S_FAR : TuftData.K_FAR);
                        bands = 1;   // from 52 blocks on a tuft is a few pixels tall: one strip, the wind just tilts it
                    }
                    // 1.1.0: the sheets of a small clump LEAN (the top goes sideways along the sheet's normal, the next sheet the other way, 22..31 degrees, bending more towards the tip like an
                    // arching leaf). A sheet that stands straight up is seen from above as a thin strip with its leaves squashed to needles: the field read as streaks. A leaning one shows its leaves.
                    final float lean = ((small || grd) && tex && tier <= TIER_LITE)
                            ? (((k & 1) == 0) ? 1.0f : -1.0f) * ((mossT && !grd ? 0.90f : 0.25f) + (mossT && !grd ? 0.90f : 0.45f) * hash(blockSeed, (i * 4 + cp) * 4 + k, 4477)) : 0.0f;   // (moss: the sheets lie over much more, so they cover the ground seen from above)
                    addTexturedSheet(region, bands, cx, cz, ax, az, width, rootY, ph, seed, br, bg, bbl, lean);
                } else {
                    float[][] sheet = (tier == TIER_NEAR && small) ? RUNS_CROP[variant][rowsKept - CROP_MIN] : runsFor(ph, variant);
                    for (float[] run : sheet) {
                        float shade = run[5];
                        packCol(br, bg, bbl, (run[0] + run[1]) * 0.5f, (run[2] + run[3]) * 0.5f, shade);
                        int ri = packR, gi = packG, bi = packB;
                        float xa = (run[0] - 0.5f) * width;
                        float xb = (run[1] - 0.5f) * width;
                        float ya = rootY + run[2] * ph;
                        float yb = rootY + run[3] * ph;
                        vert(cx + ax * xa, ya, cz + az * xa, ri, gi, bi, run[2], ph, seed, cx, cz);
                        vert(cx + ax * xb, ya, cz + az * xb, ri, gi, bi, run[2], ph, seed, cx, cz);
                        vert(cx + ax * xb, yb, cz + az * xb, ri, gi, bi, run[3], ph, seed, cx, cz);
                        vert(cx + ax * xa, yb, cz + az * xa, ri, gi, bi, run[3], ph, seed, cx, cz);
                    }
                }
                minYSeen = Math.min(minYSeen, y);
                maxYSeen = Math.max(maxYSeen, (int) Math.ceil(rootY + ph) + 1);
              }
              if (mossT && tier <= TIER_LITE && mossFn < mossFx.length && hash(blockSeed, i * 4 + cp, 4710) < mossFl) {
                  mossFx[mossFn] = x + cpx;   // a tiny flower on this moss clump (drawn after the tufts: it sets its own colour state)
                  mossFz[mossFn] = z + cpz;
                  mossFs[mossFn] = blockSeed * 31 + i * 7 + cp;
                  mossFn++;
              }
            }
        }
        gradOn = false;
        blendNow = false;
        gradSoft = false;
        for (int f = 0; f < mossFn; f++) {
            addTinyFlower(mossFx[f], mossFz[f], y + curTop + 0.02f, br, bg, bbl, mossFs[f], TINY_COL[Math.min(TINY_COL.length - 1, (int) (hash(mossGroup, 3, 4712) * TINY_COL.length))]);
        }
        mossFn = 0;
    }


    // ============================================================ very short grass (lawn patches)

    /**
     * What a block on top of a grass block leaves for the grass. -1 = nothing: it covers the ground (a full block, a bottom slab, stairs, a carpet, a closed trapdoor ...), the grass would sit inside it
     * and nothing of it can be seen. Otherwise the free height above the ground in blocks: 99 when only a small part of the ground is taken (a fence post, a wall, a chain, a lantern: the grass grows
     * around it), or the height under a part that hangs over the ground (a top slab: 0.5).
     */
    private static float shelterRoom(VoxelShape shape) {
        double ground = 0.0;
        double hang = 99.0;
        for (AABB b : shape.toAabbs()) {
            if (b.minY < 0.08) {
                ground += (b.maxX - b.minX) * (b.maxZ - b.minZ);
            } else {
                hang = Math.min(hang, b.minY);
            }
        }
        if (ground >= 0.80 || hang < 0.22) {
            return -1.0f;
        }
        return (float) hang;
    }

    /** 0..1: how much a place is in a lawn patch (patches of about 16 blocks, roughly a quarter of the field) */
    private static float lawnPatch(int x, int z) {
        // two noises of different size (no round blobs) and a wide soft edge (about 8 blocks from the grass to the short grass): the field gets shorter little by little
        float v = 0.65f * vnoise(x * 0.050f, z * 0.050f, 947) + 0.35f * vnoise(x * 0.13f + 17.3f, z * 0.13f - 9.1f, 951);
        return smooth((1.4f * (v - 0.5f) - 0.02f) / 0.22f);   // (the mix of two noises has a small spread: x1.4 so that about a fifth of the field is deep in a patch)
    }

    // ============================================================ height classes (1.1.0 round 14)
    /**
     * The values of the field below at its 0, 2.5, 5 ... 100 percent points (measured over 9 million places): the field is turned into a RANK (0..1) with this table, so the share of the field
     * that falls into a class is the share we want (about 14% moss, 32% short, 41% medium, 13% tall), whatever the shape of the noise is.
     */
    private static final float[] V_Q = {
            -0.0387f, 0.1948f, 0.2362f, 0.2653f, 0.2884f, 0.3082f, 0.3258f, 0.3418f,
            0.3567f, 0.3707f, 0.3840f, 0.3969f, 0.4091f, 0.4211f, 0.4328f, 0.4442f,
            0.4555f, 0.4666f, 0.4776f, 0.4885f, 0.4994f, 0.5104f, 0.5213f, 0.5323f,
            0.5434f, 0.5547f, 0.5661f, 0.5778f, 0.5898f, 0.6022f, 0.6150f, 0.6284f,
            0.6425f, 0.6574f, 0.6734f, 0.6910f, 0.7108f, 0.7341f, 0.7629f, 0.8043f,
            1.0254f};

    /** the height of the grass of a class (q, see classQ) in blocks: moss ~0.13 .. 0.23, short 0.23 .. 0.5, medium 0.5 .. 1.0, tall 1.0 .. 1.6; linear between the points, so it changes little by little */
    private static final float[] CLASS_Q = {0.00f, 0.10f, 0.16f, 0.22f, 0.40f, 0.50f, 0.62f, 0.80f, 0.88f, 0.94f, 1.00f};
    private static final float[] CLASS_H = {0.13f, 0.17f, 0.23f, 0.32f, 0.42f, 0.52f, 0.66f, 0.88f, 1.05f, 1.30f, 1.60f};
    /**
     * round 15h: THE MORE OPEN THE FIELD, THE TALLER THE GRASS (as in v1.0, where the open sky decided the height). The heights of the classes under a covered sky are CLASS_H (above); in the open
     * sky they are these, a good step taller from the short class up (moss stays as it was: it is the clover's ground). Between the two the height follows how open the sky is (openLift), so
     * the forest floor and the edge of a wood keep the low grass, and a wide field is mostly medium and tall: about 10% moss, 18% short, 48% medium, 23% tall in the plain open (before: 14, 36, 38, 13).
     */
    /**
     * round 20: A MEADOW, NOT A PLAIN. Round 19 made the grass lower in the bush fields and the flower fields, and the moss tufts (lower than MOSS_H) grew from 14% of the places of the open field to 22% (a third of
     * all the tufts), the tall grass fell from 23% to 13%: a flat field. The fields are smaller and lower the grass less now (FIELD_LOW_*), and this table is a step taller in the low and the middle classes (moss from 0.17,
     * the medium grass from class 0.18): in the plain open field (with the fields), about 12% moss tufts (lower than 0.30), 15% small ones (0.30 .. 0.50), 45% medium, 28% tall; the mean height 0.71 (round 19b: 0.55, before round 19: 0.68).
     */
    private static final float[] CLASS_H_OPEN = {0.17f, 0.30f, 0.44f, 0.62f, 0.84f, 0.98f, 1.10f, 1.22f, 1.38f, 1.52f, 1.62f};
    /** how much of the open-sky heights a wide open field takes (1 = all of them, 0 = the old low classes everywhere) */
    private static final float OPEN_TALL = 1.0f;
    /** how many tufts a block of the class has (x the normal count): the lower the grass, the more of it, so the ground is not seen */
    private static final float[] DENS_Q = {0.00f, 0.10f, 0.30f, 0.50f, 0.90f, 1.00f};
    private static final float[] DENS_K = {1.80f, 1.80f, 1.35f, 1.00f, 0.95f, 0.90f};
    /** a tuft lower than this is a moss tuft (the 7 row leaves-only sprite, squeezed to its own height) */
    private static final float MOSS_H = 0.30f;
    /** round 54: the share of the moss tufts near (lower than MOSS_H) that keep the old moss sprite; the rest are clumps of the ground element like every other small tuft (1.0 = all of them are the old moss) */
    private static final float MOSS_OLD_SHARE = 1.0f;
    /** the height the slider "Height variation" pivots around (below it the classes are only flattened, above it they can grow taller) */
    private static final float HCLASS_MID = 0.62f;
    /** round 15g: the grass differed from itself a little too much, so the variation the sliders ask for is scaled down: the height classes and the age of the tufts by 12 %, the colour by 10 % (a slider at 1 is now a bit calmer) */
    private static final float HEIGHT_VAR_K = 0.88f;
    private static final float COLOR_VAR_K = 0.90f;
    /**
     * round 22: THE HEIGHTS MIX BETWEEN THE CLASSES. The class of a place (classAt) gave every tuft of a patch nearly the same height (+-17 %), so the field was a patchwork of moss, short, medium and tall
     * pieces with a short step between them ("pits and patches", "thick and all the same height"). Now every tuft takes the class of its own from a spread round the class of the place (a triangle,
     * +-CLASS_MIX x the Height variation slider in class units, a little less at the tall end): near the border of two patches both heights are there, mixed tuft by tuft, so the height changes little by
     * little (a lerp that is drawn tuft by tuft); in the moss there are taller blades and small tufts between the moss, in the medium grass lower and taller ones. The moss itself (no pad of moss in the
     * short grass: the floor of the class is 0.22 from class 0.26 up) keeps to the moss ground.
     */
    private static final float CLASS_MIX = 0.22f;

    /** round 22: the height of the grass of a tuft of class q: the same steps as the class height of the block in addTufts (the slider, the shade, the terrain) */
    private float tuftClassHeight(float q, float open, float sv) {
        float hq = classHeight(q, open);
        hq = hq >= HCLASS_MID ? HCLASS_MID * (float) Math.pow(hq / HCLASS_MID, sv) : HCLASS_MID * (float) Math.pow(hq / HCLASS_MID, Math.min(sv, 1.0f));
        final float wq = smooth((hq - 0.15f) / 0.30f);
        hq *= lerp(1.0f, lerp(HEIGHT_SHADE, HEIGHT_OPEN, open) / HEIGHT_OPEN, wq);
        hq *= lerp(1.0f, cfg.height, wq);
        hq *= lerp(1.0f, curGrowth, smooth((q - 0.10f) / 0.25f));
        return hq;
    }

    private static float pointsAt(float[] qs, float[] vs, float q) {
        if (q <= qs[0]) {
            return vs[0];
        }
        for (int i = 1; i < qs.length; i++) {
            if (q <= qs[i]) {
                return lerp(vs[i - 1], vs[i], (q - qs[i - 1]) / (qs[i] - qs[i - 1]));
            }
        }
        return vs[vs.length - 1];
    }

    /**
     * 0..1: the height class of a place. 0 = the very lowest grass (the heart of the moss), 1 = the tallest. The field is the same noise as the lawn patches (patches of about 20 and 8 blocks, plus
     * a little of 6), where the clover fields are: so the moss, the lowest and densest grass, lies in the heart of the clover fields, and the grass gets higher with the distance from them:
     * moss -> short -> medium -> tall, little by little (a place is never moss next to tall grass). The share of the field in each class is fixed by the table V_Q.
     */
    private static float classQ(int x, int z) {
        final float v = 0.65f * vnoise(x * 0.050f, z * 0.050f, 947) + 0.35f * vnoise(x * 0.13f + 17.3f, z * 0.13f - 9.1f, 951)
                + 0.12f * (vnoise(x * 0.17f + 3.1f, z * 0.17f - 5.7f, 4601) - 0.5f);
        final int n = V_Q.length - 1;
        float r;
        if (v <= V_Q[0]) {
            r = 0.0f;
        } else if (v >= V_Q[n]) {
            r = 1.0f;
        } else {
            int j = 0;
            while (j < n - 1 && v >= V_Q[j + 1]) {
                j++;
            }
            r = (j + (v - V_Q[j]) / Math.max(1.0e-6f, V_Q[j + 1] - V_Q[j])) / n;
        }
        return 1.0f - r;
    }

    /** 0..1: how much of a BUSH FIELD the place is in (the colony noise of the bushes, see BP_FIELD_AT) */
    private static float bushField(float x, float z) {
        final float bn = 0.65f * vnoise(x * 0.085f + 31.7f, z * 0.085f - 12.3f, 811) + 0.35f * vnoise(x * 0.21f - 7.7f, z * 0.21f + 19.1f, 817);
        return smooth((bn - BP_FIELD_AT) / BP_FIELD_W);
    }

    /** the class of a place by the land alone: classQ, lowered where the bush fields and the flower fields are (round 19: the moss and the short grass grow there, as in the lawn patches of the clover; the medium and the tall grass keep to the rest) */
    private static float classBase(int x, int z) {
        return classQ(x, z) * (1.0f - Math.max(FIELD_LOW_BUSH * bushField(x + 0.5f, z + 0.5f), FIELD_LOW_FLOWER * flowerPatch(x, z)));
    }

    /** the class of the block being built: the same as classBase, but the land round what the player built is lower (x0.70 right at it), and under a cover it is short or lower */
    private float classAt(int x, int z) {
        float q = classBase(x, z);
        if (curBuilt > 0.0f) {
            q = lerp(q, q * 0.70f, curBuilt);
        }
        if (curShelter) {
            q = Math.min(q, 0.20f);
        }
        return q;
    }

    /** 0..1: how much the open sky lifts the grass of a place (0 under a roof of leaves and at the edge of a wood, 1 in a wide open field) */
    private static float openLift(float open) {
        return OPEN_TALL * smooth((open - 0.35f) / 0.55f);
    }

    private static float classHeight(float q, float open) {
        final float lo = pointsAt(CLASS_Q, CLASS_H, q);
        final float lift = openLift(open);
        return lift <= 0.0f ? lo : lerp(lo, pointsAt(CLASS_Q, CLASS_H_OPEN, q), lift);
    }

    /** round 15: the moss share with a wide skirt (1 below class 0.08, none from 0.30): the carpet under the moss goes on a little into the short grass round it and thins out there */
    private float mossWide(int x, int z) {
        if (!tex || curFrost > 0.35f) {
            return 0.0f;
        }
        return smooth((0.30f - classAt(x, z)) / 0.22f);
    }

    /** 0..1: how short the grass of this block is by nature (low open / height noise: the short grass of the field); the shorter it is, the more lives in it (ferns, flowers) */
    private static float shortOf(float open, float heightVar) {
        float hRel = lerp(HEIGHT_SHADE, HEIGHT_OPEN, open) * (0.40f + 1.20f * heightVar);
        return smooth((0.60f - hRel) / 0.28f);
    }

    /**
     * The cover of a lawn patch, once a block: (1) the carpet, ONE flat sheet a little above the ground with a texture of short blades seen from above (as in the first version: the
     * bumpy two-layer carpet of round 3 is gone). Toward the edge of a whole lawn the cover THINS OUT: the carpet texture has coverage levels (about 90, 68, 46, 28 and 13% of the cells,
     * DecorData.CARPET_LEVELS) and a block takes the level of its place in the lawn (with a dither between two levels), so over several blocks the ground shows more and more through the
     * pixels instead of the carpet ending on a line, also on blocks of different heights (a block with a step beside it takes one level thinner), (2) cut blades: the sheets of the short
     * grass with the lower part cut off (only the top 3..5 rows, sunk in the ground), each leaning its own way. The tufts of the patch themselves are lerped in addTufts. Keep ranks 10..15
     * (they shrink away before LOD3, like the clover and the ferns).
     */
    private void addLawnCover(int x, int y, int z, int rgb, float open) {
        if (curFrost > 0.35f || curFlat) {
            return;   // (a rail / plate / wire lies on the block: the carpet would lie over it, so nothing is drawn over it at all)
        }
        // 1.1.0: the carpet and the cut blades are for the FOREST FLOOR only (little light, the grass is short and thin there anyway). The open field, the lawn patches and the land around what
        // the player built have the dense short clumps of addTufts instead: a carpet there read as a plastic mat. forest = 1 under a canopy (open <= 0.15), 0 in the open (open >= 0.60).
        final float forest = smooth((0.60f - open) / 0.45f);
        // 1.1.0 round 14: the carpet also lies under the moss (the heart of the clover fields): it is what covers the ground there, so the ground is never seen between the tiny clumps; it thins out towards the rim of the moss like at the edge of a forest
        final float lw = Math.max(forest * curEdge, mossWide(x, z) * curEdge);
        if (lw < 0.04f) {
            return;
        }
        final boolean smoothTex = !cfg.plantsPixel();
        final int bs = blockSeedOf(x, y, z) * 0x2C1B3C6D + 0x51ED270B;
        final int br = (rgb >> 16) & 255;
        final int bg = (rgb >> 8) & 255;
        final int bbl = rgb & 255;
        cvNow = cfg.colorVariation * COLOR_VAR_K * 0.8f;
        setAge(0.8f * (vnoise(x * 0.13f, z * 0.13f, 77) - 0.5f) * 2.0f, 0.0f, warmPatch(x, z), 0.0f);
        frostNow = 0.0f;
        flowerAmt = 0.0f;
        final float shade = packMode ? TuftData.SMAX : 1.0f;

        // ---- the carpet: the level of the cover by the place in the lawn (0 = the full carpet ... LEVELS - 1 = a few blades, LEVELS = none)
        final float deep = smooth((lw - 0.03f) / 0.80f);        // 0 at the very edge of the cover, 1 inside it (round 15: a longer, softer ramp, so the carpet is thin at its rim and thickens little by little)
        float levelF = (1.0f - deep) * DecorData.CARPET_LEVELS + 4.4f * curCc;      // (round 8: under a clover patch the carpet goes down to a few cells or none: the clover is the cover there)
        int level = (int) levelF;
        if (hash(bs, 9, 7509) < levelF - level) {
            level++;
        }
        if (Integer.bitCount(hardSteps(curSteps)) >= 3) {
            // round 15i (round 22: only when three or four sides drop): a block with lower neighbours (the EDGE of a step or a drop) has no real carpet: at most the thin levels (28% or 13% of the cells), mostly holes, the ground seen through them
            level = Math.max(level + 1, 3);
            if (hash(bs, 10, 7510) < 0.50f) {
                level++;
            }
        }
        if (level < DecorData.CARPET_LEVELS) {
            curRank = 10 + Math.min(5, (int) (hash(bs, 1, 7501) * 6.0f));
            planeSeedF = hash(bs, 2, 7502);
            int cv = Math.min(DecorData.CARPET_VARS - 1, (int) (hash(bs, 3, 7503) * DecorData.CARPET_VARS));
            int rot = (int) (hash(bs, 4, 7504) * 4.0f) & 3;
            final float yc = y + curTop + 0.045f;
            final float[] qx = {x, x + 1, x + 1, x};
            final float[] qz = {z, z, z + 1, z + 1};
            final int[] ue = {0, 1, 1, 0};
            final float[] uf = {0.0f, 0.0f, 1.0f, 1.0f};
            blendNow = curGround != null;
            for (int k = 0; k < 4; k++) {
                int j = (k + rot) & 3;
                packCol(br, bg, bbl, 0.5f, 0.45f, shade);
                vert(qx[k], yc, qz[k], packR, packG, packB,
                        TuftData.code((smoothTex ? DecorData.CARPET_S : DecorData.CARPET_P) + level * DecorData.CARPET_VARS + cv, ue[j], uf[j]), 0.04f, planeSeedF, x + 0.5f, z + 0.5f);
            }
            blendNow = false;
            minYSeen = Math.min(minYSeen, y);
            maxYSeen = Math.max(maxYSeen, y + 2);
        }
        if (Integer.bitCount(hardSteps(curSteps)) >= 3) {
            return;                // (a pillar: the blades would hang over the lower neighbours)
        }

        if (curShelter && curRoom < 0.35f) {
            return;                // (no room for the cut blades under a low cover)
        }
        // ---- the cut blades, each leaning its own way (6 .. 37 degrees)
        float want = (tier == TIER_NEAR ? 6.0f : (tier == TIER_LITE ? 3.0f : 1.5f)) * lw * lw * (1.0f - 0.9f * curCc);       // (fewer toward the edge of the lawn, like the carpet; hardly any under a clover patch)
        int ns = (int) want;
        if (hash(bs, 5, 7505) < want - ns) {
            ns++;
        }
        final float rootY = y + curTop - 0.03f;
        for (int k = 0; k < ns; k++) {
            int rows = DecorData.LAWN_ROWS_MIN + Math.min(2, (int) (hash(bs, k, 7511) * 3.0f));
            int v = Math.min(DecorData.LAWN_VARS - 1, (int) (hash(bs, k, 7512) * DecorData.LAWN_VARS));
            int rg = (smoothTex ? DecorData.LAWN_S : DecorData.LAWN_P) + (rows - DecorData.LAWN_ROWS_MIN) * DecorData.LAWN_VARS + v;
            float cx = x + 0.08f + 0.84f * hash(bs, k, 7513);
            float cz = z + 0.08f + 0.84f * hash(bs, k, 7514);
            float yaw = hash(bs, k, 7515) * 3.14159265f;
            float ax = (float) Math.cos(yaw);
            float az = (float) Math.sin(yaw);
            float width = 24 * PIX_SMALL * SMALL_WIDE * (0.85f + 0.30f * hash(bs, k, 7516));
            curRank = 10 + Math.min(5, (int) (hash(bs, k, 7517) * 6.0f));
            planeSeedF = hash(bs, k, 7518);
            float lean = 0.10f + 0.55f * hash(bs, k, 7519);
            float side = hash(bs, k, 7520) < 0.5f ? 1.0f : -1.0f;
            float ph = rows * PIX_SMALL;
            final int hm = hardSteps(curSteps);
            if (hm != 0) {
                float[] fit = fitToSteps(x, z, hm, cx, cz, ax, az, width, ph, cfg.wallTaper);   // round 22: the lawn of a block with a drop stays on the block, away from the drop side
                cx = fit[0];
                cz = fit[1];
                width = fit[2];
            }
            decorLeaf(rg, br, bg, bbl, cx, cz, ax, az, -az * side, ax * side, ph * (float) Math.sin(lean), width, rootY, ph * (float) Math.cos(lean), ph, yawSeed(yaw));
        }
    }

    // ============================================================ ground cover: clover leaves and the fern of the author's model
    // They are tuft-like sheets: the same texture strips (sprites in the tuft atlas), the same shader (wind, trample, fade), the same detail levels and keep ranks, the same
    // mesh and the same draw call, and the same colour model as the grass (packCol: the pack's root-to-tip gradient, the sun-struck tip, age and warm patches). Nothing of them is
    // drawn from LOD3 on (they are ranks 10..15: the shader shrinks them away slowly before that), and every instance is placed from the block position alone, so the same plant stands
    // in the same place at every level and in every style.

    private static final float FERN_R_MIN = 0.50f, FERN_R_MAX = 1.30f;   // reach of a fern of the patches (blocks): sizes differ, most are middle sized
    private static final float FERN_TALL = 1.25f;                        // the model is stretched upwards a little so that a fern stands out of the grass
    private static final int[] FERN_ROWS_NEAR = {0, 1, 2, 3, 4, 5};
    private static final int[] FERN_ROWS_SMALL = {0, 2, 3, 4, 5};
    private static final int[] FERN_ROWS_LITE = {0, 3, 5};
    private static final int[] FERN_ROWS_MID = {0, 5};
    private final int[] fernCol = new int[18];
    /** the varieties of green of a fern: a tint on the colour of the grass (red, green, blue): fresh lime, emerald, yellow-olive, deep forest, warm green (the weights are in emitFern) */
    private static final float[][] FERN_VARIETY = {
            {1.00f, 1.00f, 1.00f},       // round 8: within about 10% of the grass colour (round 7 went up to 20% and a fern was far more saturated than the grass in the game)
            {0.94f, 1.00f, 1.03f},
            {1.06f, 1.02f, 0.92f},
            {0.90f, 0.95f, 0.96f},
            {1.03f, 1.01f, 0.94f}};

    /** the colour state of a bush rosette: a young, fresh leaf (the age of the grass leans to yellow-olive and the golden patches make it dry), a little of the golden patches only */
    private void bushColourState(int hs, float wx, float wz) {
        cvNow = cfg.colorVariation * COLOR_VAR_K * 0.8f;
        setAge(-0.12f + 0.16f * (hash(hs, 11, 9301) * 2.0f - 1.0f), 0.04f * (hash(hs, 12, 9302) * 2.0f - 1.0f), 0.25f * warmPatch((int) Math.floor(wx), (int) Math.floor(wz)), hash(hs, 13, 9303) * 2.0f - 1.0f);
        frostNow = 0.0f;
        flowerAmt = 0.0f;
        planeSeedF = hash(hs, 14, 9304);
    }

    /** sets the colour state of the grass (age, warm patches, no frost, no flower) for one decor plant; hs = its seed */
    private void decorColourState(int hs, float wx, float wz, float ageAmp) {
        cvNow = cfg.colorVariation * COLOR_VAR_K * 0.8f;
        float age = (hash(hs, 11, 9301) * 2.0f - 1.0f) * ageAmp;
        setAge(age, 0.06f * (hash(hs, 12, 9302) * 2.0f - 1.0f), warmPatch((int) Math.floor(wx), (int) Math.floor(wz)), hash(hs, 13, 9303) * 2.0f - 1.0f);
        frostNow = 0.0f;
        flowerAmt = 0.0f;
        planeSeedF = hash(hs, 14, 9304);
    }

    private int packedCol() {
        return (packR << 16) | (packG << 8) | packB;
    }

    /**
     * One flat plate (a clover leaf): it stands on (cx, cz) with its bottom edge along (ax, az), and leans away along (nx, nz) by `reach` while it rises `rise`. One band. hWind =
     * the arm the wind bends it with (the shader moves a vertex by f * hWind * sin(bend); the rest pose is the geometry given here).
     */
    private void decorLeaf(int region, int br, int bg, int bbl, float cx, float cz, float ax, float az, float nx, float nz, float reach, float width,
                           float rootY, float rise, float hWind, float seed) {
        float xl = -0.5f * width;
        float xr = 0.5f * width;
        final float shade = packMode ? TuftData.SMAX : 1.0f;
        float yb = rootY + rise;
        packCol(br, bg, bbl, 0.0f, 0.0f, shade);
        vert(cx + ax * xl, rootY, cz + az * xl, packR, packG, packB, TuftData.code(region, 0, 0.0f), hWind, seed, cx, cz);
        packCol(br, bg, bbl, 1.0f, 0.0f, shade);
        vert(cx + ax * xr, rootY, cz + az * xr, packR, packG, packB, TuftData.code(region, 1, 0.0f), hWind, seed, cx, cz);
        packCol(br, bg, bbl, 1.0f, 1.0f, shade);
        vert(cx + ax * xr + nx * reach, yb, cz + az * xr + nz * reach, packR, packG, packB, TuftData.code(region, 1, 1.0f), hWind, seed, cx, cz);
        packCol(br, bg, bbl, 0.0f, 1.0f, shade);
        vert(cx + ax * xl + nx * reach, yb, cz + az * xl + nz * reach, packR, packG, packB, TuftData.code(region, 0, 1.0f), hWind, seed, cx, cz);
        minYSeen = Math.min(minYSeen, (int) Math.floor(Math.min(rootY, yb)));
        maxYSeen = Math.max(maxYSeen, (int) Math.ceil(Math.max(rootY, yb)) + 1);
    }

    /**
     * One fern: the real vertices of the author's model (FernModel: 12 fronds, 6 rows x 3 columns each, UV of the frond texture) turned by a random yaw and scaled so that its widest
     * frond reaches `sc` blocks (vStretch makes it taller). The colour is the grass's own colour model (root dark, tip lighter and yellower, age, warm patches), a little darker and bluer;
     * the highlights are in the sprite (the top edge of every leaflet, the palette steps of the grass). The number of fronds and rows follows the level of detail and the size of the
     * fern (a small fern needs fewer). `hs` = the seed of this fern.
     */
    private void emitFern(float cx, float cz, float rootF, int rgb, float sc, float vStretch, int hs) {
        final boolean smoothTex = !cfg.plantsPixel();
        final int br = (rgb >> 16) & 255;
        final int bg = (rgb >> 8) & 255;
        final int bbl = rgb & 255;
        // (the centre rides in the light word as 7 bits inside the chunk: keep it there)
        cx = Math.max(originX - 0.4f, Math.min(originX + 16.4f, cx));
        cz = Math.max(originZ - 0.4f, Math.min(originZ + 16.4f, cz));
        float yawF = hash(hs, 1, 9104) * 6.2831853f;
        float cs = (float) Math.cos(yawF);
        float sn = (float) Math.sin(yawF);
        float sy = sc * vStretch;
        final boolean big = sc > 0.85f;
        final int[] rows;
        final int nF;
        if (tier == TIER_NEAR) {
            rows = big ? FERN_ROWS_NEAR : FERN_ROWS_SMALL;
            nF = sc > 1.0f ? FernModel.FRONDS : (sc > 0.72f ? 10 : 8);
        } else if (tier == TIER_LITE) {
            rows = FERN_ROWS_LITE;
            nF = big ? 8 : 6;
        } else {
            rows = FERN_ROWS_MID;
            nF = big ? 5 : 4;
        }
        // colour of the 3 x 6 vertices of a frond (u = 0, 0.5, 1 across, f = the row of the model along the frond)
        decorColourState(hs, cx, cz, 0.7f);
        final float shade = packMode ? TuftData.SMAX : 1.0f;
        // round 5: the fern is coloured by the SAME colour model as the grass (the biome colour, the pack's root-to-tip gradient, the sun-struck tip, age, warm patches; in the Pixel style the
        // sprite has the stepped tones of the grass's pixel texture), and every fern gets its own VARIETY of green, like the reference (a group of ferns is not one colour): fresh lime, emerald,
        // yellow-olive, warm green, deep forest green. The variety is a tint on the biome colour, chosen from the seed of the fern; every frond of it differs a little more (below).
        final float vr = hash(hs, 201, 9210);
        final float[] vt = vr < 0.28f ? FERN_VARIETY[0] : (vr < 0.54f ? FERN_VARIETY[1] : (vr < 0.74f ? FERN_VARIETY[2] : (vr < 0.86f ? FERN_VARIETY[3] : FERN_VARIETY[4])));
        final float vJ = 0.96f + 0.08f * hash(hs, 202, 9211);          // (and a little lighter / darker)
        for (int r = 0; r < 6; r++) {
            for (int c = 0; c < 3; c++) {
                final float ft = Math.max(0.0f, Math.min(1.0f, FernModel.ROW_V[r]));
                packCol(br, bg, bbl, c * 0.5f, ft, shade);
                // round 7: the dark-to-lime GRADIENT of the leaf is in the texture now (the root of the frond, the foot of every leaflet deep emerald, the tips lime / a little yellow: Smooth
                // continuous, Pixel the same gradient in cells), so the vertex colour only carries the colour model of the grass and a light touch of the same direction (not twice the gradient)
                final float g = (0.94f + 0.08f * smooth(ft / 0.90f)) * vJ;
                packR = clamp255(packR * vt[0] * g * (1.0f + 0.03f * ft));
                packG = clamp255(packG * vt[1] * g);
                packB = clamp255(packB * vt[2] * g * (1.0f - 0.05f * ft));
                fernCol[r * 3 + c] = packedCol();
            }
        }
        final int rl = smoothTex ? DecorData.FERN_S_L : DecorData.FERN_P_L;
        final int rr = smoothTex ? DecorData.FERN_S_R : DecorData.FERN_P_R;
        curRank = 10 + Math.min(5, (int) (hash(hs, 4, 9108) * 6.0f));
        for (int f = 0; f < nF; f++) {
            int base = f * 54;
            // The light of this frond (baked into its vertex colours, like the reference render): a frond that faces the light is bright and warm (yellow-green), one that turns away from it is
            // dark and cool (blue-green), so the fern is not one flat green. The normal of the frond comes from its own vertices (across the leaf x along the rib), turned with the fern's yaw.
            float ex = FernModel.POS[base + 3 * 9 + 6] - FernModel.POS[base + 3 * 9];
            float ey = FernModel.POS[base + 3 * 9 + 7] - FernModel.POS[base + 3 * 9 + 1];
            float ez = FernModel.POS[base + 3 * 9 + 8] - FernModel.POS[base + 3 * 9 + 2];
            float lx = FernModel.POS[base + 4 * 9 + 3] - FernModel.POS[base + 1 * 9 + 3];
            float ly = FernModel.POS[base + 4 * 9 + 4] - FernModel.POS[base + 1 * 9 + 4];
            float lz = FernModel.POS[base + 4 * 9 + 5] - FernModel.POS[base + 1 * 9 + 5];
            float fnx = ey * lz - ez * ly;
            float fny = ez * lx - ex * lz;
            float fnz = ex * ly - ey * lx;
            float fnl = (float) Math.sqrt(fnx * fnx + fny * fny + fnz * fnz);
            float lam = 0.5f;
            if (fnl > 1.0e-6f) {
                if (fny < 0.0f) {
                    fnx = -fnx;
                    fny = -fny;
                    fnz = -fnz;
                }
                float wx = (fnx * cs - fnz * sn) / fnl;
                float wz = (fnx * sn + fnz * cs) / fnl;
                float wy = fny / fnl;
                lam = Math.max(0.0f, Math.min(1.0f, wx * -0.50f + wy * 0.78f + wz * 0.38f));   // light from the upper left and front
            }
            final float warm = smooth((lam - 0.40f) / 0.45f);
            final float lite = (0.88f + 0.18f * lam) * (0.95f + 0.10f * hash(hs, 200 + f, 9201));      // light and shade of this frond
            final float hj = hash(hs, 300 + f, 9212) - 0.5f;                                           // and its own hue: a little warmer or cooler than the others of its fern
            final float fR = lite * (0.98f + 0.04f * warm) * (1.0f + 0.05f * hj);
            final float fG = lite * (0.99f + 0.02f * warm);
            final float fB = lite * (1.03f - 0.08f * warm) * (1.0f - 0.07f * hj);
            // the direction of the frond (root -> tip of the rib) turned by the fern's yaw: the sheet's own axis for the wind is across it
            float rx = FernModel.POS[base + 5 * 9 + 3] - FernModel.POS[base + 3];
            float rz = FernModel.POS[base + 5 * 9 + 5] - FernModel.POS[base + 5];
            float seed = yawSeed((float) Math.atan2(rz * cs + rx * sn, rx * cs - rz * sn) + 1.5707963f);
            float hW = 0.55f * FernModel.RIB[f] * sc;
            for (int bnd = 0; bnd + 1 < rows.length; bnd++) {
                int ra = rows[bnd];
                int rb = rows[bnd + 1];
                for (int half = 0; half < 2; half++) {
                    int region = half == 0 ? rl : rr;
                    int c0 = half == 0 ? 0 : 1;     // column at u = 0 of the half (left edge / rib)
                    int c1 = half == 0 ? 1 : 2;     // column at u = 1 of the half (rib / right edge)
                    for (int q = 0; q < 4; q++) {
                        int row = (q < 2) ? ra : rb;
                        int col = (q == 0 || q == 3) ? c0 : c1;
                        int o = base + row * 9 + col * 3;
                        float mx = FernModel.POS[o];
                        float my = FernModel.POS[o + 1];
                        float mz = FernModel.POS[o + 2];
                        float vx = cx + (mx * cs - mz * sn) * sc;
                        float vz = cz + (mx * sn + mz * cs) * sc;
                        float vy = rootF + my * sy;
                        int c = fernCol[row * 3 + col];
                        int cr = clamp255(((c >> 16) & 255) * fR);
                        int cg = clamp255(((c >> 8) & 255) * fG);
                        int cb = clamp255((c & 255) * fB);
                        vert(vx, vy, vz, cr, cg, cb,
                                TuftData.code(region, (q == 0 || q == 3) ? 0 : 1, FernModel.ROW_V[row]), hW, seed, cx, cz);
                    }
                }
            }
        }
        minYSeen = Math.min(minYSeen, (int) Math.floor(rootF));
        maxYSeen = Math.max(maxYSeen, (int) Math.ceil(rootF + FernModel.HEIGHT * sy) + 1);
    }

    /**
     * The ferns of the game are drawn by this mod: PlantSet hides them (the vanilla mesher draws nothing for them) and this puts the fern of the author's model on every fern block
     * of the column (any ground: grass, podzol, dirt, moss ...), a little different each (size, turn, green). A large fern (two blocks) becomes a bigger fern.
     */
    private void addReplacedFerns(LevelChunk chunk, int minX, int minZ) {
        lvlReset();
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection section = sections[si];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || PlantSet.coverFern(s))) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(si) << 4;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState st = section.getBlockState(lx, ly, lz);
                        boolean cover = PlantSet.coverFern(st);   // a Windfall layer with a fern baked into its model: the mixin keeps the layer and drops the fern, ours stands on the layer
                        boolean large = st.is(Blocks.LARGE_FERN);
                        if (!cover && !large && !st.is(Blocks.FERN)) {
                            continue;
                        }
                        if (large && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != DoubleBlockHalf.LOWER) {
                            continue;   // the upper half belongs to the fern drawn at the lower one
                        }
                        int x = minX + lx;
                        int y = baseY + ly;
                        int z = minZ + lz;
                        pos.set(x, y, z);
                        light = LightCoordsUtil.getLightCoords(world, pos);
                        int rgb = PackTint.apply(cover ? GrassBlocks.plantColor(world, pos) : GrassBlocks.color(world, pos), true);
                        int hs = blockSeedOf(x, y, z) * 0x2C1B3C6D + 0x6F4A7C15;
                        float u = hash(hs, 5, 9201);
                        float sc = large ? 1.00f + 0.45f * u : 0.62f + 0.34f * u;
                        float cx = x + 0.5f + (hash(hs, 6, 9202) - 0.5f) * 0.5f;
                        float cz = z + 0.5f + (hash(hs, 7, 9203) - 0.5f) * 0.5f;
                        if (cover) {
                            float lf = layerFrac(st);   // the fern stands on the top of the layer (its baked one did too: layers / 8 of the block)
                            emitFern(cx, cz, y + (lf > 0.0f ? lf : 0.125f) - 0.02f, rgb, sc, 1.25f, hs);
                            continue;
                        }
                        gMp.set(x, y - 1, z);
                        float bf = partialFrac(world.getBlockState(gMp));   // a bottom slab or a Windfall layer under it: the fern stands on its top, not in the air above it
                        plantLevelAt(gMp);   // (round 47: a fern on a grass block of the pack takes the level of the grass)
                        emitFern(cx, cz, y - 0.02f - (bf > 0.0f ? 1.0f - bf : 0.0f), rgb, sc, large ? 1.40f : 1.25f, hs);
                        lvlNow = false;
                    }
                }
            }
        }
    }


    // =====================================================================================================================================================================================
    // 1.2.0 trial: the NEW PLANTS of the biomes. Purslane + Dwarf Yucca (deserts, badlands, savanna), Wild Ginger (forests, taiga), Jungle leaf (jungle, bamboo, sparse jungle) and the Reed (the shores of
    // lakes and rivers, swamps, mangroves, a few blocks into the shallow water). Every plant is a model of PlantModels (tools/gen_plants.py): leaf pieces of N rows x 3 columns of real vertices like the
    // fern, with the sprite of the piece (tones of the grass colour, in the tuft atlas, see PlantAtlas). So a plant takes the colour of the grass of its biome (and of the resource pack), the wind,
    // the trample and the shock waves of the grass, and a lower level of detail keeps the first (largest) pieces and fewer rows of them.
    // =====================================================================================================================================================================================

    private static final int BIO_OTHER = 0, BIO_DESERT = 1, BIO_BADLANDS = 2, BIO_SAVANNA = 3, BIO_FOREST = 4, BIO_DARK = 5, BIO_TAIGA = 6, BIO_JUNGLE = 7, BIO_SPARSE = 8, BIO_SWAMP = 9, BIO_RIVER = 10, BIO_NONE = 11;
    /**
     * The chance that a patch of the kind (Purslane, Wild Ginger, Dwarf Yucca, Jungle leaf, Alocasia: round 63, the alocasia only near water, see planLandCell) grows in a place of the biome (before the large-scale "patchiness" of the land). A patch is a round
     * cluster of plants of one kind (sometimes with a few of a second kind of the same biome mixed in) that never touches another patch (one cell of PCELL blocks holds at most two, apart).
     */
    private static final float[][] BIO_PATCH = {
            /* other    */ {0.00f, 0.00f, 0.00f, 0.00f, 0.00f},
            /* desert   */ {0.46f, 0.00f, 0.24f, 0.00f, 0.00f},
            /* badlands */ {0.36f, 0.00f, 0.28f, 0.00f, 0.00f},
            /* savanna  */ {0.16f, 0.00f, 0.30f, 0.00f, 0.00f},
            /* forest   */ {0.00f, 0.50f, 0.00f, 0.00f, 0.30f},   // (round 73: the ginger / pennywort 0.62 -> 0.50, the alocasia 0.42 -> 0.30; both mostly near water, see planLandCell)
            /* dark/old */ {0.00f, 0.80f, 0.00f, 0.00f, 0.52f},
            /* taiga    */ {0.00f, 0.00f, 0.00f, 0.00f, 0.00f},   // (round 73: a cold forest of spruces: only clover and ferns)
            /* jungle   */ {0.00f, 0.45f, 0.00f, 0.85f, 0.45f},   // (round 73: the pennywort 0 -> 0.45)
            /* sparse   */ {0.00f, 0.25f, 0.00f, 0.55f, 0.30f},   // (round 73: the pennywort 0 -> 0.25)
            /* swamp    */ {0.00f, 0.70f, 0.00f, 0.00f, 0.60f},   // (round 73: the pennywort lives in the swamps: 0 -> 0.70)
            /* river    */ {0.00f, 0.35f, 0.00f, 0.00f, 0.52f},   // (round 73: 0.10 -> 0.35)
            /* none     */ {0.00f, 0.00f, 0.00f, 0.00f, 0.00f}};
    /** round 63: the kinds that have a column in BIO_PATCH (the models 0 .. 4 of PlantModels) */
    private static final int PATCH_KINDS = 5;
    /** the chance of a reed bed in the water of the biome (the water of lakes, rivers and swamps; only where there is water of the right depth does the bed show) */
    private static final float[] BIO_REED = {0.42f, 0.34f, 0.30f, 0.42f, 0.46f, 0.40f, 0.40f, 0.50f, 0.46f, 0.92f, 0.88f, 0.00f};
    /** plants per block in the middle of a patch (the gap between plants limits it anyway): Purslane, Wild Ginger, Dwarf Yucca, Jungle leaf */
    private static final float[] PATCH_DENS = {1.40f, 8.00f, 0.55f, 2.60f, 2.60f};   // (round 63: the jungle leaf 0.50 -> 0.85; round 64: the jungle leaf and the alocasia 2.00 plants per block of the patch (a thicket, the leaves cover the ground over 2 - 3 blocks and more))   // (the purslane makes dense low carpets like the clover, in small plants close together)
    /** round 69: the share of the ginger patches that have the alocasia growing among the ginger, whether or not there is water near (they hardly grew anywhere else than a jungle by a pond); round 71: not in a taiga */
    private static final float BIG_COMPANY = 0.80f;
    private static final int PCELL = 12;     // the ground patches: a grid of 12 x 12 blocks, every patch lies wholly in one cell (so two patches never overlap, and every chunk finds the same ones)
    private static final int RCELL = 10;     // the reed beds
    /** round 45: the grid of the clumps in a reed bed (blocks): a clump is about 1.5 - 2.4 blocks across, with bare water between them */
    private static final float RCLUMP = 2.8f;
    /** how close a plant of the kind may stand to another of the kind, as a share of the sum of their radii: the purslane and the ginger make dense carpets (their leaves run into each other) */
    private static final float[] KIND_GAP = {0.55f, 0.28f, 0.78f, 0.31f, 0.34f};   // (round 66: 0.36 -> 0.31 and 0.40 -> 0.34, the plants are about 1.3 times wider now, so a thicket keeps its thickness; round 63: the jungle leaf 0.78 -> 0.62; round 64: 0.36 and the alocasia 0.40: the plants of a thicket stand inside each other's leaves, two large ones 0.6 blocks apart)
    /** the wind length of a piece = its length x this (the fern uses 0.55): the reed bends the most, the yucca is stiff */
    private static final float[] PLANT_WIND = {0.60f, 0.30f, 0.50f, 0.60f, 0.60f, 0.85f, 0.0f};   // (round 63: the alocasia is plant 4: the reed and the mushrooms are one number higher)
    /** the light on the plants of each kind (round 8: the ginger leaves, lying flat towards the sky, were lighter and brighter than the grass round them) */
    /** the grass colour of the plains (0x91BD59): the colour the painting of the reed was toned against */
    private static final int REED_BASE = 0x91BD59;
    private static final float[] PLANT_TONE = {1.00f, 0.94f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f};
    private static final TagKey<Biome> TAG_DESERT = TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("c", "is_desert"));
    private static final TagKey<Biome> TAG_SWAMP = TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("c", "is_swamp"));
    private static final TagKey<Biome> TAG_JUNGLE = TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("c", "is_jungle"));
    private final int[] plantRowSel = new int[16];
    private final int[] plantRowCol = new int[16];

    /**
     * round 51: THE HEIGHT OF THE GRASS FOLLOWS THE BIOME (the author: 'measure the height from the name of the biome'; 'in the forest the grass is lower than in the field outside, because the forest is
     * dense'). The class of the place (classAt: the patches of moss / short / medium / tall) is multiplied by a factor of the kind of biome (bioOf: the tags, then the name, so the forests of other mods
     * work too): dark forests lowest, forests, taiga, jungle, swamp a little lower, the open biomes as they were. The height still runs moss -> short -> medium -> tall, only from a lower start; the
     * open sky above (the shade under single trees) works on top of that as before. The biome is read once per 4 x 4 block cell (the resolution of the biome map), and the factor is blended
     * between the four nearest cells, so the height changes over about 4 blocks at the border of two biomes and not in one step.
     */
    private static final float[] BIO_CLASS_K = {1.00f, 1.00f, 1.00f, 1.00f, 0.65f, 0.50f, 0.75f, 0.80f, 0.90f, 0.85f, 1.00f, 1.00f};   // (the order of BIO_OTHER .. BIO_NONE)
    private final java.util.HashMap<Long, Integer> bioCellKind = new java.util.HashMap<>();

    /** the kind of biome (BIO_*) of the 4 x 4 x 4 cell (cx, cy, cz) of the biome map, read once and kept */
    private int bioCell(int cx, int cy, int cz) {
        final long key = ((long) cx & 0x3FFFFFFL) | (((long) cz & 0x3FFFFFFL) << 26) | (((long) cy & 0xFFFL) << 52);
        Integer k = bioCellKind.get(key);
        if (k == null) {
            if (bioCellKind.size() > 2048) {
                bioCellKind.clear();
            }
            k = bioOf(new BlockPos(cx * 4 + 2, cy * 4 + 2, cz * 4 + 2));
            bioCellKind.put(key, k);
        }
        return k;
    }

    /** the value of a table (one number per BIO_* kind, the order of BIO_OTHER .. BIO_NONE) at block (x, y, z), blended between the four nearest 4 x 4 cells of the biome map */
    private float bioBlend(int x, int y, int z, float[] table) {
        final float fx = (x + 0.5f) * 0.25f - 0.5f;
        final float fz = (z + 0.5f) * 0.25f - 0.5f;
        final int cx = (int) Math.floor(fx);
        final int cz = (int) Math.floor(fz);
        final float tx = fx - cx;
        final float tz = fz - cz;
        final int cy = y >> 2;
        final float a = lerp(table[bioCell(cx, cy, cz)], table[bioCell(cx + 1, cy, cz)], tx);
        final float b = lerp(table[bioCell(cx, cy, cz + 1)], table[bioCell(cx + 1, cy, cz + 1)], tx);
        return lerp(a, b, tz);
    }

    /** the factor of the biome for the class of the grass at block (x, y, z): 1 in the open biomes, less in the forests */
    private float biomeK(int x, int y, int z) {
        return bioBlend(x, y, z, BIO_CLASS_K);
    }

    /**
     * Round 52: where the ferns that the mod adds in patches (not the fern blocks of the world) may grow: none in the open land (plains, meadows: there the flower fields and the clover fields are),
     * all of them under the trees of the forests, the taigas and the jungles, fewer in the swamps and next to the rivers (the order of BIO_OTHER .. BIO_NONE)
     */
    private static final float[] BIO_FERN_K = {0.00f, 0.00f, 0.00f, 0.00f, 0.85f, 1.00f, 1.00f, 1.00f, 0.70f, 0.60f, 0.20f, 0.50f};

    /** which kind of biome a place is (by the tags first, so the biomes of other mods that are in the tags work, then by the name, then by the climate); BIO_NONE = no plants of this kind of set */
    private int bioOf(BlockPos p) {
        final Holder<Biome> h = world.getBiome(p);
        final String path = h.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        final Biome b = h.value();
        if (h.is(BiomeTags.IS_OCEAN) || h.is(BiomeTags.IS_DEEP_OCEAN) || h.is(BiomeTags.IS_BEACH) || h.is(BiomeTags.IS_NETHER) || h.is(BiomeTags.IS_END)) {
            return BIO_NONE;
        }
        if (path.contains("mushroom") || path.contains("peaks") || path.contains("frozen") || path.contains("snowy") || path.contains("ice_") || path.contains("stony") || path.contains("deep_dark")
                || path.contains("lush_caves") || path.contains("dripstone") || path.contains("void")) {
            return BIO_NONE;
        }
        if (b.getBaseTemperature() < 0.15f) {
            return BIO_NONE;   // cold: the snow covers the ground
        }
        if (h.is(TAG_SWAMP) || path.contains("swamp") || path.contains("mangrove")) {
            return BIO_SWAMP;
        }
        if (h.is(BiomeTags.IS_RIVER) || path.contains("river")) {
            return BIO_RIVER;
        }
        if (h.is(TAG_DESERT) || path.contains("desert")) {
            return BIO_DESERT;
        }
        if (h.is(BiomeTags.IS_BADLANDS) || path.contains("badlands") || path.contains("mesa")) {
            return BIO_BADLANDS;
        }
        if (h.is(BiomeTags.IS_SAVANNA) || path.contains("savanna")) {
            return BIO_SAVANNA;
        }
        if (path.contains("bamboo") || path.contains("sparse_jungle")) {
            return BIO_SPARSE;
        }
        if (h.is(BiomeTags.IS_JUNGLE) || h.is(TAG_JUNGLE) || path.contains("jungle")) {
            return BIO_JUNGLE;
        }
        if (path.contains("dark_forest") || path.contains("old_growth")) {
            return BIO_DARK;
        }
        if (h.is(BiomeTags.IS_TAIGA) || path.contains("taiga")) {
            return BIO_TAIGA;
        }
        if (h.is(BiomeTags.IS_FOREST) || path.contains("forest")) {
            return BIO_FOREST;
        }
        if (!b.hasPrecipitation() && b.getBaseTemperature() >= 1.5f) {
            return BIO_DESERT;   // a dry hot biome of a mod
        }
        return BIO_OTHER;
    }

    /** a block a plant can stand on: grass, dirt, podzol, moss, mud, sand, terracotta ... (not snow, stone, wood, a slab) */
    private static boolean isPlantGround(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || isTerracotta(s) || GrassBlocks.is(s);
    }

    private static boolean isTerracotta(BlockState s) {
        final Block b = s.getBlock();
        // (26.3: the dyed terracottas are a ColorCollection, `Blocks.DYED_TERRACOTTA.pick(colour)`)
        return b == Blocks.TERRACOTTA || b == Blocks.DYED_TERRACOTTA.pick(DyeColor.RED) || b == Blocks.DYED_TERRACOTTA.pick(DyeColor.ORANGE)
                || b == Blocks.DYED_TERRACOTTA.pick(DyeColor.YELLOW) || b == Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN)
                || b == Blocks.DYED_TERRACOTTA.pick(DyeColor.WHITE) || b == Blocks.DYED_TERRACOTTA.pick(DyeColor.LIGHT_GRAY);
    }

    static boolean isShoreGround(BlockState s) {
        return isPlantGround(s) || s.is(Blocks.CLAY) || s.is(Blocks.GRAVEL);
    }

    // ---- the plan of the plants of the column. It is made BEFORE the grass of the column is built (planPlants), because it tells addDecor where not to put clover, ferns, bushes and flowers: the plants
    // below never lie over another ground plant. Ground plants live in round patches, one or two to a 12 x 12 cell of the world (so the same patches come out whichever chunk draws them); reeds live in
    // elongated beds in the water only.
    private static final int NOT_FOUND = Integer.MIN_VALUE;
    private final byte[] plantClaim = new byte[256];
    private int claimX0;
    private int claimZ0;
    private boolean claimOn;
    private int plN;
    private float[] plX = new float[192];
    private float[] plZ = new float[192];
    private float[] plRoot = new float[192];
    private float[] plSy = new float[192];
    private int[] plGy = new int[192];
    private int[] plLy = new int[192];
    private int[] plKind = new int[192];
    private int[] plMi = new int[192];
    private int[] plHs = new int[192];
    private float[] plYaw = new float[192];   // NaN = a random yaw (the bracket fungi face away from their log)
    private int ptN;
    private final float[] ptX = new float[400];
    private final float[] ptZ = new float[400];
    private final float[] ptR = new float[400];
    private final int[] ptKind = new int[400];
    private final int[] ptMi = new int[400];
    /** round 45: the height class of a reed (0 low, 1 middle, 2 tall), the one of its clump */
    private final int[] ptHc = new int[400];
    /** round 65, for /kjgrass status: the biome plants of every kind (PlantModels), 6 numbers each: [0] patches chosen, [1] points made inside a column, [2] no ground (water, sand, dark ...), [3] not level, [4] planned, [5] drawn */
    private static final java.util.concurrent.atomic.AtomicIntegerArray PLANT_STAT = new java.util.concurrent.atomic.AtomicIntegerArray(PlantModels.KINDS * 6);

    static String plantStat() {
        final StringBuilder sb = new StringBuilder("plants patches/points/noGround/notLevel/planned/drawn:");
        final String[] nm = {"purslane", "ginger", "yucca", "jungle", "alocasia", "reed", "mushroom"};
        for (int k = 0; k < PlantModels.KINDS; k++) {
            sb.append(' ').append(nm[k]).append('=');
            for (int j = 0; j < 6; j++) {
                sb.append(j == 0 ? "" : "/").append(PLANT_STAT.get(k * 6 + j));
            }
        }
        return sb.toString();
    }

    /** true where a ground plant (or its margin) lies: the clover, ferns, bushes and flowers keep out of these blocks */
    /** the block lies under the leaves of a carpet plant (purslane, ginger): the small tufts, the lawn carpet and the cut blades give way there like they do under a clover patch */
    private boolean carpetClaimed(int x, int z) {
        if (!claimOn) {
            return false;
        }
        final int lx = x - claimX0;
        final int lz = z - claimZ0;
        return lx >= 0 && lx < 16 && lz >= 0 && lz < 16 && plantClaim[lz * 16 + lx] == 2;
    }

    private boolean plantClaimed(int x, int z) {
        if (!claimOn) {
            return false;
        }
        final int lx = x - claimX0;
        final int lz = z - claimZ0;
        return lx >= 0 && lx < 16 && lz >= 0 && lz < 16 && plantClaim[lz * 16 + lx] != 0;
    }

    private void claimDisc(float x, float z, float rc, byte v) {
        final int x0 = Math.max(claimX0, (int) Math.floor(x - rc));
        final int x1 = Math.min(claimX0 + 15, (int) Math.floor(x + rc));
        final int z0 = Math.max(claimZ0, (int) Math.floor(z - rc));
        final int z1 = Math.min(claimZ0 + 15, (int) Math.floor(z + rc));
        for (int bz = z0; bz <= z1; bz++) {
            for (int bx = x0; bx <= x1; bx++) {
                final float ddx = Math.max(Math.max(bx - x, x - (bx + 1)), 0.0f);
                final float ddz = Math.max(Math.max(bz - z, z - (bz + 1)), 0.0f);
                if (ddx * ddx + ddz * ddz < rc * rc) {
                    if (plantClaim[(bz - claimZ0) * 16 + (bx - claimX0)] < v) {
                        plantClaim[(bz - claimZ0) * 16 + (bx - claimX0)] = v;   // 1 = a plant stands near (no decor), 2 = under the leaves of a carpet plant (the short grass gives way too)
                    }
                    claimOn = true;
                }
            }
        }
    }

    private void addPlanned(float x, float z, int gy, int ly, int kind, int mi, float root, float sy) {
        addPlannedYaw(x, z, gy, ly, kind, mi, root, sy, Float.NaN);
    }

    private void addPlannedYaw(float x, float z, int gy, int ly, int kind, int mi, float root, float sy, float yaw) {
        if (plN == plX.length) {
            final int n = plN * 2;
            plX = java.util.Arrays.copyOf(plX, n);
            plZ = java.util.Arrays.copyOf(plZ, n);
            plRoot = java.util.Arrays.copyOf(plRoot, n);
            plSy = java.util.Arrays.copyOf(plSy, n);
            plGy = java.util.Arrays.copyOf(plGy, n);
            plLy = java.util.Arrays.copyOf(plLy, n);
            plKind = java.util.Arrays.copyOf(plKind, n);
            plMi = java.util.Arrays.copyOf(plMi, n);
            plHs = java.util.Arrays.copyOf(plHs, n);
            plYaw = java.util.Arrays.copyOf(plYaw, n);
        }
        final int bx = (int) Math.floor(x);
        final int bz = (int) Math.floor(z);
        plX[plN] = x;
        plZ[plN] = z;
        plRoot[plN] = root;
        plSy[plN] = sy;
        plGy[plN] = gy;
        plLy[plN] = ly;
        plKind[plN] = kind;
        plMi[plN] = mi;
        plYaw[plN] = yaw;
        plHs[plN] = blockSeedOf(bx, gy, bz) * 0x2C1B3C6D + 0x1D8E4F27 + Float.floatToIntBits(x) * 0x3D4D51CB + Float.floatToIntBits(z) * 0x1B873593;
        plN++;
    }

    /** the biome kind at the surface of the world column (x, z), whichever chunk it is in (the biome of the centre of a patch decides what grows in it) */
    private int bioAtSurface(float x, float z, BlockPos.MutableBlockPos mp) {
        final int bx = (int) Math.floor(x);
        final int bz = (int) Math.floor(z);
        int py = world.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        if (py <= world.getMinY() + 1) {
            py = world.getSeaLevel();
        }
        return bioOf(mp.set(bx, py - 1, bz));
    }

    /**
     * Round 71: is the biome at the surface of the world column (x, z) a TAIGA (the taiga tag or 'taiga' in the name: the taiga, the snowy taiga, the old growth pine and spruce taigas).
     * The alocasia does not grow there (the author: a tropical plant; the old growth taigas count as a dark forest in BIO_PATCH, this tells them apart).
     */
    private boolean taigaAtSurface(float x, float z, BlockPos.MutableBlockPos mp) {
        final int bx = (int) Math.floor(x);
        final int bz = (int) Math.floor(z);
        int py = world.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        if (py <= world.getMinY() + 1) {
            py = world.getSeaLevel();
        }
        final Holder<Biome> h = world.getBiome(mp.set(bx, py - 1, bz));
        final String path = h.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        return h.is(BiomeTags.IS_TAIGA) || path.contains("taiga");
    }

    private static final int[] TREE_DX = {0, 4, -4, 0, 0, 6, -6, 3, -3, 3, -3, 7, -7, 0, 0, 5};
    private static final int[] TREE_DZ = {0, 0, 0, 4, -4, 3, -3, 6, -6, -6, 6, 0, 0, 7, -7, -5};

    /**
     * Round 73 (the author: 'do not go by the biome, go by the kind of wood: oak is a warm-temperate forest with nearly every kind of plant, jungle and dark oak have all the kinds, spruce is a cold forest
     * with only clover and ferns; some mods put dirt on the ground of a biome and then a tropical plant came up in a taiga'): what kind of forest stands round the point (x, z). It looks at the top block
     * of 16 columns within 7 blocks: a leaf block is counted by its name (spruce / fir / pine / larch / cedar = conifer, dark_oak = lush, jungle / mangrove = jungle, any other leaves = temperate: oak, birch,
     * cherry, azalea, the leaves of mods). Fewer than 3 leaves found (a clearing, an unloaded chunk, bamboo): 0, the biome decides. Half or more conifers: 1 (cold). Else a quarter jungle: 4, a third dark
     * oak: 3, else 2 (temperate). The same trees give the same answer from every chunk, so a patch is the same wherever it is asked from.
     */
    private int treeZoneAt(float x, float z, BlockPos.MutableBlockPos mp) {
        final int cx = (int) Math.floor(x);
        final int cz = (int) Math.floor(z);
        int conifer = 0;
        int lush = 0;
        int jungle = 0;
        int other = 0;
        for (int i = 0; i < TREE_DX.length; i++) {
            final int bx = cx + TREE_DX[i];
            final int bz = cz + TREE_DZ[i];
            final int py = world.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) - 1;
            if (py <= world.getMinY() + 1) {
                continue;
            }
            final BlockState st = world.getBlockState(mp.set(bx, py, bz));
            if (!st.is(BlockTags.LEAVES)) {
                continue;
            }
            final String n = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            if (n.contains("spruce") || n.contains("fir") || n.contains("pine") || n.contains("larch") || n.contains("cedar")) {
                conifer++;
            } else if (n.contains("dark_oak")) {
                lush++;
            } else if (n.contains("jungle") || n.contains("mangrove")) {
                jungle++;
            } else if (!n.contains("acacia")) {
                other++;
            }
        }
        final int total = conifer + lush + jungle + other;
        if (total < 3) {
            return 0;
        }
        if (conifer * 2 >= total) {
            return 1;
        }
        if (jungle * 4 >= total) {
            return 4;
        }
        if (lush * 3 >= total) {
            return 3;
        }
        return 2;
    }

    /**
     * Round 73: is the biome at the surface of the world column (x, z) a BIRCH forest (the birch forest, the old growth birch forest, a birch biome of a mod: 'birch' in the name)?
     * The alocasia does not grow there (a tropical plant; a birch forest is a cool woodland). The old growth birch forest counts as a dark forest in BIO_PATCH, this tells it apart.
     */
    private boolean birchAtSurface(float x, float z, BlockPos.MutableBlockPos mp) {
        final int bx = (int) Math.floor(x);
        final int bz = (int) Math.floor(z);
        int py = world.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        if (py <= world.getMinY() + 1) {
            py = world.getSeaLevel();
        }
        final Holder<Biome> h = world.getBiome(mp.set(bx, py - 1, bz));
        return h.unwrapKey().map(k -> k.identifier().getPath()).orElse("").contains("birch");
    }

    private void planPlants(int minX, int minZ, int[] top, boolean[] wet, boolean anyWet, int ts, int tb) {
        plN = 0;
        claimOn = false;
        if (!decorOn || tier > TIER_MID || !cfg.biomePlants) {
            return;
        }
        if (!world.dimensionType().hasSkyLight() || world.dimensionType().hasCeiling()) {
            return;
        }
        claimX0 = minX;
        claimZ0 = minZ;
        java.util.Arrays.fill(plantClaim, (byte) 0);
        final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        if (tier <= TIER_LITE) {
            // (1.2.0 round 8) the plants on the land are only drawn up to LOD1 (about 112 blocks at the default distance; the ring of LOD2 is the biggest: more than the two before it together, and
            // a plant is a few pixels there); the reeds go on to LOD2 (their beds are small and the water shows them)
            for (int cz = Math.floorDiv(minZ - 3, PCELL); cz <= Math.floorDiv(minZ + 18, PCELL); cz++) {
                for (int cx = Math.floorDiv(minX - 3, PCELL); cx <= Math.floorDiv(minX + 18, PCELL); cx++) {
                    planLandCell(cx, cz, minX, minZ, top, wet, ts, tb, mp);
                }
            }
        }
        if (anyWet) {
            for (int cz = Math.floorDiv(minZ - 3, RCELL); cz <= Math.floorDiv(minZ + 18, RCELL); cz++) {
                for (int cx = Math.floorDiv(minX - 3, RCELL); cx <= Math.floorDiv(minX + 18, RCELL); cx++) {
                    planReedCell(cx, cz, minX, minZ, top, wet, ts, tb, mp);
                }
            }
        }
        if (tier == TIER_NEAR) {
            planMushrooms(minX, minZ, top, ts, tb);
            planForestFloor(minX, minZ, top, ts, tb);
        }
    }

    // ---- round 16 - 18: the mushrooms on the trees and the logs. A standing trunk is chosen as a whole and carries one cluster of 3 or 4 (red box caps with a hanging stem, brown ones, or tan plates; low poly, 4-sided) close together on one side; a log that lies (axis x / z) gets a few on its sides and a few
    // caps on its top, and the ground at the foot of a trunk gets a few red or brown caps. The forests of dark oak, the old growth forests, the swamps and the jungles most, the plains hardly at all.
    /** round 29: more mushrooms in the forests (the author: "more of them"): every chance of this part is multiplied by this (and a few more columns are looked at); the biome weight still decides where */
    private static final float MUSH_MORE = 1.8f;
    /** round 54: how much less often each column of a THICK trunk (2 x 2) is chosen (it was 0.40) */
    private static final float MUSH_THICK_K = 0.70f;
    /** round 54: the small mushrooms of the trees (and of the logs) are this share of the size of a model: MUSH_TREE_MIN + MUSH_TREE_VAR * random (the author: "smaller") */
    private static final float MUSH_TREE_MIN = 0.72f;
    private static final float MUSH_TREE_VAR = 0.26f;
    private static final int[] SHELF_TINT = {0xFFFFFF, 0xF4E2CC, 0xE8CCA8, 0xFFF0DC, 0xEEDAC0, 0xF8D8B8};   // round 43: the shelf fungi are the brown cap picture recoloured amber (export_plants.py SHELF_TOP_K); a slight tint from one to the next, a little paler or darker
    private static final int[] MDX = {1, -1, 0, 0};
    private static final int[] MDZ = {0, 0, 1, -1};

    private float mushBiome(BlockPos p) {
        final Holder<Biome> h = world.getBiome(p);
        final String path = h.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        if (h.is(BiomeTags.IS_OCEAN) || h.is(BiomeTags.IS_DEEP_OCEAN) || h.is(BiomeTags.IS_NETHER) || h.is(BiomeTags.IS_END) || path.contains("desert") || path.contains("badlands")
                || path.contains("mesa") || path.contains("void") || path.contains("deep_dark")) {
            return 0.0f;
        }
        if (path.contains("dark_forest")) {
            return 1.0f;
        }
        if (path.contains("swamp") || path.contains("mangrove")) {
            return 0.9f;
        }
        if (path.contains("old_growth")) {
            return 0.95f;
        }
        if (path.contains("jungle")) {
            return 0.8f;
        }
        if (path.contains("taiga") || path.contains("pale_garden")) {
            return 0.85f;
        }
        if (path.contains("forest") || path.contains("birch") || path.contains("grove") || path.contains("cherry")) {
            return 0.75f;   // (round 54: it was 0.5 - the author: a better chance of mushrooms on the trees of the forest)
        }
        if (path.contains("snowy") || path.contains("frozen")) {
            return 0.2f;
        }
        return 0.12f;
    }

    private boolean mushFree(BlockPos.MutableBlockPos q) {
        final BlockState st = world.getBlockState(q);
        return st.getFluidState().isEmpty() && st.getCollisionShape(world, q).isEmpty();
    }

    private void planMushrooms(int minX, int minZ, int[] top, int ts, int tb) {
        final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        final BlockPos.MutableBlockPos np = new BlockPos.MutableBlockPos();
        final int minBY = world.getMinY();
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int bx = minX + lx;
                final int bz = minZ + lz;
                if (hash(bx, bz, 9601) > 0.90f) {
                    continue;   // only a part of the columns is looked at (the same ones whichever chunk draws them)
                }
                final int ty = top[(lz + tb) * ts + (lx + tb)];
                if (ty <= minBY + 3) {
                    continue;
                }
                // the ground below the trees, and whether there is a log in the column at all
                int gy = NOT_FOUND;
                boolean sawLog = false;
                for (int y = ty - 1; y >= ty - 26 && y > minBY; y--) {
                    final BlockState st = world.getBlockState(mp.set(bx, y, bz));
                    if (isPlantGround(st)) {
                        gy = y;
                        break;
                    }
                    if (st.is(BlockTags.LOGS)) {
                        sawLog = true;
                        continue;
                    }
                    if (st.isAir() || st.is(BlockTags.LEAVES) || st.getCollisionShape(world, mp).isEmpty()) {
                        continue;
                    }
                    break;
                }
                if (gy == NOT_FOUND || !sawLog) {
                    continue;
                }
                final float bw = mushBiome(mp.set(bx, gy + 1, bz));
                if (bw <= 0.0f) {
                    continue;
                }
                // 0. the mushrooms of a TREE (round 18). Round 55 (the author: "delete the half circles, take the full circle ones instead, but smaller, more of them, and a better chance on the trees of the forest"):
                // a standing trunk is chosen as a whole (not every tree has them) and then has a GROUP of small full-cap mushrooms (the hexagonal dome on a thin stem, as on the forest floor) standing on the ground
                // round its foot. Nothing grows out of the bark any more (no plates). The kind is the tree's: red caps, brown caps, or a mix of both.
                final BlockState base = world.getBlockState(mp.set(bx, gy + 1, bz));
                if (base.is(BlockTags.LOGS) && (!base.hasProperty(BlockStateProperties.AXIS) || base.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y)) {
                    // a thick trunk (2 x 2) is made of several columns: each of them is chosen less often
                    float big = 1.0f;
                    for (int d = 0; d < 4; d++) {
                        if (world.getBlockState(np.set(bx + MDX[d], gy + 1, bz + MDZ[d])).is(BlockTags.LOGS)) {
                            big = MUSH_THICK_K;
                            break;
                        }
                    }
                    if (hash(bx, bz, 9640) < Math.min(0.95f, 0.85f * bw * big * MUSH_MORE)) {
                        final float tk = hash(bx, bz, 9650);
                        final int type = tk < 0.40f ? 0 : (tk < 0.70f ? 1 : 2);   // 0 red caps, 1 brown caps, 2 a mix
                        final float wk = hash(bx, bz, 9641);
                        final int want = wk < 0.40f ? 5 : (wk < 0.80f ? 6 : 8);   // models round the foot (a small model is ONE cap, a middle one two): it was 2 - 4
                        for (int i = 0; i < want; i++) {
                            final float ang = (hash(bx + i * 5, bz, 9660) + i * 0.31f) * 6.2831855f;
                            final float dd = 0.58f + 0.58f * hash(bx, bz + i * 7, 9661);
                            final float rx = bx + 0.5f + (float) Math.cos(ang) * dd;
                            final float rz = bz + 0.5f + (float) Math.sin(ang) * dd;
                            if (rx >= minX && rx < minX + 16 && rz >= minZ && rz < minZ + 16) {
                                np.set((int) Math.floor(rx), gy, (int) Math.floor(rz));
                                final BlockState gs = world.getBlockState(np);
                                np.set((int) Math.floor(rx), gy + 1, (int) Math.floor(rz));
                                if (isPlantGround(gs) && !gs.is(BlockTags.SAND) && mushFree(np)) {
                                    final int rsi = hash(bx + i * 3, bz, 9662) < 0.78f ? 0 : 1;   // small (one cap) or middle (two)
                                    final int var = type == 0 ? 0 : (type == 1 ? 1 : (hash(bx + i * 13, bz, 9663) < 0.5f ? 0 : 1));
                                    addPlannedYaw(rx, rz, gy, gy + 1, PlantModels.MUSHROOM, rsi * 2 + var, gy + 1 - 0.02f, MUSH_TREE_MIN + MUSH_TREE_VAR * hash(bx + i * 9, bz, 9665), Float.NaN);
                                }
                            }
                        }
                    }
                }
                for (int k = 0; k < 10; k++) {
                    final int y = gy + 1 + k;
                    final BlockState log = world.getBlockState(mp.set(bx, y, bz));
                    if (!log.is(BlockTags.LOGS)) {
                        break;
                    }
                    final Direction.Axis axis = log.hasProperty(BlockStateProperties.AXIS) ? log.getValue(BlockStateProperties.AXIS) : Direction.Axis.Y;
                    for (int d = 0; d < 4; d++) {
                        final int dx = MDX[d];
                        final int dz = MDZ[d];
                        if ((axis == Direction.Axis.X && dx != 0) || (axis == Direction.Axis.Z && dz != 0)) {
                            continue;   // the end of a lying log
                        }
                        final int seed = bx * 4 + d + (y - gy) * 977;
                        // (round 54: nothing grows out of the wall of a log any more - the plates are gone)
                        // 2. at the foot of the trunk (the lowest log): a small cap on the ground beside it
                        if (k == 0 && hash(seed, bz, 9620) < Math.min(0.80f, 0.30f * bw * MUSH_MORE)) {
                            final float dd = 0.62f + 0.40f * hash(seed, bz, 9621);
                            final float tang = (hash(seed, bz, 9622) - 0.5f) * 0.80f;
                            final float x = bx + 0.5f + dx * dd - dz * tang;
                            final float z = bz + 0.5f + dz * dd + dx * tang;
                            if (x >= minX && x < minX + 16 && z >= minZ && z < minZ + 16) {
                                np.set((int) Math.floor(x), gy, (int) Math.floor(z));
                                final BlockState gs = world.getBlockState(np);
                                np.set((int) Math.floor(x), gy + 1, (int) Math.floor(z));
                                if (isPlantGround(gs) && !gs.is(BlockTags.SAND) && mushFree(np)) {
                                    final int si = hash(seed, bz, 9623) < 0.78f ? 0 : 1;
                                    final int var = hash(seed, bz, 9624) < 0.5f ? 0 : 1;
                                    addPlannedYaw(x, z, gy, gy + 1, PlantModels.MUSHROOM, si * 2 + var, gy + 1 - 0.02f, MUSH_TREE_MIN + MUSH_TREE_VAR * hash(seed, bz, 9625), Float.NaN);
                                }
                            }
                        }
                    }
                    // 3. on top of a log that lies: a few small caps (round 54: 2 or 3 small ones instead of one)
                    if (axis != Direction.Axis.Y && hash(bx, bz + y * 31, 9630) < Math.min(0.85f, 0.34f * bw * MUSH_MORE)) {
                        np.set(bx, y + 1, bz);
                        if (mushFree(np)) {
                            final int nTop = 2 + (hash(bx, bz + y * 31, 9635) < 0.45f ? 1 : 0);
                            final int varTop = hash(bx, bz + y * 31, 9634) < 0.5f ? 0 : 1;
                            for (int j = 0; j < nTop; j++) {
                                final int hj = y * 31 + j * 17;
                                final float x = bx + 0.5f + (hash(bx, bz + hj, 9631) - 0.5f) * (axis == Direction.Axis.X ? 0.80f : 0.40f);
                                final float z = bz + 0.5f + (hash(bx, bz + hj, 9632) - 0.5f) * (axis == Direction.Axis.Z ? 0.80f : 0.40f);
                                final int si = hash(bx, bz + hj, 9633) < 0.78f ? 0 : 1;
                                addPlannedYaw(x, z, y, y + 1, PlantModels.MUSHROOM, si * 2 + varTop, y + 1 - 0.02f, MUSH_TREE_MIN + MUSH_TREE_VAR * hash(bx, bz + hj, 9636), Float.NaN);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * round 40 (the author: "many more mushrooms in the forest; they usually grow under the trees, at the foot of a tree or near the clover"): the forest floor. Any column of the chunk (not only the ones of a trunk) can get a small GROUP of
     * 1 or 2 clusters of one kind (red or brown, caps with a hexagonal dome on thin stems; a cluster is 1 - 3 caps) standing on the ground: the chance is MUSH_FLOOR x the biome weight (mushBiome: the dark forest most, the plains hardly) x
     * (1 under the leaves, + 1.6 at the foot of a tree, + 1.2 near a clover patch). Open ground with no tree and no clover gets none. The same hash decides in every chunk and at every redraw.
     */
    private static final float MUSH_FLOOR = 0.12f;   // (round 54: it was 0.09)
    private static final float MUSH_FLOOR_MAX = 0.60f;

    private void planForestFloor(int minX, int minZ, int[] top, int ts, int tb) {
        final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        final BlockPos.MutableBlockPos np = new BlockPos.MutableBlockPos();
        final int minBY = world.getMinY();
        final float[] bwq = new float[16];   // the biome weight of each 4 x 4 columns (NaN: not asked yet)
        java.util.Arrays.fill(bwq, Float.NaN);
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                final int bx = minX + lx;
                final int bz = minZ + lz;
                final float roll = hash(bx, bz, 9701);
                if (roll >= MUSH_FLOOR_MAX) {
                    continue;
                }
                final int ty = top[(lz + tb) * ts + (lx + tb)];
                if (ty <= minBY + 3) {
                    continue;
                }
                int gy = NOT_FOUND;
                boolean leaf = false;
                boolean log = false;
                for (int y = ty - 1; y >= ty - 26 && y > minBY; y--) {
                    final BlockState st = world.getBlockState(mp.set(bx, y, bz));
                    if (isPlantGround(st)) {
                        gy = y;
                        break;
                    }
                    if (st.is(BlockTags.LOGS)) {
                        log = true;
                        continue;
                    }
                    if (st.is(BlockTags.LEAVES)) {
                        leaf = true;
                        continue;
                    }
                    if (st.isAir() || st.getCollisionShape(world, mp).isEmpty()) {
                        continue;
                    }
                    break;
                }
                if (gy == NOT_FOUND || log) {
                    continue;   // (the columns of a trunk are done by planMushrooms)
                }
                final int qi = (lz >> 2) * 4 + (lx >> 2);
                if (Float.isNaN(bwq[qi])) {
                    bwq[qi] = mushBiome(mp.set(bx, gy + 1, bz));
                }
                final float bw = bwq[qi];
                if (bw <= 0.0f || roll >= Math.min(MUSH_FLOOR_MAX, MUSH_FLOOR * bw * 3.8f)) {
                    continue;   // (cheap: not even with every bonus)
                }
                final BlockState gs0 = world.getBlockState(mp.set(bx, gy, bz));
                if (gs0.is(BlockTags.SAND) || !mushFree(mp.set(bx, gy + 1, bz))) {
                    continue;
                }
                float mult = leaf ? 1.0f : 0.0f;
                boolean foot = false;
                for (int dz = -1; dz <= 1 && !foot; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if ((dx != 0 || dz != 0) && world.getBlockState(np.set(bx + dx, gy + 1, bz + dz)).is(BlockTags.LOGS)) {
                            foot = true;
                            break;
                        }
                    }
                }
                if (foot) {
                    mult += 2.2f;   // (round 54: it was 1.6)
                }
                final int cix = Math.floorDiv(bx, CP_CELL);
                final int ciz = Math.floorDiv(bz, CP_CELL);
                boolean clover = false;
                for (int jz = -1; jz <= 1 && !clover; jz++) {
                    for (int jx = -1; jx <= 1; jx++) {
                        if (cloverPatchOf(cix + jx, ciz + jz, bx, bz, leaf ? 1.0f : 0.0f) && !cpBuiltOnly) {
                            final float ex = (bx + 0.5f - cpX) / cpRX;
                            final float ez = (bz + 0.5f - cpZ) / cpRZ;
                            if (ex * ex + ez * ez < 2.9f) {   // in the patch or within about 0.7 of its radius round it
                                clover = true;
                                break;
                            }
                        }
                    }
                }
                if (clover) {
                    mult += 1.2f;
                }
                if (mult <= 0.0f || roll >= Math.min(MUSH_FLOOR_MAX, MUSH_FLOOR * bw * mult)) {
                    continue;
                }
                final int n = 1 + (hash(bx, bz, 9702) < 0.40f ? 1 : 0);   // (a model is already a cluster of 1 - 3 caps: S 1, M 2, L 3)
                final boolean red = hash(bx, bz, 9704) < 0.38f;   // a group is of one kind
                for (int i = 0; i < n; i++) {
                    final float ang = hash(bx, bz, 9710 + i) * 6.2831855f;
                    final float dd = i == 0 ? 0.0f : 0.22f + 0.30f * hash(bx, bz, 9720 + i);
                    final float rx = bx + 0.5f + (hash(bx, bz, 9730) - 0.5f) * 0.5f + (float) Math.cos(ang) * dd;
                    final float rz = bz + 0.5f + (hash(bx, bz, 9731) - 0.5f) * 0.5f + (float) Math.sin(ang) * dd;
                    if (rx < minX || rx >= minX + 16 || rz < minZ || rz >= minZ + 16) {
                        continue;
                    }
                    final int fx = (int) Math.floor(rx);
                    final int fz = (int) Math.floor(rz);
                    final BlockState gs = world.getBlockState(np.set(fx, gy, fz));
                    if (!isPlantGround(gs) || gs.is(BlockTags.SAND) || !mushFree(np.set(fx, gy + 1, fz))) {
                        continue;
                    }
                    final float sz = hash(bx, bz, 9740 + i);
                    int si = i == 0 ? (sz < 0.50f ? 0 : (sz < 0.90f ? 1 : 2)) : (sz < 0.65f ? 0 : 1);   // (round 54: fewer big clusters)
                    if (red && si == 2) {
                        si = 1;
                    }
                    addPlannedYaw(rx, rz, gy, gy + 1, PlantModels.MUSHROOM, si * 2 + (red ? 0 : 1), gy + 1 - 0.02f, 0.82f + 0.18f * hash(bx, bz, 9750 + i), Float.NaN);   // (round 54: a little smaller)
                }
            }
        }
    }

    /** a cactus or water within 7 blocks of the place (the top of every column round it; a column of an unloaded chunk counts as nothing) */
    private boolean nearMoisture(float px, float pz, BlockPos.MutableBlockPos mp) {
        final int minBY = world.getMinY();
        final int cx = (int) Math.floor(px);
        final int cz = (int) Math.floor(pz);
        for (int dz = -7; dz <= 7; dz++) {
            for (int dx = -7; dx <= 7; dx++) {
                if (dx * dx + dz * dz > 49) {
                    continue;
                }
                final int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING, cx + dx, cz + dz) - 1;
                if (y <= minBY) {
                    continue;
                }
                final BlockState st = world.getBlockState(mp.set(cx + dx, y, cz + dz));
                if (st.is(Blocks.CACTUS) || st.getFluidState().is(FluidTags.WATER)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The ground patches of one cell: up to two round patches (the second a small one, only where it does not touch the first). What grows in a patch is decided by the biome at its centre; a patch
     * is one kind of plant, and in a dry biome often has a few of a second kind (yucca between the purslane) mixed in. The plants of a patch are placed by dart throwing: every new one keeps clear of
     * the ones before it, so none lies over another, and the middle is denser than the rim.
     */
    private void planLandCell(int cellX, int cellZ, int minX, int minZ, int[] top, boolean[] wet, int ts, int tb, BlockPos.MutableBlockPos mp) {
        float aX = 0.0f;
        float aZ = 0.0f;
        float aR = 0.0f;
        for (int t = 0; t < 2; t++) {
            final int sd = t * 37;
            final float r = t == 0 ? 2.6f + 1.8f * hash(cellX, cellZ, 9101) : 1.5f + 1.1f * hash(cellX, cellZ, 9138);
            final float span = PCELL - 2.0f * r - 0.6f;
            final float px = cellX * PCELL + r + 0.3f + span * hash(cellX, cellZ, 9102 + sd);
            final float pz = cellZ * PCELL + r + 0.3f + span * hash(cellX, cellZ, 9103 + sd);
            if (t == 0) {
                aX = px;
                aZ = pz;
                aR = r;
            } else if (Math.hypot(px - aX, pz - aZ) < r + aR + 0.6f) {
                continue;
            }
            if (px + r + 1.5f < minX || px - r - 1.5f > minX + 16 || pz + r + 1.5f < minZ || pz - r - 1.5f > minZ + 16) {
                continue;
            }
            final int bk = bioAtSurface(px, pz, mp);
            final float[] w = BIO_PATCH[bk].clone();
            final boolean waterNear = nearMoisture(px, pz, mp);   // a lake, a river, a pond within 7 blocks of the patch
            final boolean forestLike = bk == BIO_FOREST || bk == BIO_DARK || bk == BIO_TAIGA || bk == BIO_JUNGLE || bk == BIO_SPARSE;
            int zone = forestLike ? treeZoneAt(px, pz, mp) : 0;
            if (zone == 0 && forestLike && taigaAtSurface(px, pz, mp)) {
                zone = 1;   // no trees counted: a taiga is cold
            }
            // round 73: the pennywort (the ginger carpet) and the alocasia are plants of the wet places: in the swamps and by the water, a few in the oak and the birch forests away from it, all kinds under dark oaks and
            // jungle trees, none under spruces (the rows of BIO_PATCH are used where no trees are found, and in the swamps and at the rivers). The tropical leaf only under jungle and dark oak trees.
            if (zone == 1) {
                w[PlantModels.GINGER] = 0.0f;
                w[PlantModels.JUNGLE] = 0.0f;
                w[PlantModels.ALOCASIA] = 0.0f;
            } else if (zone == 2) {
                w[PlantModels.GINGER] = waterNear ? 0.60f : 0.22f;
                w[PlantModels.JUNGLE] = 0.0f;
                w[PlantModels.ALOCASIA] = waterNear ? 0.30f : 0.0f;
            } else if (zone == 3) {
                w[PlantModels.GINGER] = waterNear ? 0.80f : 0.60f;
                w[PlantModels.JUNGLE] = 0.30f;
                w[PlantModels.ALOCASIA] = waterNear ? 0.52f : 0.18f;
            } else if (zone == 4) {
                w[PlantModels.GINGER] = waterNear ? 0.60f : 0.40f;
                w[PlantModels.JUNGLE] = 0.85f;
                w[PlantModels.ALOCASIA] = waterNear ? 0.45f : 0.0f;
            } else {
                // by the biome: the pennywort is half as many away from the water; the alocasia near water (round 63), a few more in a swamp or at a river further from it
                w[PlantModels.GINGER] *= waterNear || bk == BIO_SWAMP || bk == BIO_RIVER ? 1.0f : 0.40f;
                w[PlantModels.ALOCASIA] *= waterNear ? 1.0f : ((bk == BIO_SWAMP || bk == BIO_RIVER) ? 0.35f : 0.0f);
            }
            if (w[PlantModels.ALOCASIA] > 0.0f && birchAtSurface(px, pz, mp)) {
                w[PlantModels.ALOCASIA] = 0.0f;   // round 73: no alocasia in a birch forest
            }
            final float tot = w[0] + w[1] + w[2] + w[3] + w[4];
            if (tot <= 0.0f) {
                continue;
            }
            final float pm = 0.40f + 1.20f * smooth((vnoise(px * 0.035f, pz * 0.035f, 5200) - 0.30f) / 0.40f);   // big regions with more patches and regions with fewer
            final float roll = hash(cellX, cellZ, 9104 + sd);
            // (1.2.0) the dry plants grow near the cacti and the water: in the desert and the badlands the dunes are bare, and the plants gather round a cactus and an oasis, a pool, a river
            // (the savanna keeps a few elsewhere). Near them the patches are more likely (x2.4), elsewhere hardly any
            float gate = 1.0f;
            if (bk == BIO_DESERT || bk == BIO_BADLANDS || bk == BIO_SAVANNA) {
                if (roll >= Math.min(0.95f, tot * pm * 2.4f)) {
                    continue;   // not even with water next to it
                }
                gate = nearMoisture(px, pz, mp) ? 2.4f : (bk == BIO_SAVANNA ? 0.45f : 0.06f);
            }
            if (roll >= Math.min(0.95f, tot * pm * gate)) {
                continue;
            }
            float pick = hash(cellX, cellZ, 9105 + sd) * tot;
            int ka = 0;
            for (int k = 0; k < PATCH_KINDS; k++) {
                if (w[k] <= 0.0f) {
                    continue;
                }
                ka = k;
                if (pick < w[k]) {
                    break;
                }
                pick -= w[k];
            }
            int kb = -1;
            float fb = 0.0f;
            final float rest = tot - w[ka];
            // round 63: the alocasia and the wild ginger live TOGETHER in a clump (nearly always, and a bigger share of the plants than the usual second kind)
            final boolean pair = (ka == PlantModels.ALOCASIA && w[PlantModels.GINGER] > 0.0f) || (ka == PlantModels.GINGER && w[PlantModels.ALOCASIA] > 0.0f);
            if (rest > 0.0f && hash(cellX, cellZ, 9106 + sd) < (pair ? 0.92f : 0.70f)) {
                float pk = hash(cellX, cellZ, 9107 + sd) * rest;
                for (int k = 0; k < PATCH_KINDS; k++) {
                    if (k == ka || w[k] <= 0.0f) {
                        continue;
                    }
                    kb = k;
                    if (pk < w[k]) {
                        break;
                    }
                    pk -= w[k];
                }
                fb = 0.16f + 0.18f * hash(cellX, cellZ, 9108 + sd);
                if (pair && (kb == PlantModels.ALOCASIA || kb == PlantModels.GINGER) && (ka == PlantModels.ALOCASIA || ka == PlantModels.GINGER)) {
                    fb = 0.34f + 0.22f * hash(cellX, cellZ, 9108 + sd);
                }
            }
            // round 69 (the author: 'the plants we painted anew that do not grow in the jungle (the alocasia): let them grow near the ginger, now they are hardly ever found'): a patch of wild ginger (forest, dark forest,
            // taiga, swamp, river) takes the alocasia as company, BIG_COMPANY of the time when no other kind is mixed in, and not only near water (a ginger and alocasia pair by the water stays as it is)
            if (ka == PlantModels.GINGER && kb < 0 && hash(cellX, cellZ, 9110 + sd) < BIG_COMPANY && w[PlantModels.ALOCASIA] > 0.0f) {   // (round 71: not in a taiga; round 73: only where the weights above let the alocasia grow: not under spruces, not in a birch forest)
                kb = PlantModels.ALOCASIA;   // (the jungle leaf stays in the jungle)
                fb = 0.30f + 0.22f * hash(cellX, cellZ, 9112 + sd);
            }
            genPatchPoints(cellX * 7919 + cellZ * 104729 + t * 1299709 + 4242, px, pz, r, r, 0.0f, ka, kb, fb);
            PLANT_STAT.incrementAndGet(ka * 6);
            for (int i = 0; i < ptN; i++) {
                final float x = ptX[i];
                final float z = ptZ[i];
                final float rc = ptR[i] + 0.5f;
                if (x + rc < minX || x - rc > minX + 16 || z + rc < minZ || z - rc > minZ + 16) {
                    continue;
                }
                final int bx = (int) Math.floor(x);
                final int bz = (int) Math.floor(z);
                if (tier != TIER_NEAR && (ptKind[i] == PlantModels.PURSLANE || ptKind[i] == PlantModels.GINGER)) {
                    continue;   // the small carpets (many plants) are only drawn near (LOD0): they add little further away and are the most pieces
                }
                if (tier != TIER_NEAR && (ptKind[i] == PlantModels.JUNGLE || ptKind[i] == PlantModels.ALOCASIA)
                        && (ptMi[i] < 3 || (ptMi[i] < 6 && hash((int) Math.floor(x * 4.0f), (int) Math.floor(z * 4.0f), 9731) < 0.5f))) {
                    continue;   // round 65 (round 64 had this for LOD2 and further, where no plant is made: it did nothing): in the LOD1 ring the thicket keeps the large plants and half of the middle ones, the small ones are only drawn near (a thicket is a few times the pieces of round 63)
                }
                if (bx >= minX && bx < minX + 16 && bz >= minZ && bz < minZ + 16) {
                    PLANT_STAT.incrementAndGet(ptKind[i] * 6 + 1);
                }
                final int gy = landGround(bx, bz, ptKind[i], top, wet, ts, tb, minX, minZ, mp);
                if (gy == NOT_FOUND) {
                    if (bx >= minX && bx < minX + 16 && bz >= minZ && bz < minZ + 16) {
                        PLANT_STAT.incrementAndGet(ptKind[i] * 6 + 2);
                    }
                    continue;
                }
                if (!levelAround(x, z, Math.min(ptR[i], 0.95f), gy, mp)) {   // round 66: the tallest plants are 1 block high and about 1.1 wide; the check keeps the old size, so a bigger plant does not need flatter ground
                    if (bx >= minX && bx < minX + 16 && bz >= minZ && bz < minZ + 16) {
                        PLANT_STAT.incrementAndGet(ptKind[i] * 6 + 3);
                    }
                    continue;   // its leaves would hang over the edge of the block or go into a higher one
                }
                claimDisc(x, z, rc, (byte) 1);
                if (ptKind[i] == PlantModels.PURSLANE || ptKind[i] == PlantModels.GINGER) {
                    claimDisc(x, z, ptR[i] * 0.75f, (byte) 2);
                }
                if (bx >= minX && bx < minX + 16 && bz >= minZ && bz < minZ + 16) {
                    addPlanned(x, z, gy, gy + 1, ptKind[i], ptMi[i], gy + 1 - 0.02f, 1.0f);
                    PLANT_STAT.incrementAndGet(ptKind[i] * 6 + 4);
                }
            }
        }
    }

    /** the points of one patch of ground plants (an ellipse of semi-axes ra, rb turned by ang), into ptX .. ptMi (the reed beds: genReedPoints) */
    private void genPatchPoints(int sd, float px, float pz, float ra, float rb, float ang, int ka, int kb, float fb) {
        ptN = 0;
        final float area = 3.14159f * ra * rb;
        final int want = Math.min(ptX.length - 1, Math.max(2, (int) (area * PATCH_DENS[ka])));
        int bigN = 0;   // round 67: the large leaf plants of this patch (the jungle leaf and the alocasia): 1 or 2 only
        final int bigMax = 1 + (hash(sd, 1, 9208) < 0.5f ? 1 : 0);
        final float ca = (float) Math.cos(ang);
        final float sa = (float) Math.sin(ang);
        for (int i = 0; i < want * 5 && ptN < want; i++) {
            final float th = hash(sd, i, 9201) * 6.2831853f;
            final float d = (float) Math.sqrt(hash(sd, i, 9202));
            if (hash(sd, i, 9203) > 1.0f - 0.60f * d * d) {
                continue;   // thinner towards the rim
            }
            final float lx = d * (float) Math.cos(th) * ra;
            final float lz = d * (float) Math.sin(th) * rb;
            final float x = px + lx * ca - lz * sa;
            final float z = pz + lx * sa + lz * ca;
            final int k = (kb >= 0 && hash(sd, i, 9204) < fb) ? kb : ka;
            float us = hash(sd, i, 9205);
            us += 0.20f * (1.0f - d) - 0.10f + (k == PlantModels.JUNGLE ? 0.20f : 0.0f) - (k == PlantModels.PURSLANE ? 0.22f : 0.0f);   // larger in the middle of the patch; the jungle leaf is larger on the whole, the purslane smaller
            int size = us < 0.38f ? 0 : (us < 0.82f ? 1 : 2);
            final boolean leafKind = k == PlantModels.JUNGLE || k == PlantModels.ALOCASIA;
            if (leafKind) {
                // round 67 (the author: 'different sizes in one group, the big one one block high only 1 - 2 of them, the bigger the rarer, the small ones many'): about 56 % small, 34 % middle, the large
                // ones (1 block high) 1 or 2 in the whole patch, a little more likely in the middle of it
                final float r = hash(sd, i, 9207) - 0.10f * (1.0f - d);
                size = r < 0.56f ? 0 : (r < 0.90f ? 1 : 2);
                if (size == 2 && (bigN >= bigMax || d > 0.75f)) {
                    size = 1;
                } else if (size < 2 && bigN == 0 && d < 0.50f && hash(sd, i, 9209) < 0.35f) {
                    size = 2;   // (every patch has at least one large plant)
                }
            }
            final int variant = Math.min(2, (int) (hash(sd, i, 9206) * 3.0f));
            final int mi = size * 3 + variant;
            final float pr = PlantModels.of(k)[mi].radius;
            boolean ok = true;
            for (int j = 0; j < ptN; j++) {
                final float ddx = x - ptX[j];
                final float ddz = z - ptZ[j];
                final float m = (pr + ptR[j]) * 0.5f * (KIND_GAP[k] + KIND_GAP[ptKind[j]]);
                if (ddx * ddx + ddz * ddz < m * m) {
                    ok = false;
                    break;
                }
            }
            if (!ok) {
                continue;
            }
            ptX[ptN] = x;
            ptZ[ptN] = z;
            ptR[ptN] = pr;
            ptKind[ptN] = k;
            ptMi[ptN] = mi;
            ptN++;
            if (leafKind && size == 2) {
                bigN++;
            }
        }
    }

    /**
     * Round 45 (the author: 'the reeds denser, in clumps, tall / middle / low'): the plants of one reed bed (an ellipse of semi-axes ra, rb turned by ang), into ptX .. ptMi and the height class of each into ptHc.
     * The bed is made of CLUMPS (gaps of bare water between them): the centres of the clumps lie on a jittered grid of the WORLD (RCLUMP blocks), so the beds of two cells and the chunks agree; inside a clump the
     * reeds stand very close (they overlap like a real stand), at its rim they thin out. A clump has ONE height class (low / middle / tall, about 30 / 35 / 35 %): the reeds of a clump are of about the same height, the
     * clumps differ much, and so the bed has a skyline. The class decides the size of the model (a tall clump is made of the large models, a low one of the small ones) and, in planReedCell, how far the stalks stand out of the water.
     */
    private void genReedPoints(int sd, float px, float pz, float ra, float rb, float ang) {
        ptN = 0;
        final float area = 3.14159f * ra * rb;
        final int want = Math.min(ptX.length - 1, Math.max(4, (int) (area * 2.2f)));
        final float ca = (float) Math.cos(ang);
        final float sa = (float) Math.sin(ang);
        for (int i = 0; i < want * 8 && ptN < want; i++) {
            final float th = hash(sd, i, 9201) * 6.2831853f;
            final float d = (float) Math.sqrt(hash(sd, i, 9202));
            if (hash(sd, i, 9203) > 1.0f - 0.40f * d * d) {
                continue;   // thinner towards the rim of the bed
            }
            final float lx = d * (float) Math.cos(th) * ra;
            final float lz = d * (float) Math.sin(th) * rb;
            final float x = px + lx * ca - lz * sa;
            final float z = pz + lx * sa + lz * ca;
            // the nearest clump (the 3 x 3 cells round the point): its distance in radii of the clump, and its height class
            final int gx0 = (int) Math.floor(x / RCLUMP);
            final int gz0 = (int) Math.floor(z / RCLUMP);
            float dn = 99.0f;
            int hc = 1;
            for (int gz = gz0 - 1; gz <= gz0 + 1; gz++) {
                for (int gx = gx0 - 1; gx <= gx0 + 1; gx++) {
                    if (hash(gx, gz, 9614) >= 0.80f) {
                        continue;   // a cell without a clump
                    }
                    final float cx = (gx + 0.15f + 0.70f * hash(gx, gz, 9611)) * RCLUMP;
                    final float cz = (gz + 0.15f + 0.70f * hash(gx, gz, 9612)) * RCLUMP;
                    final float rc = RCLUMP * (0.30f + 0.24f * hash(gx, gz, 9613));
                    final float dd = (float) Math.hypot(x - cx, z - cz) / rc;
                    if (dd < dn) {
                        dn = dd;
                        final float hh = hash(gx, gz, 9615);
                        hc = hh < 0.30f ? 0 : (hh < 0.65f ? 1 : 2);
                    }
                }
            }
            // in the clump (up to 0.8 of its radius) nearly always, then thinner to its rim (1.2); between the clumps only a few single stalks
            final float keep = dn <= 0.80f ? 0.97f : (dn >= 1.20f ? 0.05f : 0.05f + 0.92f * (1.20f - dn) / 0.40f);
            if (hash(sd, i, 9207) >= keep) {
                continue;
            }
            final float us = hash(sd, i, 9205);
            final int size;
            if (hc == 0) {
                size = us < 0.70f ? 0 : 1;
            } else if (hc == 1) {
                size = us < 0.20f ? 0 : (us < 0.85f ? 1 : 2);
            } else {
                size = us < 0.35f ? 1 : 2;
            }
            final int variant = Math.min(2, (int) (hash(sd, i, 9206) * 3.0f));
            final int mi = size * 3 + variant;
            final float pr = PlantModels.of(PlantModels.REED)[mi].radius;
            boolean ok = true;
            for (int j = 0; j < ptN; j++) {
                final float ddx = x - ptX[j];
                final float ddz = z - ptZ[j];
                final float m = (pr + ptR[j]) * 0.40f;   // (round 45: 0.50 -> 0.40, the stalks of a clump overlap more)
                if (ddx * ddx + ddz * ddz < m * m) {
                    ok = false;
                    break;
                }
            }
            if (!ok) {
                continue;
            }
            ptX[ptN] = x;
            ptZ[ptN] = z;
            ptR[ptN] = pr;
            ptKind[ptN] = PlantModels.REED;
            ptMi[ptN] = mi;
            ptHc[ptN] = hc;
            ptN++;
        }
    }

    private static final float[] LVL_DX = {1.0f, -1.0f, 0.0f, 0.0f, 0.7071f, -0.7071f, 0.7071f, -0.7071f};
    private static final float[] LVL_DZ = {0.0f, 0.0f, 1.0f, -1.0f, 0.7071f, 0.7071f, -0.7071f, -0.7071f};

    /**
     * (1.2.0 round 8) Is the ground round the plant level with the block it stands on, as far as its leaves reach (0.8 of its radius, eight directions)? A plant that stands near the edge of a block
     * with a lower block next to it has leaves that hang in the air beside the block (they 'poked out of the block'); next to a higher one they go into it. In both cases the plant is not placed.
     * Level = in the neighbouring column the block at the height of the ground is solid and the one above it is free (air, a plant ...).
     */
    private boolean levelAround(float x, float z, float radius, int gy, BlockPos.MutableBlockPos mp) {
        final int bx = (int) Math.floor(x);
        final int bz = (int) Math.floor(z);
        final float rr = radius * 0.80f;
        int lastX = bx;
        int lastZ = bz;
        for (int k = 0; k < 8; k++) {
            final int nx = (int) Math.floor(x + LVL_DX[k] * rr);
            final int nz = (int) Math.floor(z + LVL_DZ[k] * rr);
            if ((nx == bx && nz == bz) || (nx == lastX && nz == lastZ)) {
                continue;
            }
            lastX = nx;
            lastZ = nz;
            if (world.getBlockState(mp.set(nx, gy, nz)).getCollisionShape(world, mp).isEmpty()) {
                return false;   // lower: nothing to stand on beside it
            }
            if (!world.getBlockState(mp.set(nx, gy + 1, nz)).getCollisionShape(world, mp).isEmpty()) {
                return false;   // higher (or a tree, a wall, a fence ...): the leaf would go into it
            }
        }
        return true;
    }

    /**
     * The block a ground plant of the kind stands on in the world column (bx, bz): the topmost ground block of the column that has open air above it (the trees, logs and plants above do not count),
     * or NOT_FOUND. Not beside water (the reeds are there), not on mud, snow, in the dark; the forest and jungle plants not on sand.
     */
    private int landGround(int bx, int bz, int kind, int[] top, boolean[] wet, int ts, int tb, int minX, int minZ, BlockPos.MutableBlockPos mp) {
        final int idx = (bz - minZ + tb) * ts + (bx - minX + tb);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (wet[idx + dz * ts + dx]) {
                    return NOT_FOUND;
                }
            }
        }
        final int minBY = world.getMinY();
        final int ty = top[idx];
        if (ty <= minBY + 3) {
            return NOT_FOUND;
        }
        final boolean shade = kind == PlantModels.GINGER || kind == PlantModels.JUNGLE || kind == PlantModels.ALOCASIA;
        for (int y = ty - 1; y >= ty - 24 && y > minBY; y--) {
            mp.set(bx, y, bz);
            final BlockState st = world.getBlockState(mp);
            if (isPlantGround(st)) {
                if (st.is(Blocks.MUD) || (shade && (st.is(BlockTags.SAND) || isTerracotta(st)))) {
                    return NOT_FOUND;
                }
                mp.set(bx, y + 1, bz);
                final BlockState up = world.getBlockState(mp);
                if (!up.getFluidState().isEmpty() || !up.getCollisionShape(world, mp).isEmpty() || up.is(Blocks.SNOW) || up.is(Blocks.POWDER_SNOW)) {
                    return NOT_FOUND;
                }
                if (kind == PlantModels.PURSLANE || kind == PlantModels.YUCCA) {
                    // not against a cactus: the plant would run into it
                    for (int k = 0; k < 4; k++) {
                        mp.set(bx + (k == 0 ? 1 : k == 1 ? -1 : 0), y + 1, bz + (k == 2 ? 1 : k == 3 ? -1 : 0));
                        if (world.getBlockState(mp).is(Blocks.CACTUS)) {
                            return NOT_FOUND;
                        }
                    }
                    mp.set(bx, y + 1, bz);
                }
                if (world.getBrightness(LightLayer.SKY, mp) < (shade ? 3 : 8)) {
                    return NOT_FOUND;   // caves and dark hollows: nothing grows (a forest floor in the shade of the trees is fine for the ginger and the jungle leaf)
                }
                return y;
            }
            if (st.isAir() || st.is(BlockTags.LEAVES) || st.is(BlockTags.LOGS) || st.getCollisionShape(world, mp).isEmpty()) {
                continue;   // a tree or a plant above the ground: look further down
            }
            return NOT_FOUND;   // stone, planks ...
        }
        return NOT_FOUND;
    }

    /**
     * The reed beds of one cell (10 x 10 blocks): up to two elongated beds, the second a small one. A bed is only drawn where there is water one or two blocks deep over ground (so it grows in the
     * water and nowhere else); the biome at its centre decides how likely a bed is (swamps and rivers most). The clumps are dense and stand close.
     */
    private void planReedCell(int cellX, int cellZ, int minX, int minZ, int[] top, boolean[] wet, int ts, int tb, BlockPos.MutableBlockPos mp) {
        float aX = 0.0f;
        float aZ = 0.0f;
        float aR = 0.0f;
        for (int t = 0; t < 2; t++) {
            final int sd = t * 41;
            final float ra = t == 0 ? 3.0f + 1.6f * hash(cellX, cellZ, 9301) : 1.8f + 1.0f * hash(cellX, cellZ, 9342);
            final float rb = ra / (1.0f + 0.9f * hash(cellX, cellZ, 9302 + sd));
            final float span = RCELL - 2.0f * ra - 0.6f;
            final float px = cellX * RCELL + ra + 0.3f + span * hash(cellX, cellZ, 9303 + sd);
            final float pz = cellZ * RCELL + ra + 0.3f + span * hash(cellX, cellZ, 9304 + sd);
            if (t == 0) {
                aX = px;
                aZ = pz;
                aR = ra;
            } else if (Math.hypot(px - aX, pz - aZ) < ra + aR + 0.6f) {
                continue;
            }
            if (px + ra + 1.0f < minX || px - ra - 1.0f > minX + 16 || pz + ra + 1.0f < minZ || pz - ra - 1.0f > minZ + 16) {
                continue;
            }
            final float chance = BIO_REED[bioAtSurface(px, pz, mp)] * 1.9f;   // (round 9: x1.4, because only the part of a bed at the bank is kept now; round 45: x1.9, more beds)
            if (chance <= 0.0f) {
                continue;
            }
            final float pm = 0.55f + 0.90f * smooth((vnoise(px * 0.04f, pz * 0.04f, 5300) - 0.30f) / 0.40f);
            if (hash(cellX, cellZ, 9305 + sd) >= Math.min(0.95f, chance * pm)) {
                continue;
            }
            final float ang = hash(cellX, cellZ, 9306 + sd) * 3.14159f;
            genReedPoints(cellX * 6151 + cellZ * 30011 + t * 99991 + 77, px, pz, ra, rb, ang);
            for (int i = 0; i < ptN; i++) {
                final int bx = (int) Math.floor(ptX[i]);
                final int bz = (int) Math.floor(ptZ[i]);
                if (bx < minX || bx >= minX + 16 || bz < minZ || bz >= minZ + 16) {
                    continue;   // (the chunk next to it draws it)
                }
                final int gy = reedBed(bx, bz, top, wet, ts, tb, minX, minZ, mp);
                if (gy == NOT_FOUND) {
                    continue;
                }
                // (round 9) only at the bank: the reeds stand in the first two blocks of water from the land (a few in the third), never in the middle of a lake
                final float bd = bankDistance(bx, bz, wet, ts, tb, minX, minZ);
                final float keepBank = bd <= 1.45f ? 1.0f : (bd <= 2.25f ? 0.80f : (bd <= 3.05f ? 0.30f : 0.0f));   // (round 45: a little further from the bank)
                if (hash(bx, bz, 9509 + i) >= keepBank) {
                    continue;
                }
                final int ty = top[(bz - minZ + tb) * ts + (bx - minX + tb)];
                final float root = gy + 1 - 0.02f;
                final float waterLen = (ty - 1 + 0.889f) - root;
                final float hgt = PlantModels.of(PlantModels.REED)[ptMi[i]].height;
                // the model is stretched up so that it stands out of the water, whatever wave a shader pack puts on the surface. Round 45: HOW far depends on the height class of the clump, so the bed has a skyline
                // (low: 0.10 .. 0.45 blocks out of the water, middle: 0.45 .. 1.05, tall: 1.05 .. 2.05); the stretch is at most 3.2x of the model, so a small model cannot reach as high as a large one
                final int hc = ptHc[i];
                final float maxUp = Math.min(2.05f, 3.2f * hgt - waterLen);
                if (maxUp < 0.12f) {
                    continue;
                }
                final float uLo = hc == 0 ? 0.10f : (hc == 1 ? 0.45f : 1.05f);
                final float uHi = hc == 0 ? 0.45f : (hc == 1 ? 1.05f : 2.05f);
                final float up = Math.min(maxUp, uLo + (uHi - uLo) * hash(bx, bz, 9503 + i));
                final float sy = Math.max(0.6f, (waterLen + up) / hgt);
                addPlanned(ptX[i], ptZ[i], gy, ty, PlantModels.REED, ptMi[i], root, sy);
            }
        }
    }

    /** the distance (blocks, between the centres of the columns) from the water column (bx, bz) to the nearest column that is not water, 3 blocks round at the most (99 = none): how far from the bank it is */
    private float bankDistance(int bx, int bz, boolean[] wet, int ts, int tb, int minX, int minZ) {
        final int idx = (bz - minZ + tb) * ts + (bx - minX + tb);
        float best = 99.0f;
        for (int dz = -3; dz <= 3; dz++) {
            for (int dx = -3; dx <= 3; dx++) {
                final int d2 = dx * dx + dz * dz;
                if (d2 == 0 || d2 > 10 || d2 >= best * best) {
                    continue;
                }
                if (!wet[idx + dz * ts + dx]) {
                    best = (float) Math.sqrt(d2);
                }
            }
        }
        return best;
    }

    /** the ground block under one or two blocks of still water at (bx, bz) (water surface block = top - 1), or NOT_FOUND: the place a reed can stand in */
    private int reedBed(int bx, int bz, int[] top, boolean[] wet, int ts, int tb, int minX, int minZ, BlockPos.MutableBlockPos mp) {
        final int idx = (bz - minZ + tb) * ts + (bx - minX + tb);
        if (!wet[idx]) {
            return NOT_FOUND;
        }
        final int ty = top[idx];
        mp.set(bx, ty - 1, bz);
        final net.minecraft.world.level.material.FluidState f0 = world.getFluidState(mp);
        if (!f0.isSource() || !f0.is(FluidTags.WATER)) {
            return NOT_FOUND;
        }
        mp.set(bx, ty, bz);
        final BlockState over = world.getBlockState(mp);
        if (!over.getFluidState().isEmpty() || !over.getCollisionShape(world, mp).isEmpty()) {
            return NOT_FOUND;
        }
        mp.set(bx, ty - 2, bz);
        BlockState bed = world.getBlockState(mp);
        final net.minecraft.world.level.material.FluidState f1 = bed.getFluidState();
        if (f1.isEmpty()) {
            return isShoreGround(bed) ? ty - 2 : NOT_FOUND;
        }
        if (!f1.isSource() || !f1.is(FluidTags.WATER)) {
            return NOT_FOUND;
        }
        mp.set(bx, ty - 3, bz);
        bed = world.getBlockState(mp);
        return bed.getFluidState().isEmpty() && isShoreGround(bed) ? ty - 3 : NOT_FOUND;
    }

    /** the planned plants of this column (the ones whose block is in it), drawn after the grass */
    private void emitPlanned() {
        final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        lvlReset();
        for (int i = 0; i < plN; i++) {
            final float x = plX[i];
            final float z = plZ[i];
            final int bx = (int) Math.floor(x);
            final int bz = (int) Math.floor(z);
            mp.set(bx, plGy[i], bz);
            curFrost = frostOf(mp);
            int rgb;
            if (plKind[i] == PlantModels.MUSHROOM) {
                // the mushrooms keep their own colours (the textures hold the colour itself, the vertex colour is white); the mushrooms on the trunks get a slight tint of their own (white to light tan)
                rgb = plMi[i] >= PlantModels.MUSH_PLATE0 && plMi[i] < PlantModels.MUSH_BOXCAP0 ? SHELF_TINT[Math.min(SHELF_TINT.length - 1, (int) (hash(plHs[i], 7, 9620) * SHELF_TINT.length))] : 0xFFFFFF;
            } else if (plKind[i] == PlantModels.REED) {
                // round 67 (the author: 'the reeds in the jungle are tinted far too green, use the normal colour, no colour shift'): the painting of the reed holds its own colour (its tone is made against the
                // grass colour of the PLAINS), so the reed gets the plains colour in every biome and the jungle / swamp / dark green of the biome does not turn it green
                rgb = PackTint.apply(REED_BASE, true);
            } else {
                rgb = PackTint.apply(GrassBlocks.plantColor(world, mp), true);
            }
            lvlNow = false;
            if (plKind[i] != PlantModels.MUSHROOM) {
                plantLevelAt(mp);   // (round 47: mp is the ground block of the plant)
            }
            mp.set(bx, plLy[i], bz);
            light = LightCoordsUtil.getLightCoords(world, mp);
            emitPlant(plKind[i], plMi[i], x, z, plRoot[i], rgb, plSy[i], plHs[i], plYaw[i]);
            lvlNow = false;
        }
    }

    /**
     * One plant of a model of PlantModels, turned by a random yaw, stretched upwards by `sy`. Every piece is a sheet of rows x 3 columns (left edge, rib, right edge) in two halves (the leaf is folded
     * along its rib); its colour is the colour model of the grass (the biome colour, age, warm patches) with the light of the piece (a leaf that faces the light is brighter and warmer, one that turns
     * away darker and cooler); the highlights and the dark-to-light gradient are in the sprite. Level of detail: LOD0 every piece with every row, LOD1 the first 70% of the pieces with 3 rows,
     * LOD2 the first 40% with the foot and the tip only (the pieces are sorted, the largest first).
     */
    private void emitPlant(int kind, int mi, float cx, float cz, float rootY, int rgb, float sy, int hs, float yaw) {
        final PlantModels.Model m = PlantModels.of(kind)[mi];
        PLANT_STAT.incrementAndGet(kind * 6 + 5);
        final boolean smoothTex = !cfg.plantsPixel();
        final int br = (rgb >> 16) & 255;
        final int bg = (rgb >> 8) & 255;
        final int bbl = rgb & 255;
        cx = Math.max(originX - 0.4f, Math.min(originX + 16.4f, cx));
        cz = Math.max(originZ - 0.4f, Math.min(originZ + 16.4f, cz));
        final float yawF = Float.isNaN(yaw) ? hash(hs, 1, 9404) * 6.2831853f : yaw;
        final float cs = (float) Math.cos(yawF);
        final float sn = (float) Math.sin(yawF);
        decorColourState(hs, cx, cz, 0.6f);
        gradOn = false;   // (round 28: the reed is the author's painting now, with its own dark foot and light tip in the sprite, like the others)
        gradSoft = false;
        final float shade = packMode ? TuftData.SMAX : 1.0f;
        // every plant its own green, a little: lighter or darker, warmer or cooler than its neighbour
        final boolean isReed = kind == PlantModels.REED;
        final boolean carpet = kind == PlantModels.PURSLANE || kind == PlantModels.GINGER;
        final float vJ = isReed ? 0.95f + 0.10f * hash(hs, 202, 9411) : 0.95f + 0.10f * hash(hs, 202, 9411);   // (a reed bed: the clumps differ a lot, or the bed is one flat colour)
        final float vh = hash(hs, 203, 9412) - 0.5f;
        final float tr = 1.0f + 0.05f * vh;
        final float tbl = 1.0f - 0.06f * vh;
        curRank = 10 + Math.min(5, (int) (hash(hs, 4, 9408) * 6.0f));
        final int n = m.pieces.length;
        final int keep = tier == TIER_NEAR ? n : (tier == TIER_LITE ? Math.max(1, (n * 7 + 5) / 10) : Math.max(1, (n * 4 + 5) / 10));
        final float wk = PLANT_WIND[kind] * sy;
        final float sxz = kind == PlantModels.MUSHROOM ? sy : 1.0f;   // (round 54: a mushroom is made smaller as a whole, not only lower)
        for (int pi = 0; pi < keep; pi++) {
            final PlantModels.Piece p = m.pieces[pi];
            // the rows of this level of detail
            int ns = 0;
            if (tier == TIER_NEAR || p.rows <= 3) {
                for (int r = 0; r < p.rows; r++) {
                    plantRowSel[ns++] = r;
                }
            } else if (tier == TIER_LITE) {
                plantRowSel[ns++] = 0;
                if (p.rows >= 5) {
                    plantRowSel[ns++] = p.rows / 2;
                }
                plantRowSel[ns++] = p.rows - 1;
            } else {
                plantRowSel[ns++] = 0;
                plantRowSel[ns++] = p.rows - 1;
            }
            // the light on the piece (its normal turned with the plant: the light comes from the upper left and the front, like the fern's)
            final float wx = p.nx * cs - p.nz * sn;
            final float wz = p.nx * sn + p.nz * cs;
            final float lam = Math.max(0.0f, Math.min(1.0f, wx * -0.50f + p.ny * 0.78f + wz * 0.38f));
            final float warm = smooth((lam - 0.40f) / 0.45f);
            // every piece its own brightness and a little warmer or cooler; the reed stalks much more so (0.80 .. 1.20, and a warm / cool drift of -6 .. +6 %), the others a little
            // (round 10) the carpet plants (purslane, ginger): their cards lie nearly flat, all the same light, and the cards that overlap ran together into one flat smear. Now every card has its own
            // brightness (0.82 .. 1.14), the ones lower down lie in the shade of the ones above (x0.78 at the ground, full from 0.16 up), and every card is darker at its foot than at its tip
            float ym = 0.0f;
            for (int r = 0; r < p.rows; r++) {
                ym += p.pos[r * 9 + 4];
            }
            ym /= p.rows;
            final float ao = kind == PlantModels.GINGER ? 0.92f + 0.08f * Math.max(0.0f, Math.min(1.0f, ym / 0.10f))   // (round 15: the ginger leaves float 0.08 - 0.24 over the ground, nearly no shade under them)
                    : (carpet ? 0.78f + 0.22f * Math.max(0.0f, Math.min(1.0f, ym / 0.16f)) : 1.0f);
            final float pj = (isReed ? 0.93f + 0.14f * hash(hs, 200 + pi, 9401) : (carpet ? 0.82f + 0.32f * hash(hs, 200 + pi, 9401) : 0.95f + 0.10f * hash(hs, 200 + pi, 9401))) * ao;
            final float hp = (isReed ? 0.35f : (carpet ? 0.6f : 0.0f)) * (hash(hs, 230 + pi, 9421) - 0.5f);
            final float lite = (0.88f + 0.18f * lam) * pj * vJ * PLANT_TONE[kind];
            final float fR = lite * (0.98f + 0.04f * warm) * tr * (1.0f + 0.12f * hp);
            final float fG = lite * (0.99f + 0.02f * warm);
            final float fB = lite * (1.03f - 0.08f * warm) * tbl * (1.0f - 0.20f * hp);
            for (int i = 0; i < ns; i++) {
                final float rf = Math.max(0.0f, Math.min(1.0f, p.f[plantRowSel[i]]));
                packCol(br, bg, bbl, 0.5f, rf, shade);
                final float rowK = kind == PlantModels.GINGER ? 0.94f + 0.06f * rf : (carpet ? 0.80f + 0.20f * rf : 1.0f);   // (round 15: a flat ginger leaf is nearly one colour from end to end)
                plantRowCol[i] = (clamp255(packR * fR * rowK) << 16) | (clamp255(packG * fG * rowK) << 8) | clamp255(packB * fB * rowK);
            }
            final int rl = PlantAtlas.region(p.sprite, smoothTex, false);
            final int rr = PlantAtlas.region(p.sprite, smoothTex, true);
            final float seed = yawSeed((float) Math.atan2(p.acrossX * sn + p.acrossZ * cs, p.acrossX * cs - p.acrossZ * sn));
            final float hW = Math.max(0.06f, Math.min(3.9f, p.h * wk));
            for (int bnd = 0; bnd + 1 < ns; bnd++) {
                for (int half = 0; half < 2; half++) {
                    final int region = half == 0 ? rl : rr;
                    final int c0 = half == 0 ? 0 : 1;
                    final int c1 = half == 0 ? 1 : 2;
                    for (int q = 0; q < 4; q++) {
                        final int sel = (q < 2) ? bnd : bnd + 1;
                        final int row = plantRowSel[sel];
                        final int col = (q == 0 || q == 3) ? c0 : c1;
                        final int o = row * 9 + col * 3;
                        final float mx = p.pos[o];
                        final float my = p.pos[o + 1];
                        final float mz = p.pos[o + 2];
                        final int c = plantRowCol[sel];
                        vert(cx + (mx * cs - mz * sn) * sxz, rootY + my * sy, cz + (mx * sn + mz * cs) * sxz, (c >> 16) & 255, (c >> 8) & 255, c & 255,
                                TuftData.code(region, (q == 0 || q == 3) ? 0 : 1, p.f[row]), hW, seed, cx, cz);
                    }
                }
            }
        }
        minYSeen = Math.min(minYSeen, (int) Math.floor(rootY));
        maxYSeen = Math.max(maxYSeen, (int) Math.ceil(rootY + m.height * sy) + 1);
    }

    /** the colours of the flowers (RGB 0..255): mostly white and cream, a few pale yellow, pink, lilac and light blue */
    /** the small flowers of the clover: mostly white (the white clover), then cream, pale yellow, pink and a little lilac */
    private static final int[] DEBUG_FLOWER = {255, 230, 0};
    private static final int[][] TINY_COL = {
            {246, 245, 238}, {246, 245, 238}, {246, 245, 238}, {246, 245, 238}, {244, 236, 204}, {246, 228, 150}, {238, 184, 204}, {238, 184, 204}, {196, 176, 232}};

    /** a small flower lying in the clover / moss, of the given colour */
    private void addTinyFlower(float cx, float cz, float rootY, int br, int bg, int bbl, int hs, int[] fc) {
        emitFlower(cx, cz, rootY, br, bg, bbl, hs, 0.40f + 0.18f * hash(hs, 2, 9602), fc, 0.0f);
    }

    /**
     * The flower itself. sz = the scale of the sprite (its height is about 0.62 x sz blocks; the head grows a little slower than the stem above 1, so a tall stalk is long and not huge-headed),
     * fc = the colour of the head, sink = the share (0..1) of the stem that is sunk in the ground: 0 a flower on its stem, about 0.7 .. 0.85 a flower stuck on the soil (the head just over it).
     */
    private void emitFlower(float cx, float cz, float rootY0, int br, int bg, int bbl, int hs, float sz, int[] fc, float sink) {
        final boolean smoothTex = !cfg.plantsPixel();
        final float[] fw = smoothTex ? DecorData.FLOWER_S_W : DecorData.FLOWER_P_W;
        final float[] fh = smoothTex ? DecorData.FLOWER_S_H : DecorData.FLOWER_P_H;
        final float[] fst = smoothTex ? DecorData.FLOWER_S_STEM : DecorData.FLOWER_P_STEM;
        final int v = Math.min(fw.length - 1, (int) (hash(hs, 1, 9601) * fw.length));
        final float w = fw[v] * (sz <= 1.0f ? sz : 1.0f + (sz - 1.0f) * 0.45f);
        final float hgt = fh[v] * sz;
        final float stem = fst[v];
        final float rootY = rootY0 - sink * stem * hgt;
        if (debugDecor) {
            fc = DEBUG_FLOWER;
        }
        cx = Math.max(originX - 0.4f, Math.min(originX + 16.4f, cx));
        cz = Math.max(originZ - 0.4f, Math.min(originZ + 16.4f, cz));
        decorColourState(hs, cx, cz, 0.5f);
        final float shade = packMode ? TuftData.SMAX : 1.0f;
        final float lum = (packMode ? PACK_BRIGHTNESS : BRIGHTNESS) * cfg.brightness * shade * (0.94f + 0.12f * hash(hs, 4, 9604));
        final int hr = clamp255(fc[0] * lum);
        final int hg = clamp255(fc[1] * lum);
        final int hb = clamp255(fc[2] * lum);
        final int region = (smoothTex ? DecorData.FLOWER_S : DecorData.FLOWER_P) + v;
        curRank = 10 + Math.min(5, (int) (hash(hs, 5, 9605) * 6.0f));
        // bands: [0 .. stem/2], [stem/2 .. stem], [stem .. 1] near; [0 .. stem], [stem .. 1] further out
        final float[] fb = tier == TIER_NEAR ? new float[]{0.0f, stem * 0.5f, stem, 1.0f} : new float[]{0.0f, stem, 1.0f};
        final int sheets = tier == TIER_NEAR ? 2 : 1;
        final float yaw0 = hash(hs, 6, 9606) * 3.14159265f;
        planeSeedF = hash(hs, 7, 9607);
        for (int k = 0; k < sheets; k++) {
            float yaw = yaw0 + k * 1.5707963f;
            float ax = (float) Math.cos(yaw);
            float az = (float) Math.sin(yaw);
            float xl = -0.5f * w;
            float xr = 0.5f * w;
            float sd = yawSeed(yaw);
            for (int b = 0; b + 1 < fb.length; b++) {
                float fa = fb[b];
                float fbb = fb[b + 1];
                boolean head = b == fb.length - 2;
                float ya = rootY + fa * hgt;
                float yb = rootY + fbb * hgt;
                // the stem is a thin line in the middle of a wide sprite: its band is as wide as the head (the texture is transparent beside the line)
                for (int q = 0; q < 4; q++) {
                    boolean right = q == 1 || q == 2;
                    boolean upper = q >= 2;
                    float ff = upper ? fbb : fa;
                    float xx = right ? xr : xl;
                    int cr;
                    int cg;
                    int cb;
                    if (head) {
                        cr = hr;
                        cg = hg;
                        cb = hb;
                    } else {
                        packCol(br, bg, bbl, right ? 1.0f : 0.0f, ff, shade);
                        cr = packR;
                        cg = packG;
                        cb = packB;
                    }
                    vert(cx + ax * xx, upper ? yb : ya, cz + az * xx, cr, cg, cb, TuftData.code(region, right ? 1 : 0, ff), hgt, sd, cx, cz);
                }
            }
        }
        minYSeen = Math.min(minYSeen, (int) Math.floor(rootY));
        maxYSeen = Math.max(maxYSeen, (int) Math.ceil(rootY + hgt) + 1);
    }

    // ---- clover patches (round 4, after the author's reference render): a clover patch is a ROUND mat about a block across (0.5 .. 1.4 blocks, a little oval), made of many small
    // plants of three leaves; very dense and overlapping in the middle (the leaves there stand up like a low dome), thinning out to single plants at the rim, with a clear gap between
    // the patches. The patches sit in colonies (a slow noise of about 8 blocks): in a colony there are several patches, outside none. One candidate patch per cell of 3 x 3 blocks, placed
    // from the cell alone, so every block that the patch touches builds the same patch and keeps only the plants that stand inside it (no seams, nothing depends on the level of detail).
    private static final int CP_CELL = 3;
    /** round 11 ("more clover"): colony threshold of the noise (0.44 before), how many patches a non-lawn place gets compared with a lawn (0.55 before), patches per cell inside a colony (1.6 before), plants per block squared (27 before) */
    private static final float CP_COLONY_AT = 0.28f;
    private static final float CP_BASE = 0.72f;
    private static final float CP_PRESENCE = 3.0f;
    private static final float CP_PLANTS = 40.0f;
    /** 1.1.0: about three of four cells that have no patch in the wild field have one around what was built (it only shows where the block is near a build: cloverCoverAt, addCloverPatches) */
    private static final float CP_BUILT_PRESENCE = 0.75f;
    /** round 15: under trees (forest = 1) this share of the cells has a clover patch whatever the colonies say; in medium and tall grass this share of the plants of a patch stands (sprinkled between the tufts) */
    /** round 52: how much of a clover colony is taken away where a flower field is (1 = no clover at all in the heart of a flower field): the two kinds of field alternate */
    private static final float CP_FLOWER_CUT = 0.90f;
    private static final float CP_FOREST = 0.85f;
    private static final float CP_WILD = 0.38f;
    private float cpX, cpZ, cpRX, cpRZ;
    private boolean cpBuiltOnly, cpForestOnly;
    private int cpSeed;

    /** the candidate patch of the cell (ix, iz): fills cpX, cpZ, cpRX, cpRZ, cpSeed; false if the cell has none. `near`: only the position is computed first (cheap), the rest only if the patch reaches the block */
    private boolean cloverPatchOf(int ix, int iz, int bx, int bz, float forest) {
        int ps = ix * 73856093 ^ iz * 19349663 ^ 0x6D2B79F5;
        float cx = ix * CP_CELL + 0.35f + (CP_CELL - 0.7f) * hash(ps, 0, 8502);
        float cz = iz * CP_CELL + 0.35f + (CP_CELL - 0.7f) * hash(ps, 1, 8503);
        float r = 1.00f + 1.15f * hash(ps, 2, 8504) * hash(ps, 3, 8505) + 0.35f * hash(ps, 4, 8506);   // radius 1.0 .. 2.5 (most 1.1 .. 1.7; round 15: 0.75 .. 2.25 before), the patches are wide
        float oval = 0.80f + 0.40f * hash(ps, 5, 8507);
        float rx = r * oval;
        float rz = r / oval;
        float reach = Math.max(rx, rz) + 0.25f;       // (at most 3.25: a patch never reaches past the cells next to its own, 3.35 is the limit)
        if (cx < bx - reach || cx > bx + 1 + reach || cz < bz - reach || cz > bz + 1 + reach) {
            return false;
        }
        // does the cell have a patch at all: inside a colony, and more on the lawn patches than elsewhere
        float cv0 = 0.70f * vnoise(cx * 0.11f, cz * 0.11f, 517) + 0.30f * vnoise(cx * 0.27f - 4.1f, cz * 0.27f + 8.7f, 523);
        float colony = smooth((cv0 - CP_COLONY_AT) / 0.18f);   // wider colonies than in round 4 (threshold 0.50 -> 0.44 in round 8 -> CP_COLONY_AT in round 11)
        colony *= 1.0f - CP_FLOWER_CUT * flowerPatch((int) Math.floor(cx), (int) Math.floor(cz));
        float lawnC = lawnPatch((int) Math.floor(cx), (int) Math.floor(cz));
        cpBuiltOnly = false;
        cpForestOnly = false;
        final float rc = hash(ps, 6, 8508);
        if (rc >= colony * (CP_BASE + (1.0f - CP_BASE) * lawnC) * CP_PRESENCE * (1.0f + 0.60f * curCool)) {   // (round 73: up to 1.6 times as many patches in the cool biomes)       // and more patches in them (round 11: about twice as many as in round 10)
            if (rc < CP_FOREST * forest) {
                cpForestOnly = true;   // round 15: a patch of the forest floor (only the blocks under the canopy keep its plants, see suit in addCloverPatches)
            } else {
                if (hash(ps, 7, 8509) >= CP_BUILT_PRESENCE) {
                    return false;
                }
                cpBuiltOnly = true;   // a patch of the land around a build: the number of the cell alone decides, so every block that it touches builds the same patch
            }
        }
        cpX = cx;
        cpZ = cz;
        cpRX = rx;
        cpRZ = rz;
        cpSeed = ps;
        return true;
    }

    /**
     * 0..1: how much of the block (x, z) lies under a clover patch that grows on a lawn (the lawn patch decides: short grass is where clover lives). Round 8: the clover is meant to take the
     * place of the short grass, so the carpet, the cut blades and the short tufts of the block thin out by this number (the leaves then lie on the ground and show, and do not blend into a
     * cover of the same green). 1 in the heart of a patch, 0 outside; at the far levels, where the clover keeps fewer plants, less of the short grass is taken away.
     */
    private float cloverCoverAt(int x, int z, float open) {
        final float lw = lawnPatch(x, z) * curEdge;
        final float forest = smooth((0.60f - open) / 0.40f);
        final float suitL = (lw < 0.04f || curFrost > 0.35f) ? 0.0f : smooth((lw - 0.10f) / 0.45f);
        final float suitF = curFrost > 0.35f ? 0.0f : 0.90f * forest * curEdge;   // round 15: under trees the clover is the cover of the floor
        final float suitB = curFrost > 0.35f ? 0.0f : curBuilt * curEdge;   // 1.1.0: around what was built the clover is mixed into the short grass
        if (suitL < 0.03f && suitB < 0.03f && suitF < 0.03f) {
            return 0.0f;
        }
        final int cix = Math.floorDiv(x, CP_CELL);
        final int ciz = Math.floorDiv(z, CP_CELL);
        float cover = 0.0f;
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                if (!cloverPatchOf(cix + jx, ciz + jz, x, z, forest)) {
                    continue;
                }
                final float ex = (x + 0.5f - cpX) / cpRX;
                final float ez = (z + 0.5f - cpZ) / cpRZ;
                final float dd = (float) Math.sqrt(ex * ex + ez * ez);              // 0 in the middle, 1 at the rim (at the centre of the block)
                final float suit = cpBuiltOnly ? suitB : (cpForestOnly ? Math.max(suitF, suitB) : Math.max(Math.max(suitL, suitF), suitB));
                cover = Math.max(cover, smooth((1.25f - dd) / 0.90f) * suit);
            }
        }
        final float lodK = tier == TIER_NEAR ? 1.0f : (tier == TIER_LITE ? 0.80f : 0.60f);
        return cover * lodK;
    }

    /**
     * The clover plants of the patches that touch the block (x, y, z): the plant is built here if it stands inside this block. Where this block is not a place for clover (tall grass, not
     * short or open) a share of the plants is left out, so a patch fades out over ground that does not suit it. Dirt and podzol suit it. LOD: near all plants, LOD1 6 of 10, LOD2 about a third
     * (a plant stays or goes by its own number, the same at every level; they are ranks 10..15 and shrink away before LOD3).
     */
    private void addCloverPatches(int x, int y, int z, int br, int bg, int bbl, boolean dirt, float open, float shortAny, float dens, boolean smoothTex) {
        // round 15: clover lives in the short grass and on dirt, UNDER THE TREES (the forest floor: the more the denser the canopy) and, a share of it, sprinkled between the tufts of the medium and the tall grass
        final float forest = smooth((0.60f - open) / 0.40f);
        final float habN = Math.max(Math.max(dirt ? 0.90f : smooth((shortAny - 0.02f) / 0.30f), CP_WILD), 0.95f * forest);
        final float suitN = habN * curEdge;
        final float suitFo = 0.95f * forest * curEdge;
        final float suitB = curFrost > 0.35f ? 0.0f : curBuilt * smooth(open / 0.15f) * curEdge;   // 1.1.0: around what was built clover patches stand in the short grass (and fade out with curBuilt)
        if (suitN < 0.03f && suitB < 0.03f && suitFo < 0.03f) {
            return;
        }
        final float keepLod = tier == TIER_NEAR ? 1.0f : (tier == TIER_LITE ? 0.50f : 0.28f);
        final float aspect = smoothTex ? (float) DecorData.CLOVER_SW / DecorData.CLOVER_SH : (float) DecorData.CLOVER_PW / DecorData.CLOVER_PH;
        final int cix = Math.floorDiv(x, CP_CELL);
        final int ciz = Math.floorDiv(z, CP_CELL);
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                if (!cloverPatchOf(cix + jx, ciz + jz, x, z, forest)) {
                    continue;
                }
                final float pcx = cpX, pcz = cpZ, rx = cpRX, rz = cpRZ;
                final int ps = cpSeed;
                final float suit = cpBuiltOnly ? suitB : (cpForestOnly ? Math.max(suitFo, suitB) : Math.max(suitN, suitB));
                // 1.1.0: small flowers lying in the clover around a build: seven of ten patches have them (6 .. 20% of the plants), only where the block is near a build
                final float fl = hash(ps, 9, 8540);
                final float fshare = (fl < 0.60f ? 0.0f : 0.03f + 0.07f * (fl - 0.60f) / 0.40f) * curBuilt;   // round 15c: 4 of 10 patches (was 7), 3 .. 10% of the plants (was 6 .. 20%), all of one colour
                final int[] pcol = TINY_COL[Math.min(TINY_COL.length - 1, (int) (hash(ps, 16, 8541) * TINY_COL.length))];
                final int np = Math.max(6, Math.min(200, Math.round(CP_PLANTS * rx * rz * Math.max(0.5f, dens) * (1.0f + 0.45f * forest))));   // (round 15: more plants under trees; the plants are placed by their own number, so a block with more of them only adds)       // thicker: about 34 plants a block squared (dense in the middle, see the radius law below)
                for (int i = 0; i < np; i++) {
                    // radial position: dense in the middle (r = R * u^0.75), turned at random
                    float rr = (float) Math.pow(hash(ps, i, 8510), 0.75);
                    float ang = hash(ps, i, 8511) * 6.2831853f;
                    float px = pcx + (float) Math.cos(ang) * rr * rx;
                    float pz = pcz + (float) Math.sin(ang) * rr * rz;
                    if (px < x || px >= x + 1 || pz < z || pz >= z + 1) {
                        continue;               // it belongs to the block it stands in
                    }
                    if (hash(ps, i, 8512) >= suit * decorThick || hash(ps, i, 8513) >= keepLod) {
                        continue;
                    }
                    final float d = 1.0f - rr * rr;                                  // 1 in the middle, 0 at the rim
                    // round 7: every clover stands ON the ground (just over the carpet of the lawn, which lies at 0.045): the roots are not lifted any more (they hung in the air in the middle of
                    // a patch). The thickness of the patch comes from how high the leaves lie (their pitch: flat at the rim, raised in the middle), a leaf never rises more than about 0.15
                    final float rootC = decorFlip ? y - 0.062f : y + curTop + 0.062f;
                    final int nFull = hash(ps, i, 8514) < 0.80f ? 3 : 4;
                    final int nDraw = tier == TIER_NEAR ? nFull : 3;
                    final float L0 = lerp(0.15f, 0.24f, hash(ps, i, 8515)) * (0.80f + 0.20f * d);
                    final float yaw0 = hash(ps, i, 8516) * 6.2831853f;
                    curRank = 10 + Math.min(5, (int) (hash(ps, i, 8517) * 6.0f));
                    for (int k = 0; k < nDraw; k++) {
                        int hk = i * 8 + k;
                        float yaw = yaw0 + k * (6.2831853f / nFull) + (hash(ps, hk, 8518) - 0.5f) * 0.5f;
                        // the leaves at the rim lie flat on the ground (about 10 .. 20 degrees), in the middle some of them are raised (up to about 40): low and high leaves in layers
                        float pitch = Math.max(0.17f, Math.min(0.78f, 0.24f + 0.58f * d * (0.40f + 0.60f * hash(ps, hk, 8519)) + 0.16f * (hash(ps, hk, 8520) - 0.5f)));   // (round 73: a little more bulge: 0.14 / 0.70 / 0.20 / 0.50 -> 0.17 / 0.78 / 0.24 / 0.58, about 15 - 20 % more height of the leaves)
                        float Lk = L0 * (0.85f + 0.30f * hash(ps, hk, 8521));
                        float nx = (float) Math.cos(yaw);
                        float nz = (float) Math.sin(yaw);
                        float reach = Lk * (float) Math.cos(pitch);
                        float rise = Lk * (float) Math.sin(pitch);
                        if (decorFlip) {
                            rise = -rise;   // (a ceiling: the leaves reach down)
                        }
                        int v = Math.min(DecorData.CLOVERS - 1, (int) (hash(ps, hk, 8522) * DecorData.CLOVERS));
                        int region = (smoothTex ? DecorData.CLOVER_S : DecorData.CLOVER_P) + v;
                        float cx = px + nx * 0.01f;
                        float cz = pz + nz * 0.01f;
                        decorColourState(ps * 31 + hk, cx, cz, 1.1f);
                        // round 11b: the clover has EXACTLY the colour of the grass (the author: "the same palette as the grass, and it follows the colour of the grass"): the grass colour model
                        // (biome colour, the pack's gradient, age, warm patches; decorColourState above) x the grey of the sprite, a leaf a touch lighter or darker, the heart of a patch a touch lighter.
                        // (round 8 made it warmer than the grass: x1.05 / 1.02 / 0.86; that is gone, and so is the own-colour path of the first round 11)
                        float lite = (0.97f + 0.08f * hash(ps, hk, 8523)) * (0.98f + 0.04f * d);
                        if (debugDecor) {
                            decorLeaf(region, Math.min(255, (int) (30 * lite)), Math.min(255, (int) (110 * lite)), Math.min(255, (int) (255 * lite)),
                                    cx, cz, -nz, nx, nx, nz, reach, Lk * aspect * 1.05f, rootC, rise, 0.5f * Lk, yawSeed(yaw + 1.5707963f));
                            continue;
                        }
                        decorLeaf(region, Math.min(255, (int) (br * lite)), Math.min(255, (int) (bg * lite)), Math.min(255, (int) (bbl * lite)),
                                cx, cz, -nz, nx, nx, nz, reach, Lk * aspect * 1.05f, rootC, rise, 0.5f * Lk, yawSeed(yaw + 1.5707963f));
                    }
                    if (!decorFlip && fshare > 0.0f && tier <= TIER_LITE && hash(ps, i, 8531) < fshare) {
                        addTinyFlower(px, pz, y + curTop + 0.03f, br, bg, bbl, ps * 29 + i * 7 + 3, pcol);
                    }
                }
            }
        }
    }

    // ============================================================ grass bushes (1.1.0 round 15)
    // A bush is a LOW MOUND of flat oval leaves (the author's leaves5 masks): thick and a little higher in the middle, thin and flat at the rim, a few stray leaves lying round it, a free outline
    // (lobes) and a long axis that points anywhere. Round 15g: bushes grow EVERYWHERE (under the trees and in the open), in every size (small, medium, large), about as many as the clover patches,
    // and two bushes never lie on one another (they may touch). One candidate per cell of 3 x 3 blocks, placed from the cell alone (as the clover patches); a candidate lives unless a stronger one
    // (a higher priority) that lives itself overlaps it. The answer depends on the cells alone, so every block that a bush touches builds the same bush and keeps the plants that stand inside it.
    private static final int BP_CELL = 3;
    /** a bush centre keeps this far from the border of its cell (so the reach of a bush stays below BP_CELL + BP_MARGIN + 0.5: a block looks at the 3 x 3 cells round it only) */
    private static final float BP_MARGIN = 0.6f;
    /**
     * round 19: THE BUSHES HAVE THEIR OWN PLACES (they were everywhere and fought the medium and the tall grass for the same ground, and the tufts that gave way left basins). A cell has a candidate (1) in a
     * BUSH FIELD of its own, as the clover has its lawn patches: the colony noise of the bushes above BP_FIELD_AT (soft edge BP_FIELD_W), about a fifth of the ground; there the cell has a candidate with the
     * chance BP_OWN_PRES, (2) in the FLOWER FIELDS (flowerPatch) with the chance BP_FLOWER_PRES x the flower patch, (3) UNDER THE TREES: BP_FOREST_CELLS of all the other cells have a candidate that
     * only draws where the canopy is (as the forest patches of the clover; it never keeps a field bush from living, see prio). And the grass in the bush fields and the flower fields is LOWER
     * (FIELD_LOW_BUSH, FIELD_LOW_FLOWER in classAt: the moss and the short grass grow there), so a bush and a tall tuft hardly ever meet.
     */
    private static final float BP_FIELD_AT = 0.64f, BP_FIELD_W = 0.14f;   // (round 20: 0.58 -> 0.62, the bush fields are about 14% of the ground, was 20%; round 53: 0.64, about 11%)
        // round 53 (the author: 'the leaf bushes are a bit too many'): the own fields 1.0 -> 0.75, the flower fields 0.75 -> 0.25 (a flower field is for flowers; round 52 made the flower fields wider, and the bushes followed them), under the trees 0.70 -> 0.45
    private static final float BP_OWN_PRES = 0.75f, BP_FLOWER_PRES = 0.25f;
    private static final float BP_FOREST_CELLS = 0.45f;
    /** how much lower the class of the grass is in the middle of a bush field / of a flower field (the class x (1 - this x the field)) */
    private static final float FIELD_LOW_BUSH = 0.80f, FIELD_LOW_FLOWER = 0.15f;   // (round 20: the bush fields 0.65 -> 0.80 (a bush field is all low grass), the flower fields 0.50 -> 0.15: the moss and the short grass had grown to a third of all the tufts)
    /**
     * round 19b: A BUSH ONLY WHERE THE GRASS IS LOW (the bushes still came up in the medium and tall grass: the fields of round 19 only made the grass lower in their middle, and at their edges, in the flower
     * fields and under the trees the tall grass stood round the bush). The class of the grass (classBase, the field lowering included) at the CENTRE of the bush must be below BP_CLASS_FIELD (0.20 since round 20: the moss and the
     * short grass; the medium grass of the open field begins at about 0.18) for a bush of a field and below BP_CLASS_FOREST (0.45: under the canopy the grass is lower by itself) for a bush of the forest floor, or the cell has no
     * bush; and in every block a bush draws and clears only as far as the class of that block is below the same limits (over 0.12 of class), so no leaf of a bush comes up in the big grass.
     */
    private static final float BP_CLASS_FIELD = 0.20f, BP_CLASS_FOREST = 0.45f;   // (round 20: 0.30 -> 0.20: the table of the open field below is taller now, its medium grass begins at about 0.18)
    private boolean bpForestOnly;
    /** the share of the bushes whose centre lies in a clover patch that stays (the rest is dropped: a little alternation with the clover, not a wall) */
    private static final float BP_CLOVER_KEEP = 0.65f;
    /** sizes: the share of small and of medium bushes (the rest is large); the long half axis in blocks: small 0.65 .. 1.05, medium 1.05 .. 1.65, large 1.65 .. 2.5 */
    private static final float BP_SMALL = 0.35f;
    private static final float BP_MEDIUM = 0.40f;
    /** two bushes keep a distance of at least BP_GAP x (the radius of one + the radius of the other, both measured on the line between the centres): 1.08 = they touch, they do not overlap */
    private static final float BP_GAP = 1.08f;
    private static final float BP_PLANTS = 120.0f;
    /** how far the outline of a bush may swing out from its mean radius (lobes: every bush its own shape) */
    private static final float BP_LOBE = 0.22f;
    /** the longest semi-axis of a bush (blocks) */
    private static final float BP_AMAX = 2.5f;
    /** how far the stray leaves round the rim lie (in radii) */
    private static final float BP_STRAY_R = 1.15f;
    /** the share of the bushes that carry flowers, and how many of the rosettes of such a bush have one */
    private static final float BP_FLOWERED = 0.35f;
    private static final float BP_FLOWER_RATE = 0.05f;
    /** the low species (SP_COL indices) that grow on a bush: daisy, buttercup, pink, lilac, blue, low pink-white */
    private static final int[] BP_FL_SPECIES = {0, 1, 2, 3, 4, 8};
    private float bpX, bpZ, bpRX, bpRZ;
    private int bpSeed;

    /** the candidate bush of a cell, with the answer "does it live" once it has been worked out (kept for the whole column: the same cells are asked again and again) */
    private static final class BushP {
        float cx, cz, rx, rz, prio, cth, sth;
        int ps, ix, iz;
        byte fin;          // 0 = not decided yet, 1 = lives, 2 = a stronger bush covers its place
        boolean forestOnly; // round 19: a candidate of the forest floor (draws only where the canopy is)
        boolean none = true;
    }

    private java.util.HashMap<Long, BushP> bpCache;

    /** the candidate bush of the cell (ix, iz) by the cell alone: its place, size and shape (none = true if the cell has no candidate) */
    private BushP bushRawOf(int ix, int iz) {
        if (bpCache == null) {
            bpCache = new java.util.HashMap<>();
        }
        final long key = ((long) ix << 32) ^ (iz & 0xffffffffL);
        BushP p = bpCache.get(key);
        if (p != null) {
            return p;
        }
        p = new BushP();
        bpCache.put(key, p);
        p.ix = ix;
        p.iz = iz;
        final int ps = ix * 668265263 ^ iz * 374761393 ^ 0x2545F491;
        final float cx = ix * BP_CELL + BP_MARGIN + (BP_CELL - 2.0f * BP_MARGIN) * hash(ps, 0, 8601);
        final float cz = iz * BP_CELL + BP_MARGIN + (BP_CELL - 2.0f * BP_MARGIN) * hash(ps, 1, 8602);
        // the colony noise (about 12 blocks): more candidates in the heart of a colony, and the bushes there grow a little bigger
        final float bn = 0.65f * vnoise(cx * 0.085f + 31.7f, cz * 0.085f - 12.3f, 811) + 0.35f * vnoise(cx * 0.21f - 7.7f, cz * 0.21f + 19.1f, 817);
        final float core = smooth((bn - 0.46f) / 0.20f);
        // round 19: the own field, the flower field, or the forest floor (see BP_FIELD_AT)
        final float own = smooth((bn - BP_FIELD_AT) / BP_FIELD_W);
        final float fl = flowerPatch((int) Math.floor(cx), (int) Math.floor(cz));
        final float pres = Math.max(own * BP_OWN_PRES, fl * BP_FLOWER_PRES);
        boolean fOnly = false;
        if (hash(ps, 6, 8607) >= pres) {
            if (hash(ps, 9, 8660) >= BP_FOREST_CELLS) {
                return p;
            }
            fOnly = true;
        }
        if (classBase((int) Math.floor(cx), (int) Math.floor(cz)) >= (fOnly ? BP_CLASS_FOREST : BP_CLASS_FIELD)) {
            return p;   // round 19b: the grass of its place is not low: no bush
        }
        // the size class, then a size inside the class: small, medium and large bushes side by side
        final float u = hash(ps, 2, 8603);
        final float h = hash(ps, 3, 8604);
        final float rx0 = u < BP_SMALL ? 0.65f + 0.40f * h : (u < BP_SMALL + BP_MEDIUM ? 1.05f + 0.60f * h : 1.65f + 0.85f * h);
        final float rx = Math.min(rx0 * (0.93f + 0.14f * core), BP_AMAX);
        // a FREE shape: not a circle. The mound is round to long (aspect 1 .. 1.9), turned in any direction (addBushPatches), with lobes on the outline. rx = the long half axis, rz = the short one
        final float asp = 1.0f + 0.9f * (float) Math.pow(hash(ps, 5, 8606), 1.4);
        final float rz = rx / asp;
        // alternate a little with the clover: a bush whose centre lies in the middle of a clover patch of the field stays only with the chance BP_CLOVER_KEEP (the patches of the land round a
        // build are not looked at: they exist only there)
        final int fx = (int) Math.floor(cx);
        final int fz = (int) Math.floor(cz);
        final int cix = Math.floorDiv(fx, CP_CELL);
        final int ciz = Math.floorDiv(fz, CP_CELL);
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                if (cloverPatchOf(cix + jx, ciz + jz, fx, fz, 0.0f) && !cpBuiltOnly) {
                    final float ex = (cx - cpX) / cpRX;
                    final float ez = (cz - cpZ) / cpRZ;
                    if (ex * ex + ez * ez < 0.80f && hash(ps, 8, 8609) >= BP_CLOVER_KEEP) {
                        return p;
                    }
                }
            }
        }
        final float rot = 3.14159265f * hash(ps, 47, 8647);
        p.cx = cx;
        p.cz = cz;
        p.rx = rx;
        p.rz = rz;
        p.cth = (float) Math.cos(rot);
        p.sth = (float) Math.sin(rot);
        p.prio = 0.5f * hash(ps, 55, 8655) + (fOnly ? 0.0f : 0.5f);   // (round 19: a field bush is always stronger than a forest one: a candidate that draws nothing outside the wood never kills a bush that draws)
        p.forestOnly = fOnly;
        p.ps = ps;
        p.none = false;
        return p;
    }

    /** the radius of the oval of the bush p in the direction (dx, dz) (the long half axis lies along its own turn) */
    private static float bushRadiusToward(BushP p, float dx, float dz) {
        final float lx = dx * p.cth + dz * p.sth;
        final float lz = -dx * p.sth + dz * p.cth;
        final float len = (float) Math.sqrt(lx * lx + lz * lz);
        final float q = (lx / p.rx) * (lx / p.rx) + (lz / p.rz) * (lz / p.rz);
        return q < 1.0e-9f ? p.rx : len / (float) Math.sqrt(q);
    }

    /** the stronger one of two candidates (the priority; the cell numbers decide a tie, so that the answer is the same in every block) */
    private static boolean bushStronger(BushP q, BushP p) {
        return q.prio > p.prio || (q.prio == p.prio && (q.ix > p.ix || (q.ix == p.ix && q.iz > p.iz)));
    }

    /** does the candidate live: no stronger candidate that lives itself lies so near that the two would overlap (the candidates of the cells two steps away can reach it, no farther) */
    private boolean bushLives(BushP p) {
        if (p.fin != 0) {
            return p.fin == 1;
        }
        boolean lives = true;
        scan:
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                final BushP q = bushRawOf(p.ix + dx, p.iz + dz);
                if (q.none || !bushStronger(q, p)) {
                    continue;
                }
                final float ddx = q.cx - p.cx;
                final float ddz = q.cz - p.cz;
                final float lim = BP_GAP * (bushRadiusToward(p, ddx, ddz) + bushRadiusToward(q, -ddx, -ddz));
                if (ddx * ddx + ddz * ddz < lim * lim && bushLives(q)) {
                    lives = false;
                    break scan;
                }
            }
        }
        p.fin = (byte) (lives ? 1 : 2);
        return lives;
    }

    /** the bush of the cell (ix, iz): fills bpX, bpZ, bpRX, bpRZ, bpSeed; false if the cell has none, it does not live, or it is far from the block (bx, bz) */
    private boolean bushPatchOf(int ix, int iz, int bx, int bz) {
        final BushP p = bushRawOf(ix, iz);
        if (p.none) {
            return false;
        }
        final float reach = p.rx * BP_STRAY_R * (1.0f + BP_LOBE) + 0.35f;       // (at most 3.86: the limit is BP_CELL + BP_MARGIN + 0.5 = 4.1, a block looks at the 3 x 3 cells round it only)
        if (p.cx < bx - reach || p.cx > bx + 1 + reach || p.cz < bz - reach || p.cz > bz + 1 + reach) {
            return false;
        }
        if (!bushLives(p)) {
            return false;
        }
        bpX = p.cx;
        bpZ = p.cz;
        bpRX = p.rx;
        bpRZ = p.rz;
        bpSeed = p.ps;
        bpForestOnly = p.forestOnly;
        return true;
    }

    /**
     * The bush rosettes of the patches that touch the block (x, y, z): a rosette is built here if it stands inside this block. The look of the author's reference: a LOW DOME of many small
     * leaves, dense and overlapping in the middle (the heart of the dome is the highest: the rosettes lie in layers), thinning to single flat leaves at the rim, and a few stray leaves lying round the
     * mound. Radial law r = R * u^0.8 and a keep chance that falls toward the rim. They grow everywhere (round 15g): the forest floor and the open grass; only the moss (the clover's) and
     * the tall grass keep them a little thinner.
     */
    private void addBushPatches(int x, int y, int z, int br, int bg, int bbl, boolean dirt, float open, float dens, boolean smoothTex) {
        if (dirt || curFrost > 0.35f) {
            return;
        }
        final float cq = classAt(x, z);
        final float forest = smooth((0.60f - open) / 0.40f);
        final float habC = smooth((cq - 0.04f) / 0.16f) * (1.0f - smooth((cq - 0.62f) / 0.20f));
        // round 19: a bush of a field is whole in the field (a little thinner in the moss, habC, where it would crowd the clover); a bush of the forest floor only where the canopy is
        final float suitField = (0.65f + 0.35f * habC) * curEdge * (1.0f - smooth((cq - BP_CLASS_FIELD) / 0.12f));      // (round 19b: only as far as the grass of the block is low)
        final float suitForest = forest * curEdge * (1.0f - smooth((cq - BP_CLASS_FOREST) / 0.12f));
        if (Math.max(suitField, suitForest) < 0.03f) {
            return;
        }
        // LOD (round 15f, against lag): the farther tiers keep a share of the rosettes and make the ones they keep bigger, so that the bush keeps its look with a third of the quads
        final float keepLod = tier == TIER_NEAR ? 1.0f : (tier == TIER_LITE ? 0.50f : 0.22f);
        final float lodK = Math.min(1.7f, 1.0f / (float) Math.sqrt(keepLod));
        final int nVar = smoothTex ? DecorData.BUSH_SN : DecorData.BUSH_PN;
        final float[] asp = smoothTex ? DecorData.BUSH_S_ASPECT : DecorData.BUSH_P_ASPECT;
        final int cix = Math.floorDiv(x, BP_CELL);
        final int ciz = Math.floorDiv(z, BP_CELL);
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                if (!bushPatchOf(cix + jx, ciz + jz, x, z)) {
                    continue;
                }
                final float pcx = bpX, pcz = bpZ, rx = bpRX, rz = bpRZ;
                final int ps = bpSeed;
                final float suit = bpForestOnly ? suitForest : suitField;
                if (suit < 0.03f) {
                    continue;
                }
                final int np = Math.max(8, Math.min(600, Math.round(BP_PLANTS * rx * rz * Math.max(0.5f, dens))));
                // the long axis of this bush points anywhere
                final float rot = 3.14159265f * hash(ps, 47, 8647);
                final float cth = (float) Math.cos(rot);
                final float sth = (float) Math.sin(rot);
                // some bushes carry flowers (one species and a few colours of it for the bush; the low species only)
                final boolean flowered = hash(ps, 49, 8649) < BP_FLOWERED && tier <= TIER_LITE;
                final int fsp = BP_FL_SPECIES[Math.min(BP_FL_SPECIES.length - 1, (int) (hash(ps, 50, 8650) * BP_FL_SPECIES.length))];
                // the OUTLINE of this bush: the radius swings with the direction (2, 3 and 5 lobes with a random size and phase of their own), so that no two bushes have the same shape: round, egg, peanut, three-leaved...
                final float la2 = 0.10f * (float) Math.sqrt(hash(ps, 41, 8641)), lp2 = 6.2831853f * hash(ps, 42, 8642);
                final float la3 = 0.08f * (float) Math.sqrt(hash(ps, 43, 8643)), lp3 = 6.2831853f * hash(ps, 44, 8644);
                final float la5 = 0.04f * hash(ps, 45, 8645), lp5 = 6.2831853f * hash(ps, 46, 8646);
                // every bush has its own tone, all of them green and close to the clover's (round 15e: 15d was a little too bright and too green next to the clover, 15c too yellow and dry: in between)
                final float ty = hash(ps, 31, 8631);
                final float tr = lerp(0.91f, 1.00f, ty);
                final float tg = lerp(0.99f, 1.06f, ty);
                final float tb = lerp(1.02f, 0.93f, ty);
                // round 53 (the author: the bushes 'all have the same shape'): every bush is its OWN KIND: the size of its leaves, how steeply they stand, how high the dome is, how ragged it is, and only 2 or 3 of
                // the leaf shapes (so two bushes side by side do not look alike). The outline may not swing out farther than BP_LOBE (the reach of a bush is measured with it): the lobes are only scaled down.
                final float kSize = lerp(0.78f, 1.32f, hash(ps, 61, 8661));
                final float kPitch = lerp(0.55f, 1.75f, hash(ps, 62, 8662));
                final float kDome = lerp(0.70f, 1.60f, hash(ps, 63, 8663));
                final float thickAmp = 0.45f + 0.65f * hash(ps, 64, 8664);
                final int vBase = Math.min(nVar - 1, (int) (hash(ps, 65, 8665) * nVar));
                final int vSpan = hash(ps, 66, 8666) < 0.5f ? 2 : 3;
                for (int i = 0; i < np; i++) {
                    final boolean stray = hash(ps, i, 8624) < 0.10f;           // a leaf lying round the rim, outside the mound
                    final float rr = stray ? 1.0f + (BP_STRAY_R - 1.0f) * hash(ps, i, 8625) : (float) Math.pow(hash(ps, i, 8610), 0.80);
                    final float ang = hash(ps, i, 8611) * 6.2831853f;
                    final float lobe = 1.0f + la2 * (float) Math.sin(2.0f * ang + lp2) + la3 * (float) Math.sin(3.0f * ang + lp3) + la5 * (float) Math.sin(5.0f * ang + lp5);
                    final float ex = (float) Math.cos(ang) * rr * rx * lobe;
                    final float ez = (float) Math.sin(ang) * rr * rz * lobe;
                    final float px = pcx + ex * cth - ez * sth;
                    final float pz = pcz + ex * sth + ez * cth;
                    if (px < x || px >= x + 1 || pz < z || pz >= z + 1) {
                        continue;
                    }
                    final float d = Math.max(0.0f, 1.0f - rr * rr);              // 1 in the middle, 0 at the rim and outside
                    final float keep = stray ? 0.45f : 0.30f + 0.70f * (float) Math.sqrt(d);
                    // a noise in the thickness (about a block): holes and bulges, so that the mound is not an even heap
                    final float thick = 1.0f - 0.5f * thickAmp + thickAmp * vnoise(px * 1.1f + 3.7f, pz * 1.1f - 8.1f, 8651);
                    if (hash(ps, i, 8612) >= suit * keep * thick || hash(ps, i, 8613) >= keepLod) {
                        continue;
                    }
                    // ONE rosette (four oval leaves) lying in the mound, on its own, in any direction: not a plant with leaves round a point of its own (that is the clover). The surface of the dome is
                    // 0.17 high in the heart and falls to the ground at the rim; a rosette lies somewhere between the ground and that surface (layers: the top ones are the lit ones, the lower darker),
                    // nearly flat (pitch about 4 .. 30 degrees, steeper in the middle), the stray ones lie flat on the ground
                    final float domeH = 0.15f * kDome * (float) Math.pow(d, 0.7);
                    final float layer = hash(ps, i, 8626);
                    final float yv = stray ? 0.0f : domeH * (0.30f + 0.70f * layer);
                    final float rootB = y + curTop + 0.035f + yv;
                    final float Lk = lerp(0.26f, 0.40f, hash(ps, i, 8614)) * (stray ? 0.80f : 0.80f + 0.20f * d) * lodK * kSize;   // (round 15f: bigger leaves; the lower LODs have fewer, bigger ones)
                    final float yaw = hash(ps, i, 8615) * 6.2831853f;
                    final float pitch = stray ? 0.08f + 0.10f * hash(ps, i, 8618) : Math.min(0.80f, (0.05f + 0.36f * hash(ps, i, 8618) * (0.55f + 0.45f * d)) * kPitch);   // (round 15f: a little flatter, the leaves are bigger and the mound must not get higher)
                    final float nx = (float) Math.cos(yaw);
                    final float nz = (float) Math.sin(yaw);
                    final float reach = Lk * (float) Math.cos(pitch);
                    final float rise = Lk * (float) Math.sin(pitch);
                    final int v = (vBase + Math.min(vSpan - 1, (int) (hash(ps, i, 8621) * vSpan))) % nVar;
                    final int region = (smoothTex ? DecorData.BUSH_S : DecorData.BUSH_P) + v;
                    final float cx = px + nx * 0.01f;
                    final float cz = pz + nz * 0.01f;
                    curRank = 10 + Math.min(5, (int) (hash(ps, i, 8616) * 6.0f));
                    bushColourState(ps * 31 + i, cx, cz);
                    // the colour of the grass in the tone of the bush, every rosette a little its own, the lower layers a little darker (round 15d: lighter than before, the stylized leaf is a darker grey than the tufts)
                    final float lite = (0.90f + 0.12f * hash(ps, i, 8622)) * (stray ? 0.98f : 0.86f + 0.22f * layer);
                    if (debugDecor) {
                        decorLeaf(region, Math.min(255, (int) (250 * lite)), Math.min(255, (int) (110 * lite)), Math.min(255, (int) (20 * lite)),
                                cx, cz, -nz, nx, nx, nz, reach, Lk * asp[v] * 1.15f, rootB, rise, 0.5f * Lk, yawSeed(yaw + 1.5707963f));
                        continue;
                    }
                    decorLeaf(region, Math.min(255, (int) (br * lite * tr)), Math.min(255, (int) (bg * lite * tg)), Math.min(255, (int) (bbl * lite * tb)),
                            cx, cz, -nz, nx, nx, nz, reach, Lk * asp[v] * 1.15f, rootB, rise, 0.5f * Lk, yawSeed(yaw + 1.5707963f));
                    // a flower stuck on the bush: a small one (the size of the flowers in the clover), on the top leaves of the mound
                    if (flowered && !stray && d > 0.20f && hash(ps, i, 8652) < BP_FLOWER_RATE) {
                        final int[] fcb = SP_COL[fsp][Math.min(2, (int) (hash(ps, i, 8653) * 3.0f))];
                        emitFlower(px, pz, rootB + rise * 0.5f, br, bg, bbl, ps * 29 + i * 7 + 5, 0.40f + 0.18f * hash(ps, i, 8654), fcb, 0.45f);
                    }
                }
            }
        }
    }

    // ============================================================ flowers (1.1.0 round 15)
    // Flowers as in a meadow: not a field of flower patches with nothing outside them, but SPECIES. Every cell of 5 x 5 blocks may have a cluster of ONE species (a little round group: about
    // a block or two across, a few to a dozen plants, thick in the middle), more of them where a wide noise says "meadow", and now and then a lone flower anywhere. Every species has its own
    // colours, height and habit: low flowers stuck on the soil (daisies), buttercups and violets in the middle, pinks and blues, tall poppies and ox-eyes on long stalks. About 0.07 flowers a
    // block on average (before: about 0.17, all in a quarter of the field). A cluster is placed from its cell alone, so every block that it touches builds the same plants.
    // Round 15b: about 0.03 flowers a block, mostly in FLOWER FIELDS that alternate with the clover fields, in every kind of grass.
    private static final int FP_CELL = 5;
    /** round 53: how much wider a flower cluster is in the heart of a flower field (x1 + this): the ground a cluster covers grows with the square of it (1.55^2 = 2.4) */
    private static final float FLOWER_FIELD_GROW = 0.55f;
    private static final int[][][] SP_COL = {
            {{246, 245, 238}, {250, 248, 240}, {244, 236, 204}},      // 0 daisy: white, a little cream
            {{248, 206, 52}, {244, 190, 40}, {250, 222, 92}},         // 1 buttercup / dandelion: yellow
            {{236, 150, 190}, {226, 120, 168}, {244, 182, 206}},      // 2 pink
            {{170, 130, 215}, {140, 110, 205}, {196, 160, 230}},      // 3 lilac / violet
            {{100, 140, 230}, {132, 172, 242}, {80, 112, 212}},       // 4 blue
            {{224, 56, 44}, {238, 98, 40}, {246, 142, 50}},           // 5 poppy: red, orange
            {{248, 247, 240}, {244, 240, 224}, {250, 236, 236}},      // 6 tall white (ox-eye, wild carrot)
            {{240, 196, 48}, {246, 214, 80}, {232, 168, 40}},         // 7 tall yellow
            {{250, 236, 242}, {240, 200, 214}, {246, 246, 236}}};     // 8 low pink-white, on the soil
    /** sprite scale (about 0.62 x this = the height in blocks), the share of the stem sunk in the ground, cluster radius, plants a block squared in the middle of a cluster, how common */
    private static final float[] SP_SZ0 = {0.42f, 0.55f, 0.85f, 0.65f, 0.70f, 1.10f, 1.20f, 1.15f, 0.40f};
    private static final float[] SP_SZ1 = {0.60f, 0.85f, 1.15f, 0.95f, 1.00f, 1.55f, 1.60f, 1.55f, 0.55f};
    private static final float[] SP_SINK0 = {0.65f, 0.20f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.70f};
    private static final float[] SP_SINK1 = {0.80f, 0.40f, 0.05f, 0.15f, 0.05f, 0.00f, 0.00f, 0.00f, 0.85f};
    private static final float[] SP_R0 = {0.9f, 0.8f, 0.8f, 0.8f, 0.7f, 0.8f, 0.8f, 0.8f, 0.9f};
    private static final float[] SP_R1 = {1.8f, 1.6f, 1.5f, 1.5f, 1.3f, 1.5f, 1.6f, 1.4f, 1.7f};
    private static final float[] SP_DENS = {3.4f, 3.0f, 2.0f, 2.4f, 2.0f, 1.3f, 1.2f, 1.2f, 3.0f};
    private static final float[] SP_W = {1.3f, 1.2f, 1.0f, 1.0f, 0.8f, 0.7f, 0.8f, 0.6f, 0.9f};
    private static final float SP_W_SUM = 8.3f;

    private static int speciesOf(float u) {
        float t = u * SP_W_SUM;
        for (int k = 0; k < SP_W.length; k++) {
            t -= SP_W[k];
            if (t < 0.0f) {
                return k;
            }
        }
        return SP_W.length - 1;
    }

    private void addFlowers(int x, int y, int z, int br, int bg, int bbl, boolean dirt, float open, float shortAny, float dens, int bs) {
        final float forest = smooth((0.60f - open) / 0.40f);
        // round 15b: every kind of grass (short, medium, tall: the tall species stand out of the tall grass), a little less in the moss (the clover's) and in the deep shade
        float hab = dirt ? 0.35f : 0.90f;
        if (!dirt) {
            hab *= 1.0f - 0.60f * smooth((0.18f - classAt(x, z)) / 0.12f);
        }
        hab *= 1.0f - 0.60f * forest;
        final float suit = Math.min(1.0f, hab * curEdge * (1.0f - 0.55f * curBuilt) * Math.min(1.3f, dens));
        if (suit < 0.03f) {
            return;
        }
        final float keepLod = tier == TIER_NEAR ? 1.0f : (tier == TIER_LITE ? 0.60f : 0.35f);
        final float rootF = y + curTop + 0.02f;
        final int cix = Math.floorDiv(x, FP_CELL);
        final int ciz = Math.floorDiv(z, FP_CELL);
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                final int ix = cix + jx;
                final int iz = ciz + jz;
                final int ps = ix * 1274126177 ^ iz * 668265263 ^ 0x3C6EF372;
                final int sp = speciesOf(hash(ps, 0, 9701));
                final float r0 = lerp(SP_R0[sp], SP_R1[sp], hash(ps, 1, 9702));
                final float oval = 0.80f + 0.40f * hash(ps, 2, 9703);
                final float cx = ix * FP_CELL + 0.5f + (FP_CELL - 1.0f) * hash(ps, 3, 9704);
                final float cz = iz * FP_CELL + 0.5f + (FP_CELL - 1.0f) * hash(ps, 4, 9705);
                final float reach0 = r0 * Math.max(oval, 1.0f / oval) * (1.0f + FLOWER_FIELD_GROW) + 0.15f;   // (the widest a cluster of this cell can be)
                if (cx < x - reach0 || cx > x + 1 + reach0 || cz < z - reach0 || cz > z + 1 + reach0) {
                    continue;
                }
                // round 53 (the author: 'the flower fields have too few flowers'): in a flower field the clusters are wider (up to x1.55 across, so up to x2.4 the ground) and denser, and the groups touch: a field, not scattered tufts
                final float field = flowerPatch((int) Math.floor(cx), (int) Math.floor(cz));
                final float r = r0 * (1.0f + FLOWER_FIELD_GROW * field);
                final float rx = r * oval;
                final float rz = r / oval;
                final float reach = Math.max(rx, rz) + 0.15f;
                if (cx < x - reach || cx > x + 1 + reach || cz < z - reach || cz > z + 1 + reach) {
                    continue;
                }
                // FIELDS (round 52): the flowers grow in the flower fields (flowerPatch: the same fields that keep the grass a little lower, that the pollen blows over, and that the clover colonies keep out of, see
                // CP_FLOWER_CUT), so flower fields and clover fields alternate; outside the fields there are few clusters (4% of the cells), inside up to 90%. No cluster stands in the middle of a clover patch
                if (hash(ps, 5, 9706) >= 0.04f + 0.86f * field) {
                    continue;
                }
                if (clusterInClover((int) Math.floor(cx), (int) Math.floor(cz), cx, cz, ps)) {
                    continue;
                }
                final int np = Math.max(2, Math.round(SP_DENS[sp] * 3.14159265f * rx * rz * (0.70f + 0.70f * field)));   // (1.2.0: in the middle of a field the clusters are denser too: a meadow)
                final int[][] cols = SP_COL[sp];
                for (int i = 0; i < np; i++) {
                    final float u = (float) Math.pow(hash(ps, i, 9710), 0.85);
                    final float ang = hash(ps, i, 9711) * 6.2831853f;
                    final float px = cx + (float) Math.cos(ang) * u * rx;
                    final float pz = cz + (float) Math.sin(ang) * u * rz;
                    if (px < x || px >= x + 1 || pz < z || pz >= z + 1) {
                        continue;
                    }
                    if (hash(ps, i, 9712) >= suit || hash(ps, i, 9713) >= keepLod) {
                        continue;
                    }
                    final float sz = lerp(SP_SZ0[sp], SP_SZ1[sp], hash(ps, i, 9714));
                    final float sink = lerp(SP_SINK0[sp], SP_SINK1[sp], hash(ps, i, 9715));
                    final int[] fc = cols[Math.min(cols.length - 1, (int) (hash(ps, i, 9716) * cols.length))];
                    final int hs = ps * 29 + i * 7 + 5;
                    decorColourState(hs, px, pz, 0.5f);
                    emitFlower(px, pz, rootF, br, bg, bbl, hs, sz, fc, sink);
                }
            }
        }
        // a lone flower now and then, any species, anywhere in the grass
        if (hash(bs, 8, 9531) < (0.0012f + 0.06f * (float) Math.pow(flowerPatch(x, z), 2.0)) * suit) {   // (round 53: and a few more in the flower fields)
            final int sp = speciesOf(hash(bs, 9, 9532));
            final int[][] cols = SP_COL[sp];
            final float px = x + 0.1f + 0.8f * hash(bs, 10, 9533);
            final float pz = z + 0.1f + 0.8f * hash(bs, 11, 9534);
            final float sz = lerp(SP_SZ0[sp], SP_SZ1[sp], hash(bs, 12, 9535));
            final float sink = lerp(SP_SINK0[sp], SP_SINK1[sp], hash(bs, 13, 9536));
            final int[] fc = cols[Math.min(cols.length - 1, (int) (hash(bs, 14, 9537) * cols.length))];
            emitFlower(px, pz, rootF, br, bg, bbl, bs * 13 + 6151, sz, fc, sink);
        }
    }

    /** true if the point (cx, cz) lies in the middle of a clover patch of the field (the patches of the land round a build do not count: they exist only there); 85% of the clusters there are left out */
    private boolean clusterInClover(int fx, int fz, float cx, float cz, int ps) {
        if (hash(ps, 15, 9707) >= 0.85f) {
            return false;
        }
        final int cix = Math.floorDiv(fx, CP_CELL);
        final int ciz = Math.floorDiv(fz, CP_CELL);
        for (int jz = -1; jz <= 1; jz++) {
            for (int jx = -1; jx <= 1; jx++) {
                if (cloverPatchOf(cix + jx, ciz + jz, fx, fz, 0.0f) && !cpBuiltOnly) {
                    final float ex = (cx - cpX) / cpRX;
                    final float ez = (cz - cpZ) / cpRZ;
                    if (ex * ex + ez * ez < 0.80f) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** `dirt`: the block is dirt / coarse dirt / rooted dirt / podzol (no grass on it, no lawn): clover and ferns grow on it too (the flowers a little) */
    private void addDecor(int x, int y, int z, int rgb, float open, float heightVar, boolean dirt) {
        if (plantClaimed(x, z)) {
            return;   // a purslane, a ginger, a yucca or a jungle leaf lies here: nothing is put over it
        }
        if (hardSteps(curSteps) != 0 || curFrost > 0.35f || curEdge < 0.25f) {
            return;   // (steps: the sheets would hang over the lower neighbour; cold biomes: no clover / ferns on the snow)
        }
        final boolean smoothTex = !cfg.plantsPixel();
        final float dens = Math.max(0.05f, cfg.density / GrassConfig.DENSITY_BASE);
        final int bs = blockSeedOf(x, y, z) * 0x2C1B3C6D + 0x1B873593;
        final int br = (rgb >> 16) & 255;
        final int bg = (rgb >> 8) & 255;
        final int bbl = rgb & 255;
        final float lawnW = dirt ? 0.0f : lawnPatch(x, z) * curEdge;
        final float bk = 1.0f - 0.55f * curBuilt;   // 1.1.0: the ferns and the tall flowers of the wild field are about half as many right next to what was built
        // the shorter the grass of a place, the more lives in it (ferns, flowers, clover)
        final float shortAny = dirt ? 0.5f : Math.max(Math.max(shortOf(open, heightVar), lawnW), 1.0f - smooth((classAt(x, z) - 0.30f) / 0.30f));   // (round 15: and the short classes of the height model)

        // ---------------- clover: round patches of many little plants (see addCloverPatches)
        lvlNow = !dirt && curGround != null;   // (round 47: groundLvl is the level of this block; the dirt keeps the biome green)
        addCloverPatches(x, y, z, br, bg, bbl, dirt, open, shortAny, dens, smoothTex);

        // ---------------- ferns in patches on shady, moist ground (grass, dirt, podzol): a clump of one to three ferns of different sizes (not tied to the grid of the blocks); more of them in short grass
        {
            float fernW = smooth((vnoise(x * 0.07f, z * 0.07f, 733) - 0.52f) / 0.22f);
            if (fernW > 0.02f) {
                float shade = 1.0f - open;
                float chance = Math.min(0.5f, 0.12f * fernW * (0.25f + 0.90f * shade) * (0.65f + 0.70f * curMoist) * (0.70f + 0.90f * shortAny) * dens * curEdge * bk * (1.0f + 0.90f * curCool));   // (round 73: up to 1.9 times as many ferns in the cool biomes)
                final float fernH = hash(bs, 3, 9001);
                if (fernH < chance && fernH < chance * bioBlend(x, y, z, BIO_FERN_K)) {   // (round 52: no ferns in the open biomes)
                    int n = 1 + (hash(bs, 3, 9021) < 0.55f ? 1 : 0) + (hash(bs, 3, 9022) < 0.25f ? 1 : 0);
                    float gx = x + 0.5f + (hash(bs, 3, 9002) - 0.5f) * 0.8f;
                    float gz = z + 0.5f + (hash(bs, 3, 9003) - 0.5f) * 0.8f;
                    final float rootF = y + curTop - 0.02f;
                    for (int k = 0; k < n; k++) {
                        float ox = k == 0 ? 0.0f : (hash(bs, k, 9023) - 0.5f) * 1.7f;
                        float oz = k == 0 ? 0.0f : (hash(bs, k, 9024) - 0.5f) * 1.7f;
                        float u = hash(bs, k, 9025);
                        float sc = FERN_R_MIN + (FERN_R_MAX - FERN_R_MIN) * (float) Math.pow(u, 1.4);
                        emitFern(gx + ox, gz + oz, rootF, rgb, sc, FERN_TALL, bs * 31 + k * 7919);
                    }
                }
            }
        }

        // ---------------- grass bushes: groups of leafy rosettes between the clover patches (see addBushPatches)
        addBushPatches(x, y, z, br, bg, bbl, dirt, open, dens, smoothTex);
        lvlNow = false;   // (the flowers keep their own colours)

        // ---------------- flowers: clusters of one species here and there, a lone flower now and then (see addFlowers)
        addFlowers(x, y, z, br, bg, bbl, dirt, open, shortAny, dens, bs);
    }

    private int packR, packG, packB;

    /** 1 + (v - 1) * s, the random size factors of a tuft scaled by the Height variation setting */
    private static float spread(float v, float s) {
        return Math.max(0.15f, 1.0f + (v - 1.0f) * s);
    }

    /** 0..1: how much of a golden / hot patch this block is in (slow noise, patches of about 16 blocks, only about a tenth of the field gets the full colour) */
    private static float warmPatch(int x, int z) {
        return smooth((vnoise(x * 0.06f, z * 0.06f, 91) - 0.56f) / 0.26f);
    }

    /**
     * The generation of a tuft: age -1 = young (short, light, fresh yellow-green) .. +1 = old (tall, dark, olive / a little dry). It is a mix of a
     * small-patch noise (a few blocks: "this clump is old") and a random number of the tuft itself, so the field is a mosaic of generations. The size
     * of the colour effect follows the Colour variation setting; returns the luminance factor (tuftBias keeps the small per-tuft and per-area variation).
     * On top of that comes the warm tone (Warm tone setting): only a hint, the resource pack / biome colour stays in charge: the field leans a touch towards yellow-olive, golden patches
     * (warmW, 0..1) go on to a soft gold, and every tuft has a few % of hue of its own (hueJ, -1..1). Patch colours stay close to each other on purpose.
     */
    private void setAge(float age, float lumVar, float warmW, float hueJ) {
        float t = age * cvNow;
        if (t >= 0.0f) {   // old
            tintR = 1.0f + 0.05f * t;
            tintG = 1.0f - 0.03f * t;
            tintB = 1.0f - 0.09f * t;
        } else {           // young
            tintR = 1.0f - 0.01f * t;
            tintG = 1.0f - 0.04f * t;
            tintB = 1.0f + 0.05f * t;
        }
        tuftBias = (1.0f + cvNow * lumVar) * (1.0f - 0.09f * t);
        float wm = cfg.colorVariation * COLOR_VAR_K;   // the warm tone (the field leans towards yellow-olive, golden patches) is part of the Color variation slider now
        if (wm > 0.0f) {
            float gw = wm * warmW;
            tintR *= 1.0f + 0.010f * wm + 0.040f * gw + 0.012f * wm * hueJ;
            tintG *= 1.0f - 0.004f * wm - 0.045f * gw - 0.010f * wm * hueJ;
            tintB *= 1.0f - 0.020f * wm - 0.090f * gw - 0.020f * wm * hueJ;
            tuftBias *= 1.0f - 0.03f * gw;
        }
    }

    /**
     * Flowering grass = the SEED HEADS of the tall grass: tall tufts (and a few of the middle ones) carry a head, the tip of the tuft. 1.1.0 round 15: the heads are at every stage of life, from
     * white / cream (fresh) over straw and tan to brown and dark brown (old, dry seed heads), and a place (curSeedAge: a slow noise of about 10 blocks) has gone to seed more or less, so a
     * stand of tall grass is mostly brown tips with some pale ones and the odd stand still in flower. They are everywhere in tall grass and more in the flowering patches (flowerW). Only the
     * tuft's own height and its place decide, never the detail level, so the same tuft carries the same head at every distance.
     */
    private static final float[][] SEED_RAMP = {
            {0.00f, 250f, 248f, 238f},   // white
            {0.22f, 244f, 236f, 204f},   // cream
            {0.38f, 230f, 210f, 146f},   // straw
            {0.55f, 206f, 172f, 112f},   // tan
            {0.76f, 168f, 126f, 82f},    // brown
            {1.00f, 132f, 94f, 62f}};    // dark brown

    private void pickFlower(int blockSeed, int i, float h, float flowerW) {
        flowerAmt = 0.0f;
        float fp = Math.max(0.0f, Math.min(1.0f, (h - 0.60f) / 0.50f));
        if (fp <= 0.0f || hash(blockSeed, i, 6101) >= 0.95f * fp * (0.35f + 0.65f * flowerW)) {
            return;
        }
        flowerAmt = 0.65f + 0.35f * hash(blockSeed, i, 6103);
        // how far this head has gone to seed: the place (60%) and the head itself (40%), stretched a little so that the ends of the ramp are used
        float t = Math.max(0.0f, Math.min(1.0f, 1.25f * (0.60f * curSeedAge + 0.40f * hash(blockSeed, i, 6102)) - 0.10f));
        int k = 0;
        while (k < SEED_RAMP.length - 2 && t > SEED_RAMP[k + 1][0]) {
            k++;
        }
        float u = (t - SEED_RAMP[k][0]) / (SEED_RAMP[k + 1][0] - SEED_RAMP[k][0]);
        float j = 0.97f + 0.03f * hash(blockSeed, i, 6105);
        flowerR = lerp(SEED_RAMP[k][1], SEED_RAMP[k + 1][1], u) * j;
        flowerG = lerp(SEED_RAMP[k][2], SEED_RAMP[k + 1][2], u) * j;
        flowerB = lerp(SEED_RAMP[k][3], SEED_RAMP[k + 1][3], u) * j;
    }

    /**
     * One pixel sheet as texture strips: `bands` quads stacked up the sheet, each across the whole width. The vertices carry the
     * region of the tuft texture (TuftData.code), the colour of the grass at that corner (x SMAX in shader pack mode: the texture holds shade / SMAX).
     */
    private void addTexturedSheet(int region, int bands, float cx, float cz, float ax, float az, float width,
                                  float rootY, float ph, float seed, int br, int bg, int bbl, float lean) {
        float xl = -0.5f * width;
        float xr = 0.5f * width;
        float lx = cx + ax * xl;
        float lz = cz + az * xl;
        float rx = cx + ax * xr;
        float rz = cz + az * xr;
        // shader packs: the colour carries the x SMAX itself (their program just multiplies colour x texture); our own shader does it
        // in float (TUFT_SMAX in kj_grass.vsh), so the vertex colour byte cannot clip
        final float shade = packMode ? TuftData.SMAX : 1.0f;
        flowerBand = bands >= 4 ? 1.0f : (bands >= 2 ? 0.7f : 0.4f);
        final float nx = -az * lean * ph;   // the lean: along the normal of the sheet, f^1.5 of it at height fraction f
        final float nz = ax * lean * ph;
        for (int b = 0; b < bands; b++) {
            float fa = b / (float) bands;
            float fb = (b + 1) / (float) bands;
            float ya = rootY + fa * ph;
            float yb = rootY + fb * ph;
            float oa = fa * (float) Math.sqrt(fa);
            float ob = fb * (float) Math.sqrt(fb);
            packCol(br, bg, bbl, 0.0f, fa, shade);
            vert(lx + nx * oa, ya, lz + nz * oa, packR, packG, packB, TuftData.code(region, 0, fa), ph, seed, cx, cz);
            packCol(br, bg, bbl, 1.0f, fa, shade);
            vert(rx + nx * oa, ya, rz + nz * oa, packR, packG, packB, TuftData.code(region, 1, fa), ph, seed, cx, cz);
            packCol(br, bg, bbl, 1.0f, fb, shade);
            vert(rx + nx * ob, yb, rz + nz * ob, packR, packG, packB, TuftData.code(region, 1, fb), ph, seed, cx, cz);
            packCol(br, bg, bbl, 0.0f, fb, shade);
            vert(lx + nx * ob, yb, lz + nz * ob, packR, packG, packB, TuftData.code(region, 0, fb), ph, seed, cx, cz);
        }
    }

    /**
     * Colour at position u (0..1 across the sheet) and height fraction f: the biome colour of the block below, a dark
     * root ramp (shade), and a leaf-level tone that wanders smoothly along the sheet (stem barely varies, leaves do).
     */
    private void packCol(int br, int bg, int bbl, float u, float f, float shade) {
        blendF = f;
        float leaf = lnoise(u * 5.0f + planeSeedF * 11.0f, 71) * 2.0f - 1.0f;
        float leaf2 = lnoise(u * 2.3f + planeSeedF * 7.0f, 83) * 2.0f - 1.0f;
        float w = smooth((f - 0.06f) / 0.5f);               // 0 at the root, 1 on the leaf
        float lum = (packMode ? PACK_BRIGHTNESS : BRIGHTNESS) * cfg.brightness * tuftBias * (1.0f + cvNow * 0.08f * leaf * w) * shade;
        float hue = leaf2 * cvNow * 0.6f * w;                // tiny warm / cool drift
        float gUp = 0.5f;                                    // (the height from the foot of the tuft, only for the grass tufts: see gradOn)
        if (gradOn) {
            final float gLin = (float) Math.pow(Math.max(0.0f, Math.min(1.0f, f / GRAD_TOP_AT)), GRAD_RISE);
            gUp = gradSoft ? lerp(smooth(gLin), gLin, SOFT_LIN) : smooth(gLin);   // (round 18: the small clumps: mostly a straight ramp)
            lum *= lerp(gradSoft ? SOFT_BASE : GRAD_BASE, gradSoft ? SOFT_TIP : GRAD_TIP, gUp);
        }
        // the pack's own shading up the blade (root colour -> tip colour of its grass texture, relative to vanilla)
        float gr = 1.0f;
        float gg = 1.0f;
        float gb = 1.0f;
        {
            float ft = Math.max(0.0f, Math.min(1.0f, f));
            gr = PackTint.gradR(ft);
            gg = PackTint.gradG(ft);
            gb = PackTint.gradB(ft);
        }
        // the tips lean a little more yellow and lighter than the root (the sun-struck tip of the reference grass)
        float tw = cfg.colorVariation * COLOR_VAR_K * smooth((f - 0.35f) / 0.65f);
        float fr = br * lum * gr * tintR * (1.0f + 0.10f * hue) * (1.0f + 0.02f * tw);
        float fg = bg * lum * gg * tintG * (1.0f + 0.01f * hue) * (1.0f + 0.010f * tw);
        float fb = bbl * lum * gb * tintB * (1.0f - 0.14f * hue) * (1.0f - 0.03f * tw);
        if (gradOn) {
            fr *= 1.0f + GRAD_HUE * (2.0f * gUp - 1.0f);   // the foot a little cooler and deeper, the tip a little warmer
            fb *= 1.0f - GRAD_HUE * 1.5f * (2.0f * gUp - 1.0f);
        }
        if (curFrost > 0.0f) {
            // Winter grass (cold biomes; curFrost 0..1). Dark thin blades on white snow are a scribble (the contrast is the problem, not the colour), so the whole blade is
            // made PALE, close to the snow: (1) the bluish grey-green biome colour goes a little towards dry sage (red up, blue down), (2) it is mixed with a light sage-white, 30% at the
            // root up to 60% on the leaf at full cold. Only the very root stays darker. (3) the frost on the upper blade (below) goes on to white.
            fr *= 1.0f + 0.12f * curFrost;
            fb *= 1.0f - 0.16f * curFrost;
            float pale = curFrost * (0.30f + 0.30f * w);
            float kp = (packMode ? PACK_BRIGHTNESS : BRIGHTNESS) * cfg.brightness * shade * 1.10f;
            kp = Math.min(kp, 254.0f / 215.0f);
            fr += (205.0f * kp - fr) * pale;
            fg += (215.0f * kp - fg) * pale;
            fb += (203.0f * kp - fb) * pale;
        }
        if (frostNow > 0.0f) {
            // frost: the upper blade moves towards a pale, slightly warm white (same brightness scale as the grass, so the light treats it alike)
            float fw = frostNow * smooth((f - 0.30f) / 0.70f) * 0.90f;
            if (fw > 0.0f) {
                float k = (packMode ? PACK_BRIGHTNESS : BRIGHTNESS) * cfg.brightness * shade * 1.10f;
                k = Math.min(k, 254.0f / 240.0f);
                fr += (236.0f * k - fr) * fw;
                fg += (240.0f * k - fg) * fw;
                fb += (238.0f * k - fb) * fw;
            }
        }
        if (flowerAmt > 0.0f) {
            // flower head: the tip colour moves to the cream / white of the flower (same brightness scale as the grass, so the light treats it alike)
            float fw = flowerAmt * flowerBand * smooth((f - 0.60f) / 0.40f);
            if (fw > 0.0f) {
                float k = (packMode ? PACK_BRIGHTNESS : BRIGHTNESS) * cfg.brightness * shade * 1.15f;
                k = Math.min(k, 254.0f / Math.max(flowerR, Math.max(flowerG, flowerB)));   // keep the cream hue (do not clip to white)
                fr += (flowerR * k - fr) * fw;
                fg += (flowerG * k - fg) * fw;
                fb += (flowerB * k - fb) * fw;
            }
        }
        // a colour byte cannot go over 255: the old per-channel clamp cut only the strongest channel (green) and so pushed the whole grass towards
        // yellow in shader packs (colour x SMAX goes over 255 there). Scale all three together instead: the hue stays the biome's hue.
        float mx = Math.max(fr, Math.max(fg, fb));
        if (mx > 254.5f) {
            float sc = 254.5f / mx;
            fr *= sc;
            fg *= sc;
            fb *= sc;
        }
        packR = clamp255(fr);
        packG = clamp255(fg);
        packB = clamp255(fb);
    }

    /** 0..1: how much a place is in a flower field (a little over a quarter of the land is; the flowers, the pollen that blows over them and the low grass follow this; the clover colonies keep out of it) */
    static float flowerPatch(int x, int z) {
        return smooth((vnoise(x * 0.05f, z * 0.05f, 123) - 0.52f) / 0.22f);   // (round 52: from 0.55: the fields are a little wider, the clover colonies give way to them)
    }

    private static float smooth(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3.0f - 2.0f * t);
    }

    /** a plane / blade strip is its own sheet: its axis (yaw modulo pi, 0..1) is passed to the shaders as "seed" */
    private static float yawSeed(float yaw) {
        float t = yaw / 3.14159265f;
        return t - (float) Math.floor(t);
    }

    // ---- round 47: the Ground colour LEVEL for the plants that are not grass (clover, ferns, bushes, wild ginger, purslane ...). The grass above a ground block of the pack gets that block's level
    // (how light / dark / warm the pack's ground is next to vanilla) and its texel pattern; these plants used to keep the plain biome green, so on a pale pack they stood out green in pale grass.
    // Now they get the same LEVEL (not the texel pattern). In vanilla, and with the switch off, the level is 1.0, so nothing changes there. Flowers and mushrooms keep their own colours.
    private boolean lvlNow = false;
    private final long[] lvlKey = new long[64];
    private final float[] lvlVal = new float[64 * 3];
    private final byte[] lvlOk = new byte[64];   // 0 = free, 1 = no level for this block, 2 = level in lvlVal

    private void lvlReset() {
        java.util.Arrays.fill(lvlOk, (byte) 0);
        lvlNow = false;
    }

    /** sets groundLvl (and lvlNow) for a plant that stands on the block at gp: only a grass block of the pack that has a ground face; anything else leaves lvlNow false */
    private void plantLevelAt(BlockPos gp) {
        lvlNow = false;
        if (tier > TIER_MID) {
            return;
        }
        final long key = gp.asLong();
        final int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 58);
        if (lvlOk[slot] != 0 && lvlKey[slot] == key) {
            if (lvlOk[slot] == 2) {
                groundLvl[0] = lvlVal[slot * 3];
                groundLvl[1] = lvlVal[slot * 3 + 1];
                groundLvl[2] = lvlVal[slot * 3 + 2];
                lvlNow = true;
            }
            return;
        }
        lvlKey[slot] = key;
        lvlOk[slot] = 1;
        final BlockState gst = world.getBlockState(gp);
        if (!GrassBlocks.is(gst)) {
            return;
        }
        if (groundFace == null) {
            groundFace = new GroundBlend.Face();
        }
        if (!GroundBlend.faceOf(gst, gp, groundFace)) {
            return;
        }
        final int raw = GrassBlocks.color(world, gp);
        GroundBlend.level(groundFace, (raw >> 16) & 255, (raw >> 8) & 255, raw & 255, PackTint.fr, PackTint.fg, PackTint.fb, groundLvl);
        lvlVal[slot * 3] = groundLvl[0];
        lvlVal[slot * 3 + 1] = groundLvl[1];
        lvlVal[slot * 3 + 2] = groundLvl[2];
        lvlOk[slot] = 2;
        lvlNow = true;
    }

    private void vert(float x, float y, float z, int r, int g, int b, float f, float h, float seed, float ccx, float ccz) {
        if (blendNow && curGround != null) {
            // Ground colour: the colour of the ground texel under this point of the blade (the root takes it fully, the tip about half)
            GroundBlend.ratio(curGround, x - curGx, z - curGz, groundRat);
            final float kb = blendK * (1.0f - 0.45f * smooth(blendF));
            float gr = r * groundLvl[0] * (1.0f + (groundRat[0] - 1.0f) * kb);
            float gg = g * groundLvl[1] * (1.0f + (groundRat[1] - 1.0f) * kb);
            float gb = b * groundLvl[2] * (1.0f + (groundRat[2] - 1.0f) * kb);
            final float gm = Math.max(gr, Math.max(gg, gb));
            if (gm > 254.5f) {
                final float sc = 254.5f / gm;
                gr *= sc;
                gg *= sc;
                gb *= sc;
            }
            r = clamp255(gr);
            g = clamp255(gg);
            b = clamp255(gb);
        } else if (lvlNow) {
            float gr = r * groundLvl[0];
            float gg = g * groundLvl[1];
            float gb = b * groundLvl[2];
            final float gm = Math.max(gr, Math.max(gg, gb));
            if (gm > 254.5f) {
                final float sc = 254.5f / gm;
                gr *= sc;
                gg *= sc;
                gb *= sc;
            }
            r = clamp255(gr);
            g = clamp255(gg);
            b = clamp255(gb);
        }
        // tuft centre (chunk-relative, quantised to 7 bits) rides in the high bytes of the light word
        int qx = Math.max(0, Math.min(127, Math.round((ccx - originX + 0.5f) * (127.0f / 17.0f))));
        int qz = Math.max(0, Math.min(127, Math.round((ccz - originZ + 0.5f) * (127.0f / 17.0f))));
        int lightWord = light | (qx << 8) | (qz << 24);
        if (out.remaining() < KjGpu.GRASS_STRIDE) {
            ByteBuffer bigger = ByteBuffer.allocateDirect(out.capacity() * 2).order(ByteOrder.nativeOrder());
            out.flip();
            bigger.put(out);
            out = bigger;
        }
        // Position (3 floats), Color (RGBA8: seed in alpha), UV0 (2 floats), UV2 (2 shorts = the light word)
        out.putFloat(x - originX).putFloat(y).putFloat(z - originZ)
                .put((byte) r).put((byte) g).put((byte) b).put((byte) clamp255(seed * 255.0f))
                .putFloat(f).putFloat(h + 4.0f * curRank)
                .putShort((short) (lightWord & 0xFFFF)).putShort((short) (lightWord >>> 16));
        vertexCount++;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int clamp255(float v) {
        return v < 0f ? 0 : (v > 255f ? 255 : (int) v);
    }

    private static float hash(int x, int z, int seed) {
        int h = x * 374761393 + z * 668265263 + seed * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / 16777216.0f;
    }

    /** smooth 1D value noise, 0..1 */
    private static float lnoise(float x, int seed) {
        int xi = (int) Math.floor(x);
        float fx = x - xi;
        fx = fx * fx * (3.0f - 2.0f * fx);
        return lerp(hash(xi, seed * 7 + 1, seed), hash(xi + 1, seed * 7 + 1, seed), fx);
    }

    private static float vnoise(float x, float z, int seed) {
        int xi = (int) Math.floor(x);
        int zi = (int) Math.floor(z);
        float fx = x - xi;
        float fz = z - zi;
        fx = fx * fx * (3.0f - 2.0f * fx);
        fz = fz * fz * (3.0f - 2.0f * fz);
        float a = hash(xi, zi, seed);
        float b = hash(xi + 1, zi, seed);
        float c = hash(xi, zi + 1, seed);
        float d = hash(xi + 1, zi + 1, seed);
        return lerp(lerp(a, b, fx), lerp(c, d, fx), fz);
    }
}
