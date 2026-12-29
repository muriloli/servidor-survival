package dev.servidorsurvival.client.rain;

import dev.servidorsurvival.client.cloud.CloudWeather;
import dev.servidorsurvival.client.cloud.VolumetricClouds;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** Entrega ao Particle Rain o vento, a força e a cor do clima das nuvens. As partículas são dele. */
public final class Rain {
	private static final String RAIN = "rain";
	private static final String SNOW = "snow";
	private static final String DUST = "dust";
	private static final String DUST_HAZE = "dust_haze";
	/** Metade da largura da figura, em blocos. Cada figura traz várias gotas, então poucas partículas enchem a tela. */
	private static final float DROP_SIZE = 1;
	private static final float DROP_BRIGHTNESS = 0.25F;
	/** A luz do jogo é lilás com o tempo fechado. Menos azul devolve o branco aos flocos. */
	private static final Vector3fc FLAKE_COLOR = new Vector3f(1, 1, 0.84F);
	/** As rajadas atravessam o mundo para oeste, em blocos por tick. */
	private static final double GUST_SPEED = 0.7;
	private static final float SWAY = 0.14F;

	private static final List<String> LIGHT_DROPS = sprites("rain_light", 4);
	private static final List<String> HEAVY_DROPS = sprites("rain_heavy", 6);
	private static final List<String> HEAVY_FLAKES = sprites("snow_heavy", 4);
	private static final List<String> HAZE = sprites("dust_haze", 3);

	private static Style now = Style.of(CloudWeather.CLEAR);
	private static Vector3fc dropColor = new Vector3f(1);
	private static @Nullable Vector3fc hazeColor;
	private static double time;

	/**
	 * @param wind   velocidade para oeste, em blocos por tick
	 * @param fall   velocidade média da queda, em blocos por tick
	 * @param gust   o quanto as rajadas aumentam e diminuem o vento, em fração dele
	 * @param amount quantas gotas ou flocos caem, em relação ao normal do mod
	 * @param heavy  de 0 a 1, quantos deles são grossos
	 * @param haze   de 0 a 1, a poeira suspensa
	 */
	private record Style(float wind, float fall, float gust, float amount, float heavy, float haze) {
		private static Style of(CloudWeather weather) {
			return switch (weather) {
				case CLEAR -> new Style(0.10F, 1, 0.3F, 0.3F, 0, 0);
				case LIGHT_RAIN -> new Style(0.17F, 1.1F, 0.4F, 0.8F, 0, 0);
				case HEAVY_RAIN -> new Style(0.42F, 1.1F, 0.4F, 1.6F, 0.8F, 0);
				case THUNDERSTORM -> new Style(0.72F, 1.1F, 0.45F, 1.5F, 1, 0);
				case SNOW -> new Style(0.05F, 0.1F, 0.6F, 0.6F, 0, 0);
				case BLIZZARD -> new Style(0.45F, 0.16F, 0.5F, 1.8F, 1, 0);
				case SANDSTORM -> new Style(0.60F, 0.15F, 0.5F, 1.5F, 1, 1);
			};
		}

		private static Style blended() {
			return new Style(blend(Style::wind), blend(Style::fall), blend(Style::gust), blend(Style::amount), blend(Style::heavy), blend(Style::haze));
		}

		private static float blend(ToDoubleFunction<Style> value) {
			return VolumetricClouds.blend(weather -> value.applyAsDouble(of(weather)));
		}
	}

	private Rain() {
	}

	public static void register() {
		if (FabricLoader.getInstance().isModLoaded("particlerain")) {
			ClientTickEvents.START_CLIENT_TICK.register(Rain::tick);
		}
	}

	private static void tick(Minecraft client) {
		if (client.level != null) {
			now = Style.blended();
			dropColor = VolumetricClouds.lightColor().lerp(new Vector3f(1), DROP_BRIGHTNESS);
			hazeColor = client.options.getCloudStatus() == CloudStatus.FANCY ? VolumetricClouds.middleColor() : null;
			time = client.level.getGameTime();
		}
	}

	private static List<String> sprites(String name, int count) {
		return IntStream.range(0, count).mapToObj(index -> "servidorsurvival:" + name + "_" + index).toList();
	}

	/** O vento num ponto do mundo. O balanço para os lados evita que todas as gotas fiquem paralelas. */
	public static Vector3f wind(double x, double z) {
		double along = x + time * GUST_SPEED;
		double gust = 0.6 * Math.sin(along * 0.11 + z * 0.03) + 0.4 * Math.sin(along * 0.043 - z * 0.06 + 1.7);
		float speed = now.wind * (float) (1 + now.gust * gust);
		return new Vector3f(-speed, 0, speed * SWAY * (float) Math.sin(time * 0.013 + z * 0.05));
	}

	/** Quanto da diferença para o vento a partícula vence a cada tick. As leves acompanham as rajadas mais depressa. */
	public static float response(String particle) {
		return particle.equals(RAIN) ? 0.12F : 0.25F;
	}

	/** Uma só gota e um só floco cobrem todas as forças, então as versões de tempestade do mod ficam desligadas. */
	public static float amount(String particle) {
		return switch (particle) {
			case RAIN, SNOW -> Math.min(now.amount, 1);
			case DUST_HAZE -> now.haze;
			case "heavy_rain", "heavy_snow" -> 0;
			default -> 1;
		};
	}

	/** O que passa da quantidade normal vira mais tentativas do mod. */
	public static float rate() {
		return Math.max(now.amount, 1);
	}

	/** Seno e cosseno do ângulo da queda com a vertical, com o vento médio. */
	public static float fallSin() {
		return now.wind / Mth.length(now.wind, now.fall);
	}

	public static float fallCos() {
		return now.fall / Mth.length(now.wind, now.fall);
	}

	public static @Nullable List<String> sprites(String particle) {
		return switch (particle) {
			case RAIN -> Math.random() < now.heavy ? HEAVY_DROPS : LIGHT_DROPS;
			case SNOW -> Math.random() < now.heavy ? HEAVY_FLAKES : null;
			case DUST_HAZE -> HAZE;
			default -> null;
		};
	}

	/** @return zero para manter o tamanho do mod */
	public static float size(String particle) {
		return particle.equals(RAIN) ? DROP_SIZE : 0;
	}

	public static boolean isDrop(String particle) {
		return particle.equals(RAIN);
	}

	public static boolean isHaze(String particle) {
		return particle.equals(DUST_HAZE);
	}

	/** @return nulo para manter a cor do mod */
	public static @Nullable Vector3fc color(String particle) {
		return switch (particle) {
			case RAIN, DUST -> dropColor;
			case SNOW -> FLAKE_COLOR;
			case DUST_HAZE -> hazeColor;
			default -> null;
		};
	}

	/** A gota não tem cor própria: reflete a parte clara das nuvens. */
	public static Vector3fc dropColor() {
		return dropColor;
	}

	/** O que passa colado no rosto do jogador viraria barras e quadrados enormes na tela. */
	public static float nearFade(String particle, float distance) {
		return isHaze(particle) ? 1 : Mth.clamp((distance - 2) / (isDrop(particle) ? 5 : 2), 0, 1);
	}
}
