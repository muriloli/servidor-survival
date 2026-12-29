package dev.servidorsurvival.client.cloud;

import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Cores e direção da luz conforme a altura do sol.
 *
 * @param weights quanto usar da luz calculada para o sol a 0, 45, 90, 135 e 180 graus, contados a partir do leste
 */
record CloudLight(Vector3f shadow, Vector3f middle, Vector3f light, Vector3f direction, float[] weights) {
	private static final Vector3fc CLEAR_SHADOW = CloudWeather.CLEAR.look().shadow();
	private static final Vector3fc CLEAR_MIDDLE = CloudWeather.CLEAR.look().middle();
	private static final Vector3fc SUNSET_SHADOW = CloudLook.color(0x6F6A9E);
	private static final Vector3fc SUNSET_MIDDLE = CloudLook.color(0xD29A98);
	private static final Vector3fc SUNSET_LIGHT = CloudLook.color(0xFFE2B0);
	private static final Vector3fc NIGHT_SHADOW = CloudLook.color(0x0B1224);
	private static final Vector3fc NIGHT_MIDDLE = CloudLook.color(0x1A2744);
	private static final Vector3fc NIGHT_LIGHT = CloudLook.color(0x40557E);

	private static final float SUNSET_HIDDEN = 0.75F;

	/** @param sunAngle em radianos: 0 ao meio-dia, crescendo até o pôr do sol no oeste */
	static CloudLight of(CloudLook look, float sunAngle) {
		float height = Mth.cos(sunAngle);
		float day = smooth(0.08F, 0.40F, height);
		float night = smooth(0.04F, 0.26F, -height);
		float sunset = 1 - day - night;
		// O teto de chuva esconde quase toda a cor do pôr do sol.
		float hidden = sunset * look.ceiling() * SUNSET_HIDDEN;
		sunset -= hidden;
		day += hidden / 2;
		night += hidden / 2;

		Vector3f shadow = tint(look.shadow(), CLEAR_SHADOW, SUNSET_SHADOW, NIGHT_SHADOW, day, sunset, night);
		Vector3f middle = tint(look.middle(), CLEAR_MIDDLE, SUNSET_MIDDLE, NIGHT_MIDDLE, day, sunset, night);
		Vector3f light = tint(look.light(), CloudWeather.CLEAR.look().light(), SUNSET_LIGHT, NIGHT_LIGHT, day, sunset, night);

		float[] weights = new float[5];
		float sun = smooth(-0.16F, 0.02F, height);
		addWeights(weights, sunAngle, sun);
		addWeights(weights, sunAngle + Mth.PI, 1 - sun);
		float source = sun >= 0.5F ? sunAngle : sunAngle + Mth.PI;
		return new CloudLight(shadow, middle, light, new Vector3f(-Mth.sin(source), Mth.cos(source), 0), weights);
	}

	/** Aplica à cor do clima a mesma mudança que o céu limpo sofre do dia para o entardecer e a noite. */
	private static Vector3f tint(Vector3fc color, Vector3fc clear, Vector3fc atSunset, Vector3fc atNight, float day, float sunset, float night) {
		Vector3f factor = new Vector3f(day);
		factor.add(new Vector3f(atSunset).div(clear).mul(sunset));
		factor.add(new Vector3f(atNight).div(clear).mul(night));
		return factor.mul(color);
	}

	private static void addWeights(float[] weights, float angle, float amount) {
		float fromEast = (float) Math.toDegrees(Math.atan2(Mth.cos(angle), -Mth.sin(angle)));
		float position = Mth.clamp(fromEast < -90 ? 180 : fromEast, 0, 180) / 45;
		int index = Math.min((int) position, 3);
		weights[index] += amount * (1 - position + index);
		weights[index + 1] += amount * (position - index);
	}

	private static float smooth(float start, float end, float value) {
		return (float) Mth.smoothstep(Mth.clamp((value - start) / (end - start), 0, 1));
	}
}
