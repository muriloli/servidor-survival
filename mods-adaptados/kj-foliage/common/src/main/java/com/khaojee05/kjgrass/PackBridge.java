package com.khaojee05.kjgrass;

import com.mojang.blaze3d.pipeline.RenderPipeline;

import java.lang.reflect.Method;

/**
 * Shader packs (Iris 26.3): Iris has an API (IrisApi#assignPipeline, API 0.3) that tells it which program of the pack draws a pipeline of another mod.
 * The grass pipeline of the pack mode is assigned to the pack's cutout terrain program; Iris then draws it into the pack's own buffers, lit and shadowed by the pack.
 */
final class PackBridge {
    private static boolean tried = false;
    private static boolean ok = false;
    static String state = "not tried";

    private PackBridge() {
    }

    /** true when Iris draws the grass pipeline with the pack's program (assigned once) */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean available() {
        if (!tried) {
            tried = true;
            try {
                KjGpu.packFormat();   // the layout (and the vertex size) must be fixed before any column is built
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object instance = api.getMethod("getInstance").invoke(null);
                Class<?> program = Class.forName("net.irisshaders.iris.api.v0.IrisProgram");
                Method assign = api.getMethod("assignPipeline", RenderPipeline.class, program);
                assign.invoke(instance, KjGpu.packGrass(), Enum.valueOf((Class<Enum>) program, "TERRAIN_CUTOUT"));
                assign.invoke(instance, KjGpu.packPlant(), Enum.valueOf((Class<Enum>) program, "TERRAIN_CUTOUT"));
                ok = true;
                state = "grass and plants assigned to the pack's terrain program";
            } catch (Throwable t) {
                ok = false;
                state = "not available: " + t;
                KJGrassClient.LOGGER.warn("KJ Foliage: shader pack mode is not available ({})", t.toString());
            }
        }
        return ok;
    }
}
