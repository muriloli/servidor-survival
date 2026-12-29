package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.dungeon.play.Zone;
import dev.servidorsurvival.network.DungeonPayloads;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Partículas das áreas de perigo, só enquanto o golpe vale. */
final class DangerEffects {
	private static final int MOST = 14;

	private DangerEffects() {
	}

	static void tick(ClientLevel level, DungeonState.Danger danger) {
		DungeonPayloads.Zone zone = danger.zone;
		if (!danger.live() || zone.look().equals("honey") || zone.look().equals("cart") || zone.look().equals("hand")) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean breath = zone.look().equals("breath"), mist = zone.look().equals("mist");
		ParticleOptions particle = particle(zone, random);
		int count = mist ? 2 : Math.min(MOST, 2 + (int) (area(danger) / 6));
		for (int i = 0; i < count; i++) {
			float angle = danger.angle, sin = Mth.sin(angle), cos = Mth.cos(angle);
			double x, z, rise = 0.1 + random.nextDouble() * 0.3;
			switch (zone.shape()) {
				case 2 -> {
					double along = random.nextDouble() * zone.length(), side = (random.nextDouble() - 0.5) * zone.width();
					x = danger.x + sin * along + cos * side;
					z = danger.z + cos * along - sin * side;
				}
				case 1 -> {
					double turn = random.nextDouble() * Mth.TWO_PI, r = danger.radius(0);
					x = danger.x + Math.sin(turn) * r;
					z = danger.z + Math.cos(turn) * r;
				}
				default -> {
					double turn = zone.shape() == 3 ? angle + (random.nextDouble() - 0.5) * zone.arc() : random.nextDouble() * Mth.TWO_PI, share = breath ? random.nextDouble() : Math.sqrt(random.nextDouble()), r = share * zone.r();
					x = danger.x + Math.sin(turn) * r;
					z = danger.z + Math.cos(turn) * r;
					if (breath) {
						rise = Mth.lerp(share, 2.4, 0.2);
					}
				}
			}
			Integer floor = zone.look().equals("drape") ? DangerRenderer.floor(level, Mth.floor(x), Mth.floor(zone.y()), Mth.floor(z)) : null;
			double push = breath ? 0.18 : 0;
			level.addParticle(particle, x, (floor == null ? zone.y() : floor) + rise, z, sin * push, mist ? 0.01 : 0.03, cos * push);
		}
	}

	private static double area(DungeonState.Danger danger) {
		DungeonPayloads.Zone zone = danger.zone;
		double r = danger.radius(0);
		return switch (zone.shape()) {
			case 1 -> r * 6;
			case 2 -> zone.length() * zone.width();
			case 3 -> r * r * zone.arc() / 2;
			default -> r * r * Math.PI;
		};
	}

	private static ParticleOptions particle(DungeonPayloads.Zone zone, RandomSource random) {
		for (Zone.Tone tone : Zone.Tone.values()) {
			if (tone.color == zone.color()) {
				return switch (tone) {
					case FIRE -> random.nextInt(4) == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME;
					case WATER -> zone.look().equals("breath") ? ParticleTypes.SNOWFLAKE : ParticleTypes.SPLASH;
					case SOUL -> ParticleTypes.SOUL_FIRE_FLAME;
					case STEAM -> ParticleTypes.CLOUD;
					case STORM -> ParticleTypes.ELECTRIC_SPARK;
					case STONE -> ParticleTypes.POOF;
					case SPORE -> ParticleTypes.MYCELIUM;
					default -> new DustParticleOptions(zone.color(), 1.2F);
				};
			}
		}
		return new DustParticleOptions(zone.color(), 1.2F);
	}
}
