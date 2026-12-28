package com.khaojee05.kjgrass;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Everything the mod needs from the 26.x renderer in one place: the two vertex formats, the two render pipelines (grass tufts and
 * plants), and a small ring of uniform buffers.
 * <p>
 * Uniforms: the pipelines use the game's own fog bind group (so the fog is exactly the game's), plus
 * <ul>
 * <li>"KjFrame" (set once per frame: view / projection matrix, wind, style ...), and</li>
 * <li>"KjColumn" (set per column: where the column is, relative to the camera),</li>
 * </ul>
 * both are slices of one uniform buffer that is written before the render pass is opened (see {@link Ubo}).
 */
public final class KjGpu {
    /** the grass tuft vertex: position (chunk relative), colour (alpha = seed), UV0 = (f, height + 4 * rank), UV2 = light word. 28 bytes. */
    public static final int GRASS_STRIDE = 28;
    /** the plant rest vertex (see PlantMeshBuilder): 44 bytes */
    public static final int PLANT_STRIDE = 44;

    public static final VertexFormat GRASS_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .build();

    /**
     * Plant rest vertex (PlantMeshBuilder, 44 bytes): position (x / z inside the column, y absolute), colour, UV0 (atlas), UV2 (light word),
     * Info0 = (f, plant height), Info1 = (seed, stiffness).
     */
    public static final VertexFormat PLANT_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .addAttribute("Info0", GpuFormat.RG32_FLOAT)
            .addAttribute("Info1", GpuFormat.RG32_FLOAT)
            .build();

    /** shader-pack mode: the game's block vertex layout (position, colour, UV0, UV2, normal), 32 bytes: the pack's own program reads it by these names */
    public static volatile int PACK_STRIDE = 32;
    /** true when the pack vertices use the layout of Iris' own terrain (IrisVertexFormats.TERRAIN, 52 bytes: + mc_Entity, mc_midTexCoord, at_tangent, at_midBlock) */
    public static volatile boolean PACK_IRIS_LAYOUT = false;
    private static VertexFormat packFormatInUse;
    public static final VertexFormat PACK_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV2", GpuFormat.RG16_SINT)
            .addAttribute("Normal", GpuFormat.RGBA8_SNORM)
            .build();

    private static RenderPipeline packPipeline;
    private static RenderPipeline packPlantPipeline;
    private static RenderPipeline grassPipeline;
    private static RenderPipeline plantPipeline;

    private KjGpu() {
    }

