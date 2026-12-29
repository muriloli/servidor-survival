package com.khaojee05.kjgrass;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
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

/**
 * The plants (flowers, crops, mushrooms, saplings, grass, ferns ...): the game's own plants are made invisible (PlantSet + AbstractBlockStateMixin), and
 * the same plants are drawn here with the wind of the grass, one mesh per chunk column. The vertices are moved by the vertex shader (kj_plant.vsh)
 * from their rest pose, every frame.
 */
final class PlantManager {
    private static final class Col {
        final int cx;
        final int cz;
        boolean building = false;
        boolean dirty = false;
        boolean settled = false;
        boolean removed = false;
        long builtAtTick = 0;
        /** the level of detail the mesh was built with (-1 = not built yet) and the one the last scan wants */
        int tier = -1;
        int wantTier = 0;
        PlantMesh mesh;
        int minY;
        int maxY;
        int vertices;
        double camDist2;
        // shader-pack mode: the rest pose (44 byte vertices) and the pack vertices that are bent on a worker thread and written to the mesh
        ByteBuffer rest;
        ByteBuffer anim;
        java.util.concurrent.Future<?> animJob;
        ByteBuffer animJobBuf;
        long lastAnimNanos;
        /** when the running wind job was started (System.nanoTime) */
        long jobStart;
        /** shader-pack wind: how overdue the next wind frame of this column is (1 = due now), see animatePack */
        float windPri;
        /** shader-pack wind on the GPU (PackGpu): the rest pose in OpenGL objects and the OpenGL id of the vertex buffer the animated vertices go to (null / 0 = CPU wind) */
        PackGpu.Src src;
        int outHandle;
        /** the GPU wind has bent this column at least once (a column out of the wind range is bent once, then keeps that pose) */
        boolean gpuBent;

        Col(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }

        void cancelAnim() {
            animJob = null;   // (not cancelled: a job that never started would never count windJobs down, see GrassManager.Column.freeMesh)
            animJobBuf = null;
        }

        void freeMesh() {
            if (mesh != null) {
                mesh.close();
                mesh = null;
            }
            cancelAnim();
            rest = null;
            anim = null;
            if (src != null) {
                src.close();
                src = null;
            }
            outHandle = 0;
            gpuBent = false;
            vertices = 0;
        }
    }

    private record Done(Col col, PlantMeshBuilder.Result result, boolean failed, boolean pack, int tier, boolean bent) {
    }

    /** plants closer than this are animated every frame (in the vertex shader); further away they stand in their rest pose (the wind fades out there anyway) */
    private static final double ANIM_MID = 112.0;

