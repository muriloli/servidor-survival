package dev.servidorsurvival.gametest;

import dev.servidorsurvival.client.cloud.CloudWeather;
import dev.servidorsurvival.client.cloud.VolumetricClouds;
import dev.servidorsurvival.client.rain.Rain;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CloudStatus;
import pigcart.particlerain.ParticleSpawner;
import pigcart.particlerain.compat.WindLinkCompat;

/** Confere se o Particle Rain obedece ao vento e à força do clima das nuvens. */
public final class RainClientGameTest implements FabricClientGameTest {
	private static final int DROPS_IN_A_STORM = 500;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.runOnClient(client -> client.options.cloudStatus().set(CloudStatus.FANCY));
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("weather thunder");
			context.waitFor(client -> VolumetricClouds.weather() == CloudWeather.THUNDERSTORM && ParticleSpawner.particleCount > DROPS_IN_A_STORM, 600);
			context.runOnClient(client -> followsTheClouds());
			context.takeScreenshot(TestScreenshotOptions.of("chuva-tempestade").withSize(1600, 900));
			strongerThanLightRain(context);
		}
	}

	private static void followsTheClouds() {
		check(WindLinkCompat.isDriving(), "o vento das nuvens não está ligado ao mod");
		check(WindLinkCompat.target(null, 0, 0, 0, "rain").x < 0, "a chuva não cai para oeste, como as nuvens");
		check(WindLinkCompat.density("heavy_rain") == 0, "a chuva forte do mod continua ligada");
		List<String> drops = WindLinkCompat.spritesFor("rain");
		check(drops != null && drops.getFirst().startsWith("servidorsurvival:"), "as gotas não são as nossas");
	}

	private static void strongerThanLightRain(ClientGameTestContext context) {
		float storm = context.computeOnClient(client -> Rain.fallSin());
		context.runOnClient(client -> {
			VolumetricClouds.preview(CloudWeather.LIGHT_RAIN);
			VolumetricClouds.skipTransition();
		});
		context.waitTicks(2);
		float light = context.computeOnClient(client -> Rain.fallSin());
		context.runOnClient(client -> VolumetricClouds.preview(null));
		check(storm > light * 2, "a tempestade não inclina a chuva mais que a chuva fraca");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
