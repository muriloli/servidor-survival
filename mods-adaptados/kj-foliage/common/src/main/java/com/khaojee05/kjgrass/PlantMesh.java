package com.khaojee05.kjgrass;

import com.mojang.blaze3d.buffers.GpuBuffer;

import java.nio.ByteBuffer;

/**
 * The plants of one chunk column on the GPU: the rest pose (PlantMeshBuilder layout, 44 bytes per vertex, see KjGpu.PLANT_FORMAT).
 * The vertex shader (kj_plant.vsh) does the wind, so there is nothing else to keep.
 */
final class PlantMesh {
    GpuBuffer vbo;
    int vertexCount;

    static PlantMesh create(ByteBuffer rest, int count) {
        PlantMesh m = new PlantMesh();
        m.vertexCount = count;
        m.vbo = KjGpu.vertexBuffer("KJ Foliage plants", rest);
        return m;
    }

    void close() {
        if (vbo != null) {
            vbo.close();
            vbo = null;
        }
    }
}