    /** cull = back-face culling: the tufts are single-sided strips (off), the plants come with both faces of every plane (on, as in the game) */
    private static RenderPipeline build(String name, String shader, VertexFormat format, boolean cull) {
        BindGroupLayout mine = BindGroupLayout.builder()
                .withUniform("KjFrame", UniformType.UNIFORM_BUFFER)
                .withUniform("KjColumn", UniformType.UNIFORM_BUFFER)
                .withSampler("Sampler0")
                .withSampler("Sampler1")
                .withSampler("Sampler2")
                .build();
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "pipeline/" + name))
                .withVertexShader(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "core/" + shader))
                .withFragmentShader(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "core/" + shader))
                .withVertexBinding(0, format)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)   // the game's own projection (it carries the view bobbing, like the terrain's)
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withBindGroupLayout(mine)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withDepthStencilState(DepthStencilState.DEFAULT)
                .withCull(cull)
                .build();
    }

    public static RenderPipeline grass() {
        if (grassPipeline == null) {
            grassPipeline = build("grass", "kj_grass", GRASS_FORMAT, false);
        }
        return grassPipeline;
    }

    /**
     * The grass in shader-pack mode: the same bind groups as the game's terrain (dynamic transforms, projection, globals, fog, atlas + lightmap), so that
     * Iris can replace the program by the pack's terrain program (see PackBridge). The shaders given here are only the fallback (no pack).
     */
    public static RenderPipeline packGrass() {
        if (packPipeline == null) {
            packPipeline = RenderPipeline.builder()
                    .withLocation(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "pipeline/grass_pack"))
                    .withVertexShader(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "core/kj_pack"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "core/kj_pack"))
                    .withVertexBinding(0, packFormat())
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                    .withBindGroupLayout(BindGroupLayouts.FOG)
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(DepthStencilState.DEFAULT)
                    .withCull(false)
                    .build();
        }
        return packPipeline;
    }

    /**
     * The plants in shader-pack mode: the same as {@link #packGrass} but with back-face culling (the models of the plants bring both faces of every plane, the game culls one of
     * them; see PlantManager). Assigned to the pack's terrain program too (PackBridge).
     */
    public static RenderPipeline packPlant() {
        if (packPlantPipeline == null) {
            packPlantPipeline = RenderPipeline.builder()
                    .withLocation(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "pipeline/plant_pack"))
                    .withVertexShader(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "core/kj_pack"))
                    .withFragmentShader(Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "core/kj_pack"))
                    .withVertexBinding(0, packFormat())
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                    .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                    .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                    .withBindGroupLayout(BindGroupLayouts.FOG)
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(DepthStencilState.DEFAULT)
                    .withCull(true)
                    .build();
        }
        return packPlantPipeline;
    }

    /**
     * The vertex format of the pack mode. Iris picks the program of the pack for a pipeline by the IDENTITY of its vertex format (ShaderKey.findBestMatch), and the packs read
     * the extra attributes of Iris' terrain format (mc_Entity, mc_midTexCoord, at_tangent, at_midBlock): so the very format object of Iris is used when it can be found
     * (reflection, Iris is there whenever the pack mode is), else our own 32 byte layout.
     */
    public static synchronized VertexFormat packFormat() {
        if (packFormatInUse == null) {
            VertexFormat chosen = PACK_FORMAT;
            int stride = 32;
            boolean iris = false;
            try {
                Object f = Class.forName("net.irisshaders.iris.vertices.IrisVertexFormats").getField("TERRAIN").get(null);
                VertexFormat vf = (VertexFormat) f;
                if (vf.getVertexSize() == 52) {
                    chosen = vf;
                    stride = 52;
                    iris = true;
                } else {
                    KJGrassClient.LOGGER.warn("KJ Foliage: the terrain vertex format of Iris has {} bytes (52 expected): using the plain block format", vf.getVertexSize());
                }
            } catch (Throwable t) {
                KJGrassClient.LOGGER.warn("KJ Foliage: the terrain vertex format of Iris was not found ({}): using the plain block format", t.toString());
            }
            PACK_STRIDE = stride;
            PACK_IRIS_LAYOUT = iris;
            packFormatInUse = chosen;
        }
        return packFormatInUse;
    }

    public static RenderPipeline plant() {
        if (plantPipeline == null) {
            plantPipeline = build("plant", "kj_plant", PLANT_FORMAT, true);
        }
        return plantPipeline;
    }

    /** a vertex buffer filled with data[position .. limit); the data may be reused as soon as this returns */
    public static GpuBuffer vertexBuffer(String label, ByteBuffer data) {
        return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, data);
    }

    /**
     * A ring of uniform buffers. Per frame: {@link #begin} (how many 256 byte entries), fill the entries ({@link #entry}), {@link #commit}
     * (all before the render pass is opened), then {@link #slice} for the draws.
     */
    public static final class Ubo {
        public static final int ALIGN = 256;
        private final GpuBuffer[] ring = new GpuBuffer[3];
        private final long[] cap = new long[3];
        private int at = 0;
        private ByteBuffer staging;
        private int entries;

        /** makes room for the given number of entries and clears the staging area */
        public void begin(int count) {
            entries = Math.max(1, count);
            long need = (long) entries * ALIGN;
            if (staging == null || staging.capacity() < need) {
                staging = ByteBuffer.allocateDirect((int) Math.max(need, 64 * ALIGN)).order(ByteOrder.nativeOrder());
            }
            staging.clear();
            for (int i = 0; i < need; i += 4) {
                staging.putInt(i, 0);
            }
        }

        /** the staging buffer; entry i starts at i * ALIGN (use absolute puts) */
        public ByteBuffer data() {
            return staging;
        }

        public void commit() {
            at = (at + 1) % ring.length;
            long need = (long) entries * ALIGN;
            if (ring[at] == null || cap[at] < need) {
                if (ring[at] != null) {
                    ring[at].close();
                }
                long size = Math.max(need, 256L * ALIGN);
                ring[at] = RenderSystem.getDevice().createBuffer(() -> "KJ Foliage uniforms", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, size);
                cap[at] = size;
            }
            staging.position(0);
            staging.limit((int) need);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(ring[at].slice(0, need), staging);
            staging.clear();
        }

        public GpuBufferSlice slice(int entry, int length) {
            return ring[at].slice((long) entry * ALIGN, length);
        }

        public void close() {
            for (int i = 0; i < ring.length; i++) {
                if (ring[i] != null) {
                    ring[i].close();
                    ring[i] = null;
                }
            }
        }
    }
}
