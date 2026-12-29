package dev.servidorsurvival.gametest;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.firearm.Firearms;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;

/** Mede o dano por segundo de verdade: arma, armadura da classe e um alvo parado sem armadura. */
public final class DamageBenchClientGameTest implements FabricClientGameTest {
	private static final float HEALTH = 1000;
	/** O fogo que fica no alvo tira 1 por vez e não é acerto da arma. */
	private static final float SMALLEST_HIT = 1.5f;
	private static final Map<Integer, Float> HITS = new TreeMap<>();

	private static float health = HEALTH;

	private record Case(String weapon, String offhand, String armor, String style, int pull, double distance, int ticks) {
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		List<Case> cases = System.getenv("BENCH").lines().map(line -> line.split(","))
				.map(part -> new Case(part[0], part[1], part[2], part[3], Integer.parseInt(part[4]), Double.parseDouble(part[5]), Integer.parseInt(part[6]))).toList();
		StringBuilder out = new StringBuilder();

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(client -> ClientState.config() != null);
			world.getServer().runCommand("time set 18000");
			world.getServer().runCommand("gamerule spawn_mobs false");

			ServerTickEvents.END_SERVER_TICK.register(DamageBenchClientGameTest::watch);

			for (Case bench : cases) {
				world.getServer().runOnServer(running -> prepare(ShootingRange.player(running), bench));
				context.waitTicks(30);
				run(context, bench);
				context.waitTicks(15);
				String hits = world.getServer().computeOnServer(running -> HITS.entrySet().stream().map(hit -> hit.getKey() + ":" + hit.getValue()).collect(Collectors.joining(" ")));
				out.append("%s,%s,%s,%s%n".formatted(bench.weapon, bench.offhand, bench.armor, hits));
				write(out.toString());
			}
		}
	}

	private static void watch(MinecraftServer server) {
		if (server.getPlayerList().getPlayers().isEmpty()) {
			return;
		}

		ShootingRange.husks(server).stream().findFirst().ifPresent(husk -> {
			if (health - husk.getHealth() > SMALLEST_HIT) {
				HITS.put(server.getTickCount(), health - husk.getHealth());
			}

			health = husk.getHealth();
		});
	}

	private static void run(ClientGameTestContext context, Case bench) {
		switch (bench.style) {
			case "melee" -> hold(context, options -> options.keyAttack, bench.ticks);
			case "spell" -> hold(context, options -> options.keyUse, bench.ticks);
			case "bow", "crossbow" -> {
				for (int spent = 0; spent < bench.ticks; spent += bench.pull + 2) {
					hold(context, options -> options.keyUse, bench.pull);
					context.waitTicks(2);

					if (bench.style.equals("crossbow")) {
						hold(context, options -> options.keyUse, 2);
						context.waitTicks(1);
						spent += 3;
					}
				}
			}
			case "gatling" -> {
				for (int spent = 0; spent < bench.ticks; spent += 252) {
					hold(context, options -> options.keyAttack, 184);
					context.waitTicks(2);
					hold(context, options -> options.keyAttack, 2);
					context.waitTicks(64);
				}
			}
			default -> {
				for (int spent = 0; spent < bench.ticks; spent += 2) {
					hold(context, options -> options.keyAttack, 1);
					context.waitTicks(1);
				}
			}
		}
	}

	private static void hold(ClientGameTestContext context, Function<Options, KeyMapping> key, int ticks) {
		context.getInput().holdKey(key);
		context.waitTicks(ticks);
		context.getInput().releaseKey(key);
	}

	private static void prepare(ServerPlayer player, Case bench) {
		ShootingRange.husks(player.level().getServer()).forEach(Husk::discard);
		player.getInventory().clearContent();

		for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
			player.setItemSlot(slot, bench.armor.equals("-") ? ItemStack.EMPTY : stack(bench.armor + "_" + slot.getName(), 1));
		}

		ItemStack weapon = stack(bench.weapon, 1);

		if (bench.weapon.startsWith("servidorsurvival:")) {
			weapon.set(Firearms.ROUNDS, bench.style.equals("gatling") ? 80 : 1);
		}

		player.setItemSlot(EquipmentSlot.MAINHAND, weapon);
		player.setItemSlot(EquipmentSlot.OFFHAND, bench.offhand.equals("-") ? ItemStack.EMPTY : stack(bench.offhand, 1));
		List.of("minecraft:arrow", "minecraft:arrow", "runes:fire_stone", "runes:frost_stone", "runes:arcane_stone", "runes:healing_stone", "servidorsurvival:light_bullet",
				"servidorsurvival:light_bullet", "servidorsurvival:light_bullet", "servidorsurvival:light_bullet", "servidorsurvival:light_bullet", "servidorsurvival:medium_bullet",
				"servidorsurvival:shotgun_bullet").forEach(id -> player.getInventory().add(stack(id, 64)));
		player.getFoodData().setFoodLevel(20);
		player.connection.teleport(0.5, player.getY(), 0.5, 0, bench.style.equals("melee") ? 10 : 5);
		Husk husk = EntityTypes.HUSK.create(player.level(), EntitySpawnReason.COMMAND);
		husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
		husk.getAttribute(Attributes.ARMOR).setBaseValue(0);
		husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
		husk.setHealth(HEALTH);
		husk.setNoAi(true);
		husk.setPos(0.5, player.getY(), 0.5 + bench.distance);
		player.level().addFreshEntity(husk);
		health = HEALTH;
		HITS.clear();
	}

	private static ItemStack stack(String id, int count) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)), count);
	}

	private static void write(String text) {
		try {
			Files.writeString(FabricLoader.getInstance().getGameDir().resolve("dano.csv"), text);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
