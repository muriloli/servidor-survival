package dev.servidorsurvival.client.graphics;

import com.leonardoinc22.shortgrass.client.render.GrassRenderPass;
import com.leonardoinc22.shortgrass.client.render.HiddenGrass;
import com.leonardoinc22.shortgrass.config.GrassConfig;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * O Grassier Grass não tem botão de desligar: sem folhas e com a grama na lista de exceções, o jogo volta a desenhar tudo.
 * As outras plantas ficam sempre na lista, porque o mod some com elas fora do raio.
 */
final class Grass {
	private static final float SPARSITY = 0.1f;
	private static final float NO_BLADES = 1;
	private static final int FULL_BLADES = 64;
	private static final int LIGHT_BLADES = 32;
	private static final int FULL_RADIUS = 96;
	private static final int LIGHT_RADIUS = 64;
	private static final int OFF_RADIUS = 16;

	private Grass() {
	}

	static boolean enabled() {
		return GrassConfig.grassSparsity() < NO_BLADES;
	}

	static void setEnabled(boolean enabled) {
		int radius = GrassConfig.bladesPerBlock > LIGHT_BLADES ? FULL_RADIUS : LIGHT_RADIUS;
		GrassConfig.renderRadius = enabled ? radius : OFF_RADIUS;
		GrassConfig.setGrassSparsity(enabled ? SPARSITY : NO_BLADES);
		GrassConfig.bladeParticles = enabled;
		GrassConfig.setPlantBlacklistIds(plantsDrawnByTheGame(enabled));
		GrassConfig.save();
		GrassRenderPass.flushAllGeometry();
	}

	static void setFull(boolean full) {
		GrassConfig.bladesPerBlock = full ? FULL_BLADES : LIGHT_BLADES;
		setEnabled(enabled());
	}

	private static List<String> plantsDrawnByTheGame(boolean enabled) {
		return BuiltInRegistries.BLOCK.stream()
				.filter(block -> HiddenGrass.canBeHidden(block.defaultBlockState()) && !(enabled && isGrass(block)))
				.map(block -> BuiltInRegistries.BLOCK.getKey(block).toString())
				.toList();
	}

	private static boolean isGrass(Block block) {
		return block == Blocks.SHORT_GRASS || block == Blocks.TALL_GRASS;
	}
}
