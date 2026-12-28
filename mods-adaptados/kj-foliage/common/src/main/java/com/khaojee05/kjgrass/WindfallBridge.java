package com.khaojee05.kjgrass;

import net.minecraft.client.Minecraft;

/**
 * Link to the Windfall mod. Since 0.2.23 the wind comes FROM the grass: Windfall asks {@link KjWindApi} (by reflection on
 * its side) for the direction and the gusts of the grass wind, so its leaves blow the same way the grass sways, and the
 * grass no longer takes Windfall's gust waves (two wind systems on top of each other made the grass jerk).
 * What is left here is the status text and the shader uniforms, which stay all zero: WfWind.z = 0 switches the old
 * "Windfall waves" branch of the wind code off, so the grass uses only its own wind.
 */
final class WindfallBridge {
    static final int MAX_WAVES = 3;
    /** the uniforms: WfWind (the wind direction, see update), then WfWave0 .. WfWave5 (4 floats each); the waves are never filled any more, always zero - except WfWave5.xy = U[24], U[25]: the pivot offsets (round 45, see updatePivot) */
    static final float[] U = new float[4 + MAX_WAVES * 8];
    static final String[] NAMES = {"WfWind", "WfWave0", "WfWave1", "WfWave2", "WfWave3", "WfWave4", "WfWave5"};
    /** shown in /kjgrass status */
    static String state = "not installed";

    static boolean installed() {
        return KJGrassClient.platform.isModLoaded("windfall");
    }

    /**
     * The one wind direction of the grass, as a heading in degrees (0 = north = -z, 90 = east = +x, clockwise; the wind blows TOWARDS it, the same
     * convention as Windfall)\. It never changes with time or place: {@link GrassConfig#windDirection} (default 90, Windfall's default), or the direction of Living Wind when that link is on (round 51: the Windfall
     * direction setting is not read any more, Windfall reads this wind).
     */
    static double headingDeg(GrassConfig cfg) {
        if (cfg == null) {
            return 90.0;
        }
        if (cfg.livingWindSync) {   // the optional link to Living Wind (off by default), see LivingWindBridge
            double lw = LivingWindBridge.heading();
            if (!Double.isNaN(lw)) {
                return lw;
            }
        }
        return cfg.windDirection;
    }

    // ---- round 45: THE PIVOT OF THE GUST PATTERN. The crests of the gusts are laid out along / across the wind from the position in the world (WindCode: along = dot(pos, wd),
    // across = dot(pos, sd)), so when the direction turns, the whole pattern turns about the point (0, 0) of the world (of the 4096 block cell the position is wrapped to): a place
    // d blocks from it slides by d x (the turn in radians) every second. Far from the origin that is hundreds of blocks per second: with "Follow Living Wind" the gusts raced (the author:
    // 'the wind is crazy fast, like many multipliers on top of each other'). Now the shaders add (WfWave5.x, WfWave5.y) to along / across, and these two numbers are chosen here so that
    // the pattern turns about a PIVOT near the camera instead: along / across at the pivot do not change when the wind turns. The pivot stays where it is while the camera is within
    // PIVOT_MOVE of it, then it moves to the camera with the pattern kept as it is at that moment (nothing jumps). Without a turn the offsets stay 0: the pattern is the old one.
    static final double PIVOT_MOVE = 48.0;
    private static volatile boolean pivotSet = false;
    private static volatile double pvx;
    private static volatile double pvz;
    private static double pivA;   // along of the pivot (the value the pattern keeps there)
    private static double pivB;   // across of the pivot

    private static double wrap4096(double v) {
        return v - 4096.0 * Math.floor(v / 4096.0);
    }

    /** v reduced to -2048 .. 2048 (the shortest way round a 4096 block cell) */
    private static double wrapDiff(double v) {
        return v - 4096.0 * Math.floor((v + 2048.0) / 4096.0);
    }

    /**
     * Round 46: the world coordinate v (blocks) as the wind shaders must see it: it is only known modulo 4096 (the shaders cannot hold the big coordinates of a far world), and of all the
     * values that fit, the one NEAREST TO THE PIVOT of the gust pattern (pvx / pvz, the wrapped position of the camera) is taken. Before, every chunk was wrapped to 0 .. 4096 on its own, so a chunk on the
     * other side of a multiple of 4096 than the player was 4096 blocks 'away' from the pivot: when the wind direction turned, its gusts slid past at (4096 x the turn) = tens of blocks a second while the
     * chunk next to it was normal (the author: 'one chunk the wind is bugged and very fast, the other chunk is normal'). Same as the old wrapping where there is no pivot yet.
     */
    static double nearX(double v) {
        return pivotSet ? pvx + wrapDiff(v - pvx) : wrap4096(v);
    }

    static double nearZ(double v) {
        return pivotSet ? pvz + wrapDiff(v - pvz) : wrap4096(v);
    }

    static float wrapNearX(double v) {
        return (float) nearX(v);
    }

    static float wrapNearZ(double v) {
        return (float) nearZ(v);
    }

    /** sets U[24], U[25] (= WfWave5.xy): the offsets of along / across for the wind direction (wx, wz) (unit vector, as in U[0], U[1]) */
    static void updatePivot(Minecraft mc, double wx, double wz) {
        final double sx = -wz;
        final double sz = wx;
        if (mc != null && mc.player != null) {
            final double cx = wrap4096(mc.player.getX());
            final double cz = wrap4096(mc.player.getZ());
            if (!pivotSet) {
                pivotSet = true;
                pvx = cx;
                pvz = cz;
                pivA = cx * wx + cz * wz;
                pivB = cx * sx + cz * sz;
            } else {
                final double dx = wrapDiff(cx - pvx);   // (round 46: the true way the camera went, also across a multiple of 4096)
                final double dz = wrapDiff(cz - pvz);
                if (dx * dx + dz * dz > PIVOT_MOVE * PIVOT_MOVE) {
                    // the pattern at the new pivot is what it is now there: along = (p' - p) . wd + A0 ... (the offsets do not change at this moment)
                    pivA += dx * wx + dz * wz;
                    pivB += dx * sx + dz * sz;
                    pvx = cx;
                    pvz = cz;
                }
            }
        }
        if (!pivotSet) {
            U[24] = 0.0f;
            U[25] = 0.0f;
            return;
        }
        U[24] = (float) (pivA - (pvx * wx + pvz * wz));
        U[25] = (float) (pivB - (pvx * sx + pvz * sz));
    }

    /** Updates the status text and the wind direction in the shader uniform WfWind (xy = direction, z = 0.25: "direction given"; WfWave5.xy = the offsets of the pivot, see updatePivot; the other Windfall wave uniforms stay zero). */
    static void update(Minecraft mc, GrassConfig cfg, float tickDelta) {
        LivingWindBridge.update(cfg);
        double h = Math.toRadians(headingDeg(cfg));
        U[0] = (float) Math.sin(h);
        U[1] = (float) -Math.cos(h);
        U[2] = 0.25f;
        U[3] = 0.0f;
        updatePivot(mc, Math.sin(h), -Math.cos(h));
        if (!installed()) {
            state = "not installed";
        } else {
            boolean reading = KjWindApi.lastRead != 0L && System.nanoTime() - KjWindApi.lastRead < 3_000_000_000L;
            state = reading ? "on, Windfall is reading the grass wind"
                    : "installed, but Windfall has not read the wind (in a world? use the Windfall of this package)";
        }
    }

    private WindfallBridge() {
    }
}
