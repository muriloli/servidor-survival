package dev.servidorsurvival.client.cloud;

import java.util.Locale;
import net.minecraft.util.Mth;

/** Climas do céu. O Minecraft só conhece chuva, neve e trovoada: a força da chuva e a areia são deduzidas em {@link CloudSky}. */
public enum CloudWeather {
	CLEAR("limpo", CloudLook.of(0.55F, 0.80F, 0, 0, 1.0F, 1.15F, 0.60F, 0x8FB9E2, 0xC6E0F7, 0xFFFFFF, 0, 0xFFFFFF)),
	LIGHT_RAIN("chuva-fraca", CloudLook.of(0, 0, 1, 0.22F, 1.0F, 0.75F, 1.0F, 0x64768C, 0x8B9BAC, 0xBCC7D1, 1.0F, 0xCDD8E4)),
	HEAVY_RAIN("chuva-forte", CloudLook.of(0, 0, 1, 0.35F, 1.1F, 1.05F, 1.0F, 0x414E61, 0x5F6F83, 0x8E9BAA, 1.0F, 0xA3B0C1)),
	THUNDERSTORM("tempestade", CloudLook.of(0, 0, 1, 0.42F, 1.2F, 1.35F, 1.0F, 0x23293A, 0x3B4459, 0x6B748B, 1.0F, 0x7D88A0)),
	SNOW("neve", CloudLook.of(0, 0, 1, 0.15F, 1.0F, 0.70F, 1.0F, 0x8595A9, 0xA8B5C4, 0xD0D8E0, 1.0F, 0xE3EAF2)),
	BLIZZARD("nevasca", CloudLook.of(0, 0, 1, 0.30F, 1.1F, 1.0F, 1.0F, 0x7E8DA0, 0x9FACBB, 0xC3CCD6, 1.0F, 0xD3DDE8)),
	SANDSTORM("tempestade-de-areia", CloudLook.of(0, 0, 1, 0.35F, 1.15F, 1.10F, 1.0F, 0x84592B, 0xAB7F45, 0xCDAC73, 1.0F, 0xE2B677));

	private static final int PHASE_TICKS = 6000;

	private final String command;
	private final CloudLook look;

	CloudWeather(String command, CloudLook look) {
		this.command = command;
		this.look = look;
	}

	public String command() {
		return command;
	}

	CloudLook look() {
		return look;
	}

	String translationKey() {
		return "servidorsurvival.clouds." + name().toLowerCase(Locale.ROOT);
	}

	/** De 0 (fraca) a 1 (forte). Muda aos poucos com o tempo do mundo, então todos os jogadores veem a mesma chuva sem o servidor enviar nada. */
	static float rainStrength(double gameTime) {
		double phase = gameTime / PHASE_TICKS;
		int step = Mth.floor(phase);
		double value = Mth.lerp(Mth.smoothstep(phase - step), phaseValue(step), phaseValue(step + 1));
		return (float) Mth.smoothstep(Mth.clamp((value - 0.35) / 0.3, 0, 1));
	}

	private static double phaseValue(int step) {
		return (Mth.murmurHash3Mixer(step + 7919) & 0xFFFF) / 65535.0;
	}
}
