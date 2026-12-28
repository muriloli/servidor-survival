package com.khaojee05.kjgrass;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.OptionalDouble;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * The loader-neutral heart of the mod (Minecraft 26.3). The loader modules (fabric / neoforge / forge) only call the hooks below from their own events:
 * {@link #init}, {@link #onResourceReload}, {@link #onClientTick}, {@link #registerCommands}, and one of the two ways to draw:
 * <ul>
 * <li>{@link #onMainPrepare} + {@link #onMainDraw}: Fabric and Forge, from LevelRendererMixin (before the main pass / inside it, after the opaque terrain);</li>
 * <li>{@link #renderInOwnPass}: the fallback when that mixin is not active: a pass of our own on the main target, opened after the main pass (too late for shader packs);</li>
 * <li>{@link #onPrepare} (while no pass is open) + {@link #onDraw} (inside the main pass, after the opaque blocks): NeoForge.</li>
 * </ul>
 * and register {@link #openSettingsKey}.
 */
public final class KJGrassClient {
    public static final String MOD_ID = "kjgrass";
    public static final Logger LOGGER = LoggerFactory.getLogger("KJ Grass");

    public static Platform platform;
    public static GrassConfig config;
    public static GrassManager manager;
    public static TrailField trail;
    public static AmbientField ambient;
    public static ImpactField impact;

    /** the key that opens the settings (unbound by default); the loader module registers it with the game */
    public static KeyMapping openSettingsKey;

    private KJGrassClient() {
    }

    /** the key category of the mod: the id (kjgrass:main); the loader makes the category object in the way its API wants */
    public static Identifier keyCategoryId() {
        return Identifier.fromNamespaceAndPath(MOD_ID, "main");
    }

    /** First call of the loader module (on the client). {@code category} = the key category (see {@link #keyCategoryId}) made by the loader. */
    public static void init(Platform p, KeyMapping.Category category) {
        platform = p;
        config = GrassConfig.load();
        trail = new TrailField();
        ambient = new AmbientField();
        impact = new ImpactField();
        manager = new GrassManager();
        openSettingsKey = new KeyMapping("key.kjgrass.config", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), category);
    }

    /** the grass colour follows the active resource pack: read its grass texture on every (re)load, then rebuild */
    public static void onResourceReload(ResourceManager resourceManager) {
        PackTint.reload(resourceManager);
        GroundBlend.reload();
        if (manager != null) {
            manager.markAllDirty();
            manager.plants.markAllDirty();   // new resource pack = new plant models / textures
        }
    }

    /** the end of every client tick */
    public static void onClientTick(Minecraft client) {
        while (openSettingsKey.consumeClick()) {
            if (client.gui.screen() == null) {
                client.gui.setScreen(new GrassConfigScreen(null));
            }
        }
        trail.init();
        trail.tick(client, config);
        manager.tick(client, config);
        manager.plants.tick(client, config);
        ambient.tick(client, config);
    }

    /** Writes everything the frame needs to the GPU. No render pass may be open. */
    public static void onPrepare(CameraRenderState camera) {
        if (manager != null) {
            try {
                manager.prepare(camera);
            } catch (Throwable t) {
                failed("prepare", t);
            }
        }
    }

    /** Draws what {@link #onPrepare} left, into a pass that is open on the main colour + depth target (after the opaque blocks). */
    public static void onDraw(RenderPass pass) {
        if (manager != null) {
            try {
                manager.draw(pass);
            } catch (Throwable t) {
                failed("draw", t);
            }
        }
    }

    private static volatile long mainPrepareNanos = 0L;
    private static volatile long mainDrawNanos = 0L;

    /** Fabric / Forge, mixin: called right before the main pass is opened (see LevelRendererMixin). */
    public static void onMainPrepare(CameraRenderState camera) {
        if (manager == null || config == null || !config.enabled) {
            return;
        }
        mainPrepareNanos = System.nanoTime();
        onPrepare(camera);
    }

    /** Fabric / Forge, mixin: called inside the main pass, right after the opaque terrain. Draws only when {@link #onMainPrepare} ran for this frame. */
    public static void onMainDraw(RenderPass pass) {
        long now = System.nanoTime();
        if (now - mainPrepareNanos > 1_000_000_000L) {
            return;   // no prepare in front of it (the other injection is missing): the render pass of our own does the whole frame
        }
        mainDrawNanos = now;
        onDraw(pass);
    }

    /** true while the grass is drawn inside the main pass by the mixin (then {@link #renderInOwnPass} has nothing to do) */
    public static boolean mainHookActive() {
        return System.nanoTime() - mainDrawNanos < 1_000_000_000L;
    }

    /**
     * Prepares the frame, then draws it in a render pass of our own on the main target (colour + depth, nothing cleared). For loaders that have no hook inside
     * the main pass. Call it right after the main pass has been closed (so the opaque world and its depth are there).
     */
    public static void renderInOwnPass(RenderTarget target, CameraRenderState camera) {
        if (manager == null || config == null || !config.enabled || mainHookActive()) {
            return;
        }
        onPrepare(camera);
        if (!manager.hasFrame()) {
            return;
        }
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "KJ Foliage", target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
            manager.draw(pass);
        } catch (Throwable t) {
            failed("render pass", t);
        }
    }

    private static long lastFail = 0L;

    /** a render error must never crash the game: the first ones are logged (with the stack), then one line every 10 s at most */
    private static void failed(String what, Throwable t) {
        long now = System.nanoTime();
        if (now - lastFail > 10_000_000_000L || lastFail == 0L) {
            lastFail = now;
            LOGGER.error("KJ Foliage: {} failed (the mod draws nothing this frame)", what, t);
        }
        if (manager != null) {
            manager.noteRenderError(what + ": " + t);
        }
    }

    /**
     * The /kjgrass command, for any command source (Fabric's client commands, or the client commands of Forge / NeoForge).
     * {@code feedback} writes a line to the chat of the player.
     */
    public static <S> void registerCommands(CommandDispatcher<S> dispatcher, BiConsumer<CommandContext<S>, String> feedback) {
        LiteralArgumentBuilder<S> root = LiteralArgumentBuilder.literal("kjgrass");

        // one sub-command per option, generated from the same list the settings screen uses
        for (GrassConfig.Opt opt : GrassConfig.OPTIONS) {
            root.then(LiteralArgumentBuilder.<S>literal(opt.key()).then(
                    RequiredArgumentBuilder.<S, Float>argument("value", FloatArgumentType.floatArg(opt.min(), opt.max())).executes(c -> {
                        float v = FloatArgumentType.getFloat(c, "value");
                        opt.set().accept(config, v);
                        applyConfig();
                        feedback.accept(c, "KJ Grass: " + opt.label() + " = " + opt.get().apply(config));
                        return 1;
                    })));
        }
        root.then(LiteralArgumentBuilder.<S>literal("enabled").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    config.enabled = BoolArgumentType.getBool(c, "on");
                    applyConfig();
                    feedback.accept(c, "KJ Grass: " + (config.enabled ? "on" : "off"));
                    return 1;
                })));
        // the trail the walking entities leave in the grass (the old name "trample" still works)
        for (String trailName : new String[] {"trail", "trample"}) {
            root.then(LiteralArgumentBuilder.<S>literal(trailName).then(
                    RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                        config.trample = BoolArgumentType.getBool(c, "on");
                        applyConfig();
                        feedback.accept(c, "KJ Grass: trail " + (config.trample ? "on" : "off"));
                        return 1;
                    })));
        }
        root.then(LiteralArgumentBuilder.<S>literal("ambient").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    config.ambient = BoolArgumentType.getBool(c, "on");
                    config.sanitize();
                    config.save();
                    feedback.accept(c, "KJ Grass: grass bits / pollen / fireflies " + (config.ambient ? "on" : "off"));
                    return 1;
                })));
        // the grass plants of the game / the resource pack: false (default) = hidden, the tufts are the grass; true = drawn as the pack made them
        for (String packName : new String[] {"packgrass", "resourcepackgrass"}) {
            root.then(LiteralArgumentBuilder.<S>literal(packName).then(
                    RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                        config.packGrass = BoolArgumentType.getBool(c, "on");
                        applyConfig();
                        feedback.accept(c, "KJ Grass: resource pack grass " + (config.packGrass ? "shown (the pack's grass plants are drawn on the tufts)" : "hidden (the tufts are the grass)"));
                        return 1;
                    })));
        }
        for (String windName : new String[] {"windon", "plantwind", "plantswind"}) {
            root.then(LiteralArgumentBuilder.<S>literal(windName).then(
                    RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                        config.windOn = BoolArgumentType.getBool(c, "on");
                        applyConfig();
                        feedback.accept(c, "KJ Grass: wind " + (config.windOn ? "on (the mod's wind moves the grass and the plants, in place of the shader pack's)" : "off (the grass stands still, the game / the shader pack draws the plants)"));
                        return 1;
                    })));
        }
        root.then(LiteralArgumentBuilder.<S>literal("wetgrass").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    config.wetGrass = BoolArgumentType.getBool(c, "on");
                    applyConfig();
                    feedback.accept(c, "KJ Grass: wet grass " + (config.wetGrass ? "on (in the rain: a little darker colour without a shader pack, a leaning normal in a shader pack)" : "off (the mod does nothing for the rain; what is still wet is the shader pack's own)"));
                    return 1;
                })));
        for (String modName : new String[] {"modplants", "modplantwind", "othermods"}) {
            root.then(LiteralArgumentBuilder.<S>literal(modName).then(
                    RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                        config.modPlantWind = BoolArgumentType.getBool(c, "on");
                        applyConfig();
                        feedback.accept(c, "KJ Grass: wind on other mods' plants " + (config.modPlantWind ? "on (the plants of other mods move with the wind of this mod)" : "off (only the plants of Minecraft get the wind of this mod)"));
                        return 1;
                    })));
        }
        root.then(LiteralArgumentBuilder.<S>literal("bench").executes(c -> {
            Bench.start();
            feedback.accept(c, "KJ Grass: bench started (about a minute): stand still where the frame rate is bad, grass in view");
            return 1;
        }));
        root.then(LiteralArgumentBuilder.<S>literal("biomeplants").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    config.biomePlants = BoolArgumentType.getBool(c, "on");
                    applyConfig();
                    feedback.accept(c, "KJ Grass: biome plants " + (config.biomePlants ? "on (purslane, yucca, wild ginger, jungle leaf, alocasia, reeds)" : "off"));
                    return 1;
                })));
        root.then(LiteralArgumentBuilder.<S>literal("texture").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    config.texMesh = BoolArgumentType.getBool(c, "on");
                    applyConfig();
                    feedback.accept(c, "KJ Grass: textured tufts " + (config.texMesh ? "on (few quads)" : "off (one quad per pixel)"));
                    return 1;
                })));
        // who leaves a trail right now (type, distance, height, and why not): to find a trail nobody walks
        root.then(LiteralArgumentBuilder.<S>literal("trailinfo").executes(c -> {
            for (String line : trail.describe(Minecraft.getInstance())) {
                feedback.accept(c, line);
            }
            return 1;
        }));
        root.then(LiteralArgumentBuilder.<S>literal("blockrebuild").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    rebuildOnBlock = BoolArgumentType.getBool(c, "on");
                    feedback.accept(c, "KJ Grass: test switch, rebuild on block changes " + (rebuildOnBlock ? "on (normal)" : "off (the grass does not change when a block is broken or placed)"));
                    return 1;
                })));
        root.then(LiteralArgumentBuilder.<S>literal("gui").executes(c -> {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> mc.gui.setScreen(new GrassConfigScreen(null)));
            return 1;
        }));
        root.then(LiteralArgumentBuilder.<S>literal("status").executes(c -> {
            feedback.accept(c, "KJ Grass: " + manager.status());
            return 1;
        }));
        root.then(LiteralArgumentBuilder.<S>literal("colorinfo").executes(c -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) {
                feedback.accept(c, "KJ Grass: join a world first");
                return 1;
            }
            feedback.accept(c, "KJ Grass colour: " + GrassBlocks.describe(mc.level, mc.player.blockPosition()));
            return 1;
        }));
        root.then(LiteralArgumentBuilder.<S>literal("debugdecor").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    GrassMeshBuilder.debugDecor = BoolArgumentType.getBool(c, "on");
                    manager.markAllDirty();
                    feedback.accept(c, "KJ Grass: debug colours " + (GrassMeshBuilder.debugDecor ? "on (grass bush = orange, clover = blue, every flower = yellow; not saved)" : "off"));
                    return 1;
                })));
        // round 21: the fail-safe. debugfail on = every grass column build throws (the game's own grass should come back after about 10 s); off = builds work again; retry = end the fail-safe
        root.then(LiteralArgumentBuilder.<S>literal("debugfail").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    GrassManager.forceFail = BoolArgumentType.getBool(c, "on");
                    manager.markAllDirty();
                    feedback.accept(c, "KJ Grass: forced build failure " + (GrassManager.forceFail ? "ON (every grass column fails; the fail-safe should show the game's grass in about 10 s; not saved)" : "off (/kjgrass retry to build again)"));
                    return 1;
                })));
        // round 28: /kjgrass frames writes the last ~900 shader pack frames (what the mod did in each) to logs/kjgrass-frames.csv: break a block, see the blink, run it, send the file
        root.then(LiteralArgumentBuilder.<S>literal("frames").executes(c -> {
            feedback.accept(c, "KJ Grass: frame recorder written to " + manager.dumpFrames());
            return 1;
        }));
        // round 28: for finding the blink of the shader pack mode. firstframe off = a rebuilt column is shown in its rest pose until its first wind job (how it was); on = the worker that builds it bends it first
        root.then(LiteralArgumentBuilder.<S>literal("firstframe").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    GrassManager.workerFirstFrame = BoolArgumentType.getBool(c, "on");
                    feedback.accept(c, "KJ Grass: first wind frame made by the building worker: " + (GrassManager.workerFirstFrame ? "ON (default)" : "off (a rebuilt column stands straight for a few frames; not saved)"));
                    return 1;
                })));
        // round 30: the wind of the shader pack mode on the GPU (PackGpu). off = the CPU wind of PackWind (what rounds 16 to 29 had); on (default) = transform feedback, the same as 1.21.1.
        // Every column is rebuilt for the mode that is on. Not saved.
        root.then(LiteralArgumentBuilder.<S>literal("gpuwind").then(
                RequiredArgumentBuilder.<S, Boolean>argument("on", BoolArgumentType.bool()).executes(c -> {
                    boolean on = BoolArgumentType.getBool(c, "on");
                    if (manager != null) {
                        manager.setGpuWind(on);
                    } else {
                        PackGpu.wanted = on;
                        PackGpu.failed = false;
                    }
                    feedback.accept(c, "KJ Grass: the wind of the shader pack mode on the GPU: " + (on ? "ON (default), the columns are rebuilt" : "off (CPU wind), the columns are rebuilt")
                            + ". State: " + PackGpu.state);
                    return 1;
                })));
        // round 22: tries the shock waves without TNT. /kjgrass wave <kind 0..7> [strength 0.05..0.97]: a wave starts 6 blocks in front of the player.
        // kinds: 0 soft landing, 1 hard landing, 2 slam, 3 small blast, 4 medium blast (creeper / TNT), 5 large blast, 6 huge blast, 7 stomp of a heavy mob
        root.then(LiteralArgumentBuilder.<S>literal("wave").then(
                RequiredArgumentBuilder.<S, Integer>argument("kind", IntegerArgumentType.integer(0, 7)).executes(c -> {
                    int kind = IntegerArgumentType.getInteger(c, "kind");
                    testWave(kind, 0.7f);
                    feedback.accept(c, "KJ Grass: shock wave, kind " + kind + ", strength 0.7 (6 blocks in front of you).");
                    return 1;
                }).then(RequiredArgumentBuilder.<S, Float>argument("strength", FloatArgumentType.floatArg(0.05f, 0.97f)).executes(c -> {
                    int kind = IntegerArgumentType.getInteger(c, "kind");
                    float strength = FloatArgumentType.getFloat(c, "strength");
                    testWave(kind, strength);
                    feedback.accept(c, "KJ Grass: shock wave, kind " + kind + ", strength " + strength + " (6 blocks in front of you).");
                    return 1;
                }))));
        root.then(LiteralArgumentBuilder.<S>literal("retry").executes(c -> {
            manager.retry();
            feedback.accept(c, "KJ Grass: building the grass again");
            return 1;
        }));
        root.then(LiteralArgumentBuilder.<S>literal("reload").executes(c -> {
            config = GrassConfig.load();
            manager.markAllDirty();
            manager.plants.markAllDirty();
            feedback.accept(c, "KJ Grass: config reloaded");
            return 1;
        }));
        root.executes(c -> {
            feedback.accept(c, "KJ Grass settings: /kjgrass gui. Other: /kjgrass <option> <value>, trail|enabled|texture|ambient|packgrass|windon|modplants|wetgrass|biomeplants <true|false>, status, colorinfo, debugdecor <true|false>, reload");
            return 1;
        });
        dispatcher.register(root);
    }

    private static void applyConfig() {
        config.sanitize();
        config.save();
        manager.markAllDirty();
    }

    /** a test switch (/kjgrass blockrebuild false): block changes do not rebuild the grass and the plants; not saved, true again at every start */
    static volatile boolean rebuildOnBlock = true;
    /** when the last block change reached the mod (System.nanoTime; 0 = none yet): the frame recorder shows how long ago a block was changed in every frame */
    static volatile long lastBlockChangeNanos = 0L;

    /** /kjgrass wave: a shock wave 6 blocks in front of the player, to look at the kinds */
    private static void testWave(int kind, float strength) {
        Minecraft mc = Minecraft.getInstance();
        if (impact == null || mc.player == null) {
            return;
        }
        double yaw = Math.toRadians(mc.player.getYRot());
        impact.add(kind, mc.player.getX() - Math.sin(yaw) * 6.0, mc.player.getZ() + Math.cos(yaw) * 6.0, strength);
    }

    /** Called by ExplosionMixin when the explosion packet is handled (on the game thread): a shock wave runs out through the grass. */
    public static void onExplosion(double x, double y, double z, float power) {
        Minecraft mc = Minecraft.getInstance();
        if (impact == null || config == null || !config.enabled || !config.trample || mc.level == null || mc.player == null) {
            return;
        }
        double dx = x - mc.player.getX();
        double dz = z - mc.player.getZ();
        if (dx * dx + dz * dz > 120.0 * 120.0) {
            return;   // too far to be seen
        }
        impact.explosion(mc.level, x, y, z, power);
    }

    /** Called by WorldMixin whenever a block changes on the client world. */
    public static void onBlockChanged(Level world, BlockPos pos) {
        lastBlockChangeNanos = System.nanoTime();
        if (manager != null && rebuildOnBlock) {
            manager.markDirtyAt(pos);
            manager.plants.markDirtyAt(pos);
        }
    }
}
