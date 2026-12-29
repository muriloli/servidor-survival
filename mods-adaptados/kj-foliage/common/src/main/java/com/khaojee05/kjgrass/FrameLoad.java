package com.khaojee05.kjgrass;

/**
 * Round 72: how hard the game is working right now. On a weak machine the mesh builders (two grass + two plant workers) fight the game's own threads for the same cores,
 * so a low frame rate got lower still while the grass was being built. The builders ask {@link #cap} how many columns they may have in flight: all of them while the game runs
 * at 20 fps or better (nothing changes on a normal machine), half below 20 fps, one below 10 fps. The grass then appears a little later, but it looks exactly the same.
 */
final class FrameLoad {
    private static long last = 0L;
    /** smoothed time between two frames, in milliseconds */
    private static volatile double ema = 16.0;

    private FrameLoad() {
    }

    /** call once per frame (any thread that draws) */
    static void frame() {
        long now = System.nanoTime();
        if (last != 0L) {
            double ms = (now - last) / 1.0e6;
            if (ms < 1000.0) {      // a pause (menu, loading screen, world change) is not a frame time
                ema += (Math.min(ms, 500.0) - ema) * 0.1;
            }
        }
        last = now;
        Bench.frame();
    }

    /** the number of columns that may be building at once, for a normal limit of {@code base} */
    static int cap(int base) {
        double e = ema;
        if (e > 100.0) {
            return 1;
        }
        if (e > 50.0) {
            return Math.max(1, base / 2);
        }
        return base;
    }

    /** smoothed frame time in ms (for the status line) */
    static double frameMs() {
        return ema;
    }
}