    private final Map<Long, Col> columns = new HashMap<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private final Set<Long> dirtyQueue = ConcurrentHashMap.newKeySet();
    private final ExecutorService pool = Executors.newFixedThreadPool(GrassManager.WORKERS, r -> {
        Thread t = new Thread(r, "KJGrass-plants");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    private final List<Col> visibleScratch = new ArrayList<>();
    /** the columns of this frame (prepareColumns -> writeColumns -> draw) */
    private List<Col> frameCols = new ArrayList<>();
    private ClientLevel lastWorld;
    private int inFlight = 0;
    private long tick = 0;
    private long pendingDirtyAt = -1;
    private long lastReloadTick = -1000;
    /** the plants cannot be taken over (the mixin is not active, no animator): stays until the setting is switched off and on again */
    private boolean blocked = false;
    private String state = "off";
    /** a shader pack (Iris) is on and the mod works with it: the plants are built in the vertex layout of the pack and bent on the CPU */
    private boolean packMode = false;

    private static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    // ------------------------------------------------------------------ invalidation

    void markDirtyAt(BlockPos pos) {
        dirtyQueue.add(key(pos.getX() >> 4, pos.getZ() >> 4));
    }

    /** every column is rebuilt now and once more a moment later (after a resource reload the models may not be baked yet at the first try) */
    void markAllDirty() {
        for (Col c : columns.values()) {
            c.dirty = true;
        }
        pendingDirtyAt = tick + 60;
    }

    void clearAll(String why) {
        if (!columns.isEmpty()) {
            KJGrassClient.LOGGER.info("KJ Foliage: all {} plant columns are dropped: {}", columns.size(), why);
        }
        for (Col c : columns.values()) {
            c.removed = true;
            c.freeMesh();
        }
        columns.clear();
        dirtyQueue.clear();
        while (done.poll() != null) {
            // (the buffers are plain memory: nothing to free)
        }
        inFlight = 0;
    }

    // ------------------------------------------------------------------ per tick

    void tick(Minecraft mc, GrassConfig cfg) {
        // shader packs: the grass is drawn through the pack (GrassManager, static meshes); the game's plants are drawn by the game again. While the mod rests (no Iris API) nothing is hidden.
        boolean shader = GrassManager.irisShaderPackInUse();
        boolean pack = shader && cfg.shaderPackFallback && PackBridge.available();
        boolean want = cfg.enabled && !(shader && !pack);
        if (!want) {
            blocked = false;
        }
        // the game's ferns are drawn by the grass meshes (the fern of the author's model) as long as the grass makes textured tufts; otherwise the plant system keeps them
        // (the fail-safe of GrassManager: the grass could not be built here, so the mod takes over nothing and the game draws its own grass, ferns and plants)
        final boolean safe = GrassManager.safeMode;
        boolean replace = want && cfg.texMesh && TuftData.ready && !safe;
        if (pack != packMode) {
            packMode = pack;      // a shader pack was switched on or off: the meshes have the other vertex layout
            clearAll("the shader pack mode changed (pack mode " + pack + ")");
        }
        // round 9: the grass plants of the game / the resource pack are hidden by the mixin while the mod is on, unless the setting "Resource pack grass" shows them
        // round 10: ... and the setting "Wind on plants" decides whether the plants are drawn by the mod (with its wind, in place of the shader pack's) or by the game
        PlantSet.setWishes(want && !cfg.packGrass && !safe, want && cfg.windOn && !safe);
        PlantSet.setModPlantsWish(cfg.modPlantWind);
        // Wind off + the pack's grass shown + no shader pack: the plant system draws that grass without wind, to give it levels of detail (see PlantSet.staticWish)
        PlantSet.setStaticGrassWish(want && cfg.packGrass && !cfg.windOn && !safe && !GrassManager.irisShaderPackInUse());
        if (want != PlantSet.applied() && !(want && blocked)) {
            switchTo(mc, want, replace);
        } else if (want && PlantSet.applied() && replace != PlantSet.replacingFerns()) {
            switchTo(mc, true, replace);
        } else if (!PlantSet.wishesApplied()) {
            regrass(mc);
        }
        ClientLevel world = mc.level;
        if (world != lastWorld) {
            clearAll("the world changed");
            lastWorld = world;
        }
        if (!PlantSet.applied() || world == null || mc.player == null) {
            return;
        }
        if (!PlantSet.drawing()) {
            if (!columns.isEmpty()) {
                clearAll("the wind of the plants is off");      // "Wind on plants" is off: nothing to draw, nothing to keep
            }
            return;
        }
        tick++;
        if (tick - lastReloadTick > 100 && PlantSet.takeReload()) {
            reloadChunks(mc, "a plant model gave nothing: " + PlantSet.lastFailure());      // the game draws that plant again (at most every 5 seconds)
            lastReloadTick = tick;
        }
        if (pendingDirtyAt > 0 && tick >= pendingDirtyAt) {
            pendingDirtyAt = -1;
            for (Col c : columns.values()) {
                c.dirty = true;
            }
        }

        // block changes: rebuilt at once, so a broken flower does not stay for long
        List<Col> hot = new ArrayList<>();
        for (Iterator<Long> it = dirtyQueue.iterator(); it.hasNext(); ) {
            Col c = columns.get(it.next());
            it.remove();
            if (c != null) {
                c.dirty = true;
                hot.add(c);
            }
        }
        for (Col c : hot) {
            if (inFlight >= FrameLoad.cap(GrassManager.MAX_IN_FLIGHT)) {
                break;
            }
            if (!c.building) {
                submit(world, c, Math.max(0, c.tier));
            }
        }

        if ((tick & 3L) == 0L) {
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
            List<Col> wanted = new ArrayList<>();
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    int cx = pcx + dx;
                    int cz = pcz + dz;
                    double dist = distanceToColumn(px, pz, cx, cz);
                    if (dist > range || !world.hasChunk(cx, cz)) {
                        continue;
                    }
                    long k = key(cx, cz);
                    Col c = columns.get(k);
                    if (c == null) {
                        c = new Col(cx, cz);
                        columns.put(k, c);
                        c.dirty = true;
                    }
                    if (c.building) {
                        continue;
                    }
                    c.wantTier = GrassManager.tierFor(dist, c.tier, cfg);
                    boolean need = c.dirty || c.tier != c.wantTier;      // (a new level of detail = the plants of the column are built again)
                    if (!need && !c.settled && tick - c.builtAtTick > 30) {
                        need = true;       // light data often arrives after the chunk itself: once more so the plants are lit right
                    }
                    if (!need && dist < 64.0 && tick - c.builtAtTick > 600) {
                        need = true;       // refresh the light of the plants around the player now and then
                    }
                    if (need) {
                        wanted.add(c);
                    }
                }
            }
            for (Iterator<Col> it = columns.values().iterator(); it.hasNext(); ) {
                Col c = it.next();
                if (distanceToColumn(px, pz, c.cx, c.cz) > range + 48 || !world.hasChunk(c.cx, c.cz)) {
                    c.removed = true;
                    c.freeMesh();
                    it.remove();
                }
            }
            wanted.sort((a, b) -> Double.compare(distanceToColumn(px, pz, a.cx, a.cz), distanceToColumn(px, pz, b.cx, b.cz)));
            for (Col c : wanted) {
                if (inFlight >= FrameLoad.cap(GrassManager.MAX_IN_FLIGHT)) {
                    break;
                }
                submit(world, c, c.wantTier);
            }
        }

        // upload finished meshes (render thread)
        int uploads = 0;
        final long uploadT0 = System.nanoTime();
        Done d;
        while ((uploads == 0 || (uploads < GrassManager.UPLOAD_MAX && System.nanoTime() - uploadT0 < GrassManager.UPLOAD_BUDGET_NANOS)) && (d = done.poll()) != null) {
            inFlight = Math.max(0, inFlight - 1);
            Col c = d.col;
            c.building = false;
            if (c.removed || lastWorld == null) {
                continue;
            }
            if (d.failed || d.pack != packMode) {
                c.dirty = true;       // the world was changing under the worker (or a shader pack was switched meanwhile): try again
                continue;
            }
            boolean firstBuild = c.builtAtTick == 0;
            c.builtAtTick = tick;
            c.tier = d.tier;
            if (!firstBuild) {
                c.settled = true;
            }
            if (d.result == null) {
                c.freeMesh();
                continue;
            }
            PlantMesh old = c.mesh;
            c.cancelAnim();
            if (c.src != null) {
                c.src.close();
                c.src = null;
                c.outHandle = 0;
            }
            c.gpuBent = false;
            if (d.result.pack() != null) {
                c.mesh = PlantMesh.create(d.result.pack().duplicate(), d.result.vertices());
                PackGpu.Src gpuSrc = null;
                if (PackGpu.ensure()) {
                    final int handle = PackGpu.handleOf(c.mesh.vbo);
                    if (handle != 0) {
                        gpuSrc = PackGpu.sourcePlants(d.result.data(), d.result.vertices());
                        c.outHandle = gpuSrc != null ? handle : 0;
                    }
                }
                if (gpuSrc != null) {
                    c.src = gpuSrc;            // the wind of this column runs on the GPU (PackGpu): no CPU copy is kept
                    c.rest = null;
                    c.anim = null;
                } else {
                    c.rest = d.result.data();      // kept for the wind of the pack mode (see animatePack)
                    c.anim = d.result.pack();
                }
            } else {
                c.mesh = PlantMesh.create(d.result.data(), d.result.vertices());
                // (the data is plain memory: the GPU has its own copy now)
                c.rest = null;
                c.anim = null;
            }
            if (old != null) {
                old.close();
            }
            c.vertices = d.result.vertices();
            c.minY = d.result.minY();
            c.maxY = d.result.maxY();
            c.lastAnimNanos = d.bent ? System.nanoTime() : 0L;   // (a mesh that was not bent yet gets its first wind frame at once)
            uploads++;
        }
    }

