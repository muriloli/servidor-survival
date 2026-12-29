package dev.servidorsurvival.client.cloud;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Espalha as nuvens pelo céu. Tudo sai da posição da célula e do tempo do mundo, então todos os jogadores veem o mesmo céu. */
final class CloudField {
	private static final double DRIFT_PER_TICK = 0.2;
	private static final float SMALLEST = 190;
	private static final float LARGEST = 370;
	private static final float GIANT = 540;
	private static final float GIANT_CHANCE = 0.16F;
	private static final float SPREAD = 60;
	/** Nuvens maiores ficam mais altas, para não taparem o céu inteiro quando passam por cima. */
	private static final float LIFT = 0.15F;
	/** As distantes crescem para formar torres no horizonte. */
	private static final float FAR_GROWTH = 0.9F;
	private static final float FADE_IN = 0.12F;
	/** Tamanho da célula do teto. As placas se encaixam, então não podem sair do lugar nem mudar de tamanho. */
	private static final int CEILING_SIZE = 400;
	private static final float CEILING_HEIGHT = 45;
	/** As nuvens do horizonte só existem ao longe, em frações do alcance, e nascem perto do nível do mar. */
	private static final float HORIZON_START = 0.42F;
	private static final float HORIZON_FULL = 0.52F;
	private static final float HORIZON_END = 0.72F;
	private static final float HORIZON_DEPTH = 125;

	private final Layer fair;
	private final Layer ceiling;
	private final Layer scraps;
	private final Layer horizon;

	private enum Role {
		FAIR, CEILING, SCRAP, HORIZON
	}

	/** Posição em relação à câmera, com y na base da nuvem. Virada, a nuvem fica girada em 180 graus. */
	record Cloud(CloudModels.Model model, float x, float y, float z, float halfWidth, float height, float halfDepth, boolean turned, float alpha,
			float distance) {
	}

	/**
	 * @param jitter o quanto a nuvem sai do centro da célula, em células
	 * @param speed  quantas vezes mais rápido que as outras o vento leva esta camada
	 */
	private record Layer(Role role, List<CloudModels.Model> models, int cellSize, float jitter, float speed) {
		private int salt() {
			return role.ordinal() * 7;
		}
	}

	CloudField(List<CloudModels.Model> models) {
		List<CloudModels.Model> fairModels = ofKind(models, CloudModels.Kind.FAIR);
		fair = new Layer(Role.FAIR, fairModels, 380, 0.7F, 1);
		ceiling = new Layer(Role.CEILING, ofKind(models, CloudModels.Kind.CEILING), CEILING_SIZE, 0, 1);
		scraps = new Layer(Role.SCRAP, ofKind(models, CloudModels.Kind.SCRAP), 300, 0.9F, 2);
		horizon = new Layer(Role.HORIZON, fairModels.stream().filter(CloudModels.Model::isLarge).toList(), 300, 0.9F, 0.5F);
	}

	private static List<CloudModels.Model> ofKind(List<CloudModels.Model> models, CloudModels.Kind kind) {
		return models.stream().filter(model -> model.kind() == kind).toList();
	}

	/** Onde a câmera está no campo de nuvens, que o vento leva para oeste. */
	static double fieldX(double cameraX, double gameTime) {
		return cameraX + gameTime * DRIFT_PER_TICK;
	}

	/** @return as nuvens até a distância pedida, da mais longe para a mais perto */
	List<Cloud> around(Vec3 camera, float baseY, float range, CloudLook look, double gameTime) {
		List<Cloud> clouds = new ArrayList<>();
		scatter(clouds, fair, look.coverage(), camera, baseY, range, look, gameTime);
		scatter(clouds, ceiling, look.ceiling(), camera, baseY, range, look, gameTime);
		scatter(clouds, horizon, look.horizon(), camera, baseY, range, look, gameTime);
		scatter(clouds, scraps, look.scraps(), camera, baseY, range, look, gameTime);
		clouds.sort((first, second) -> Float.compare(second.distance, first.distance));
		return clouds;
	}

