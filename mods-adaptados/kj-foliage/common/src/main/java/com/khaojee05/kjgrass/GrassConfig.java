package com.khaojee05.kjgrass;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** User settings, stored in config/kjgrass.json. Also editable in-game: use /kjgrass. */
public final class GrassConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** bumped when the meaning of a setting changes; older files get the new defaults for the changed settings */
    public int configVersion = 5;

    // The author's own tuned values are the default and show as 1.00 on the settings screen / in commands (the sliders are multipliers of them);
    // the config file keeps the raw numbers (density 1.05, lean 3.77, wind strength 2.145, wind speed 1.58).
    static final float DENSITY_BASE = 1.05f;
    /** round 60: the author's Lean 0.80 (of the old 3.77) is the default now and shows as 1.00 */
    static final float LEAN_BASE = 3.016f;
    /** what Lean 1.0 was before round 60: the variety of the lean (leanScatter) is measured against it, so it stays as the author has it (0.80 of it at the default) */
    static final float LEAN_SCATTER_REF = 3.77f;
    /** round 60: the author's Grass twist 0.75 is the default now and shows as 1.00 */
    static final float TWIST_BASE = 0.75f;
    static final float WIND_BASE = 2.145f;
    static final float SPEED_BASE = 1.58f;

    public boolean enabled = true;
    // ---- look
    /** true = pixel-art grass (stepped colour bands); false = Stylized: smooth leaves (the same textured strips, with the leaf shapes drawn smooth at 4x the resolution). */
    public boolean pixelStyle = true;   // round 66 (the author: 'the default is the Pixel grass, like before'): Pixel is the default style again; the Style button still has Stylized and Draw
    /** DRAW STYLE (DEMO, round 55): with pixelStyle = false: the Stylized grass drawn with the sprites the player painted himself (DrawArt / DrawScreen). Switched with the Style button. */
    public boolean drawStyle = true;
    /** Draw style: every variant gets a second, smaller, darker layer behind it (a denser tuft) */
    public boolean drawDense = true;
    /** Draw style: false = the drawing is made into smooth Stylized leaves; true = into hard Pixel blocks (a coarse grid, no soft edge) */
    public boolean drawPixel = false;
    /**
     * The ready-made drawing that is the grass when the player has no drawing of his own (round 58): 1 = Preset 1 (the grass the author drew and chose: the grass of the Draw style), 2 = Preset 2, 0 = none (the player cleared it with
     * "Remove drawing"). The default style is the Pixel grass again (round 66); when the player chooses the Draw style he starts with Preset 1 as the grass; a drawing of his own (config/kjgrass_draw/grass.png) is used instead of it.
     */
    public int drawPreset = 1;

    /**
     * Pixel or Stylized for the plants that are not grass (clover, ferns, ginger, flowers, bushes, the lawn carpet ...): the style itself for Pixel and Stylized, and the Look of the Draw style (drawPixel) when Draw is the style
     * (round 58; before, they stayed Stylized whatever the Look button said).
     */
    public boolean plantsPixel() {
        return drawStyle && !pixelStyle ? drawPixel : pixelStyle;
    }
    /**
     * Ground moss (round 57, 0..1.5, 1 = default): a thin cover of little moss clumps on EVERY grass block, under the tall and the medium grass too, so the ground is not seen between the tufts. 0 = off (the grass as it was).
     */
    public float groundMoss = 1.0f;
    /**
     * "Resource pack grass" (round 9): false (default) = the grass plants of the game and of the active resource pack (the short grass and the tall grass, whatever model the pack gives them)
     * are not drawn: the tufts of this mod are the grass, in the colour of the pack's grass. true = the pack's grass plants are drawn as the pack made them, on top of the tufts.
     */
    public boolean packGrass = false;
    /**
     * "Wind" (default on; before 1.0.0 it was "Wind on plants"): the master switch of the wind of this mod. On = the grass, the flowers, crops and the other small plants (and the grass plants
     * of the game / the pack when "Resource pack grass" shows them) move with the wind of this mod, in place of any wind the shader pack has, and Windfall's leaves follow it.
     * Off = the grass stands still and the game and the shader pack draw the plants as they always do.
     */
    public boolean windOn = true;
    /** the grass gets wet in the rain (own shader: a little darker; shader packs: the normal of the tufts leans so that the pack's puddles do not pool on top of them). Off: the mod does nothing for the rain (/kjgrass wetgrass false) */
    public boolean wetGrass = true;
    /**
     * "Wind on other mods' plants" (default on): the plants and flowers that other mods add (every block that is not a block of Minecraft itself) get the wind of this mod too, like the plants of the game.
     * Off = only the plants of Minecraft get it; the plants of other mods are drawn by the game (and the shader pack) as they are.
     */
    public boolean modPlantWind = true;
    /**
     * "Biome plants" (default on): the plants of the biomes (Purslane and Dwarf Yucca in the deserts, badlands and savanna, Wild Ginger and Alocasia in the swamps and by the water (a few in the oak and birch forests, all kinds under dark oaks and jungle trees, none under spruces, no Alocasia in birch forests; chosen by the leaves of the trees round the patch, see treeZoneAt), Jungle leaf (two leaves by turns) in the jungle and under dark oaks, Reed along the
     * water, in the swamps and the mangroves). They need "textured tufts" (they are sprites of the tuft atlas). /kjgrass biomeplants false
     */
    public boolean biomePlants = true;
    /** Tufts drawn as a few textured strips instead of one quad per pixel (far fewer quads, same look). Falls back to Pixel quads when the texture is missing. */
    public boolean texMesh = true;
    /** 1.0 = default amount of tufts. */
    public float density = DENSITY_BASE;
    /** Grass size: the width of every tuft (and so the size of its pixels / leaves) multiplier. */
    public float clumpSize = 1.0f;
    /**
     * Color variation (0..2, 1 = default): how much the colour differs between patches and plants of the field. One setting for what used to be two: the age of the
     * clumps (young = cool and fresh, old = warm, yellow-olive, a little darker; patches of a few blocks from noise, every tuft with its own age on top), the golden
     * patches of the field, and the small drift of the colour from leaf to leaf. 0 = the plain biome colour everywhere (the base colour is always the block below).
     */
    public float colorVariation = 1.0f;
    /** Brightness of the grass colour (1 = as bright as the game's grass block; lower = darker). */
    public float brightness = 1.0f;
    /** Multiplies the height of every tuft (heights themselves are random, a few tufts grow very tall). */
    public float height = 1.0f;
    /**
     * How much the heights differ: 0 = every tuft the same height, 1 = default (the height classes of the field as they are: moss, short, medium, tall), 2 = the tall grass taller and every tuft more its
     * own height. 1.1.0: the scale was moved by a factor of two (what used to be 2 is now 1); heightSpread() is the number the terrain conditions (growthOf) use, old files are halved on load.
     */
    public float heightRandom = 1.0f;

    /** The Height variation as the mesh builder uses it (the slider times two: the slider 1 is what 2 used to be). */
    public float heightSpread() {
        return 2.0f * heightRandom;
    }

    /** How much tufts lean over at rest. */
    public float lean = LEAN_BASE;
    /**
     * "Grass twist" (default 0.75 since round 60, shown as 1.00 on the slider; 0 = off): how much every sheet of a tuft twists about the vertical axis the higher it goes (0 at the root, about 28 degrees at the tip at 1.0), to a side of its
     * own: seen from above the sheets are no longer flat planes (no straight lines where two of them cross). The roots do not move. Round 45: from 1.0 to 2.0 the twist grows much faster
     * (curlAmount: 2.0 = 2.8 times the twist of 1.0, 45 - 80 degrees at the tip), so the slider has a clearly visible range; 0 .. 1.0 and the default are as they were.
     */
    public float leafCurl = TWIST_BASE;
    /**
     * "Wall tapering" (round 45, default 1.0 = as before, 0 = off; asked for on CurseForge): next to a wall or a drop of a whole block the sheets of a tuft are made narrower and moved in so that they stay inside
     * their block, and the grass of that block is a little lower. 0: the grass keeps its full width and height right up to the block face (a blade may reach into the wall); between: that much of the effect.
     */
    public float wallTaper = 1.0f;

    // ---- wind / interaction
    public float windStrength = WIND_BASE;
    public float windSpeed = SPEED_BASE;
    /** Wind follows the weather (stronger in rain / storms, calm in sunshine) and the time of day (lighter mornings, stronger afternoons). */
    public boolean weatherWind = true;
    /** The one wind direction of the grass (and of the Windfall leaves, which read it): a heading in degrees, 0 = north (-z), 90 = east (+x), clockwise; the wind blows towards it. It never changes. Not on a settings page (edit the json). */
    public int windDirection = 90;
    /** If the Living Wind mod is installed: the grass wind blows the way Living Wind's wind blows (its direction, turning slowly and smoothly). On by default (nothing happens without Living Wind); OFF = the grass keeps its one fixed direction. */
    public boolean livingWindSync = true;
    /** Bits of grass (anywhere), flower pollen (by day, over the flower patches) and fireflies (by night, near water) in the air over the grass. Only in the config file / /kjgrass ambient. */
    public boolean ambient = true;
    /** Trail: entities, players and dropped items flatten the grass they walk over (the trail they leave); stronger / faster / heavier = a wider area. (Called "trample" in the config file and in /kjgrass trample.) */
    public boolean trample = true;
    /** Seconds until the trail has stood up again. */
    public float recoverSeconds = 6.0f;

    // ---- distance / LOD (the detail levels follow the Grass distance setting, see tierBoundary)
    /** The furthest chunk that gets any grass at all; the game's own view distance caps it too. */
    public int renderChunks = 32;
    /**
     * "Close-up detail" (round 46, default 1.0 = as before): how far from the player the grass is drawn in full detail (LOD0, the heaviest level: about 3.5 times the vertices of LOD1 per column; in
     * the author's status lines it was 70 - 75 % of all the grass vertices). The radius of LOD0 is this x the old one; the farther levels stay where they were (every level is at least 16 blocks wider
     * than the one before). Lower = more frames per second on a weak graphics card, the grass farther than that is drawn by the next, lighter level.
     */
    public float nearDetail = 1.0f;
    /** The game's view distance in chunks (set by the manager every scan, not saved). */
    public transient int viewChunks = 32;

    /** old settings, only kept so that old config files still load */
    public int renderDistance = 128;
    public int nearDistance = 32;

    /** the furthest distance (blocks) at which anything is drawn */
    public float rangeBlocks() {
        return Math.max(2, Math.min(renderChunks, viewChunks)) * 16f;
    }

    /**
     * Where the detail levels change (blocks, distance of the nearest edge of a 16x16 column to the player). The distances are fractions of the
     * Grass distance setting (renderChunks), so the whole staircase grows and shrinks with the slider: at 32 chunks (512 blocks) LOD0 reaches 64 blocks
     * (4 chunks), LOD1 112 (7 chunks), LOD2 176 (11), LOD3 256 (16), LOD4 352 (22), then the imposter up to the end of the range.
     * LOD0..LOD2 draw every tuft (only the pixel mask gets coarser); the tufts of LOD3 / LOD4 / the imposter that are dropped shrink away slowly
     * over a long band that ends 4 blocks before the boundary (see WindCode.FADE), far from the player where a tuft is only a few pixels.
     * (A level is a disc of chunks: the bigger the radius, the rounder it is. LOD0 is never smaller than 20 blocks, and every level is at least 16 blocks wider than the one before.)
     * Round 23 note: closer boundaries (24 / 48 / 96 ...) with a dithered band around each of them were tried and judged "smoother but not pretty": back to these.
     */
    private static final float[] BOUND_FRAC = {0.125f, 0.21875f, 0.34375f, 0.5f, 0.6875f};
    /** where the wind detail (the wobble) starts to fade: fixed, it does not grow with the LOD0..LOD2 zones (so the cost of the wind in the shader does not grow either) */
    static final float WIND_LOD = 52f;
    private transient float[] boundCache;
    private transient int boundFor = -1;
    private transient float boundNear = -1.0f;

    public float tierBoundary(int i) {
        int rc = Math.max(4, renderChunks);
        float[] b = boundCache;
        if (b == null || boundFor != rc || boundNear != nearDetail) {
            b = new float[BOUND_FRAC.length];
            float prev = 0.0f;
            for (int k = 0; k < b.length; k++) {
                prev = Math.max(k == 0 ? 20.0f : prev + 16.0f, BOUND_FRAC[k] * rc * 16.0f * (k == 0 ? nearDetail : 1.0f));
                b[k] = prev;
            }
            boundCache = b;
            boundFor = rc;
            boundNear = nearDetail;
        }
        return b[Math.max(0, Math.min(b.length - 1, i))];
    }

    /** All grass shrinks back into the ground between these distances, so far chunks never visibly pop in. */
    public float fadeEnd() {
        return Math.max(24f, rangeBlocks() - 4f);
    }

    public float fadeStart() {
        return Math.max(fadeEnd() * 0.85f, fadeEnd() - 40f);
    }

    /** Draw the grass through the shader pack (Iris) with the mod's own wind. */
    public boolean shaderPackFallback = true;

    public record Opt(String key, String label, float min, float max, Function<GrassConfig, Float> get, BiConsumer<GrassConfig, Float> set) {
    }

    /** Every slider / command option. The settings screen and the /kjgrass command are generated from this list. */
    public static final List<Opt> OPTIONS = List.of(
            new Opt("density", "Density", 0.2f, 2.4f, c -> c.density / DENSITY_BASE, (c, v) -> c.density = v * DENSITY_BASE),
            new Opt("grasssize", "Grass size", 0.5f, 2f, c -> c.clumpSize, (c, v) -> c.clumpSize = v),
            new Opt("colorvar", "Color variation", 0f, 2f, c -> c.colorVariation, (c, v) -> c.colorVariation = v),
            new Opt("brightness", "Brightness", 0.5f, 1.5f, c -> c.brightness, (c, v) -> c.brightness = v),
            new Opt("height", "Height", 0.4f, 2.5f, c -> c.height, (c, v) -> c.height = v),
            new Opt("heightvar", "Height variation", 0f, 2f, c -> c.heightRandom, (c, v) -> c.heightRandom = v),
            new Opt("lean", "Lean", 0f, 2.5f, c -> c.lean / LEAN_BASE, (c, v) -> c.lean = v * LEAN_BASE),
            new Opt("curl", "Grass twist", 0f, 2.67f, c -> c.leafCurl / TWIST_BASE, (c, v) -> c.leafCurl = v * TWIST_BASE),
            new Opt("walltaper", "Wall tapering", 0f, 1f, c -> c.wallTaper, (c, v) -> c.wallTaper = v),
            new Opt("wind", "Wind strength", 0f, 2f, c -> c.windStrength / WIND_BASE, (c, v) -> c.windStrength = v * WIND_BASE),
            new Opt("windspeed", "Wind speed", 0f, 2f, c -> c.windSpeed / SPEED_BASE, (c, v) -> c.windSpeed = v * SPEED_BASE),
            new Opt("renderdist", "Grass distance (chunks)", 4f, 48f, c -> (float) c.renderChunks, (c, v) -> c.renderChunks = Math.round(v)),
            new Opt("neardetail", "Close-up detail", 0.3f, 1.5f, c -> c.nearDetail, (c, v) -> c.nearDetail = v),
            new Opt("groundmoss", "Ground moss", 0f, 1.5f, c -> c.groundMoss, (c, v) -> c.groundMoss = v),
            new Opt("recover", "Grass recovery (s)", 1f, 30f, c -> c.recoverSeconds, (c, v) -> c.recoverSeconds = v)
    );

    /**
     * The twist the shaders use for the slider value: the same as the slider up to 1.0 (the default looks as it always did), and 1.8 times steeper above it (2.0 -> 2.8),
     * so the top of the slider is a blade twisted like a screw and not only a little more than the default.
     */
    public float curlAmount() {
        final float c = clamp(leafCurl, 0.0f, 2.0f);
        return c <= 1.0f ? c : 1.0f + (c - 1.0f) * 1.8f;
    }

    /** the WindParams.z of the grass shaders: 1 = trail on, and 0.1 x the twist (curlAmount, at most 2.8) in the fraction (the shaders take both from this one number: WindCode.CURL; round 45: 0.2 -> 0.1) */
    public float windFlag() {
        return (trample ? 1.0f : 0.0f) + 0.1f * curlAmount();
    }

    /**
     * How differently the sheets of grass lean from one to the next, 0..2: it follows the Lean slider (Lean 1.0 = 0.80 since round 60: the default keeps the variety it had). 0 = every tuft leans the way the wind blows (the field looks combed);
     * at 1.0 some stand up, some tilt, some lie over (about one in eight), in all directions and each with its own stiffness against the wind.
     */
    public float leanScatter() {
        return clamp(lean / LEAN_SCATTER_REF, 0.0f, 2.0f);
    }

    /** the LodParams.w of the grass shaders: WIND_LOD (52) plus 0.2 x leanScatter() in the fraction (the shaders take both from this one number) */
    public float lodFlag() {
        return WIND_LOD + 0.2f * leanScatter();
    }

    public GrassConfig copy() {
        return GSON.fromJson(GSON.toJson(this), GrassConfig.class);
    }

    public void sanitize() {
        density = clamp(density, 0.1f, 4.0f);
        clumpSize = clamp(clumpSize, 0.3f, 3.0f);
        lean = clamp(lean, 0.0f, 7.6f);
        leafCurl = clamp(leafCurl, 0.0f, 2.0f);
        wallTaper = clamp(wallTaper, 0.0f, 1.0f);
        colorVariation = clamp(colorVariation, 0.0f, 2.0f);
        groundMoss = clamp(groundMoss, 0.0f, 1.5f);
        drawPreset = Math.max(0, Math.min(DrawPresets.COUNT, drawPreset));
        height = clamp(height, 0.2f, 3.0f);
        heightRandom = clamp(heightRandom, 0.0f, 3.0f);
        brightness = clamp(brightness, 0.3f, 1.6f);
        windStrength = clamp(windStrength, 0.0f, 7.0f);
        windSpeed = clamp(windSpeed, 0.0f, 4.0f);
        renderChunks = Math.max(4, Math.min(48, renderChunks));
        nearDetail = clamp(nearDetail, 0.3f, 1.5f);
        recoverSeconds = clamp(recoverSeconds, 0.5f, 60.0f);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static Path path() {
        return KJGrassClient.platform.configDir().resolve("kjgrass.json");
    }

    public static GrassConfig load() {
        GrassConfig cfg = new GrassConfig();
        try {
            Path p = path();
            if (Files.exists(p)) {
                GrassConfig read = GSON.fromJson(Files.readString(p), GrassConfig.class);
                if (read != null) {
                    if (read.configVersion < 3) {
                        // older files: the meaning of density / lean / wind / colour changed, so only keep the plain settings
                        cfg.enabled = read.enabled;
                        cfg.trample = read.trample;
                        cfg.recoverSeconds = read.recoverSeconds;
                        cfg.renderDistance = read.renderDistance;
                        cfg.nearDistance = read.nearDistance;
                        cfg.shaderPackFallback = read.shaderPackFallback;
                    } else {
                        cfg = read;
                        if (read.configVersion < 5 && read.nearDistance == 12) {
                            cfg.nearDistance = 24;   // the old default let the detail change right in front of the player
                        }
                        if (read.configVersion < 6 && cfg.nearDistance == 24) {
                            cfg.nearDistance = 32;   // 0.2.23: the shrinking of the tufts starts later, so the detail zone is a bit wider
                        }
                        if (read.configVersion < 10) {
                            cfg.heightRandom = read.heightRandom / 2.0f;   // 1.1.0: the Height variation scale doubled (the old 2 is the new 1), so a saved value keeps its look
                        }
                        if (read.configVersion < 9) {
                            cfg.colorVariation = read.colorVariation / 0.8f;   // 0.2.41: one Color variation slider (1 = the old 0.8), the Warm tone slider is gone
                        }
                        if (read.configVersion < 11) {
                            cfg.livingWindSync = true;   // the link to Living Wind is now on by default (trial builds saved it as off)
                        }
                        if (read.configVersion < 12) {
                            cfg.pixelStyle = true;   // round 66: the default is the Pixel grass again; a saved file of the Draw / Stylized trial builds is put on Pixel once (the Style button changes it back)
                        }
                    }
                }
            }
        } catch (Exception e) {
            KJGrassClient.LOGGER.warn("Could not read kjgrass.json, using defaults", e);
        }
        cfg.configVersion = 12;
        cfg.sanitize();
        cfg.save();
        return cfg;
    }

    public void save() {
        try {
            Files.writeString(path(), GSON.toJson(this));
        } catch (IOException e) {
            KJGrassClient.LOGGER.warn("Could not write kjgrass.json", e);
        }
    }
}
