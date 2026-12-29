package com.khaojee05.kjgrass;

import java.lang.reflect.Method;

/**
 * Optional link to the Living Wind mod (on by default, but it only does anything when Living Wind is installed; switch "Follow Living Wind" /
 * {@link GrassConfig#livingWindSync}). Its CurseForge page lists Forge and NeoForge builds; wherever it is not installed the link just stays "not installed".
 * It reads ONLY Living Wind's public client API (class com.macatmovie.livingwind.api.ClientWindApi, static methods
 * hasWindState() and directionDegrees(), by reflection: no dependency, the two mods stay separate jars and each works without
 * the other). The direction of the grass wind then follows the direction of Living Wind's wind (eased, so it turns smoothly);
 * the strength, the gusts and the weather logic stay the grass's own. Client thread only, cosmetic only.
 * Living Wind's direction is a yaw (its wind pushes by (-sin d, +cos d), d = 0 blows towards south, +z); the grass uses a heading
 * (0 = north = -z, 90 = east = +x, the wind blows TOWARDS it), so heading = d + 180.
 */
final class LivingWindBridge {
    /** shown in /kjgrass status */
    static String state = "not installed";

    private static boolean looked = false;
    private static Method dirM;
    private static Method hasM;
    private static double heading = Double.NaN;
    private static long lastNanos = 0L;

    static boolean installed() {
        return KJGrassClient.platform.isModLoaded("livingwind") || KJGrassClient.platform.isModLoaded("livingwind_client");
    }

    /** The eased heading in degrees [0, 360), or NaN when the link is off or Living Wind has no wind to give (then the grass keeps its own direction). */
    static double heading() {
        return heading;
    }

    private static boolean link() {
        if (!looked) {
            looked = true;
            try {
                Class<?> c = Class.forName("com.macatmovie.livingwind.api.ClientWindApi", false, LivingWindBridge.class.getClassLoader());
                dirM = c.getMethod("directionDegrees");
                hasM = c.getMethod("hasWindState");
            } catch (Throwable t) {
                dirM = null;
                hasM = null;
            }
        }
        return dirM != null && hasM != null;
    }

    /** The heading for Living Wind's direction d (degrees). */
    static double headingOf(double d) {
        return ((d + 180.0) % 360.0 + 360.0) % 360.0;
    }

    /**
     * The fastest the grass wind may turn, in degrees per second. The gust crests are laid out along the wind direction, so a turn slides them sideways
     * (the further from the pivot of the pattern, see WindfallBridge.updatePivot, the faster: 0.6 degrees a second is about 2 blocks a second at the edge of what is drawn, a tenth of the speed
     * of a crest). Before round 45 this was 6 and the pattern turned about the world origin: far from it the gusts raced ("Follow Living Wind" was crazy fast).
     */
    static final double MAX_TURN = 0.6;
    /** the direction of Living Wind is low-pass filtered first (seconds): it evolves all the time, and every wobble of it would turn the whole pattern a little */
    static final double FILTER_SECONDS = 12.0;
    private static double filtered = Double.NaN;
    private static double turnPerSecond = 0.0;

    /** One step of easing from heading h towards target t (both [0, 360)) the short way round; dt in seconds. Eased near the target, capped by MAX_TURN far from it. */
    static double ease(double h, double t, double dt) {
        double diff = ((t - h + 540.0) % 360.0) - 180.0;
        double d = Math.max(0.0, dt);
        double step = diff * Math.min(1.0, d * 0.8);
        double cap = MAX_TURN * d;
        step = Math.max(-cap, Math.min(cap, step));
        return ((h + step) % 360.0 + 360.0) % 360.0;
    }

    /** Once per frame, before the wind direction is used. */
    static void update(GrassConfig cfg) {
        if (cfg == null || !installed()) {
            state = "not installed";
            heading = Double.NaN;
            filtered = Double.NaN;
            lastNanos = 0L;
            return;
        }
        if (!cfg.livingWindSync) {
            state = "off (the grass keeps its own direction)";
            heading = Double.NaN;
            filtered = Double.NaN;
            lastNanos = 0L;
            return;
        }
        if (!link()) {
            state = "on, but the API of Living Wind was not found (another version?)";
            heading = Double.NaN;
            return;
        }
        try {
            if (!((Boolean) hasM.invoke(null))) {
                state = "on, waiting for the wind of the world";
                heading = Double.NaN;
                filtered = Double.NaN;
                lastNanos = 0L;
                return;
            }
            double target = headingOf(((Float) dirM.invoke(null)).doubleValue());
            long now = System.nanoTime();
            double dt = lastNanos == 0L ? 0.0 : Math.min(0.25, (now - lastNanos) * 1.0e-9);
            lastNanos = now;
            // the target is low-pass filtered (exponential, the short way round), then the heading follows it at most MAX_TURN degrees a second
            if (Double.isNaN(filtered)) {
                filtered = target;
            } else {
                final double diff = ((target - filtered + 540.0) % 360.0) - 180.0;
                filtered = ((filtered + diff * (1.0 - Math.exp(-dt / FILTER_SECONDS))) % 360.0 + 360.0) % 360.0;
            }
            final double before = heading;
            heading = Double.isNaN(heading) ? filtered : ease(heading, filtered, dt);
            if (!Double.isNaN(before) && dt > 0.0) {
                final double d = ((heading - before + 540.0) % 360.0) - 180.0;
                turnPerSecond += (Math.abs(d) / dt - turnPerSecond) * Math.min(1.0, dt * 0.2);   // (smoothed, for the status line)
            }
            state = String.format("on, following Living Wind (heading %.0f, its direction %.0f, turning %.2f deg/s of at most %.1f)", heading, ((Float) dirM.invoke(null)).doubleValue(), turnPerSecond, MAX_TURN);
        } catch (Throwable t) {
            state = "on, but reading it failed: " + t;
            heading = Double.NaN;
        }
    }

    private LivingWindBridge() {
    }
}
