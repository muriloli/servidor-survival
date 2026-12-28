package com.khaojee05.kjgrass;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps one grass mesh per chunk column, rebuilds them on worker threads, and draws them with the wind shader.
 * <p>
 * Per frame the loader hook calls {@link #prepare} (all buffer / texture writes, no render pass open) and then {@link #draw} (inside a pass).
 */
public final class GrassManager {
    private static final class Column {
        final int cx;
        final int cz;
        int tier = -1;
        int neighbourMask = 0;
        boolean building = false;
        /** failed builds in a row; at 3 the column gives up until its blocks change (dirty) or its tier / neighbours change (gaveKey) */
        int fails = 0;
        boolean gaveUp = false;
        long gaveKey = 0L;
        boolean dirty = false;
        boolean settled = false;
        boolean removed = false;
        long builtAtTick = 0;
        /** the tick this column was created: the fail-safe judges "nothing built" by how long the columns have been waiting, not by how long the world has been open */
        long bornTick = 0;
        GpuBuffer vb;
        int minY;
        int maxY;
        int vertices;
        double camDist2;
        double minEff;
        // shader-pack wind: the rest pose (28 byte vertices) and the pack vertices (32 bytes) that are bent on a worker thread and written to vb
        ByteBuffer rest;
        ByteBuffer anim;
        java.util.concurrent.Future<?> animJob;
        ByteBuffer animJobBuf;
        long lastAnimNanos;
        /** when the running wind job was started (System.nanoTime), to measure how long a wind frame takes from start to the GPU */
        long jobStart;
        /** shader-pack wind: how overdue the next wind frame of this column is (1 = due now), the order the jobs are started in (see animatePack) */
        float windPri;
        /** shader-pack wind on the GPU (PackGpu): the rest pose in OpenGL objects, and the OpenGL id of vb, the buffer the animated vertices are written to (null / 0 = CPU wind) */
        PackGpu.Src src;
        int outHandle;
        /** the GPU wind has bent this column at least once (a column out of the wind range is bent once, then keeps that pose) */
        boolean gpuBent;

        Column(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }

        boolean hasMesh() {
            return vb != null;
        }

        void freeMesh() {
            if (vb != null) {
                vb.close();
                vb = null;
            }
            // (a running or waiting wind job is not cancelled: a job cancelled before it started never ran its finally, so windJobs was never counted down and,
            // after a few of them, no wind job was started any more. It finishes on the old buffers, which nobody else uses.)
            animJob = null;
            animJobBuf = null;
            rest = null;
            anim = null;
            if (src != null) {
                src.close();
                src = null;
            }
            outHandle = 0;
            gpuBent = false;
        }
    }

    private record Done(Column column, int tier, int mask, GrassMeshBuilder.Result result, boolean failed, boolean pack, boolean bent) {
    }

    /**
     * What a worker needs to make the FIRST wind frame of a column it has just built (shader pack mode): the wind, the camera and the trample map of the last frame.
     * A rebuilt column (a block was broken, a level of detail changed) used to be shown in its rest pose, straight and untrampled, until its first wind job had run and been
     * written (2 to 4 frames) while the grass round it swayed: every column touched by a broken block snapped, and the blink of the area was that snap. Now the worker that builds
     * the mesh also bends it, with the wind of the latest frame (plus the time since), so a new mesh is shown already in the pose of the grass round it.
     */
    record PackSnap(double camX, double camZ, float seconds, float strength, float lean, float wdx, float wdz, boolean dirGiven, float kAlong, float kAcross,
                    float curl, float scatter, byte[] trail, float[] imp, long nanos) {
    }

    volatile PackSnap packSnap = null;
    /** /kjgrass firstframe on|off (debug, not saved): the worker that builds a mesh also bends it */
    static volatile boolean workerFirstFrame = true;

    /** the wind of one column from the snapshot (any thread); null while there is no snapshot yet */
    PackWind.Params snapParams(int cx, int cz, boolean grass) {
        PackSnap s = packSnap;
        if (s == null || !workerFirstFrame) {
            return null;
        }
        float late = Math.max(0.0f, Math.min(0.25f, (System.nanoTime() - s.nanos()) * 1.0e-9f));
        return new PackWind.Params(s.seconds() + late, s.strength(), s.lean(), s.wdx(), s.wdz(), s.dirGiven(), s.kAlong(), s.kAcross(),
                WindfallBridge.wrapNearX(cx * 16.0), WindfallBridge.wrapNearZ(cz * 16.0),
                (float) (cx * 16.0 - s.camX()), (float) (cz * 16.0 - s.camZ()), GrassConfig.WIND_LOD, s.trail(),
                grass ? s.curl() : 0.0f, grass ? s.scatter() : 0.0f, ImpactField.aged(s.imp(), late));
    }

    /** the shock waves for a wind job started now: the ages of the events plus the time the job needs until its frame is shown (null while no event is alive) */
    float[] impactForJob() {
        return ImpactField.snapshot((float) latencyEma);
    }

    private final Map<Long, Column> columns = new HashMap<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private final Set<Long> dirtyQueue = ConcurrentHashMap.newKeySet();
    // ---- build failures (round 21): a column whose mesh cannot be built used to be retried for ever and said nothing; now it is logged, counted and, if it keeps failing, the game's own grass comes back
    /** how many column builds have failed since the game started (grass columns and plant columns) */
    static final AtomicInteger buildFails = new AtomicInteger();
    static volatile String lastBuildError = "none";
    /** /kjgrass debugfail on: every grass column build throws (to see the fail-safe work) */
    static volatile boolean forceFail = false;
    /** the fail-safe has switched the mod's grass off for this world: the game's own grass, ferns and plants are shown, nothing of the mod is drawn (/kjgrass retry or a new world ends it) */
    static volatile boolean safeMode = false;
    private long worldTick0 = 0L;
    private static final long SAFE_MAJORITY_TICKS = 200L;      // 10 s in the world: most of the columns have given up
    private static final long SAFE_NOTHING_TICKS = 600L;       // 30 s in the world: not one column has been built

    /** logs the first three failures with the stack trace, then every 100th; keeps the last one for /kjgrass status */
    static void recordFailure(String what, Throwable t) {
        int n = buildFails.incrementAndGet();
        String why = (t instanceof OutOfMemoryError ? "out of memory (give the game more RAM) - " : "") + t.getClass().getSimpleName() + ": " + t.getMessage();
        lastBuildError = what + " - " + why;
        if (n <= 3) {
            KJGrassClient.LOGGER.warn("KJ Foliage: a {} column failed to build ({} so far)", what, n, t);
        } else if (n % 100 == 0) {
            KJGrassClient.LOGGER.warn("KJ Foliage: {} column builds have failed so far; the last: {}", n, lastBuildError);
        }
    }

    /** /kjgrass retry: ends the fail-safe and builds again */
    public void retry() {
        safeMode = false;
        worldTick0 = tickCounter;
        markAllDirty();
    }

    // ---- round 72: the CPU side of a weak machine
    /** mesh worker threads (the plants have as many): 2 from 8 logical processors up, 1 below that; with 4 processors two grass + two plant workers + the game's own threads used every core */
    static final int WORKERS = Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors() / 4));
    /** columns that may be building at the same time (6 with two workers, as before) */
    static final int MAX_IN_FLIGHT = WORKERS * 3;
    /** per frame, the render thread uploads at least one finished column, then more only while the time spent on uploads stays under this (it was a fixed 4 columns whatever their size) */
    static final long UPLOAD_BUDGET_NANOS = 2_500_000L;
    static final int UPLOAD_MAX = 8;

    private final ExecutorService pool = Executors.newFixedThreadPool(WORKERS, r -> {
        Thread t = new Thread(r, "KJGrass-mesh");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    /** the plants (flowers, crops, mushrooms ...) with the same wind; own mesh */
    final PlantManager plants = new PlantManager();
    /** the uniform buffer of the frame: entries 0..1 = KjFrame, then one entry per drawn column (grass first, then plants) */
    final KjGpu.Ubo ubo = new KjGpu.Ubo();

    private final List<Column> visibleScratch = new ArrayList<>();
    /** worker threads of the shader-pack wind (the game keeps the rest of the cores) */
    static final int WIND_THREADS = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 3));
    final ExecutorService windPool = Executors.newFixedThreadPool(WIND_THREADS, r -> {
        Thread t = new Thread(r, "KJGrass-packwind");
        t.setDaemon(true);
        return t;
    });
    /**
     * Round 28b, the pace of the shader-pack wind. The CPU cannot bend every column at the pace it wants (a near column is due every 14 ms, one job takes 4-6 ms), so some columns
     * moved at 60 times a second, some at 10, and the ones that came last in the order stood still for a moment: parts of the grass "lagged" while the rest was smooth. Now (1) every
     * gap is multiplied by windScale, which grows a little every frame while jobs wait for a worker (or finished frames wait for the GPU write) and shrinks again when nothing waits, so
     * a busy CPU slows ALL the columns evenly (capped, so the far grass is never slower than 6 times a second), (2) the finished frames are written to the GPU MOST STARVED FIRST
     * (it was nearest first: with the budget used up by the near columns the others waited for ever), (3) a job bends the grass for the moment its frame will be SHOWN (the clock plus
     * the measured time a wind frame takes to reach the GPU), not for the moment it was started, so the grass is not a few frames behind and the jitter of that delay does not show.
     */
    float windScale = 1.0f;
    private double latencyEma = 0.05;
    private float windRateNow = 1.0f;
    /** plant columns that were due but found no worker this frame (the plant system sets it; it counts as a backlog for windScale) */
    int plantBacklog = 0;
    private final List<Column> finishedScratch = new ArrayList<>();

    /** the wind clock a job started now should be bent for: now + the measured delay until its frame is written */
    float jobSeconds(float seconds) {
        return seconds + (float) (latencyEma * windRateNow);
    }

    /** a finished wind frame was written to the GPU: how long it took from the start of its job */
    void noteLatency(long startNanos, long now) {
        if (startNanos == 0L) {
            return;
        }
        double lat = Math.max(0.005, Math.min(0.4, (now - startNanos) * 1.0e-9));
        latencyEma += (lat - latencyEma) * 0.05;
    }

    /** the gap between two wind frames of a column (nanoseconds) at the current pace: near / mid / far */
    long windGap(int cls) {
        float sc = windScale;
        switch (cls) {
            case 0:
                return (long) (14_000_000L * Math.min(sc, 4.0f));
            case 1:
                return (long) Math.min(40_000_000L * sc, 100_000_000L);
            default:
                return (long) Math.min(90_000_000L * sc, 160_000_000L);
        }
    }

    final java.util.concurrent.atomic.AtomicInteger windJobs = new java.util.concurrent.atomic.AtomicInteger();
    private volatile long lastWindJobMicros = 0L;
    /** the columns whose next wind frame is due this frame (shader-pack mode), and how many of them found no free worker (shown in /kjgrass status) */
    private final List<Column> windCand = new ArrayList<>();
    private int windWaiting = 0;
    private int windColumns = 0;
    private int windUploadCount = 0;
    private int windUpdatesPerSec = 0;

    // --- what the shader pack mode costs and shows, measured per second for /kjgrass status (round 28): the blink of the grass is judged from these, not guessed
    /** columns (grass + plants) drawn this frame that have never had a wind frame (they stand in the rest pose); the most in one frame / the frames with any, in the last second */
    private int frameUnbent = 0;
    private int winUnbentMax = 0;
    private int winUnbentFrames = 0;
    private int unbentMaxPerSec = 0;
    private int unbentFramesPerSec = 0;
    /** time spent in the writes of wind frames to the GPU, per frame: sum / most in the last second */
    private long winUploadNanos = 0L;
    private long winUploadMax = 0L;
    private int winFrames = 0;
    private float uploadAvgMs = 0.0f;
    private float uploadMaxMs = 0.0f;
    /** the longest gap between two frames (two prepares) in the last second, ms: a stall of the render thread is a hiccup of the mouse */
    private long lastPrepareNanos = 0L;
    private long winGapMax = 0L;
    private float gapMaxMs = 0.0f;
    private long statNanos = 0L;

    /** called by the plant system: this many plant columns of the frame are still in the rest pose */
    void addUnbent(int n) {
        frameUnbent += n;
    }

    /** called by the plant system: time it spent writing wind frames to the GPU this frame */
    void addUploadNanos(long n) {
        winUploadNanos += n;
        uploadMsThisFrame += n / 1.0e6f;
    }

    void countUpload() {
        uploadsThisFrame++;
    }

    // --- the frame recorder (round 28): the last FR_N shader pack frames, written by /kjgrass frames to logs/kjgrass-frames.csv, so a blink can be matched to what the mod did in that frame
    private static final int FR_N = 900;
    private static final int FR_COLS = 17;
    private final float[] frRing = new float[FR_N * FR_COLS];
    private int frPos = 0;
    private int frCount = 0;
    private final long frT0 = System.nanoTime();
    /** columns whose mesh was swapped in by tick() since the last frame (a rebuilt column) */
    private int swapsSinceFrame = 0;
    private int uploadsThisFrame = 0;
    private float uploadMsThisFrame = 0.0f;
    private int visThisFrame = 0;
    private float lastGapMs = 0.0f;
    private double prevRecPhase = 0.0;

    /** code: 0 = drawn, 1 = skipped (warm-up), 2 = skipped (nothing visible), 3 = skipped (other) */
    private void recordFrame(int code, int grassDrawn, int plantDrawn) {
        int o = (frPos % FR_N) * FR_COLS;
        long now = System.nanoTime();
        long since = KJGrassClient.lastBlockChangeNanos == 0L ? -1L : (now - KJGrassClient.lastBlockChangeNanos) / 1_000_000L;
        frRing[o] = (now - frT0) / 1.0e6f;
        frRing[o + 1] = code;
        frRing[o + 2] = visThisFrame;
        frRing[o + 3] = grassDrawn;
        frRing[o + 4] = plantDrawn;
        frRing[o + 5] = frameUnbent;
        frRing[o + 6] = uploadsThisFrame;
        frRing[o + 7] = uploadMsThisFrame;
        frRing[o + 8] = lastGapMs;
        frRing[o + 9] = swapsSinceFrame;
        frRing[o + 10] = windJobs.get();
        frRing[o + 11] = since > 99999L ? 99999f : since;
        frRing[o + 12] = windWaiting;
        frRing[o + 13] = columns.size();
        frRing[o + 14] = windStrengthNow;
        frRing[o + 16] = windScale;
        frRing[o + 15] = (float) (windPhase - prevRecPhase);   // how far the wind clock moved since the frame before (a jump here = a jump of the wind)
        prevRecPhase = windPhase;
        frPos++;
        frCount = Math.min(FR_N, frCount + 1);
        swapsSinceFrame = 0;
        uploadsThisFrame = 0;
        uploadMsThisFrame = 0.0f;
    }

    /** /kjgrass frames: writes the recorded frames (oldest first) as a csv; returns the path or the error */
    String dumpFrames() {
        try {
            java.nio.file.Path dir = KJGrassClient.platform.configDir().toAbsolutePath().getParent().resolve("logs");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path file = dir.resolve("kjgrass-frames.csv");
            StringBuilder sb = new StringBuilder(frCount * 90 + 400);
            sb.append("# KJ Foliage frame recorder. code: 0 drawn, 1 skipped warm-up, 2 skipped nothing visible, 3 skipped other. msSinceBlockChange: -1 = none yet. gapMs: time since the frame before.\n");
            sb.append("timeMs,code,visibleColumns,grassDrawn,plantDrawn,restPoseInRange,windWritesThisFrame,windWriteMs,gapMs,columnsSwappedSinceLastFrame,windJobsRunning,msSinceBlockChange,windWaiting,columnsTotal,windStrength,windClockStep,windPace\n");
            int start = frCount < FR_N ? 0 : frPos % FR_N;
            for (int i = 0; i < frCount; i++) {
                int o = ((start + i) % FR_N) * FR_COLS;
                sb.append(String.format(java.util.Locale.ROOT, "%.1f,%d,%d,%d,%d,%d,%d,%.2f,%.1f,%d,%d,%d,%d,%d,%.3f,%.5f,%.2f\n",
                        frRing[o], (int) frRing[o + 1], (int) frRing[o + 2], (int) frRing[o + 3], (int) frRing[o + 4], (int) frRing[o + 5], (int) frRing[o + 6],
                        frRing[o + 7], frRing[o + 8], (int) frRing[o + 9], (int) frRing[o + 10], (int) frRing[o + 11], (int) frRing[o + 12], (int) frRing[o + 13], frRing[o + 14], frRing[o + 15], frRing[o + 16]));
            }
            java.nio.file.Files.writeString(file, sb.toString());
            return file.toString() + " (" + frCount + " frames)";
        } catch (Throwable t) {
            return "failed: " + t;
        }
    }

    private long windUploadWindow = 0L;
    /** shader-pack mode: columns nearer than this many blocks are bent by the wind (CPU) */
    private static final double PACK_WIND_RANGE = 48.0;
    private ClientLevel lastWorld;
    private int inFlight = 0;
    private long tickCounter = 0;
    private boolean suspended = false;
    /** shader-pack mode: the grass is drawn through the pack's own terrain program (static meshes, no wind yet) */
    private boolean packActive = false;
    private float whiteU = 0.5f;
    private float whiteV = 0.5f;
    private boolean packFrameReady = false;
    // ---- frame counters for /kjgrass status (round 27; render thread): how often the hooks run, and how many frames the mod skipped on purpose
    private long statWindow = 0L;
    private int prepareCount = 0;
    private int drawCount = 0;
    private int preparesPerSec = 0;
    private int drawsPerSec = 0;
    private int drawsSincePrepare = 0;
    private int maxDrawsPerPrepare = 0;
    private long skipWarm = 0L;
    private long skipMode = 0L;
    private long skipEmpty = 0L;
    private long drawWithoutFrame = 0L;
    private List<Column> packDraw = new ArrayList<>();
    private final List<com.mojang.blaze3d.buffers.GpuBufferSlice> packSlices = new ArrayList<>();

    // ---- what prepare() left for draw()
    private boolean frameReady = false;
    private List<Column> drawGrass = new ArrayList<>();
    private GpuBuffer indexBuffer;
    private IndexType indexType;
    /** how many indices the frame needs from the shared quad index buffer (see bindIndices) */
    private int indexCount = 6;
    private GpuTextureView atlasView;
    private GpuTextureView trailView;
    private GpuTextureView lightView;
    /** the entry of the uniform buffer the plants' columns start at */
    private int plantEntryBase = 0;
    private boolean plantsReady = false;
    private int tuftMisses = 0;

    static final int FRAME_ENTRIES = 2;
    /** KjFrame: 2 matrices, 7 vectors of style / wind, 7 of Windfall, 6 shock waves = 128 + 192 + 96 (the two frame entries of the buffer hold 512) */
    static final int FRAME_BYTES = 416;

    private static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    // ------------------------------------------------------------------ invalidation

    public void markDirtyAt(BlockPos pos) {
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        int lx = pos.getX() & 15;
        int lz = pos.getZ() & 15;
        dirtyQueue.add(key(cx, cz));
        // openness / edge blades look 1 block into the neighbouring column
        if (lx == 0) dirtyQueue.add(key(cx - 1, cz));
        if (lx == 15) dirtyQueue.add(key(cx + 1, cz));
        if (lz == 0) dirtyQueue.add(key(cx, cz - 1));
        if (lz == 15) dirtyQueue.add(key(cx, cz + 1));
        if (lx == 0 && lz == 0) dirtyQueue.add(key(cx - 1, cz - 1));
        if (lx == 15 && lz == 0) dirtyQueue.add(key(cx + 1, cz - 1));
        if (lx == 0 && lz == 15) dirtyQueue.add(key(cx - 1, cz + 1));
        if (lx == 15 && lz == 15) dirtyQueue.add(key(cx + 1, cz + 1));
    }

    public void markAllDirty() {
        markAll("settings / resource reload", false);      // (a slider being dragged calls this many times: no log line for it)
    }

    /** how often every column was rebuilt, and why the last time (a block change never does this: it only rebuilds its own column) */
    private static volatile int fullRebuilds = 0;
    private static volatile String lastFullRebuildWhy = "";

    public void markAllDirty(String why) {
        markAll(why, true);
    }

    private void markAll(String why, boolean log) {
        for (Column c : columns.values()) {
            c.dirty = true;
        }
        fullRebuilds++;
        lastFullRebuildWhy = why + " (tick " + tickCounter + ")";
        if (log) {
            KJGrassClient.LOGGER.info("KJ Foliage: every grass column is rebuilt: {}", why);
        }
    }

    private void clearAll(String why) {
        packSnap = null;
        // the fail-safe clock restarts with every clear: switching a shader pack on or off clears every column and they are rebuilt from nothing,
        // and judging that against the time since the world was joined made the fail-safe fire a second after the toggle (columns 2064, built 0, failures 0)
        worldTick0 = tickCounter;
        if (!columns.isEmpty()) {
            KJGrassClient.LOGGER.info("KJ Foliage: all {} grass columns are dropped: {}", columns.size(), why);
        }
        for (Column c : columns.values()) {
            c.removed = true;
            c.freeMesh();
        }
        columns.clear();
        dirtyQueue.clear();
        Done d;
        while ((d = done.poll()) != null) {
            closeResult(d.result);
        }
        inFlight = 0;
        if (KJGrassClient.trail != null) {
            KJGrassClient.trail.clear();
        }
        if (KJGrassClient.impact != null) {
            KJGrassClient.impact.clear();
        }
        plants.clearAll(why);
    }

    private static void closeResult(GrassMeshBuilder.Result r) {
        if (r != null) {
            GrassMeshBuilder.release(r.data());
            GrassMeshBuilder.release(r.rest());
        }
    }


    public void tick(Minecraft mc, GrassConfig cfg) {
        ClientLevel world = mc.level;
        if (world != lastWorld) {
            clearAll("the world changed");
            lastWorld = world;
            safeMode = false;
            worldTick0 = tickCounter;
        }
        if (world == null || mc.player == null || !cfg.enabled) {
            if (!columns.isEmpty() && !cfg.enabled) {
                clearAll("the mod was switched off");
            }
            return;
        }
        if (safeMode) {
            if (!columns.isEmpty()) {
                clearAll("the fail-safe is on");
            }
            return;
        }
        tickCounter++;
        if ((tickCounter % 20L) == 0L) {
            checkFailSafe(mc);
        }

        // with a shader pack (Iris) our own shader cannot be used: the grass is built in the game's block vertex layout and drawn through the pack's
        // terrain program (Iris API assignPipeline). When Iris has no such API the mod rests while a pack is on.
        boolean shader = irisShaderPackInUse();
        boolean wantPack = shader && cfg.shaderPackFallback && PackBridge.available();
        boolean wantSuspend = shader && !wantPack;
        if (wantSuspend != suspended || wantPack != packActive) {
            clearAll("the shader pack mode changed (pack mode " + wantPack + ", resting " + wantSuspend + ")");
            suspended = wantSuspend;
            packActive = wantPack;
        }
        if (suspended) {
            return;
        }
        if ((tickCounter & 7L) == 1L || !tuftChecked) {
            updateTuftSprite(mc);
            DrawArt.tick();   // Draw style (demo): the player's art in the atlas while it is on
        }

        // block-change notifications
        for (Iterator<Long> it = dirtyQueue.iterator(); it.hasNext(); ) {
            Column c = columns.get(it.next());
            it.remove();
            if (c != null) {
                c.dirty = true;
            }
        }

        if ((tickCounter & 3L) == 0L) {   // scanning ~440 columns four times a second is plenty
        double px = mc.player.getX();
        double pz = mc.player.getZ();
        int pcx = (int) Math.floor(px) >> 4;
        int pcz = (int) Math.floor(pz) >> 4;
        try {
            cfg.viewChunks = Math.max(2, mc.options.renderDistance().get());
        } catch (Throwable t) {
            cfg.viewChunks = 32;
        }
        final double range = cfg.rangeBlocks();
        int radius = ((int) range >> 4) + 2;

        List<Column> wanted = new ArrayList<>();
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int cx = pcx + dx;
                int cz = pcz + dz;
                double dist = distanceToColumn(px, pz, cx, cz);
                if (dist > range) {
                    continue;
                }
                if (!world.hasChunk(cx, cz)) {
                    continue;
                }
                long k = key(cx, cz);
                Column c = columns.get(k);
                int tier = tierFor(dist, c == null ? -1 : c.tier, cfg);
                if (c == null) {
                    c = new Column(cx, cz);
                    c.bornTick = tickCounter;
                    columns.put(k, c);
                    c.dirty = true;
                }
                if (c.building) {
                    continue;
                }
                int mask = neighbourMask(world, cx, cz);
                if (c.gaveUp) {
                    // given up after 3 failed builds: only a change of the blocks (dirty) or of the tier / neighbours is a reason to try again
                    if (!c.dirty && c.gaveKey == (((long) tier << 32) | (mask & 0xFFFFFFFFL))) {
                        continue;
                    }
                    c.gaveUp = false;
                    c.fails = 0;
                }
                boolean need = c.dirty || c.tier != tier || c.neighbourMask != mask;
                if (!need && !c.settled && tickCounter - c.builtAtTick > 30) {
                    // light data often arrives after the chunk itself: rebuild once so blades are lit correctly
                    need = true;
                }
                if (!need && c.tier <= GrassMeshBuilder.TIER_LITE && tickCounter - c.builtAtTick > 1200) {
                    need = true; // refresh lighting of the nearby grass now and then
                }
                if (need) {
                    wanted.add(c);
                }
            }
        }

        // drop columns that are out of range
        int dropped = 0;
        for (Iterator<Column> it = columns.values().iterator(); it.hasNext(); ) {
            Column c = it.next();
            if (distanceToColumn(px, pz, c.cx, c.cz) > range + 48 || !world.hasChunk(c.cx, c.cz)) {
                c.removed = true;
                c.freeMesh();
                it.remove();
                dropped++;
            }
        }
        if (dropped >= 8) {
            KJGrassClient.LOGGER.info("KJ Foliage: {} grass columns were dropped at once (out of range, or the game says the chunk is gone)", dropped);
        }

        // nearest first
        wanted.sort((a, b) -> Double.compare(distanceToColumn(px, pz, a.cx, a.cz), distanceToColumn(px, pz, b.cx, b.cz)));
        GrassConfig snapshot = wanted.isEmpty() ? null : cfg.copy();
        for (Column c : wanted) {
            if (inFlight >= FrameLoad.cap(MAX_IN_FLIGHT)) {
                break;
            }
            double dist = distanceToColumn(px, pz, c.cx, c.cz);
            int tier = tierFor(dist, c.tier, cfg);
            int mask = neighbourMask(world, c.cx, c.cz);
            c.building = true;
            c.dirty = false;
            inFlight++;
            final Column col = c;
            final boolean pack = packActive;
            final float wu = whiteU;
            final float wv = whiteV;
            pool.execute(() -> {
                GrassMeshBuilder.Result res = null;
                boolean failed = false;
                boolean bent = false;
                try {
                    if (forceFail) {
                        throw new IllegalStateException("forced by /kjgrass debugfail");
                    }
                    if (!pack || tier < GrassMeshBuilder.TIER_IMP) {   // pack mode draws no imposters (the shader grows them in; the static mesh cannot)
                        res = GrassMeshBuilder.build(world, col.cx, col.cz, tier, snapshot, pack, wu, wv);
                    }
                } catch (Throwable t) {
                    failed = true;
                    recordFailure("grass LOD" + tier, t);
                }
                if (pack && res != null && res.rest() != null && !PackGpu.active()) {   // (the GPU wind bends a new column in the frame it is first drawn)
                    try {
                        PackWind.Params wp = snapParams(col.cx, col.cz, true);
                        if (wp != null) {
                            PackWind.animate(res.rest(), res.data(), res.vertices(), wp);   // (the first wind frame, see PackSnap)
                            bent = true;
                        }
                    } catch (Throwable t) {
                        KJGrassClient.LOGGER.warn("KJ Foliage: the first wind frame of a column failed ({}), it is shown straight until its next one", t.toString());
                    }
                }
                done.add(new Done(col, tier, mask, res, failed, pack, bent));
            });
        }

        }

        // upload finished meshes (render thread)
        int uploads = 0;
        final long uploadT0 = System.nanoTime();
        Done d;
        while ((uploads == 0 || (uploads < UPLOAD_MAX && System.nanoTime() - uploadT0 < UPLOAD_BUDGET_NANOS)) && (d = done.poll()) != null) {
            inFlight = Math.max(0, inFlight - 1);
            Column c = d.column;
            c.building = false;
            if (c.removed || lastWorld == null) {
                closeResult(d.result);
                continue;
            }
            if (d.pack != packActive) {
                c.dirty = true;   // built for the other mode (a shader pack was switched meanwhile)
                closeResult(d.result);
                continue;
            }
            if (d.failed) {
                closeResult(d.result);
                c.fails++;
                if (c.fails >= 3) {
                    c.gaveUp = true;      // (was: retried for ever, nearest first, so a few bad columns could keep every build slot)
                    c.gaveKey = ((long) d.tier << 32) | (d.mask & 0xFFFFFFFFL);
                    c.dirty = false;
                } else {
                    c.dirty = true;       // try again later (the world may have been changing under the worker)
                }
                continue;
            }
            c.fails = 0;
            c.gaveUp = false;
            c.tier = d.tier;
            c.neighbourMask = d.mask;
            boolean firstBuild = c.builtAtTick == 0;
            c.builtAtTick = tickCounter;
            if (!firstBuild) {
                c.settled = true;
            }
            if (d.result == null) {
                c.freeMesh();
                continue;
            }
            c.freeMesh();
            ByteBuffer data = d.result.data();
            // The first wind frame was made by the worker that built the mesh (see PackSnap): d.bent. Without a snapshot (the first frames of the shader pack mode) the mesh stands in
            // its rest pose until its first wind job, as before.
            boolean bent = d.bent;
            c.vb = KjGpu.vertexBuffer("KJ Foliage grass " + c.cx + "," + c.cz, data.duplicate());
            PackGpu.Src gpuSrc = null;
            if (d.pack && d.result.rest() != null && PackGpu.ensure()) {
                final int handle = PackGpu.handleOf(c.vb);
                if (handle != 0) {
                    gpuSrc = PackGpu.sourceGrass(d.result.rest(), d.result.vertices());
                    c.outHandle = gpuSrc != null ? handle : 0;
                }
            }
            if (gpuSrc != null) {
                c.src = gpuSrc;                      // the wind of this column runs on the GPU (PackGpu): no CPU copy is kept
                GrassMeshBuilder.release(d.result.rest());
                GrassMeshBuilder.release(data);
            } else if (d.pack && d.result.rest() != null) {
                c.rest = d.result.rest();   // kept for the wind of the pack mode (see animatePack)
                c.anim = data;
            } else {
                GrassMeshBuilder.release(data);
            }
            c.vertices = d.result.vertices();
            c.minY = d.result.minY();
            c.maxY = d.result.maxY();
            c.lastAnimNanos = bent ? System.nanoTime() : 0L;   // (a mesh that was not bent yet gets its first wind frame at once)
            uploads++;
            swapsSinceFrame++;
        }
    }

    static int tierFor(double dist, int current, GrassConfig cfg) {
        // small hysteresis so columns do not flip between detail levels while the player stands on a boundary
        for (int i = 0; i < GrassMeshBuilder.TIER_IMP; i++) {
            double th = cfg.tierBoundary(i);
            if (current >= 0) {
                th += current <= i ? 6.0 : -2.0;   // the shader has shrunk the dropped tufts to nothing 4 blocks inside the boundary
            }
            if (dist <= th) {
                return i;
            }
        }
        return GrassMeshBuilder.TIER_IMP;
    }

    private static double distanceToColumn(double px, double pz, int cx, int cz) {
        double minX = cx * 16.0;
        double minZ = cz * 16.0;
        double dx = Math.max(Math.max(minX - px, 0.0), px - (minX + 16.0));
        double dz = Math.max(Math.max(minZ - pz, 0.0), pz - (minZ + 16.0));
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static int neighbourMask(ClientLevel world, int cx, int cz) {
        int mask = 0;
        int bit = 0;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                if (world.hasChunk(cx + dx, cz + dz)) {
                    mask |= 1 << bit;
                }
                bit++;
            }
        }
        return mask;
    }


    private boolean tuftChecked = false;

    /**
     * Finds the tuft sprite (assets/kjgrass/textures/tuft_atlas.png, added to the block atlas by atlases/blocks.json) and where it
     * sits in the atlas. While it is not there (an old / broken resource set up) the pixel tufts are built from one quad per
     * pixel run as before. Everything is rebuilt when the answer changes (first world join, resource reload).
     */
    private void updateTuftSprite(Minecraft mc) {
        boolean ok = false;
        float u0 = 0.0f;
        float v0 = 0.0f;
        float du = 1.0f;
        float dv = 1.0f;
        try {
            Identifier id = Identifier.fromNamespaceAndPath("kjgrass", "tuft_atlas");
            TextureAtlasSprite sprite = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(id);
            if (sprite != null && id.equals(sprite.contents().name())
                    && sprite.contents().width() == TuftData.W && sprite.contents().height() == TuftData.H) {
                ok = true;
                u0 = sprite.getU0();
                v0 = sprite.getV0();
                du = sprite.getU1() - u0;
                dv = sprite.getV1() - v0;
            }
        } catch (Throwable t) {
            ok = false;
        }
        try {
            TextureAtlasSprite white = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(Identifier.fromNamespaceAndPath("minecraft", "block/white_concrete"));
            if (white != null) {
                float wu = (white.getU0() + white.getU1()) * 0.5f;
                float wv = (white.getV0() + white.getV1()) * 0.5f;
                if (wu != whiteU || wv != whiteV) {
                    whiteU = wu;
                    whiteV = wv;
                    if (packActive) {
                        markAllDirty("the white concrete sprite moved in the block atlas (shader pack mode)");
                    }
                }
            }
        } catch (Throwable t) {
            // keep the old value
        }
        if (ok) {
            tuftMisses = 0;
        } else if (TuftData.ready && tuftMisses < 3) {
            tuftMisses++;      // it was there a moment ago: one failed lookup is not believed (it would rebuild every column and reload every chunk)
            return;
        }
        tuftChecked = true;
        if (ok != TuftData.ready || (ok && (u0 != TuftData.atlasU || v0 != TuftData.atlasV || du != TuftData.atlasDU || dv != TuftData.atlasDV))) {
            TuftData.atlasU = u0;
            TuftData.atlasV = v0;
            TuftData.atlasDU = du;
            TuftData.atlasDV = dv;
            TuftData.ready = ok;
            KJGrassClient.LOGGER.info("Tuft texture {}", ok ? "found in the block atlas" : "not found: pixel tufts use one quad per pixel");
            markAllDirty(ok ? "the tuft texture was found / moved in the block atlas" : "the tuft texture was not found in the block atlas");
        }
    }

    private int gaveUpCount() {
        int n = 0;
        for (Column c : columns.values()) {
            if (c.gaveUp) {
                n++;
            }
        }
        return n;
    }

    /**
     * The fail-safe: the game's grass is hidden the moment the mod is on, so a mod that cannot build its grass shows bare ground. After 10 s in a world with most columns given up,
     * or 30 s with not one column built, the mod's grass is switched off for this world (the game's own grass, ferns and plants come back: PlantManager reads safeMode) and the player is told.
     */
    private void checkFailSafe(Minecraft mc) {
        long since = tickCounter - worldTick0;
        if (safeMode || since < SAFE_MAJORITY_TICKS) {
            return;
        }
        int total = 0;
        int ok = 0;
        int gave = 0;
        long oldest = tickCounter;
        for (Column c : columns.values()) {
            total++;
            if (c.bornTick < oldest) {
                oldest = c.bornTick;
            }
            if (c.gaveUp) {
                gave++;
            } else if (c.builtAtTick != 0L) {
                ok++;
            }
        }
        boolean majorityFailed = gave >= 4 && gave * 2 > total;
        // "nothing built" counts from the OLDEST column still waiting. Counting from the moment the world was opened fired the fail-safe a second after a long teleport
        // (every column dropped, 500 new ones not built yet: columns 501, built 0, given up 0, failures 0)
        boolean nothingBuilt = total >= 4 && ok == 0 && tickCounter - oldest >= SAFE_NOTHING_TICKS;
        if (!majorityFailed && !nothingBuilt) {
            return;
        }
        safeMode = true;
        clearAll("the fail-safe switched the mod's grass off");
        KJGrassClient.LOGGER.warn("KJ Foliage fail-safe: the grass could not be built here (columns {}, built {}, given up {}, failures {}, last: {}). The game's own grass is shown again.",
                total, ok, gave, buildFails.get(), lastBuildError);
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("KJ Foliage: the grass could not be built here, so the game's own grass is shown again. See logs/latest.log or /kjgrass status. /kjgrass retry tries again."));
        }
    }

    public String status() {
        int withMesh = 0;
        long verts = 0;
        int building = 0;
        int[] tierCols = new int[GrassMeshBuilder.TIER_IMP + 1];
        long[] tierVerts = new long[GrassMeshBuilder.TIER_IMP + 1];
        for (Column c : columns.values()) {
            if (c.hasMesh()) {
                withMesh++;
                verts += c.vertices;
                if (c.tier >= 0 && c.tier < tierCols.length) {
                    tierCols[c.tier]++;
                    tierVerts[c.tier] += c.vertices;
                }

            }
            if (c.building) {
                building++;
            }
        }
        StringBuilder lod = new StringBuilder();
        String[] names = {"LOD0", "LOD1", "LOD2", "LOD3", "LOD4", "imposter"};
        for (int i = 0; i < tierCols.length; i++) {
            lod.append(i == 0 ? "" : " ").append(names[i]).append('=').append(tierCols[i]).append('/')
                    .append(String.format(java.util.Locale.ROOT, "%.0fMB", tierVerts[i] * (double) KjGpu.GRASS_STRIDE / 1048576.0));
        }
        return "tuftTexture=" + (TuftData.ready ? (KJGrassClient.config.texMesh ? "on" : "found, switched off") : "missing (quads per pixel)")
                + " columns=" + columns.size() + " withMesh=" + withMesh + " building=" + building
                + " vertices=" + verts + " ~" + ((verts * KjGpu.GRASS_STRIDE) >> 20) + "MB (columns/vertex MB per LOD: " + lod + ")"
                + " | " + plants.status()
                + " | " + GrassMeshBuilder.plantStat()
                + " | buildFailed=" + buildFails.get() + " gaveUp=" + gaveUpCount() + " last=" + lastBuildError + " failSafe=" + (safeMode ? "ON (the game's own grass is shown; /kjgrass retry)" : "off")
                + " | shockWaves=" + (KJGrassClient.impact != null ? KJGrassClient.impact.liveCount() : 0)
                + " | wind=" + (KJGrassClient.config.windOn ? (PlantSet.moving() ? "on" : "on (not active)") : (PlantSet.staticGrass() ? "off (the pack's grass is drawn without wind, with levels of detail)" : "off"))
                + " | packGrass=" + (KJGrassClient.config.packGrass ? "shown" : (PlantSet.grassHidden() ? (PlantSet.grassHideWorks() ? "hidden" : "hide NOT working (mixin not active)") : "not hidden (mod off)"))
                + " coverFern=" + PlantSet.coverStates() + "/hits " + PlantSet.coverHits()
                + " windfall=" + WindfallBridge.state + " livingWind=" + LivingWindBridge.state + " packTint=" + PackTint.state()
                + " irisShaderPack=" + irisShaderPackInUse() + (suspended ? " (the mod rests while a shader pack is on: " + PackBridge.state + ")" : "")
                + (packActive ? " mode=shaderpack(wind + trample on the " + (PackGpu.active() ? "GPU: gpuColumns=" + gpuColumns + " plantGpuColumns=" + plants.gpuColumns + " passes=" + PackGpu.passes + " glErrors=" + PackGpu.glErrors : "CPU") + ") gpuWind=" + (PackGpu.wanted ? "wanted" : "off") + " (" + PackGpu.state + ") windColumns=" + windColumns + " windUpdates/s=" + windUpdatesPerSec + " windWaiting=" + windWaiting + " windJob=" + lastWindJobMicros + "us windThreads=" + WIND_THREADS + " bridge=" + PackBridge.state
                + String.format(java.util.Locale.ROOT, " | blink check (last second): columnsInRestPoseDrawn max/frame=%d frames=%d, windUpload ms/frame avg=%.2f max=%.2f, longest gap between frames=%.1fms, windPace x%.2f (1 = as fast as asked), wind frame delay %.0fms", unbentMaxPerSec, unbentFramesPerSec, uploadAvgMs, uploadMaxMs, gapMaxMs, windScale, latencyEma * 1000.0) : "")
                + " rebuildAll=" + fullRebuilds + (lastFullRebuildWhy.isEmpty() ? "" : " (last: " + lastFullRebuildWhy + ")")
                + " hooks: prepares/s=" + preparesPerSec + " draws/s=" + drawsPerSec + " maxDrawsPerPrepare=" + maxDrawsPerPrepare
                + " skipped(warmup=" + skipWarm + " modeSwitch=" + skipMode + " nothingVisible=" + skipEmpty + ") drawWithoutFrame=" + drawWithoutFrame
                + " drawIn=" + (KJGrassClient.mainHookActive() ? "main-pass(after opaque terrain)" : "own-pass(after main pass; mixin or event not active)")
                + " lastDraw=" + lastDrawInfo + (renderError.isEmpty() ? "" : " | LAST RENDER ERROR: " + renderError);
    }

    private String lastDrawInfo = "n/a";

    private static boolean irisApiTried = false;
    private static java.lang.reflect.Method irisGetInstance;
    private static java.lang.reflect.Method irisInUse;

    public static boolean irisShaderPackInUse() {
        try {
            if (!irisApiTried) {
                irisApiTried = true;
                Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisGetInstance = c.getMethod("getInstance");
                irisInUse = c.getMethod("isShaderPackInUse");
            }
            if (irisGetInstance == null || irisInUse == null) {
                return false;
            }
            return (boolean) irisInUse.invoke(irisGetInstance.invoke(null));
        } catch (Throwable t) {
            irisGetInstance = null;
            return false;
        }
    }

    // ------------------------------------------------------------------ drawing

    /** what the plants need from the frame */
    static final class Frame {
        final Matrix4f view = new Matrix4f();
        final Matrix4f proj = new Matrix4f();
        Vec3 cam = Vec3.ZERO;
        Frustum frustum;
        float seconds;
        float windStrength;
        float wet;
        float lookX;
        float lookZ;
    }

    private final Frame frame = new Frame();

    /**
     * Everything that writes to the GPU: the uniform buffer, the trail map, the index buffer. Called outside any render pass
     * (the loader hook decides where). Leaves the state {@link #draw} needs.
     */
    public void prepare(CameraRenderState camState) {
        FrameLoad.frame();
        frameReady = false;
        plantsReady = false;
        packFrameReady = false;
        long statNow = System.nanoTime();
        if (statNow - statWindow >= 1_000_000_000L) {
            preparesPerSec = prepareCount;
            drawsPerSec = drawCount;
            prepareCount = 0;
            drawCount = 0;
            statWindow = statNow;
        }
        prepareCount++;
        maxDrawsPerPrepare = Math.max(maxDrawsPerPrepare, drawsSincePrepare);
        drawsSincePrepare = 0;
        GrassConfig cfg = KJGrassClient.config;
        Minecraft mc = Minecraft.getInstance();
        if (!cfg.enabled || mc.level == null || suspended || safeMode || camState == null) {
            return;
        }
        KJGrassClient.impact.update(mc, camState.pos);   // the shock waves (landings, explosions): age them, put their positions relative to the camera (read by the draws of this frame)
        if (packActive != irisShaderPackInUse()) {
            skipMode++;
            return;   // Iris was switched since the last tick: this frame is skipped, the next tick changes the mode (drawing now would use the wrong program)
        }
        if (packActive) {
            preparePack(mc, cfg, camState);
            return;
        }
        boolean grassDraw = !columns.isEmpty();
        boolean plantDraw = plants.wantsDraw();
        if (!grassDraw && !plantDraw) {
            return;
        }
        Vec3 cam = camState.pos;
        frame.cam = cam;
        frame.frustum = camState.cullFrustum;
        frame.view.set(camState.viewRotationMatrix);
        frame.proj.set(camState.projectionMatrix);
        updateLook(camState);
        float tickDelta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float seconds = updateWind(mc, cfg, tickDelta);
        WindfallBridge.update(mc, cfg, tickDelta);
        frame.seconds = seconds;
        frame.windStrength = windStrengthNow;
        frame.wet = wetNow;
        frame.lookX = lookX;
        frame.lookZ = lookZ;

        List<Column> visible = grassDraw ? collectVisible(cam, frame.frustum, cfg) : new ArrayList<>();
        noteVisible(visible.size(), "own shader");
        int plantColumns = 0;
        if (plantDraw) {
            try {
                plantColumns = plants.prepareColumns(frame, cfg);
            } catch (Throwable t) {
                notePlantError("plants prepare", t);
                plantColumns = 0;
            }
        }
        int entries = FRAME_ENTRIES + visible.size() + plantColumns;
        ubo.begin(entries);
        ByteBuffer b = ubo.data();
        // ---- KjFrame
        frame.view.get(0, b);
        frame.proj.get(64, b);
        putVec4(b, 128, seconds, Bench.windOff() ? 0.0f : windStrengthNow, cfg.windFlag(), 1.0f);   // (z = trail on / off + 0.1 x the grass twist)
        putVec4(b, 144, TuftData.atlasU, TuftData.atlasV, TuftData.atlasDU, TuftData.atlasDV);
        putVec4(b, 160, wetNow, cfg.lean, lookX, lookZ);
        putVec4(b, 176, (float) cfg.tierBoundary(0), (float) cfg.tierBoundary(1), (float) cfg.tierBoundary(2), (float) cfg.tierBoundary(3));
        putVec4(b, 192, (float) cfg.tierBoundary(4), (float) cfg.fadeStart(), (float) cfg.fadeEnd(), cfg.lodFlag());   // (w = 52 + 0.2 x Lean variety)
        for (int i = 0; i < WindfallBridge.NAMES.length; i++) {
            float[] w = WindfallBridge.U;
            putVec4(b, 208 + i * 16, w[i * 4], w[i * 4 + 1], w[i * 4 + 2], w[i * 4 + 3]);
        }
        for (int i = 0; i < ImpactField.MAX; i++) {   // the shock waves (Impact0 .. Impact5 of the shaders), after the Windfall vectors: 208 + 7 x 16 = 320
            float[] w = ImpactField.U;
            putVec4(b, 320 + i * 16, w[i * 4], w[i * 4 + 1], w[i * 4 + 2], w[i * 4 + 3]);
        }
        // ---- one entry per column
        int maxIndices = 0;
        for (int i = 0; i < visible.size(); i++) {
            Column c = visible.get(i);
            double ox = c.cx * 16.0;
            double oz = c.cz * 16.0;
            int at = (FRAME_ENTRIES + i) * KjGpu.Ubo.ALIGN;
            putVec4(b, at, WindfallBridge.wrapNearX(ox), 0f, WindfallBridge.wrapNearZ(oz), 0f);
            putVec4(b, at + 16, (float) (ox - cam.x), (float) (0.0 - cam.y), (float) (oz - cam.z), 0f);
            maxIndices = Math.max(maxIndices, c.vertices / 4 * 6);
        }
        plantEntryBase = FRAME_ENTRIES + visible.size();
        if (plantColumns > 0) {
            try {
                maxIndices = Math.max(maxIndices, plants.writeColumns(b, plantEntryBase, frame, cfg));
            } catch (Throwable t) {
                notePlantError("plants write", t);
                plantColumns = 0;
            }
        }
        ubo.commit();

        trailView = KJGrassClient.trail.prepare();
        atlasView = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getTextureView();
        lightView = mc.gameRenderer.lightmap();
        plants.prepareGpu(mc, cfg);

        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        indexCount = Math.max(6, maxIndices);
        indexBuffer = indices.getBuffer(indexCount);
        indexType = indices.type();
        drawGrass = new ArrayList<>(visible);
        plantsReady = plantColumns > 0;
        frameReady = true;
    }

    /** true when {@link #prepare} left something to draw */
    public boolean hasFrame() {
        return frameReady || packFrameReady;
    }

    /** the Dynamic Transforms buffer of the game that is being (or was) warmed up (identity: a new buffer of the game is warmed again) */
    private Object warmedTransforms = null;
    private int warmFramesLeft = 0;
    /** entries written in every warm-up frame, more than any frame needs (the buffer doubles whenever it is full: 2100 entries take it from 2 to 4096) */
    private static final int WARM_ENTRIES = 2100;
    /** warm-up frames (round 27: one is enough now that the entries really are different; two more to be sure) */
    private static final int WARM_FRAMES = 3;

    /**
     * Shader-pack mode writes one DynamicTransforms entry per visible grass column and plant column. The game's buffer starts with room for 2 entries and doubles
     * whenever it is full (the log says "Resizing Dynamic Transforms UBO ... during a single frame"); the frame in which it happens was drawn wrong (the grass of the
     * whole map blinks). The log of a play session shows 2, 4, 8 ... 256 spread over minutes, one wrong frame each. Here the buffer is made big in the first frames of
     * the shader pack mode, while nothing of the mod is drawn: the frame writes more different entries than the buffer can hold, so it doubles up to 4096.
     * @return true while the warm-up goes on (the mod draws nothing in that frame)
     */
    private boolean warmUpTransforms() {
        Object ubo = RenderSystem.getDynamicUniforms();
        if (ubo != warmedTransforms) {
            warmedTransforms = ubo;
            warmFramesLeft = WARM_FRAMES;
        }
        if (warmFramesLeft <= 0) {
            return false;
        }
        Matrix4f m = new Matrix4f();
        org.joml.Vector4f white = new org.joml.Vector4f(1.0f, 1.0f, 1.0f, 1.0f);
        for (int i = 0; i < WARM_ENTRIES; i++) {
            // Every entry needs its OWN offset object. The game's writeTransform keeps the objects it is given (it does not copy them) and gives the previous slice back
            // when the new entry equals the one written just before. With one vector changed in place the "new" entry was the very same object as the last one, so it was always
            // equal: nothing was ever written and the buffer never grew (round 27: the log showed it growing 64 -> 128 -> 256 minutes after the "warm-up", one wrong frame each)
            RenderSystem.getDynamicUniforms().writeTransform(m, white, new org.joml.Vector3f(i, 0.0f, 0.0f), m);
        }
        if (--warmFramesLeft == 0) {
            KJGrassClient.LOGGER.info("KJ Foliage: the Dynamic Transforms buffer of the game was grown in {} frames (the shader pack mode starts now)", WARM_FRAMES);
        }
        return true;
    }

    /** Shader-pack mode: one DynamicTransforms entry (view rotation + the column's offset to the camera) per visible column; the pack's program does the rest. */
    private void preparePack(Minecraft mc, GrassConfig cfg, CameraRenderState camState) {
        if (warmUpTransforms()) {
            skipWarm++;
            recordFrame(1, 0, 0);
            return;
        }
        {
            long t = System.nanoTime();
            if (lastPrepareNanos != 0L) {
                winGapMax = Math.max(winGapMax, t - lastPrepareNanos);
                lastGapMs = (t - lastPrepareNanos) / 1.0e6f;
            }
            lastPrepareNanos = t;
        }
        frameUnbent = 0;
        boolean plantDraw = plants.wantsDraw();
        if (columns.isEmpty() && !plantDraw) {
            return;
        }
        Vec3 cam = camState.pos;
        List<Column> visible = columns.isEmpty() ? new ArrayList<>() : collectVisible(cam, camState.cullFrustum, cfg);
        noteVisible(visible.size(), "shader pack");
        visThisFrame = visible.size();
        if (visible.isEmpty() && !plantDraw) {
            skipEmpty++;
            recordFrame(2, 0, 0);
            return;
        }
        float tickDelta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float seconds = updateWind(mc, cfg, tickDelta);
        WindfallBridge.update(mc, cfg, tickDelta);
        lastPackCam = cam;
        lastPackSeconds = seconds;
        gpuColumns = 0;
        if (PackGpu.ensure()) {
            updateLook(camState);
            gpuWind(visible, cfg, cam, seconds);
        }
        checkGpuFailure();
        animatePack(visible, cfg, cam, seconds);   // (the columns whose wind runs on the CPU: all of them when the GPU wind is off)
        packSlices.clear();
        Matrix4f view = new Matrix4f(camState.viewRotationMatrix);
        org.joml.Vector4f white = new org.joml.Vector4f(1.0f, 1.0f, 1.0f, 1.0f);
        int maxIndices = 0;
        for (Column c : visible) {
            // as the game draws a chunk section: ModelViewMat = the view (rotation, with the bobbing when Iris is on), ModelOffset = the column's origin relative to the camera.
            // The packs read both (gl_ModelViewMatrix, chunkOffset): a translation hidden in the matrix would put world-space effects of the pack (cameraPosition + chunkOffset) off
            org.joml.Vector3f off = new org.joml.Vector3f((float) (c.cx * 16.0 - cam.x), (float) (0.0 - cam.y), (float) (c.cz * 16.0 - cam.z));
            packSlices.add(RenderSystem.getDynamicUniforms().writeTransform(view, white, off, new Matrix4f()));
            maxIndices = Math.max(maxIndices, c.vertices / 4 * 6);
        }
        // the plants (flowers, ferns ... of the game and of other mods): the same program of the pack, their own meshes and their own wind
        if (plantDraw) {
            maxIndices = Math.max(maxIndices, plants.preparePack(cam, camState.cullFrustum, view, cfg, this, seconds));
        }
        if (visible.isEmpty() && plants.packColumns() == 0) {
            recordFrame(2, 0, 0);
            return;
        }
        atlasView = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getTextureView();
        lightView = mc.gameRenderer.lightmap();
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        indexCount = Math.max(6, maxIndices);
        indexBuffer = indices.getBuffer(indexCount);
        indexType = indices.type();
        packDraw = new ArrayList<>(visible);
        packFrameReady = true;
        recordFrame(0, packDraw.size(), plants.packColumns());
        winFrames++;
        winUnbentMax = Math.max(winUnbentMax, frameUnbent);
        if (frameUnbent > 0) {
            winUnbentFrames++;
        }
        long nowStat = System.nanoTime();
        if (nowStat - statNanos >= 1_000_000_000L) {
            statNanos = nowStat;
            unbentMaxPerSec = winUnbentMax;
            unbentFramesPerSec = winUnbentFrames;
            uploadAvgMs = winFrames > 0 ? winUploadNanos / 1.0e6f / winFrames : 0.0f;
            uploadMaxMs = winUploadMax / 1.0e6f;
            gapMaxMs = winGapMax / 1.0e6f;
            winUnbentMax = 0;
            winUnbentFrames = 0;
            winUploadNanos = 0L;
            winUploadMax = 0L;
            winFrames = 0;
            winGapMax = 0L;
        }
    }

    /** columns of the last frame whose wind ran on the GPU (grass) */
    int gpuColumns = 0;
    private boolean gpuFailureHandled = false;

    /**
     * Round 30: the wind and the trample of the shader-pack mode on the GPU. One transform feedback pass per column (PackGpu) writes the bent vertices straight into the vertex
     * buffer that the pack draws; nothing is computed or uploaded by the CPU. The columns in the wind range are done every frame, the others keep their last pose.
     */
    private void gpuWind(List<Column> visible, GrassConfig cfg, Vec3 cam, float seconds) {
        gpuTrailView = null;
        if (!PackGpu.active() || KJGrassClient.trail == null) {
            return;
        }
        gpuTrailView = KJGrassClient.trail.prepare();   // (uploads the trail map when it changed; the plants read it too)
        int ready = 0;
        for (Column c : visible) {
            if (c.src != null) {
                ready++;
            }
        }
        if (ready > 0 && PackGpu.begin(false, cfg, seconds, windStrengthNow, wetNow, lookX, lookZ, whiteU, whiteV, gpuTrailView)) {
            try {
                final double reach = (PACK_WIND_RANGE + 8.0) * (PACK_WIND_RANGE + 8.0);
                for (Column c : visible) {
                    if (c.src == null) {
                        continue;
                    }
                    double dx = c.cx * 16.0 + 8.0 - cam.x;
                    double dz = c.cz * 16.0 + 8.0 - cam.z;
                    if (c.gpuBent && dx * dx + dz * dz > reach) {
                        continue;
                    }
                    PackGpu.run(c.src, c.outHandle, WindfallBridge.wrapNearX(c.cx * 16.0), WindfallBridge.wrapNearZ(c.cz * 16.0),
                            (float) (c.cx * 16.0 - cam.x), (float) (0.0 - cam.y), (float) (c.cz * 16.0 - cam.z));
                    c.gpuBent = true;
                    c.lastAnimNanos = System.nanoTime();
                    gpuColumns++;
                }
            } finally {
                PackGpu.end();
            }
        }
    }

    /** what the GPU wind of the plants needs from this frame (PlantManager.gpuWind) */
    private com.mojang.blaze3d.textures.GpuTextureView gpuTrailView = null;

    com.mojang.blaze3d.textures.GpuTextureView gpuTrailView() {
        return gpuTrailView;
    }

    float wetNow() {
        return wetNow;
    }

    float lookX() {
        return lookX;
    }

    float lookZ() {
        return lookZ;
    }

    /** when the GPU wind switched itself off (a shader did not build, OpenGL errors) the columns are rebuilt for the CPU wind, once */
    private void checkGpuFailure() {
        if (PackGpu.failed && !gpuFailureHandled) {
            gpuFailureHandled = true;
            clearAll("the GPU wind switched itself off: " + PackGpu.state);
        } else if (!PackGpu.failed) {
            gpuFailureHandled = false;
        }
    }

    /** /kjgrass gpuwind: switches the GPU wind and rebuilds every column for the mode that is on now */
    void setGpuWind(boolean on) {
        PackGpu.wanted = on;
        PackGpu.failed = false;
        gpuFailureHandled = false;
        if (packActive) {
            clearAll("the wind of the shader pack mode was switched to " + (on ? "the GPU" : "the CPU"));
        }
    }

    /** shader-pack wind: columns this near (blocks, to the middle of the column) are refreshed as fast as the CPU allows (at most ~60 times a second) ... */
    private static final double WIND_NEAR = 28.0;
    /** ... up to this far about 25 times a second, beyond it about 11 times a second (a distant column moves little on the screen) */
    private static final double WIND_MID = 44.0;
    /** bytes of finished wind frames written to the GPU per frame: the near columns and the others (what is left waits for the next frame) */
    private static final long UPLOAD_NEAR = 3L << 20;
    private static final long UPLOAD_FAR = 3L << 19;

    /** the camera and the wind phase of the last shader pack frame (for the first wind frame of a rebuilt column, see tick) */
    private Vec3 lastPackCam = null;
    private float lastPackSeconds = 0.0f;

    private PackWind.Params windParams(Column c, GrassConfig cfg, Vec3 cam, float seconds, byte[] trail, float[] imp) {
        final float[] w = WindfallBridge.U;
        return new PackWind.Params(seconds, windStrengthNow, cfg.lean, w[0], w[1], w[2] > 0.1f, w[24], w[25],
                WindfallBridge.wrapNearX(c.cx * 16.0), WindfallBridge.wrapNearZ(c.cz * 16.0),
                (float) (c.cx * 16.0 - cam.x), (float) (c.cz * 16.0 - cam.z), GrassConfig.WIND_LOD, trail, cfg.curlAmount(), cfg.leanScatter(), imp);
    }

    /** writes the finished wind frames to the vertex buffers and starts the next ones (render thread) */
    private void animatePack(List<Column> visible, GrassConfig cfg, Vec3 cam, float seconds) {
        long now = System.nanoTime();
        if (now - windUploadWindow >= 1_000_000_000L) {
            windUpdatesPerSec = windUploadCount;   // column wind frames written to the GPU in the last second (for /kjgrass status)
            windUploadCount = 0;
            windUploadWindow = now;
        }
        windCand.clear();
        finishedScratch.clear();
        int active = 0;
        byte[] trail = null;
        boolean trailRead = false;
        final PackSnap prevSnap = packSnap;
        long uploadNanos = 0L;
        int deferred = 0;
        for (Column c : visible) {
            if (c.vb == null || c.rest == null) {
                continue;
            }
            double dx = c.cx * 16.0 + 8.0 - cam.x;
            double dz = c.cz * 16.0 + 8.0 - cam.z;
            double d2 = dx * dx + dz * dz;
            if (c.animJob != null) {
                if (!c.animJob.isDone()) {
                    continue;
                }
                if (c.animJobBuf == c.anim) {
                    finishedScratch.add(c);      // written below, the most starved first
                    continue;
                }
                c.animJob = null;
                c.animJobBuf = null;
                c.lastAnimNanos = now;
            }
            if (d2 > (PACK_WIND_RANGE + 8.0) * (PACK_WIND_RANGE + 8.0)) {
                continue;
            }
            active++;
            if (c.lastAnimNanos == 0L) {
                frameUnbent++;      // (in wind range, and still in the rest pose)
            }
            long minGap = windGap(d2 < WIND_NEAR * WIND_NEAR ? 0 : (d2 < WIND_MID * WIND_MID ? 1 : 2));
            long idle = now - c.lastAnimNanos;
            if (idle < minGap) {
                continue;
            }
            c.windPri = (float) ((double) idle / (double) minGap);
            windCand.add(c);
        }
        // The finished wind frames are written most starved first (the column whose last frame is the oldest), within a byte budget and a time budget: nearest first starved the rest.
        if (!finishedScratch.isEmpty()) {
            finishedScratch.sort((x, y) -> Long.compare(x.lastAnimNanos, y.lastAnimNanos));
            long budgetNear = UPLOAD_NEAR;
            long budgetFar = UPLOAD_FAR;
            final long timeCap = 2_500_000L;
            int written = 0;
            for (Column c : finishedScratch) {
                double dx = c.cx * 16.0 + 8.0 - cam.x;
                double dz = c.cz * 16.0 + 8.0 - cam.z;
                boolean near = dx * dx + dz * dz < WIND_NEAR * WIND_NEAR;
                long bytes = (long) c.vertices * KjGpu.PACK_STRIDE;
                if ((near ? budgetNear <= 0L : budgetFar <= 0L) || (written > 0 && uploadNanos > timeCap)) {
                    deferred++;      // the budget of this frame is used up: the finished wind frame is written next frame (it is the oldest then)
                    continue;
                }
                long u0 = System.nanoTime();
                try {
                    ByteBuffer v = c.anim.duplicate();
                    v.clear().limit(c.vertices * KjGpu.PACK_STRIDE);
                    RenderSystem.getDevice().createCommandEncoder().writeToBuffer(c.vb.slice(0, bytes), v);
                } catch (Throwable t) {
                    noteRenderError("pack wind upload: " + t);
                }
                long u1 = System.nanoTime();
                uploadNanos += u1 - u0;
                written++;
                uploadsThisFrame++;
                windUploadCount++;
                if (near) {
                    budgetNear -= bytes;
                } else {
                    budgetFar -= bytes;
                }
                noteLatency(c.jobStart, u1);
                c.animJob = null;
                c.animJobBuf = null;
                c.lastAnimNanos = now;
            }
        }
        windColumns = active;
        // The jobs are started MOST OVERDUE FIRST (round 20b): every column is due after its own gap, the one that waited longest relative to its gap goes first. (Round 28b: the near
        // columns are no longer favoured, and the gaps follow windScale, see there.)
        int waiting = 0;
        if (!windCand.isEmpty()) {
            windCand.sort((a, b) -> Float.compare(b.windPri, a.windPri));
            final float jobSecs = jobSeconds(seconds);
            final float[] impJob = impactForJob();   // the shock waves, as they will be when this frame is shown (one copy for all jobs of this frame)
            for (Column c : windCand) {
                if (windJobs.get() > WIND_THREADS) {
                    waiting++;
                    continue;
                }
                if (!trailRead) {
                    trailRead = true;
                    trail = cfg.trample && KJGrassClient.trail != null ? KJGrassClient.trail.copyPixels() : null;   // one copy for all jobs of this frame
                }
                final PackWind.Params params = windParams(c, cfg, cam, jobSecs, trail, impJob);
                final ByteBuffer rest = c.rest;
                final ByteBuffer anim = c.anim;
                final int n = c.vertices;
                c.animJobBuf = anim;
                c.jobStart = now;
                windJobs.incrementAndGet();
                c.animJob = windPool.submit(() -> {
                    long t0 = System.nanoTime();
                    try {
                        PackWind.animate(rest, anim, n, params);
                    } finally {
                        windJobs.decrementAndGet();
                    }
                    lastWindJobMicros = (System.nanoTime() - t0) / 1000L;
                });
            }
            windCand.clear();
        }
        windWaiting = waiting;
        // the pace: slower while anything waits (a worker, or the GPU write), quicker again when nothing does
        if (waiting + deferred + plantBacklog > 0) {
            windScale = Math.min(4.0f, windScale * 1.004f);
        } else {
            windScale = Math.max(1.0f, windScale * 0.9985f);
        }
        winUploadNanos += uploadNanos;
        winUploadMax = Math.max(winUploadMax, uploadNanos);
        uploadMsThisFrame += uploadNanos / 1.0e6f;
        final float[] sw = WindfallBridge.U;
        packSnap = new PackSnap(cam.x, cam.z, seconds, windStrengthNow, cfg.lean, sw[0], sw[1], sw[2] > 0.1f, sw[24], sw[25], cfg.curlAmount(), cfg.leanScatter(),
                trailRead ? trail : (prevSnap != null ? prevSnap.trail() : null), ImpactField.snapshot(0.0f), now);
    }

    /**
     * The shared quad index buffer is replaced (and the old one closed) whenever anything in the game asks for a bigger one, and the terrain, the sky and the particles all do.
     * What prepare() took before the pass may be that old one by now, so it is asked for again here, inside the pass, right before the draws.
     */
    private void bindIndices(RenderPass pass) {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        indexBuffer = indices.getBuffer(indexCount);
        indexType = indices.type();
        pass.setIndexBuffer(indexBuffer, indexType);
    }

    private void drawPack(RenderPass pass) {
        RenderSystem.bindDefaultUniforms(pass);   // projection, globals, fog
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        pass.bindTexture("Sampler0", atlasView, nearest);
        pass.bindTexture("Sampler2", lightView, linear);
        bindIndices(pass);
        pass.setPipeline(KjGpu.packGrass());
        int drawn = 0;
        for (int i = 0; i < packDraw.size(); i++) {
            Column c = packDraw.get(i);
            if (c.vb == null) {
                continue;
            }
            pass.setUniform("DynamicTransforms", packSlices.get(i));
            pass.setVertexBuffer(0, c.vb.slice());
            pass.drawIndexed(c.vertices / 4 * 6, 1, 0, 0, 0);
            drawn++;
        }
        int plantsDrawn = plants.drawPack(pass);
        lastDrawInfo = "packGrassColumns=" + drawn + " packPlantColumns=" + plantsDrawn;
    }

    private volatile String renderError = "";
    private static final java.util.concurrent.atomic.AtomicInteger PLANT_ERRORS = new java.util.concurrent.atomic.AtomicInteger();

    /** a plant error: shown by /kjgrass status and logged (the first ones with the stack); the grass of the frame is still drawn */
    private void notePlantError(String what, Throwable t) {
        renderError = what + ": " + t;
        if (PLANT_ERRORS.incrementAndGet() <= 5) {
            KJGrassClient.LOGGER.error("KJ Foliage: {} failed (the plants are skipped this frame, the grass is drawn)", what, t);
        }
    }

    /** the last render error, shown by /kjgrass status */
    void noteRenderError(String what) {
        renderError = what;
        frameReady = false;
        packFrameReady = false;
    }

    private static void putVec4(ByteBuffer b, int at, float x, float y, float z, float w) {
        b.putFloat(at, x).putFloat(at + 4, y).putFloat(at + 8, z).putFloat(at + 12, w);
    }

    /** Draws what {@link #prepare} left. The pass must be one on the main colour + depth target. */
    public void draw(RenderPass pass) {
        drawCount++;
        drawsSincePrepare++;
        if (packFrameReady) {
            drawPack(pass);
            return;
        }
        if (!frameReady) {
            drawWithoutFrame++;
            return;
        }
        RenderSystem.bindDefaultUniforms(pass);   // the game's fog (and projection / globals, which we do not use)
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        pass.bindTexture("Sampler0", atlasView, nearest);
        pass.bindTexture("Sampler1", trailView, linear);
        pass.bindTexture("Sampler2", lightView, linear);
        pass.setUniform("KjFrame", ubo.slice(0, FRAME_BYTES));
        bindIndices(pass);
        int drawn = 0;
        long drawnVerts = 0L;
        if (!drawGrass.isEmpty()) {
            pass.setPipeline(KjGpu.grass());
            for (int i = 0; i < drawGrass.size(); i++) {
                Column c = drawGrass.get(i);
                if (c.vb == null || (Bench.running() && Bench.skip(c.tier))) {
                    continue;
                }
                pass.setUniform("KjColumn", ubo.slice(FRAME_ENTRIES + i, 32));
                pass.setVertexBuffer(0, c.vb.slice());
                pass.drawIndexed(c.vertices / 4 * 6, 1, 0, 0, 0);
                drawn++;
                drawnVerts += c.vertices;
            }
        }
        int plantDrawn = 0;
        if (plantsReady) {
            try {
                plantDrawn = plants.draw(pass, ubo, plantEntryBase);
            } catch (Throwable t) {
                notePlantError("plants draw", t);
            }
        }
        lastDrawInfo = "grassColumns=" + drawn + " grassVertices=" + drawnVerts + " plantColumns=" + plantDrawn;
        Bench.noteDraw(drawn, drawnVerts);
    }

    /** Margin (blocks) on the "is anything of this column still visible" tests: they sample the column, they do not integrate it. */
    private static final double EFF_MARGIN = 2.5;
    /** how much the distance grows towards the edge of the screen (the same 0.5 as in the shader, WindCode.FADE) */
    static final double GAZE_K = 0.5;
    /** the gaze weighting is full inside GAZE_FAR - 32 blocks and gone at GAZE_FAR (the same 64 as in the shader) */
    static final double GAZE_FAR = 64.0;

    /** Horizontal look direction of the camera (length = cos(pitch)); the shader and the culling weight distances with it. */
    private float lookX = 0.0f;
    private float lookZ = 1.0f;

    private void updateLook(CameraRenderState camera) {
        double yaw = Math.toRadians(camera.yRot);
        double pitch = Math.toRadians(camera.xRot);
        lookX = (float) (-Math.sin(yaw) * Math.cos(pitch));
        lookZ = (float) (Math.cos(yaw) * Math.cos(pitch));
    }

    /**
     * The distance the shader fades with: the real horizontal distance, longer towards the edge of the screen (up to x1.5 at
     * 60 degrees off the look direction), so the detail concentrates where the player looks. Same formula as WindCode.FADE.
     */
    private double effDist(double dx, double dz) {
        double d = Math.sqrt(dx * dx + dz * dz);
        double ll = Math.sqrt((double) lookX * lookX + (double) lookZ * lookZ);
        if (d <= 3.0 || ll <= 0.05) {
            return d;
        }
        double cos = (dx * lookX + dz * lookZ) / (d * ll);
        double g = Math.max(0.0, Math.min(1.0, (0.47 - cos) / 0.64));   // nothing inside the screen (62 degrees), full at 100 degrees
        g *= Math.max(0.0, Math.min(1.0, (GAZE_FAR - d) / 32.0));       // only the near field: the LOD boundaries further out use the plain distance
        return d * (1.0 + GAZE_K * ll * g);
    }

    /** Smallest {@link #effDist} inside a column (the nearest point and the corners are sampled). */
    private double minEffDist(double ox, double oz, Vec3 cam) {
        double x0 = ox - cam.x;
        double z0 = oz - cam.z;
        // nearest point of the column to the camera (the camera is at 0, 0 here)
        double px = x0 > 0.0 ? x0 : (x0 + 16.0 < 0.0 ? x0 + 16.0 : 0.0);
        double pz = z0 > 0.0 ? z0 : (z0 + 16.0 < 0.0 ? z0 + 16.0 : 0.0);
        double best = effDist(px, pz);
        best = Math.min(best, effDist(x0, z0));
        best = Math.min(best, effDist(x0 + 16.0, z0));
        best = Math.min(best, effDist(x0, z0 + 16.0));
        best = Math.min(best, effDist(x0 + 16.0, z0 + 16.0));
        return best;
    }


    private int lastVisible = 0;
    private int dipLogs = 0;

    /** a frame that draws less than a third of the columns of the frame before is written to the log (a blink of the whole map shows up here, a turn of the head does not) */
    private void noteVisible(int n, String mode) {
        if (lastVisible >= 24 && n * 3 < lastVisible && dipLogs < 30) {
            dipLogs++;
            int withMesh = 0;
            int building = 0;
            for (Column c : columns.values()) {
                if (c.vb != null) {
                    withMesh++;
                }
                if (c.building) {
                    building++;
                }
            }
            KJGrassClient.LOGGER.info("KJ Foliage: the visible grass columns fell from {} to {} in one frame ({}; columns={}, with a mesh={}, being built={}, tick {})",
                    lastVisible, n, mode, columns.size(), withMesh, building, tickCounter);
        }
        lastVisible = n;
    }

    /** Columns inside the view frustum that have a mesh and are not entirely faded out, nearest first. */
    private List<Column> collectVisible(Vec3 cam, Frustum frustum, GrassConfig cfg) {
        List<Column> out = visibleScratch;
        out.clear();
        double farEff = cfg.fadeEnd() + EFF_MARGIN;
        for (Column c : columns.values()) {
            if (c.vb == null) {
                continue;
            }
            double ox = c.cx * 16.0;
            double oz = c.cz * 16.0;
            c.minEff = minEffDist(ox, oz, cam);
            if (c.minEff > farEff) {
                continue;   // every tuft of it is shrunk to nothing by the distance fade
            }
            // (2.5 blocks of margin: the fronds of a fern (reach up to 1.3 blocks around a centre that can sit at the edge) and the long leaning blades of a tuft reach out of the column)
            if (frustum != null && !frustum.isVisible(new AABB(ox - 2.5, c.minY - 1, oz - 2.5, ox + 18.5, c.maxY + 2, oz + 18.5))) {
                continue;
            }
            double dx = ox + 8.0 - cam.x;
            double dz = oz + 8.0 - cam.z;
            c.camDist2 = dx * dx + dz * dz;
            out.add(c);
        }
        out.sort((a, b) -> Double.compare(a.camDist2, b.camDist2));
        return out;
    }

    // ---------------- wind climate: weather + time of day ----------------
    private double windPhase = 0.0;
    /** the smoothed frame time the wind clock advances by */
    private double windDt = 0.0;
    private long lastWindNanos = 0L;
    private float envStrength = 1.0f;
    private float envSpeed = 1.0f;
    /** round 15h: the wind strength is the old one + 0.25 (25 %: a step of the slider; the slider at 1 included), the wind + 0.5 (50 %) faster (on top of the hidden gain of 1.15 of round 15) */
    private static final float WIND_BOOST = 1.25f;
    private static final double WIND_SPEED_GAIN = 1.15 * 1.50;
    float windStrengthNow = 1.0f;
    /** how wet the grass is, 0..1: it follows the rain quickly and dries over about a minute (the vertex shader darkens the colour; own shader only) */
    private float wetNow = 0.0f;

    private String climateState = "off";

    /** True once the wind has been advanced at least once (so other mods may read it). */
    boolean windRunning() {
        return lastWindNanos != 0L;
    }

    /**
     * The wind at a world position now, {dirX, dirZ, gust, strength}: the same formula as WindCode (the vertex shader),
     * computed with the same phase the shader gets, so what flies in the air matches what the grass does.
     */
    double[] windAt(double x, double z) {
        double t = windPhase * 0.28;   // the shader: t = WindParams.x * WindParams.w * 0.28 (w = 1)
        double hd = Math.toRadians(WindfallBridge.headingDeg(KJGrassClient.config));   // round 14: one fixed direction (see WindfallBridge.headingDeg)
        double wx = Math.sin(hd);
        double wz = -Math.cos(hd);
        final double xw = WindfallBridge.nearX(x);   // (round 45: as the shaders see the position: wrapped to 4096, plus the offsets of the pivot of the pattern, see WindfallBridge.updatePivot)
        final double zw = WindfallBridge.nearZ(z);
        double across = xw * -wz + zw * wx + WindfallBridge.U[25];
        double along = xw * wx + zw * wz + WindfallBridge.U[24];
        double rr = along + 12.0 * Math.sin(across * 0.014 + 0.9) + 4.0 * Math.sin(across * 0.031 - 1.3);   // as in WindCode (round 14b): the crests travel along the wind
        double wp = 1.1 * Math.sin(across * 0.050 + along * 0.022 + t * 0.22 + 1.2 * Math.sin(along * 0.035 - across * 0.018 + t * 0.15))
                + 0.45 * Math.sin(across * 0.080 - along * 0.040 - t * 0.33);   // the crest warp (as in WindCode)
        double g1 = Math.sin(rr * 0.43 - t * 10.8 + wp);
        double g3 = Math.sin(rr * 0.29 - t * 6.6 - 0.6 * wp);
        double gust = 0.5 + 0.5 * Math.sin((0.65 * g1 + 0.35 * g3) * 1.7);   // round wave shape (as in WindCode)
        double env = 0.5 + 0.5 * Math.sin(t * 0.37 + along * 0.018 + 2.0 * Math.sin(t * 0.11 + across * 0.012));
        double env2 = 0.5 + 0.5 * Math.sin(t * 0.83 - along * 0.04 + 1.3 * Math.sin(across * 0.03 + t * 0.29));
        double pat = 0.5 + 0.5 * Math.sin(across * 0.075 + along * 0.034 - t * 0.45 + 1.3 * Math.sin(across * 0.031 - along * 0.020 + t * 0.17));
        // the wind zones of WindCode (round 10): wide smooth lanes of strong and of calm wind, (the direction does not veer any more, round 14)
        double zA = Math.sin(across * 0.046 + 1.5 * Math.sin(along * 0.011 + t * 0.07 + across * 0.009) + t * 0.11 + 0.6);
        double zB = Math.sin(across * 0.081 + along * 0.019 - t * 0.14 + 1.2 * Math.sin(along * 0.027 - across * 0.021 + t * 0.09) + 2.3);
        double zC = Math.sin(across * 0.021 - along * 0.012 + t * 0.05 + 1.0 * Math.sin(across * 0.034 + along * 0.016 + 4.0));
        double zk = Math.min(1.0, Math.max(0.0, (0.5 + 0.5 * (0.45 * zA + 0.30 * zB + 0.25 * zC) - 0.12) / 0.76));
        double zone = 0.30 + (1.75 - 0.30) * zk * zk * (3.0 - 2.0 * zk);
        double wvx = wx;   // no veer any more
        double wvz = wz;
        gust = gust * (0.55 + 0.75 * env * (0.55 + 0.45 * env2)) * (0.85 + 0.30 * pat) * zone;
        gust = 0.16 + 0.84 * gust;   // (round 15: the floor of the wind, as in WindCode)
        double stU = across + 3.5 * Math.sin(along * 0.22 + t * 0.9) + 1.8 * Math.sin(along * 0.47 - t * 1.7 + across * 0.05);
        double stV = along * 0.055 - t * 0.8;
        double stK = 0.46 * Math.sin(stU * 0.62 + 1.7 * Math.sin(stV * 0.9 + 1.3))
                + 0.32 * Math.sin(stU * 1.07 + 2.3 + 1.9 * Math.sin(stV * 0.6 + 4.0))
                + 0.22 * Math.sin(stU * 1.83 + 5.1 + 1.2 * Math.sin(stV * 1.3 + 0.7));
        gust = Math.min(1.3, Math.max(0.0, gust * (1.0 + 0.26 * stK)));
        gust = Math.min(1.0, gust);   // Windfall expects 0..1
        return new double[] {wvx, wvz, gust, windStrengthNow};
    }

    // time of day (ticks, 0 = 06:00) -> wind factor: light mornings, strongest in the afternoon, quiet night
    private static final float[] DAY_T = {0f, 3000f, 6000f, 9500f, 12500f, 14500f, 18000f, 24000f};
    private static final float[] DAY_F = {0.82f, 0.88f, 1.00f, 1.22f, 1.10f, 0.95f, 0.85f, 0.82f};

    private static float dayFactor(long dayTime) {
        float t = (float) (dayTime % 24000L);
        for (int i = 0; i < DAY_T.length - 1; i++) {
            if (t <= DAY_T[i + 1]) {
                float k = (t - DAY_T[i]) / (DAY_T[i + 1] - DAY_T[i]);
                k = k * k * (3.0f - 2.0f * k);
                return DAY_F[i] + (DAY_F[i + 1] - DAY_F[i]) * k;
            }
        }
        return DAY_F[DAY_F.length - 1];
    }

    /** Advances the wind clock and the weather / time-of-day strength; returns the wind phase for the shaders. */
    private float updateWind(Minecraft mc, GrassConfig cfg, float tickDelta) {
        long now = System.nanoTime();
        double dt = lastWindNanos == 0L ? 0.0 : Math.min(0.1, (now - lastWindNanos) * 1.0e-9);
        lastWindNanos = now;
        if (mc.isPaused()) {
            dt = 0.0;
        }
        float targetStrength = 1.0f;
        float targetSpeed = 1.0f;
        if (cfg.weatherWind && mc.level != null && mc.level.dimensionType().hasSkyLight()) {
            float rain = mc.level.getRainLevel(tickDelta);
            float thunder = mc.level.getThunderLevel(tickDelta);
            float time = dayFactor(mc.level.getOverworldClockTime());
            targetStrength = time * (0.90f + 0.80f * rain) * (1.0f + 0.40f * thunder);
            targetSpeed = (0.95f + 0.45f * rain) * (1.0f + 0.25f * thunder);
            climateState = String.format("time x%.2f rain %.2f storm %.2f", time, rain, thunder);
        } else {
            climateState = "off";
        }
        float rainNow = 0.0f;
        if (mc.level != null && mc.level.dimensionType().hasSkyLight()) {
            rainNow = mc.level.getRainLevel(tickDelta);
        }
        wetNow += (rainNow - wetNow) * (float) Math.min(1.0, dt * (rainNow > wetNow ? 0.35 : 0.014));
        if (!cfg.wetGrass) {
            wetNow = 0.0f;   // /kjgrass wetgrass false: no wet grass (neither the darker colour nor the leaning normal)
        }
        float k = (float) Math.min(1.0, dt * 0.6);   // eases over a couple of seconds
        envStrength += (targetStrength - envStrength) * k;
        envSpeed += (targetSpeed - envSpeed) * k;
        windStrengthNow = cfg.windOn ? cfg.windStrength * WIND_BOOST * envStrength : 0.0f;   // the setting "Wind" off: no wind at all (the grass, the plants and the Windfall link)
        // The wind clock advances by a SMOOTHED frame time: frames take 8, 25, 12 ms by turns, but the picture reaches the screen at an even rhythm, so a clock
        // that jumps by the raw time of each frame makes an even breeze look uneven (the "ticking"). The average of the last ~8 frames is used instead (the sum over
        // time is the same, only the jitter is spread out); it costs nothing. While paused the clock stops (and restarts from the real time after it).
        if (dt <= 0.0) {
            windDt = 0.0;
        } else {
            windDt = windDt <= 0.0 ? dt : windDt + (dt - windDt) * 0.12;
        }
        windRateNow = (float) (cfg.windSpeed * envSpeed * WIND_SPEED_GAIN);
        windPhase += windDt * cfg.windSpeed * envSpeed * WIND_SPEED_GAIN;   // (round 15: a hidden gain of 1.15, the whole wind a bit faster; the slider still reads 1.00 at the default)
        return (float) windPhase;
    }

    /** the loader module calls this when the game shuts down / the world closes */
    public void close() {
        clearAll("closing");
        ubo.close();
        plants.close();
    }
}
