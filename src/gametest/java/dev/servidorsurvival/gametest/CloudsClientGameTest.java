package dev.servidorsurvival.gametest;

import dev.servidorsurvival.client.cloud.CloudWeather;
import dev.servidorsurvival.client.cloud.VolumetricClouds;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CloudStatus;

/** Confere qual céu aparece em cada clima e fotografa as nuvens em várias horas e direções. */
public final class CloudsClientGameTest implements FabricClientGameTest {
	private static final int NOON = 6000;
	private static final int AFTERNOON = 10000;
	private static final int SUNSET = 12600;
	private static final int MIDNIGHT = 18000;

	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			this.world = world;
			context.runOnClient(client -> {
				client.options.cloudStatus().set(CloudStatus.FANCY);
				client.options.cloudRange().set(128);
				client.gui.hud.toggle();
			});
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("tp @a 0 90 0");
			context.waitTicks(20);

			photographsTheDay();
			photographsEachWeather();
			followsTheWorldWeather();
			context.runOnClient(client -> client.gui.hud.toggle());
		}
	}

	private void photographsTheDay() {
		photograph("dia-horizonte", NOON, 0, -12);
		photograph("dia-cima", NOON, 40, -65);
		photograph("tarde-lado", AFTERNOON, 20, -25);
		photograph("por-do-sol", SUNSET, 90, -10);
		photograph("por-do-sol-lado", SUNSET, 0, -20);
		photograph("noite-horizonte", MIDNIGHT, 0, -12);
		photograph("noite-cima", MIDNIGHT, 40, -65);
	}

	private void photographsEachWeather() {
		for (CloudWeather weather : CloudWeather.values()) {
			show(weather);
			photograph("clima-" + weather.command(), NOON, 0, -15);
		}

		show(null);
	}

	private void followsTheWorldWeather() {
		world.getServer().runCommand("weather rain");
		expect(Set.of(CloudWeather.LIGHT_RAIN, CloudWeather.HEAVY_RAIN));
		world.getServer().runCommand("weather thunder");
		expect(Set.of(CloudWeather.THUNDERSTORM));
		changeBiome("desert");
		expect(Set.of(CloudWeather.SANDSTORM));
		changeBiome("snowy_plains");
		expect(Set.of(CloudWeather.BLIZZARD));
		world.getServer().runCommand("weather clear");
		expect(Set.of(CloudWeather.CLEAR));
	}

	private void changeBiome(String biome) {
		world.getServer().runCommand("execute in minecraft:overworld run fillbiome -15 75 -15 15 105 15 minecraft:" + biome);
	}

	private void expect(Set<CloudWeather> expected) {
		context.waitFor(client -> expected.contains(VolumetricClouds.weather()), 600);
	}

	private void show(CloudWeather weather) {
		context.runOnClient(client -> {
			VolumetricClouds.preview(weather);
			VolumetricClouds.skipTransition();
		});
	}

	private void photograph(String name, int time, float yaw, float pitch) {
		world.getServer().runCommand("time set " + time);
		context.runOnClient(client -> {
			client.player.setYRot(yaw);
			client.player.setXRot(pitch);
		});
		context.waitTicks(5);
		context.takeScreenshot(TestScreenshotOptions.of("nuvens-" + name).withSize(1600, 900));
	}
}
