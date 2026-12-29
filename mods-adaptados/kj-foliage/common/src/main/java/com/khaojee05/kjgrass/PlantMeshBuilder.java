package com.khaojee05.kjgrass;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Builds the rest pose of the plants of one chunk column. The model of every flagged plant is
 * read from the game's own baked model (shape, texture, biome tint, light: what the game would draw), then each vertex gets what the wind shader needs: how high it is
 * on the plant, the plant's height, one seed for the whole plant, and its stiffness.
 * <p>
 * The quads come from the game's baked model of the block state (BlockStateModel.collectParts -> BlockStateModelPart.getQuads), tinted and lit here.
 * If the model gives nothing, the plant goes back to the game and the reason is written to the log (and shown by /kjgrass status).
 * <p>
 * Rest vertex layout, 44 bytes: position (3 floats, x / z relative to the chunk, y absolute), colour (4 bytes), uv (2 floats), light word (1 int, as in
 * the grass: low byte of each short = light, bits 8..14 and 24..30 = plant centre inside the chunk), f (height on the plant / plant height, 0..1),
 * H (plant height in blocks), seed, amp (stiffness).
 */
final class PlantMeshBuilder {
    static final int STRIDE = 44;

    /** data = the rest pose (44 byte vertices); pack = the same plants in the vertex layout of the shader-pack mode (only when Opts.pack), the wind is then done on the CPU (PackWind.animatePlants) */
    record Result(ByteBuffer data, int vertices, int minY, int maxY, ByteBuffer pack) {
    }

    /** what a build makes: the game's plants (when the plant wind is on). (The little flowers of the grass are part of the grass meshes since 0.2.50.) */
    record Opts(boolean plants, boolean pack, int tier) {
    }

    /**
     * Round 21: THE LEVELS OF DETAIL OF THE PLANTS. The plants (the grass and the ferns of the game / the resource pack when "Resource pack grass" shows them, flowers, crops ...) used to be built
     * the same everywhere, in every column up to the end of the grass range, so they were drawn at full density as far as the eye could see while the tufts of the mod thin out. Now a column
     * has the same tier as a column of tufts (GrassManager.tierFor: LOD0 .. LOD4, imposter) and only a share of its plants is built: the dense ground plants (grassy) thin out fast, the rest slowly.
     * Which plants stay is decided by the position of the plant (the two halves of a tall plant stay or go together), so the same plants stay when the column is built again.
     */
    private static final float[] KEEP_GRASSY = {1.0f, 0.8f, 0.4f, 0.15f, 0.05f, 0.0f};
    private static final float[] KEEP_OTHER = {1.0f, 1.0f, 1.0f, 0.6f, 0.3f, 0.12f};

    static float keepShare(int tier, boolean grassy) {
        float[] k = grassy ? KEEP_GRASSY : KEEP_OTHER;
        return k[Math.max(0, Math.min(k.length - 1, tier))];
    }

    /** the vertex buffer of one column: grows as needed */
    static final class Sink {
        ByteBuffer buf = ByteBuffer.allocateDirect(1 << 15).order(ByteOrder.nativeOrder());
        int vertices = 0;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;

        void ensure(int bytes) {
            if (buf.remaining() < bytes) {
                ByteBuffer bigger = ByteBuffer.allocateDirect(Math.max(buf.capacity() * 2, buf.position() + bytes + 4096)).order(ByteOrder.nativeOrder());
                buf.flip();
                bigger.put(buf);
                buf = bigger;
            }
        }

        /** added to the height of every vertex: a plant on a bottom slab or a Windfall layer is lowered onto its top */
        float yShift = 0.0f;

        void put(float x, float y, float z, int abgr, float u, float v, int light, float f, float h, float seed, float amp) {
            ensure(STRIDE);
            buf.putFloat(x).putFloat(y + yShift).putFloat(z).putInt(abgr).putFloat(u).putFloat(v).putInt(light)
                    .putFloat(f).putFloat(h).putFloat(seed).putFloat(amp);
            vertices++;
        }

        void span(int y) {
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
    }

    /** how the models were captured so far (shown by /kjgrass status) */
    static final AtomicInteger OK_DIRECT = new AtomicInteger();
    static final AtomicInteger BAD = new AtomicInteger();
    static volatile String lastWhy = "";
    private static final AtomicInteger STACKS = new AtomicInteger();

    private PlantMeshBuilder() {
    }

