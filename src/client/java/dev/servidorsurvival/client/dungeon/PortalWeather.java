package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.dungeon.portal.PortalKind;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.network.DungeonPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** O clima perto de um portal e dentro da masmorra: céu que fecha, névoa da cor da raridade, nevasca da montanha. */
public final class PortalWeather {
	private static final float SOUND_VOLUME = 4;
	private static final float SLOW = 0.02F;
	private static final int SNOW_AROUND = 24;

	private static float storm;
	private static int tone = -1;
	private static float white;

	private PortalWeather() {
	}

	static void tick(Minecraft client) {
		float wanted = 0;
		for (DungeonState.Gate gate : DungeonState.gates()) {
			float power = gate.awake * gate.kind.storm;
			if (power > wanted) {
				wanted = power;
				tone = gate.view.color();
			}
			motes(client.level, gate);
		}
		storm += Mth.clamp(wanted - storm, -SLOW, SLOW);
		blizzard(client);
	}

	/** Pó puxado para dentro da entrada: mostra de longe por onde se entra. */
	private static void motes(ClientLevel level, DungeonState.Gate gate) {
		if (gate.awake < 0.5F) {
			return;
		}
		RandomSource random = level.getRandom();
		float yaw = gate.view.turns() * Mth.HALF_PI, front = gate.kind.door + 2 + random.nextFloat() * 6, side = (random.nextFloat() - 0.5F) * gate.kind.reach * 4;
		Vec3 at = Vec3.atBottomCenterOf(gate.view.at());
		level.addParticle(new DustParticleOptions(gate.view.color(), 1.4F), at.x + Mth.sin(yaw) * front + Mth.cos(yaw) * side, at.y + random.nextFloat() * 8, at.z + Mth.cos(yaw) * front - Mth.sin(yaw) * side,
				-Mth.sin(yaw) * 0.12, 0.02, -Mth.cos(yaw) * 0.12);
	}

	private static void blizzard(Minecraft client) {
		DungeonPayloads.Mood mood = DungeonState.mood();
		float wanted = 0;
		if (mood != null && "blizzard".equals(mood.kind())) {
			Vec3 player = client.player.position();
			double far = Math.hypot(player.x - mood.x(), player.z - mood.z());
			boolean arrived = mood.strength() > far - 6;
			wanted = arrived ? 1 : 0.25F;
			RandomSource random = client.level.getRandom();
			double ax = (player.x - mood.x()) / Math.max(far, 1), az = (player.z - mood.z()) / Math.max(far, 1), speed = arrived ? 0.9 : -0.25;
			for (int i = 0; i < (arrived ? 40 : 8); i++) {
				client.level.addParticle(ParticleTypes.SNOWFLAKE, player.x + (random.nextDouble() - 0.5) * SNOW_AROUND, player.y + random.nextDouble() * 9, player.z + (random.nextDouble() - 0.5) * SNOW_AROUND, ax * speed, -0.05, az * speed);
			}
		}
		white += Mth.clamp(wanted - white, -0.03F, 0.06F);
	}

	static void sounds(ClientLevel level, DungeonState.Gate gate, Vec3 at) {
		for (PortalKind.Sound sound : gate.kind.sounds) {
			if (gate.lastAwake < sound.at() && gate.awake >= sound.at()) {
				BuiltInRegistries.SOUND_EVENT.getOptional(Identifier.withDefaultNamespace(sound.id()))
						.ifPresent(event -> level.playLocalSound(at.x, at.y + 4, at.z, event, SoundSource.AMBIENT, SOUND_VOLUME, sound.pitch(), true));
			}
		}
	}

	private static boolean dim() {
		DungeonPayloads.Enter entered = DungeonState.entered();
		return entered != null && entered.look().dim() && Minecraft.getInstance().level != null && DungeonDimension.is(Minecraft.getInstance().level);
	}

	public static int sky(int color) {
		int stormy = storm <= 0 ? color : ARGB.srgbLerp(storm * 0.85F, color, ARGB.scaleRGB(ARGB.opaque(tone), 0.16F));
		return white <= 0 ? stormy : ARGB.srgbLerp(white * 0.8F, stormy, 0xFFD5E0E8);
	}

	public static int fog(int color) {
		int stormy = storm <= 0 ? color : ARGB.srgbLerp(storm * 0.8F, color, ARGB.scaleRGB(ARGB.opaque(tone), 0.3F));
		return white <= 0 ? stormy : ARGB.srgbLerp(white * 0.9F, stormy, 0xFFE6EEF4);
	}

	public static float fogEnd(float distance) {
		float end = dim() ? distance * 0.55F : distance;
		end = Mth.lerp(storm * 0.6F, end, Math.min(end, 220));
		return Mth.lerp(white, end, Math.min(end, 14));
	}

	public static float fogStart(float distance) {
		return Mth.lerp(white, Mth.lerp(storm * 0.6F, distance, Math.min(distance, 20)), 0);
	}
}