	private static void scatter(List<Cloud> clouds, Layer layer, float coverage, Vec3 camera, float baseY, float range, CloudLook look, double gameTime) {
		if (coverage <= 0) {
			return;
		}

		double fieldX = fieldX(camera.x, gameTime * layer.speed);
		int centerX = Mth.floor(fieldX / layer.cellSize);
		int centerZ = Mth.floor(camera.z / layer.cellSize);
		int radius = Mth.ceil(range / layer.cellSize);
		float y = (float) (baseY - camera.y);

		for (int cellX = centerX - radius; cellX <= centerX + radius; cellX++) {
			for (int cellZ = centerZ - radius; cellZ <= centerZ + radius; cellZ++) {
				int seed = Mth.murmurHash3Mixer(Mth.murmurHash3Mixer(cellX * 31 + layer.salt()) + cellZ);
				float chance = coverage + (layer.role == Role.FAIR ? grouping(cellX, cellZ, coverage) : 0);
				float alpha = Mth.clamp((chance - random(seed, 1) * (1 - FADE_IN)) / FADE_IN, 0, 1);

				if (alpha > 0) {
					float x = (float) ((cellX + 0.5) * layer.cellSize - fieldX) + (random(seed, 5) - 0.5F) * layer.cellSize * layer.jitter;
					float z = (float) ((cellZ + 0.5) * layer.cellSize - camera.z) + (random(seed, 6) - 0.5F) * layer.cellSize * layer.jitter;
					Cloud cloud = place(layer, seed, x, y, z, alpha, range, look);

					if (cloud.height > 0 && cloud.distance < range) {
						clouds.add(cloud);
					}
				}
			}
		}
	}

	/** As nuvens do horizonte brotam e somem crescendo, sem ficar transparentes. */
	private static float horizonGrowth(float distance) {
		float rising = Mth.clamp((distance - HORIZON_START) / (HORIZON_FULL - HORIZON_START), 0, 1);
		float sinking = Mth.clamp((HORIZON_END - distance) / (HORIZON_END - HORIZON_FULL), 0, 1);
		return (float) (Mth.smoothstep(rising) * Mth.smoothstep(Math.min(sinking * 2, 1)));
	}

	/** Junta as nuvens em bandos e deixa pedaços de céu aberto entre eles. */
	private static float grouping(int cellX, int cellZ, float coverage) {
		return 0.38F * (smoothRandom(cellX / 3.0F, cellZ / 3.0F) - 0.5F) * Math.min(coverage * 2, 1);
	}

	private static Cloud place(Layer layer, int seed, float x, float y, float z, float alpha, float range, CloudLook look) {
		CloudModels.Model model = layer.models.get(Math.floorMod(Mth.murmurHash3Mixer(seed + 2), layer.models.size()));
		float roll = random(seed, 3);
		float growing = look.size() * (0.6F + 0.4F * alpha);
		float scale = switch (layer.role) {
			case FAIR -> (random(seed, 4) < GIANT_CHANCE && model.isLarge() ? GIANT : Mth.lerp(roll * roll, SMALLEST, LARGEST)) * growing
					* farGrowth(x, z, range);
			case CEILING -> CEILING_SIZE;
			case SCRAP -> Mth.lerp(roll, 150, 270) * growing;
			case HORIZON -> Mth.lerp(roll, 480, 820);
		};
		float height = model.height() * scale * switch (layer.role) {
			case FAIR, SCRAP -> look.tallness();
			case CEILING -> 1;
			case HORIZON -> look.tallness() * alpha * horizonGrowth(Mth.sqrt(x * x + z * z) / range);
		};
		float cloudY = y + switch (layer.role) {
			case FAIR -> random(seed, 7) * SPREAD + (scale - SMALLEST) * LIFT;
			case CEILING -> CEILING_HEIGHT;
			case SCRAP -> Mth.lerp(random(seed, 7), -30, 0);
			case HORIZON -> Mth.lerp(random(seed, 7), 0, 70) - HORIZON_DEPTH;
		};
		return new Cloud(model, x, cloudY, z, model.halfWidth() * scale, height, model.halfDepth() * scale, random(seed, 8) < 0.5F,
				layer.role == Role.HORIZON ? 1 : alpha,
				Mth.sqrt(x * x + cloudY * cloudY + z * z));
	}

	private static float farGrowth(float x, float z, float range) {
		float flat = Mth.sqrt(x * x + z * z) / range;
		return 1 + FAR_GROWTH * (float) Mth.smoothstep(Mth.clamp((flat - 0.25F) / 0.5F, 0, 1));
	}

	private static float random(int seed, int use) {
		return (Mth.murmurHash3Mixer(seed + use * 0x9E3779B9) >>> 8) / (float) (1 << 24);
	}

	private static float smoothRandom(float x, float z) {
		int cellX = Mth.floor(x);
		int cellZ = Mth.floor(z);
		float north = Mth.lerp(x - cellX, corner(cellX, cellZ), corner(cellX + 1, cellZ));
		float south = Mth.lerp(x - cellX, corner(cellX, cellZ + 1), corner(cellX + 1, cellZ + 1));
		return Mth.lerp(z - cellZ, north, south);
	}

	private static float corner(int x, int z) {
		return random(Mth.murmurHash3Mixer(x * 73) + z, 9);
	}
}