    private void submit(ClientLevel world, Col c, int tier) {
        c.building = true;
        c.dirty = false;
        inFlight++;
        final Col col = c;
        final PlantMeshBuilder.Opts opts = new PlantMeshBuilder.Opts(PlantSet.applied(), packMode, tier);
        pool.execute(() -> {
            PlantMeshBuilder.Result res = null;
            boolean failed = false;
            boolean bent = false;
            try {
                res = PlantMeshBuilder.build(world, col.cx, col.cz, opts);
            } catch (Throwable t) {
                failed = true;
                GrassManager.recordFailure("plant", t);
            }
            if (opts.pack() && res != null && res.pack() != null && !PackGpu.active()) {   // (the GPU wind bends a new column in the frame it is first drawn)
                try {
                    GrassManager gm = KJGrassClient.manager;
                    PackWind.Params wp = gm != null ? gm.snapParams(col.cx, col.cz, false) : null;
                    if (wp != null) {
                        PackWind.animatePlants(res.data(), res.pack(), res.vertices(), wp);   // the first wind frame (see GrassManager.PackSnap)
                        bent = true;
                    }
                } catch (Throwable t) {
                    KJGrassClient.LOGGER.warn("KJ Foliage: the first wind frame of a plant column failed ({}), it is shown straight until its next one", t.toString());
                }
            }
            done.add(new Done(col, res, failed, opts.pack(), tier, bent));
        });
    }