    static Result build(ClientLevel world, int cx, int cz, Opts opts) {
        LevelChunk chunk = (world.hasChunk(cx, cz) ? world.getChunk(cx, cz) : null);
        if (chunk == null) {
            return null;
        }
        Sink sink = new Sink();
        if (opts.plants()) {
            buildPlants(world, chunk, cx, cz, sink, opts.tier());
        }
        if (sink.vertices == 0) {
            return null;
        }
        sink.buf.flip();
        ByteBuffer pack = opts.pack() ? PackConvert.toPackPlants(sink.buf, sink.vertices) : null;
        return new Result(sink.buf, sink.vertices, sink.minY, sink.maxY, pack);
    }

    private static void buildPlants(ClientLevel world, LevelChunk chunk, int cx, int cz, Sink sink, int tier) {
        RandomSource rnd = RandomSource.create();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos under = new BlockPos.MutableBlockPos();
        int minX = cx << 4;
        int minZ = cz << 4;

        LevelChunkSection[] sections = chunk.getSections();
        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection section = sections[si];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(PlantSet::flagged)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(si) << 4;
            for (int ly = 0; ly < 16; ly++) {
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState st = section.getBlockState(lx, ly, lz);
                        if (!PlantSet.flagged(st)) {
                            continue;
                        }
                        PlantSet.Info info = PlantSet.info(st);
                        if (info == null || info.replaced()) {
                            continue;      // (a replaced fern is hidden and drawn by the grass meshes)
                        }
                        int x = minX + lx;
                        int y = baseY + ly;
                        int z = minZ + lz;
                        if (tier > 0 && hash(x * 7 + 31, z * 13 + 17) >= keepShare(tier, info.grassy())) {
                            continue;      // far away: only a share of the plants is built (the position decides which, so both halves of a tall plant agree)
                        }
                        pos.set(x, y, z);
                        boolean upper = info.tall() && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
                        float plantH = info.tall() ? 2.0f : 1.0f;
                        float lift = upper ? 1.0f : 0.0f;      // height of this block's floor above the foot of the plant
                        // 1.1.0 round 21: a plant on a bottom slab (a terrain-slab mod) or a Windfall layer would hang in the air over its top: lower it onto it. The upper half of a tall plant follows the lower one.
                        under.set(x, upper ? y - 2 : y - 1, z);
                        float bf = GrassMeshBuilder.partialFrac(world.getBlockState(under));
                        float drop = bf > 0.0f ? 1.0f - bf : 0.0f;
                        sink.yShift = -drop;
                        float seed = hash(x, z);
                        int qx = Math.max(0, Math.min(127, Math.round((lx + 0.5f + 0.5f) * (127.0f / 17.0f))));
                        int qz = Math.max(0, Math.min(127, Math.round((lz + 0.5f + 0.5f) * (127.0f / 17.0f))));

                        StringBuilder why = new StringBuilder();
                        int got = capture(sink, st, pos, world, rnd, lx, y, lz, lift, plantH, seed, info.amp(), qx, qz, tier, why);
                        sink.yShift = 0.0f;
                        if (got > 0) {
                            OK_DIRECT.incrementAndGet();
                        } else {
                            BAD.incrementAndGet();
                            lastWhy = why.toString();
                            PlantSet.fail(st, lastWhy);      // nothing usable came out: the game draws this plant again
                            continue;
                        }
                        sink.span(drop > 0.0f ? y - 1 : y);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ the quads of the baked model

    private static int capture(Sink sink, BlockState st, BlockPos pos, ClientLevel world, RandomSource rnd,
                               int lx, int y, int lz, float lift, float plantH, float seed, float amp, int qx, int qz, int tier, StringBuilder why) {
        int startPos = sink.buf.position();
        int startVerts = sink.vertices;
        try {
            BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(st);
            if (model == null) {
                why.append("no model; ");
                return 0;
            }
            double ox = 0.0;
            double oy = 0.0;
            double oz = 0.0;
            if (st.hasOffsetFunction()) {
                Vec3 off = st.getOffset(pos);      // the random sideways shift the game gives flowers
                ox = off.x;
                oy = off.y;
                oz = off.z;
            }
            BlockColors colors = Minecraft.getInstance().getBlockColors();
            List<BlockTintSource> tints = colors.getTintSources(st);
            int lm = LightCoordsUtil.getLightCoords(world, pos);
            int light = (lm & 0x00FF00FF) | (qx << 8) | (qz << 24);
            rnd.setSeed(st.getSeed(pos));
            List<BlockStateModelPart> parts = new ArrayList<>();
            model.collectParts(rnd, parts);
            Direction[] dirs = Direction.values();
            final Quad4 quad = new Quad4();
            for (BlockStateModelPart part : parts) {
                for (int di = 0; di <= dirs.length; di++) {
                    Direction d = di < dirs.length ? dirs[di] : null;     // the last round = the quads that belong to no face
                    List<BakedQuad> quads = part.getQuads(d);
                    if (quads == null || quads.isEmpty()) {
                        continue;
                    }
                    for (BakedQuad q : quads) {
                        BakedQuad.MaterialInfo mi = q.materialInfo();
                        int ti = mi.tintIndex();
                        int tint = 0xFFFFFF;
                        if (ti >= 0 && ti < tints.size() && tints.get(ti) != null) {
                            tint = tints.get(ti).colorInWorld(st, world, pos) & 0xFFFFFF;
                        }
                        Direction shadeDir = mi.shade() ? q.direction() : Direction.UP;
                        float shade = world.cardinalLighting().byFace(shadeDir);
                        int cr = clamp255(((tint >> 16) & 255) * shade);      // (the loader-specific baked vertex colours are not read: vanilla models have none)
                        int cg = clamp255(((tint >> 8) & 255) * shade);
                        int cb = clamp255((tint & 255) * shade);
                        int col = cr | (cg << 8) | (cb << 16) | (255 << 24);
                        for (int v = 0; v < 4; v++) {
                            org.joml.Vector3fc p = q.position(v);
                            float vx = (float) (p.x() + ox);
                            float vy = (float) (p.y() + oy);
                            float vz = (float) (p.z() + oz);
                            if (!inRange(vx, vy, vz)) {
                                sink.buf.position(startPos);
                                sink.vertices = startVerts;
                                why.append("vertex out of range; ");
                                return 0;
                            }
                            long uv = q.packedUV(v);
                            quad.x[v] = vx;
                            quad.y[v] = vy;
                            quad.z[v] = vz;
                            quad.u[v] = UVPair.unpackU(uv);
                            quad.v[v] = UVPair.unpackV(uv);
                            quad.c[v] = col;
                        }
                        emitQuad(sink, quad, lx, y, lz, light, lift, plantH, seed, amp, tier);
                    }
                }
            }
            int got = sink.vertices - startVerts;
            if (got == 0) {
                why.append("the model has no quads; ");
            }
            return got;
        } catch (Throwable t) {
            sink.buf.position(startPos);
            sink.vertices = startVerts;
            why.append(t).append("; ");
            logOnce(t, "capture");
            return 0;
        }
    }

    /** the first few errors are written with their stack to the log, so the cause can be read there */
    private static void logOnce(Throwable t, String where) {
        if (STACKS.getAndIncrement() < 3) {
            KJGrassClient.LOGGER.warn("KJ Grass plants: capturing a model failed (" + where + ")", t);
        }
    }

    /**
     * Round 23: what a captured vertex may be (blocks, around the block of the plant). It was x / z -1.5 .. 2.5 and y -1 .. 2.5 with the limits themselves outside, and a resource pack whose upper half of the tall grass
     * reaches down exactly one block (y = -1.0, "Wild Vanilla") failed in BOTH capture paths, so the game drew that half again WITHOUT the wind of the mod. Packs make plants bigger than the block
     * (a tall grass 1.25 blocks per half, a flower 1.8 high, leaves 1 block below the foot): any model within about two blocks of its block is a plant; anything further is a model of something else (a
     * mesh in world coordinates ...), and still not used.
     */
    static boolean inRange(float x, float y, float z) {
        return x >= -3.0f && x <= 4.0f && y >= -3.0f && y <= 4.5f && z >= -3.0f && z <= 4.0f;
    }

    /** the four corners of a quad as read from a model (blocks, relative to the block of the plant) */
    private static final class Quad4 {
        final float[] x = new float[4];
        final float[] y = new float[4];
        final float[] z = new float[4];
        final float[] u = new float[4];
        final float[] v = new float[4];
        final int[] c = new int[4];
    }

    /**
     * Round 23: puts one quad into the mesh. A plant of a pack is two crossed planes with a vertex row at the foot and one at the top, and the wind bends by the height of each VERTEX, so the
     * plane could not arch: its top was thrown sideways and the whole plane was sheared into a leaning card ("broken, bent out of shape"), the more so the taller the plane and the stronger the
     * bend (tall grass: the top of the upper half moves about a block). Near the player (LOD0 / LOD1) a tall quad is cut into strips along its vertical edges (texture coordinates, light and colour are
     * interpolated, the winding is kept) so that it bends as a smooth arc. Any model, any pack: the rule only looks at the quad itself (how far its vertical edges reach); flat or short quads, and quads
     * whose corners have different colours, are left as they are. Rows: LOD0 one per 0.35 block up to 3, LOD1 one per 0.6 block up to 2, further out none (the vertices of the plants grow by up to 3x near the player, which is what the animator and the draw pay).
     */
    private static void emitQuad(Sink sink, Quad4 q, int lx, int y, int lz, int light, float lift, float plantH, float seed, float amp, int tier) {
        int rows = 1;
        final float hA = Math.abs(q.y[1] - q.y[0]) + Math.abs(q.y[2] - q.y[3]);   // edges 0>1 and 3>2
        final float hB = Math.abs(q.y[2] - q.y[1]) + Math.abs(q.y[3] - q.y[0]);   // edges 1>2 and 0>3
        final boolean useA = hA >= hB;
        final float h = 0.5f * Math.max(hA, hB);                                    // how far the vertical edges reach
        final int maxRows = tier <= 0 ? 3 : (tier == 1 ? 2 : 1);
        if (maxRows > 1 && h > 0.3f && q.c[0] == q.c[1] && q.c[0] == q.c[2] && q.c[0] == q.c[3]) {
            rows = Math.min(maxRows, (int) Math.ceil(h / (tier <= 0 ? 0.35f : 0.60f)));
        }
        if (rows <= 1) {
            for (int k = 0; k < 4; k++) {
                putVertex(sink, q.x[k], q.y[k], q.z[k], q.c[k], q.u[k], q.v[k], lx, y, lz, light, lift, plantH, seed, amp);
            }
            return;
        }
        final int i0 = useA ? 0 : 1;           // the strips run from the edge i0 > i1 (one side) to the edge i3 > i2 (the other side)
        final int i1 = (i0 + 1) & 3;
        final int i2 = (i0 + 2) & 3;
        final int i3 = (i0 + 3) & 3;
        for (int r = 0; r < rows; r++) {
            final float t0 = r / (float) rows;
            final float t1 = (r + 1) / (float) rows;
            // corners of the strip in the order of the quad: side 1 at t0, side 1 at t1, side 2 at t1, side 2 at t0
            putVertex(sink, lerp(q.x[i0], q.x[i1], t0), lerp(q.y[i0], q.y[i1], t0), lerp(q.z[i0], q.z[i1], t0), q.c[i0],
                    lerp(q.u[i0], q.u[i1], t0), lerp(q.v[i0], q.v[i1], t0), lx, y, lz, light, lift, plantH, seed, amp);
            putVertex(sink, lerp(q.x[i0], q.x[i1], t1), lerp(q.y[i0], q.y[i1], t1), lerp(q.z[i0], q.z[i1], t1), q.c[i0],
                    lerp(q.u[i0], q.u[i1], t1), lerp(q.v[i0], q.v[i1], t1), lx, y, lz, light, lift, plantH, seed, amp);
            putVertex(sink, lerp(q.x[i3], q.x[i2], t1), lerp(q.y[i3], q.y[i2], t1), lerp(q.z[i3], q.z[i2], t1), q.c[i0],
                    lerp(q.u[i3], q.u[i2], t1), lerp(q.v[i3], q.v[i2], t1), lx, y, lz, light, lift, plantH, seed, amp);
            putVertex(sink, lerp(q.x[i3], q.x[i2], t0), lerp(q.y[i3], q.y[i2], t0), lerp(q.z[i3], q.z[i2], t0), q.c[i0],
                    lerp(q.u[i3], q.u[i2], t0), lerp(q.v[i3], q.v[i2], t0), lx, y, lz, light, lift, plantH, seed, amp);
        }
    }

    private static void putVertex(Sink sink, float vx, float vy, float vz, int col, float u, float v, int lx, int y, int lz, int light, float lift, float plantH, float seed, float amp) {
        final float f = Math.max(0.0f, Math.min(1.0f, (vy + lift) / plantH));
        sink.put(lx + vx, y + vy, lz + vz, col, u, v, light, f, plantH, seed, amp);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int clamp255(float v) {
        return v < 0.0f ? 0 : (v > 255.0f ? 255 : (int) v);
    }

    private static float hash(int x, int z) {
        int h = x * 374761393 + z * 668265263 + 0x2545F491;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }
}
