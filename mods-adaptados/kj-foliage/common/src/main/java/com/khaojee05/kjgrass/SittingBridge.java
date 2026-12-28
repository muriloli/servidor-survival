package com.khaojee05.kjgrass;

import java.lang.reflect.Field;

/**
 * Optional compatibility with the Fabric mod SittingPlus, found by its mod id, no dependency (reflection, the two mods stay separate jars).
 * 26.3 only asks one thing: is a sit animation playing for the local player (the grass round a sitting body is pressed flat, see TrailField.stampBody).
 * The 1.21.1 build also lifts the grass with the lowered view; the 26.3 renderer takes its matrices from the game, so there is nothing to lift here.
 * Client thread only, cosmetic only.
 */
final class SittingBridge {
    /** shown in /kjgrass status */
    static String state = "not installed";

    private static boolean looked = false;
    private static Field animF;       // SittingPlusClient.sitAnimationPlayer (private static; not null while the sit animation plays)

    static boolean installed() {
        return KJGrassClient.platform.isModLoaded("sittingplus");
    }

    private static boolean link() {
        if (!looked) {
            looked = true;
            try {
                ClassLoader cl = SittingBridge.class.getClassLoader();
                Class<?> client = Class.forName("com.saltywater.sittingplus.SittingPlusClient", false, cl);
                animF = client.getDeclaredField("sitAnimationPlayer");
                animF.setAccessible(true);
            } catch (Throwable t) {
                animF = null;
            }
        }
        return animF != null;
    }

    /** Round 24b: a sit animation of SittingPlus is playing for the LOCAL player (its animation player is not null). The grass round a sitting body is pressed flat (TrailField.stampBody). */
    static boolean playing() {
        if (!installed() || !link()) {
            return false;
        }
        try {
            return animF.get(null) != null;
        } catch (Throwable t) {
            return false;
        }
    }

}
