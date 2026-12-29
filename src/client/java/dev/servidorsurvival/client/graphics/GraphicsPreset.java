package dev.servidorsurvival.client.graphics;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

/** Do mais leve ao mais pesado. */
public enum GraphicsPreset {
	LOW(Set.of(), 6, 0.5, 0, false, ParticleStatus.MINIMAL, CloudStatus.OFF, 64),
	MEDIUM(Set.of(GraphicsFeature.FOLIAGE, GraphicsFeature.WIND), 8, 0.75, 1, true, ParticleStatus.DECREASED, CloudStatus.OFF, 64),
	HIGH(Set.of(GraphicsFeature.FOLIAGE, GraphicsFeature.LEAVES, GraphicsFeature.WIND, GraphicsFeature.GRASS), 8, 1, 2, true, ParticleStatus.ALL, CloudStatus.FANCY, 64),
	ULTRA(Set.of(GraphicsFeature.values()), 12, 1, 2, true, ParticleStatus.ALL, CloudStatus.FANCY, 128);

	private final Set<GraphicsFeature> features;
	private final int renderDistance;
	private final double entityDistance;
	private final int biomeBlend;
	private final boolean entityShadows;
	private final ParticleStatus particles;
	private final CloudStatus clouds;
	private final int distantTerrain;

	GraphicsPreset(Set<GraphicsFeature> features, int renderDistance, double entityDistance, int biomeBlend, boolean entityShadows,
			ParticleStatus particles, CloudStatus clouds, int distantTerrain) {
		this.features = features;
		this.renderDistance = renderDistance;
		this.entityDistance = entityDistance;
		this.biomeBlend = biomeBlend;
		this.entityShadows = entityShadows;
		this.particles = particles;
		this.clouds = clouds;
		this.distantTerrain = distantTerrain;
	}

	public void apply() {
		Options options = Minecraft.getInstance().options;
		options.renderDistance().set(renderDistance);
		options.entityDistanceScaling().set(entityDistance);
		options.biomeBlendRadius().set(biomeBlend);
		options.entityShadows().set(entityShadows);
		options.cutoutLeaves().set(this != LOW);
		options.particles().set(particles);
		options.cloudStatus().set(clouds);
		options.save();

		if (GraphicsFeature.DISTANT_TERRAIN.available()) {
			DistantTerrain.setDistance(distantTerrain);
		}

		if (GraphicsFeature.GRASS.available()) {
			Grass.setFull(this == ULTRA);
		}

		for (GraphicsFeature feature : GraphicsFeature.values()) {
			feature.set(features.contains(feature));
		}
	}

	public boolean includes(GraphicsFeature feature) {
		return features.contains(feature);
	}

	/** Vazio quando o jogador mudou algo por conta própria. */
	public static Optional<GraphicsPreset> current() {
		return Arrays.stream(values()).filter(GraphicsPreset::matches).findFirst();
	}

	private boolean matches() {
		Options options = Minecraft.getInstance().options;
		return options.renderDistance().get() == renderDistance && options.particles().get() == particles
				&& Arrays.stream(GraphicsFeature.values()).filter(GraphicsFeature::available).allMatch(feature -> feature.enabled() == features.contains(feature));
	}
}