    /** The setting "Resource pack grass" (or the mod on / off) changed: flag or un-flag the grass plants of the game, keep the rest as it is, and rebuild the chunk meshes. */
    private void regrass(Minecraft mc) {
        PlantSet.apply(PlantSet.applied(), PlantSet.replacingFerns());
        if (!PlantSet.drawing()) {
            clearAll("the plant settings changed and no plants are drawn any more");
        }
        if (PlantSet.grassHidden() && !PlantSet.grassHideWorks()) {
            KJGrassClient.LOGGER.warn("KJ Grass: the grass plants of the game cannot be hidden here (mixin not active): they are drawn with the tufts");
        }
        reloadChunks(mc, "the plant settings changed (resource pack grass / wind / other mods' plants)");
        // round 23: the meshes that are there were built under the OLD setting (the grass plants in them, or none): rebuild every column now, nearest first, and once more a moment later
        // (the game's chunk meshes are rebuilt asynchronously by allChanged). Before, only the columns that got built later (walking on) followed the setting.
        markAllDirty();
    }

    /** Takes the plants over (or gives them back to the game) and rebuilds the chunk meshes. */
    private void switchTo(Minecraft mc, boolean on, boolean replace) {
        if (on) {
            PlantSet.apply(true, replace);
            if (!PlantSet.takeoverWorks()) {
                PlantSet.apply(false, false);
                blocked = true;
                state = "off: the game's plants cannot be hidden here (mixin not active)";
                KJGrassClient.LOGGER.warn("KJ Grass plants: {}", state);
                return;
            }
            state = "on";
        } else {
            PlantSet.apply(false, false);
            clearAll("the plants were given back to the game");
            state = "off";
        }
        reloadChunks(mc, on ? "the plants were taken over by the mod (replace ferns: " + replace + ")" : "the plants were given back to the game");
        markAllDirty();                                // (round 23: the plant meshes that are there were built under the old setting)
        if (KJGrassClient.manager != null) {
            KJGrassClient.manager.markAllDirty("the replaced ferns changed");      // the grass meshes draw (or stop drawing) the replaced ferns
        }
    }

    /** how often the game was told to rebuild every chunk mesh (the whole world blinks while it does), and why the last time */
    private static volatile int chunkReloads = 0;
    private static volatile String lastReloadWhy = "";

    private static void reloadChunks(Minecraft mc, String why) {
        if (mc.level != null && mc.levelExtractor != null) {
            chunkReloads++;
            lastReloadWhy = why;
            KJGrassClient.LOGGER.info("KJ Foliage: every chunk mesh is rebuilt: {}", why);
            mc.levelExtractor.allChanged();
        }
    }

