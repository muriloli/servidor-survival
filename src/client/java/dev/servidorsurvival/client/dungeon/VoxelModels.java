package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.ServidorSurvival;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** Modelos de portal e criatura já preparados. São refeitos quando o jogador troca as texturas. */
final class VoxelModels {
	record Model(VoxelRig rig, List<VoxelMesh> meshes) {
	}

	private static final Map<String, CompletableFuture<Model>> LOADED = new HashMap<>();
	private static @Nullable BlockStateModelSet source;

	private VoxelModels() {
	}

	/** Nulo enquanto carrega: o preparo sai da linha de desenho para o jogo não travar. */
	static @Nullable Model get(String name) {
		Minecraft client = Minecraft.getInstance();
		BlockStateModelSet models = client.getModelManager().getBlockStateModelSet();
		if (models != source) {
			source = models;
			LOADED.clear();
		}
		CompletableFuture<Model> model = LOADED.computeIfAbsent(name, key -> CompletableFuture.supplyAsync(() -> load(client, key, models), Util.backgroundExecutor()));
		return model.isCompletedExceptionally() ? null : model.getNow(null);
	}

	private static Model load(Minecraft client, String name, BlockStateModelSet models) {
		try (InputStream file = client.getResourceManager().open(ServidorSurvival.id("voxel/" + name + ".bin"))) {
			long start = Util.getMillis();
			VoxelRig rig = VoxelRig.read(file);
			List<VoxelMesh> meshes = VoxelMesh.bake(rig, models, client.getBlockColors());
			ServidorSurvival.LOGGER.debug("Modelo {} com {} faces em {} ms", name, meshes.stream().mapToInt(VoxelMesh::faces).sum(), Util.getMillis() - start);
			return new Model(rig, meshes);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (RuntimeException e) {
			ServidorSurvival.LOGGER.error("Modelo {} não pôde ser preparado", name, e);
			throw e;
		}
	}
}
