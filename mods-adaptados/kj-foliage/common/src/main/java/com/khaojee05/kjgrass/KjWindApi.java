package com.khaojee05.kjgrass;

/**
 * A small, read-only window on the wind of KJ Grass for other mods (Windfall uses it by reflection, so the two mods stay
 * separate jars and each works without the other). Client thread only, cosmetic only; nothing here changes the game.
 * Keep the method names and signatures: other mods look them up by name. No Minecraft types are used on purpose.
 */
public final class KjWindApi {
    /** nanoTime of the last {@link #sample} call (shown in /kjgrass status: is Windfall really reading the wind?) */
    static volatile long lastRead = 0L;

    private KjWindApi() {
    }

    /** Version of this API (1). */
    public static int version() {
        return 1;
    }

    /**
     * True while the grass wind is running, i.e. while other mods (Windfall) should take their wind from here (round 51: there is no switch any more: the wind of this mod is the wind). False: use your own wind.
     */
    public static boolean active() {
        GrassConfig cfg = KJGrassClient.config;
        GrassManager m = KJGrassClient.manager;
        return cfg != null && m != null && cfg.enabled && m.windRunning();
    }

    /**
     * The wind at a place right now (the same formula the grass shader uses): {dirX, dirZ, gust, strength}.
     * dir = unit vector the wind blows towards (world x, z), gust = 0..1 (calm stretches 0, gust fronts 1),
     * strength = the wind strength of the grass settings x weather x time of day (1 = default, 0 = none).
     * Returns null when {@link #active()} is false.
     */
    public static double[] sample(double x, double z) {
        GrassManager m = KJGrassClient.manager;
        if (!active()) {
            return null;
        }
        lastRead = System.nanoTime();
        return m.windAt(x, z);
    }
}