    private static double distanceToColumn(double px, double pz, int cx, int cz) {
        double minX = cx * 16.0;
        double minZ = cz * 16.0;
        double dx = Math.max(Math.max(minX - px, 0.0), px - (minX + 16.0));
        double dz = Math.max(Math.max(minZ - pz, 0.0), pz - (minZ + 16.0));
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ------------------------------------------------------------------ drawing

    boolean wantsDraw() {
        return PlantSet.drawing() && !columns.isEmpty();
    }

    /** nothing to write to the GPU for the plants besides the uniform entries (kept so the manager has one place to call) */
    void prepareGpu(Minecraft mc, GrassConfig cfg) {
    }

    /** Picks the columns to draw this frame (visible, nearest first); returns how many uniform entries they need. */
    int prepareColumns(GrassManager.Frame frame, GrassConfig cfg) {
        frameCols = new ArrayList<>(pickColumns(frame.cam, frame.frustum, cfg));
        return frameCols.size();
    }

    /** the columns of this frame: with a mesh, inside the render distance (beyond it the terrain is not drawn, nothing may float there), in view; nearest first */
    private List<Col> pickColumns(Vec3 cam, Frustum frustum, GrassConfig cfg) {
        List<Col> out = visibleScratch;
        out.clear();
        for (Col c : columns.values()) {
            if (c.mesh == null) {
                continue;
            }
            if (distanceToColumn(cam.x, cam.z, c.cx, c.cz) > cfg.rangeBlocks()) {
                continue;      // (the meshes stay a while so nothing is rebuilt at the border)
            }
            double ox = c.cx * 16.0;
            double oz = c.cz * 16.0;
            if (frustum != null && !frustum.isVisible(new AABB(ox, c.minY - 1, oz, ox + 16.0, c.maxY + 3, oz + 16.0))) {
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

    /** Writes the uniform entries of the columns chosen by {@link #prepareColumns}; returns the biggest index count among them. */
    int writeColumns(ByteBuffer b, int entryBase, GrassManager.Frame frame, GrassConfig cfg) {
        Vec3 cam = frame.cam;
        int maxIndices = 0;
        for (int i = 0; i < frameCols.size(); i++) {
            Col c = frameCols.get(i);
            double ox = c.cx * 16.0;
            double oz = c.cz * 16.0;
            double dist = distanceToColumn(cam.x, cam.z, c.cx, c.cz);
            float rest = dist <= ANIM_MID ? 0.0f : 1.0f;      // far away the plants stand in their rest pose (the wind fades out there anyway)
            int at = (entryBase + i) * KjGpu.Ubo.ALIGN;
            b.putFloat(at, WindfallBridge.wrapNearX(ox)).putFloat(at + 4, 0f)
                    .putFloat(at + 8, WindfallBridge.wrapNearZ(oz)).putFloat(at + 12, rest);
            b.putFloat(at + 16, (float) (ox - cam.x)).putFloat(at + 20, (float) (0.0 - cam.y))
                    .putFloat(at + 24, (float) (oz - cam.z)).putFloat(at + 28, 0f);
            maxIndices = Math.max(maxIndices, c.mesh.vertexCount / 4 * 6);
        }
        return maxIndices;
    }

    /** Draws the columns (inside the manager's pass: the samplers, KjFrame and the index buffer are already set). Returns how many were drawn. */
    int draw(RenderPass pass, KjGpu.Ubo ubo, int entryBase) {
        if (frameCols.isEmpty()) {
            return 0;
        }
        pass.setPipeline(KjGpu.plant());
        int n = 0;
        for (int i = 0; i < frameCols.size(); i++) {
            Col c = frameCols.get(i);
            if (c.mesh == null || c.mesh.vbo == null) {
                continue;
            }
            pass.setUniform("KjColumn", ubo.slice(entryBase + i, 32));
            pass.setVertexBuffer(0, c.mesh.vbo.slice());
            pass.drawIndexed(c.mesh.vertexCount / 4 * 6, 1, 0, 0, 0);
            n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ shader-pack mode

    /** columns this near (blocks, to the middle of the column) are refreshed as fast as the CPU allows (about 60 times a second), up to PACK_MID about 25 times, beyond it about 11 times */
    private static final double PACK_NEAR = 28.0;
    private static final double PACK_MID = 44.0;
    /** plants further away than this stand in their rest pose */
    private static final double PACK_RANGE = 56.0;
    private static final long UPLOAD_NEAR = 1L << 20;
    private static final long UPLOAD_FAR = 1L << 19;

    private List<Col> packCols = new ArrayList<>();
    private final List<GpuBufferSlice> packSlices = new ArrayList<>();
    private int packWindUploads = 0;
    private final List<Col> windCand = new ArrayList<>();

    int packColumns() {
        return packCols.size();
    }

    /**
     * Shader-pack mode: picks the columns, writes the finished wind frames to the GPU, starts the next ones, and makes one DynamicTransforms entry (the view and the offset of the
     * column to the camera, as the game does it for a chunk section) per column. Returns the biggest index count among the columns.
     */
    int preparePack(Vec3 cam, Frustum frustum, Matrix4f view, GrassConfig cfg, GrassManager gm, float seconds) {
        packSlices.clear();
        packCols = new ArrayList<>();
        List<Col> cols = pickColumns(cam, frustum, cfg);
        if (cols.isEmpty() || !packMode) {
            return 0;
        }
        gpuColumns = 0;
        if (PackGpu.active()) {
            gpuWind(gm, cols, cfg, cam, seconds);
        }
        animatePack(gm, cols, cfg, cam, seconds);   // (the columns whose wind runs on the CPU: all of them when the GPU wind is off)
        org.joml.Vector4f white = new org.joml.Vector4f(1.0f, 1.0f, 1.0f, 1.0f);
        int maxIndices = 0;
        for (Col c : cols) {
            org.joml.Vector3f off = new org.joml.Vector3f((float) (c.cx * 16.0 - cam.x), (float) (0.0 - cam.y), (float) (c.cz * 16.0 - cam.z));
            packSlices.add(RenderSystem.getDynamicUniforms().writeTransform(view, white, off, new Matrix4f()));
            maxIndices = Math.max(maxIndices, c.vertices / 4 * 6);
        }
        packCols = new ArrayList<>(cols);
        return maxIndices;
    }

    /** columns of the last frame whose wind ran on the GPU (plants) */
    int gpuColumns = 0;

    /** Round 30: the wind of the plants on the GPU, the same pass as the grass (GrassManager.gpuWind). */
    private void gpuWind(GrassManager gm, List<Col> cols, GrassConfig cfg, Vec3 cam, float seconds) {
        final com.mojang.blaze3d.textures.GpuTextureView trailTex = gm.gpuTrailView();
        if (trailTex == null) {
            return;
        }
        boolean any = false;
        for (Col c : cols) {
            if (c.src != null) {
                any = true;
                break;
            }
        }
        if (!any || !PackGpu.begin(true, cfg, seconds, gm.windStrengthNow, gm.wetNow(), gm.lookX(), gm.lookZ(), 0.0f, 0.0f, trailTex)) {
            return;
        }
        try {
            final double reach = (PACK_RANGE + 8.0) * (PACK_RANGE + 8.0);
            for (Col c : cols) {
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

    private void animatePack(GrassManager gm, List<Col> cols, GrassConfig cfg, Vec3 cam, float seconds) {
        windCand.clear();
        long now = System.nanoTime();
        byte[] trail = null;
        boolean trailRead = false;
        long budgetNear = UPLOAD_NEAR;
        long budgetFar = UPLOAD_FAR;
        for (Col c : cols) {   // nearest first
            if (c.mesh == null || c.mesh.vbo == null || c.rest == null || c.anim == null) {
                continue;
            }
            double dx = c.cx * 16.0 + 8.0 - cam.x;
            double dz = c.cz * 16.0 + 8.0 - cam.z;
            double d2 = dx * dx + dz * dz;
            boolean near = d2 < PACK_NEAR * PACK_NEAR;
            if (c.animJob != null) {
                if (!c.animJob.isDone()) {
                    continue;
                }
                if (c.animJobBuf == c.anim) {
                    long bytes = (long) c.vertices * KjGpu.PACK_STRIDE;
                    if (near ? budgetNear <= 0L : budgetFar <= 0L) {
                        continue;   // the budget of this frame is used up: the finished wind frame is written next frame
                    }
                    long u0 = System.nanoTime();
                    try {
                        ByteBuffer v = c.anim.duplicate();
                        v.clear().limit((int) bytes);
                        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(c.mesh.vbo.slice(0, bytes), v);
                    } catch (Throwable t) {
                        gm.noteRenderError("plant wind upload: " + t);
                    }
                    long u1 = System.nanoTime();
                    gm.addUploadNanos(u1 - u0);
                    gm.noteLatency(c.jobStart, u1);
                    gm.countUpload();
                    packWindUploads++;
                    if (near) {
                        budgetNear -= bytes;
                    } else {
                        budgetFar -= bytes;
                    }
                }
                c.animJob = null;
                c.animJobBuf = null;
                c.lastAnimNanos = now;
            }
            if (d2 > (PACK_RANGE + 8.0) * (PACK_RANGE + 8.0)) {
                continue;
            }
            if (c.lastAnimNanos == 0L) {
                gm.addUnbent(1);      // (in wind range, and still in the rest pose)
            }
            long minGap = gm.windGap(near ? 0 : (d2 < PACK_MID * PACK_MID ? 1 : 2));      // (the pace of the shader-pack wind, see GrassManager.windScale)
            long idle = now - c.lastAnimNanos;
            if (idle < minGap) {
                continue;
            }
            c.windPri = (float) ((double) idle / (double) minGap);
            windCand.add(c);
        }
        if (windCand.isEmpty()) {
            gm.plantBacklog = 0;
            return;
        }
        int unserved = 0;
        final float jobSecs = gm.jobSeconds(seconds);
        final float[] impJob = gm.impactForJob();   // the shock waves for this frame's jobs (null while none is alive)
        // most overdue first, like the grass (round 20b); the plants may use one worker more than the grass, so the grass cannot keep all of them busy
        windCand.sort((a, b) -> Float.compare(b.windPri, a.windPri));
        for (Col c : windCand) {
            if (gm.windJobs.get() > GrassManager.WIND_THREADS + 1) {
                unserved++;
                continue;
            }
            if (!trailRead) {
                trailRead = true;
                trail = cfg.trample && KJGrassClient.trail != null ? KJGrassClient.trail.copyPixels() : null;
            }
            final float[] w = WindfallBridge.U;
            final PackWind.Params params = new PackWind.Params(jobSecs, gm.windStrengthNow, cfg.lean, w[0], w[1], w[2] > 0.1f, w[24], w[25],
                    WindfallBridge.wrapNearX(c.cx * 16.0), WindfallBridge.wrapNearZ(c.cz * 16.0),
                    (float) (c.cx * 16.0 - cam.x), (float) (c.cz * 16.0 - cam.z), GrassConfig.WIND_LOD, trail, 0.0f, 0.0f, impJob);
            final ByteBuffer rest = c.rest;
            final ByteBuffer anim = c.anim;
            final int n = c.vertices;
            c.animJobBuf = anim;
            c.jobStart = now;
            gm.windJobs.incrementAndGet();
            c.animJob = gm.windPool.submit(() -> {
                try {
                    PackWind.animatePlants(rest, anim, n, params);
                } finally {
                    gm.windJobs.decrementAndGet();
                }
            });
        }
        windCand.clear();
        gm.plantBacklog = unserved;
    }

    /** Draws the columns of {@link #preparePack} (inside the manager's pass: the pipeline, the samplers and the index buffer are already set). Returns how many were drawn. */
    int drawPack(RenderPass pass) {
        int n = 0;
        if (!packCols.isEmpty()) {
            pass.setPipeline(KjGpu.packPlant());      // (back-face culling on, unlike the grass)
        }
        for (int i = 0; i < packCols.size() && i < packSlices.size(); i++) {
            Col c = packCols.get(i);
            if (c.mesh == null || c.mesh.vbo == null) {
                continue;
            }
            pass.setUniform("DynamicTransforms", packSlices.get(i));
            pass.setVertexBuffer(0, c.mesh.vbo.slice());
            pass.drawIndexed(c.vertices / 4 * 6, 1, 0, 0, 0);
            n++;
        }
        return n;
    }

    void close() {
        clearAll("closing");
        frameCols = new ArrayList<>();
        packCols = new ArrayList<>();
    }

    String status() {
        int withMesh = 0;
        long verts = 0;
        int building = 0;
        for (Col c : columns.values()) {
            if (c.mesh != null) {
                withMesh++;
                verts += c.vertices;
            }
            if (c.building) {
                building++;
            }
        }
        String capture = " models(direct=" + PlantMeshBuilder.OK_DIRECT.get() + " failed=" + PlantMeshBuilder.BAD.get() + (PlantMeshBuilder.lastWhy.isEmpty() ? "" : " last: " + PlantMeshBuilder.lastWhy) + ")";
        return "plants=" + state + " chunkReloads=" + chunkReloads + (lastReloadWhy.isEmpty() ? "" : " (last: " + lastReloadWhy + ")") + (PlantSet.applied() ? " states=" + PlantSet.count + capture : "") 
                + (PlantSet.applied() ? " columns=" + columns.size() + " withMesh=" + withMesh
                + " building=" + building + " vertices=" + verts + " ~" + (verts * 44L >> 10) + "KB" : "")
                + (packMode ? " animator=CPU (shader pack mode, wind + trample) packWindUploads=" + packWindUploads : " animator=vertex shader");
    }
}
