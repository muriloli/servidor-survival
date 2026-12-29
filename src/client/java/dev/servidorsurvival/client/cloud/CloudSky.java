package dev.servidorsurvival.client.cloud;

import java.util.Arrays;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/** Descobre o clima onde o jogador está e troca o céu aos poucos. */
final class CloudSky {
	private static final CloudWeather[] WEATHERS = CloudWeather.values();
	private static final CloudLook[] LOOKS = Arrays.stream(WEATHERS).map(CloudWeather::look).toArray(CloudLook[]::new);
	private static final float CHANGE_PER_TICK = 0.02F;

	private final float[] weights = new float[WEATHERS.length];
	private final float[] targets = new float[WEATHERS.length];
	private final float[] blended = new float[WEATHERS.length];
	private final float[] previous = new float[WEATHERS.length];
	private @Nullable ClientLevel level;
	private @Nullable CloudWeather forced;

	void force(@Nullable CloudWeather weather) {
		forced = weather;
	}

	/** Pula a transição, para as fotos dos testes. */
	void settle(Minecraft client) {
		updateTargets(client);
		System.arraycopy(targets, 0, weights, 0, weights.length);
		System.arraycopy(targets, 0, previous, 0, weights.length);
	}

	void tick(Minecraft client) {
		if (client.level == null || client.isPaused()) {
			return;
		}

		if (client.level != level) {
			level = client.level;
			settle(client);
			return;
		}

		updateTargets(client);

		for (int i = 0; i < weights.length; i++) {
			previous[i] = weights[i];
			weights[i] += (targets[i] - weights[i]) * CHANGE_PER_TICK;
		}
	}

	private void updateTargets(Minecraft client) {
		Arrays.fill(targets, 0);

		if (forced != null) {
			add(forced, 1);
			return;
		}

		float rain = client.level.getRainLevel(1);
		add(CloudWeather.CLEAR, 1 - rain);

		if (rain == 0) {
			return;
		}

		float thunder = Math.min(client.level.getThunderLevel(1), rain);
		float strong = CloudWeather.rainStrength(client.level.getGameTime()) * (rain - thunder);
		float weak = rain - thunder - strong;
		BlockPos pos = client.gameRenderer.mainCamera().blockPosition();
		Holder<Biome> biome = client.level.getBiome(pos);

		if (biome.is(ConventionalBiomeTags.IS_DESERT) || biome.is(ConventionalBiomeTags.IS_BADLANDS)) {
			add(CloudWeather.SANDSTORM, rain);
		} else if (biome.value().getPrecipitationAt(pos, client.level.getSeaLevel()) == Biome.Precipitation.SNOW) {
			add(CloudWeather.SNOW, weak);
			add(CloudWeather.BLIZZARD, strong + thunder);
		} else {
			add(CloudWeather.LIGHT_RAIN, weak);
			add(CloudWeather.HEAVY_RAIN, strong);
			add(CloudWeather.THUNDERSTORM, thunder);
		}
	}

	private void add(CloudWeather weather, float weight) {
		targets[weather.ordinal()] += weight;
	}

	CloudLook look(float partialTicks) {
		for (int i = 0; i < weights.length; i++) {
			blended[i] = previous[i] + (weights[i] - previous[i]) * partialTicks;
		}

		return CloudLook.blend(LOOKS, blended);
	}

	float blend(ToDoubleFunction<CloudWeather> value) {
		double total = 0;

		for (int i = 0; i < weights.length; i++) {
			total += weights[i] * value.applyAsDouble(WEATHERS[i]);
		}

		return (float) total;
	}

	/** O clima que mais pesa no céu agora. */
	CloudWeather strongest() {
		int best = 0;

		for (int i = 1; i < weights.length; i++) {
			if (weights[i] > weights[best]) {
				best = i;
			}
		}

		return WEATHERS[best];
	}
}
