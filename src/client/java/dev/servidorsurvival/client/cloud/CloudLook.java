package dev.servidorsurvival.client.cloud;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Aparência do céu em um instante.
 *
 * @param coverage a fração do céu com nuvens de tempo bom
 * @param horizon  a fração do horizonte tapada por nuvens grandes e distantes
 * @param ceiling  o quanto o teto de chuva tapa o céu. Em 1, não sobra nenhum vão
 * @param scraps   a quantidade de nuvens baixas embaixo do teto
 * @param size     multiplica o tamanho das nuvens, menos o do teto
 * @param tallness multiplica só a altura e as ondas do teto
 * @param haze     o quanto as nuvens distantes somem na cor do horizonte
 * @param skyTint  o quanto o céu e o horizonte puxam para a cor do clima
 */
record CloudLook(float coverage, float horizon, float ceiling, float scraps, float size, float tallness, float haze, Vector3fc shadow, Vector3fc middle, Vector3fc light,
		float skyTint, Vector3fc sky) {
	static CloudLook of(float coverage, float horizon, float ceiling, float scraps, float size, float tallness, float haze, int shadow, int middle, int light,
			float skyTint, int sky) {
		return new CloudLook(coverage, horizon, ceiling, scraps, size, tallness, haze, color(shadow), color(middle), color(light), skyTint, color(sky));
	}

	static Vector3f color(int rgb) {
		return new Vector3f(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF).div(255);
	}

	/** Média ponderada. Os pesos precisam somar 1. */
	static CloudLook blend(CloudLook[] looks, float[] weights) {
		float coverage = 0;
		float horizon = 0;
		float ceiling = 0;
		float scraps = 0;
		float size = 0;
		float tallness = 0;
		float haze = 0;
		Vector3f shadow = new Vector3f();
		Vector3f middle = new Vector3f();
		Vector3f light = new Vector3f();
		float skyTint = 0;
		Vector3f sky = new Vector3f();

		for (int i = 0; i < looks.length; i++) {
			CloudLook look = looks[i];
			float weight = weights[i];
			coverage += look.coverage * weight;
			horizon += look.horizon * weight;
			ceiling += look.ceiling * weight;
			scraps += look.scraps * weight;
			size += look.size * weight;
			tallness += look.tallness * weight;
			haze += look.haze * weight;
			shadow.fma(weight, look.shadow);
			middle.fma(weight, look.middle);
			light.fma(weight, look.light);
			skyTint += look.skyTint * weight;
			sky.fma(look.skyTint * weight, look.sky);
		}

		return new CloudLook(coverage, horizon, ceiling, scraps, size, tallness, haze, shadow, middle, light, skyTint, skyTint > 0 ? sky.div(skyTint) : sky);
	}
}
