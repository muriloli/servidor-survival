package dev.servidorsurvival.gametest;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.screen.ForgeScreen;
import dev.servidorsurvival.forge.ForgeData;
import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.sql.Statement;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Forja uma arma do comum ao mítico pela tela, confere os poderes no combate e fotografa a aura na mão. */
public final class ForgeClientGameTest implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			context.waitFor(client -> ClientState.config() != null);
			server.runCommand("time set 13000");
			server.runCommand("gamerule spawn_mobs false");
			server.runOnServer(running -> {
				ServerPlayer player = player(running);
				player.setGameMode(GameType.SURVIVAL);
				player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));

				for (ForgeTier tier : ForgeTier.values()) {
					player.getInventory().setItem(1 + tier.ordinal(), new ItemStack(ForgeItems.core(tier), 2));
				}
			});
			context.waitTicks(5);

			refusesWithoutTheLevelAndTheRightCore();
			forgesUpToMythic();
			motionFollowsTheChosenPower();
			auraShowsInTheHand();
			powersActInCombat();
			doubleShotRepeatsTheArrow();
			bossesDropCores();
		}
	}

	private void refusesWithoutTheLevelAndTheRightCore() {
		context.setScreen(ForgeScreen::new);
		context.waitFor(client -> ClientState.profile() != null);
		screenshot("forja-vazia");
		clickAt(screen -> screen.slotPosition(1));
		clickAt(screen -> screen.slotPosition(0));
		clickAt(screen -> screen.slotPosition(3));
		screenshot("forja-nucleo-errado");
		clickAt(screen -> screen.slotPosition(1));
		clickAt(screen -> screen.optionPosition(0));
		strikes();
		context.waitTicks(10);
		check(forged(0).level() == 0, "Sem o nível 10, nada deveria ser forjado");

		// O cliente nem envia o pedido acima, então o servidor também precisa recusar sozinho.
		context.runOnClient(client -> ClientState.send(new ClientPayloads.ForgeWeapon(0,
				Identifier.withDefaultNamespace("diamond_sword"), 1, "mao_leve")));
		context.waitTicks(10);
		check(forged(0).level() == 0 && count(ForgeItems.core(ForgeTier.COMMON)) == 2, "O servidor deveria devolver a arma e o núcleo");
	}

	private void forgesUpToMythic() {
		sql("UPDATE players SET level = 70, balance = 100000");
		context.setScreen(ForgeScreen::new);
		waitForProfile(profile -> profile.level() == 70);
		clickAt(screen -> screen.slotPosition(0));

		for (ForgeTier tier : ForgeTier.values()) {
			int level = tier.ordinal() + 1;
			clickAt(screen -> screen.slotPosition(level));
			hover(screen -> screen.optionPosition(1));
			context.waitTicks(15);
			screenshot("forja-escolha-" + tier.key());
			clickAt(screen -> screen.optionPosition(1));

			if (tier == ForgeTier.COMMON) {
				screenshot("forja-quente");
			}

			strikes();
			context.waitFor(client -> ForgeItems.data(client.player.getInventory().getItem(0)).level() == level);
			hover(ForgeScreen::stagePosition);
			context.waitTicks(20);
			screenshot("forja-pronta-" + tier.key());
			check(count(ForgeItems.core(tier)) == 1, "Cada nível deveria gastar um núcleo");
		}

		long spent = IntStream.range(0, ForgeTier.MAX_LEVEL).mapToLong(i -> ServidorSurvival.config().forge().levels().get(i).price()).sum();
		context.setScreen(ForgeScreen::new);
		waitForProfile(profile -> profile.balance() == 100_000 - spent);
		check(forged(0).powers().equals(List.of("mao_pesada", "throw_net", "brasa", "shout", "revide", "mortal_strike")), "Poderes trocados: " + forged(0).powers());
		double bonus = server.computeOnServer(running -> player(running).getAttributeValue(Attributes.ATTACK_DAMAGE));
		check(Math.abs(bonus - 7 * 1.3) < 0.001, "O mítico deveria somar 30% ao dano: " + bonus);
		server.runOnServer(running -> player(running).getInventory().setSelectedSlot(8));
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(8));
		context.waitTicks(5);
		double empty = server.computeOnServer(running -> player(running).getAttributeValue(Attributes.ATTACK_DAMAGE));
		check(empty == 1, "O bônus deveria sair junto com a arma da mão: " + empty);
	}

	private void motionFollowsTheChosenPower() {
		clickAt(screen -> screen.slotPosition(0));
		clickAt(screen -> screen.powerPosition(2));
		context.waitFor(client -> ForgeItems.data(client.player.getInventory().getItem(0)).motion() == 2);
		context.waitTicks(20);
		screenshot("forja-movimento-fogo");
		context.setScreen(ForgeScreen::new);
		hover(screen -> screen.slotPosition(0));
		screenshot("forja-descricao");
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(5);
		clickAt(screen -> screen.slotPosition(0));
		context.waitTicks(20);
		screenshot("forja-tela-cheia");
		context.getInput().resizeWindow(854, 480);
		context.setScreen(() -> null);
	}

	private void auraShowsInTheHand() {
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		context.waitTicks(5);
		server.runCommand("time set 6000");

		for (ForgeTier tier : ForgeTier.values()) {
			hold(new ItemStack(Items.DIAMOND_SWORD), tier.ordinal() + 1, 2);
			photograph("mao-" + tier.key());
		}

		hold(new ItemStack(Items.BOW), 6, 5);
		photograph("mao-arco");
		hold(new ItemStack(Items.TRIDENT), 6, 0);
		photograph("mao-tridente");
	}

	private void photograph(String name) {
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(25);
		screenshot(name);
		context.runOnClient(client -> client.player.swing(InteractionHand.MAIN_HAND));
		context.waitTicks(3);
		context.takeScreenshot(name + "-ataque");
		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		context.waitTicks(25);
		screenshot(name + "-fora");
		context.runOnClient(client -> client.player.swing(InteractionHand.MAIN_HAND));
		context.waitTicks(3);
		context.takeScreenshot(name + "-fora-ataque");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
	}

	private void powersActInCombat() {
		float plain = damageWith(List.of());
		float forgedDamage = damageWith(List.of("carrasco"));
		check(Math.abs(forgedDamage - plain) < 0.01, "Carrasco só vale com pouca vida");

		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			player.setItemInHand(InteractionHand.MAIN_HAND, sword(List.of("sede", "brasa", "geada", "arco_voltaico")));
			player.setHealth(10);
			LivingEntity target = spawn(player, EntityTypes.HUSK, 2);
			LivingEntity near = spawn(player, EntityTypes.HUSK, 4);
			target.hurtServer(player.level(), player.damageSources().playerAttack(player), 8);
			check(player.getHealth() > 10, "Sede deveria curar");
			check(target.isOnFire(), "Brasa deveria queimar");
			check(target.hasEffect(MobEffects.SLOWNESS), "Geada deveria deixar lento");
			check(near.getHealth() < near.getMaxHealth(), "O dano deveria saltar para o monstro ao lado");
			target.discard();
			near.discard();

			player.setItemInHand(InteractionHand.MAIN_HAND, sword(List.of("carrasco")));
			LivingEntity weak = spawn(player, EntityTypes.IRON_GOLEM, 2);
			weak.setHealth(20);
			weak.hurtServer(player.level(), player.damageSources().playerAttack(player), 8);
			check(Math.abs(weak.getHealth() - 10) < 0.01, "Carrasco deveria dar 25% a mais: " + weak.getHealth());
			weak.discard();
		});
	}

	private float damageWith(List<String> powers) {
		return server.computeOnServer(running -> {
			ServerPlayer player = player(running);
			player.setItemInHand(InteractionHand.MAIN_HAND, sword(powers));
			LivingEntity target = spawn(player, EntityTypes.IRON_GOLEM, 2);
			target.hurtServer(player.level(), player.damageSources().playerAttack(player), 8);
			float dealt = target.getMaxHealth() - target.getHealth();
			target.discard();
			return dealt;
		});
	}

	private void doubleShotRepeatsTheArrow() {
		int shots = 60;
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			ItemStack bow = new ItemStack(Items.BOW);
			bow.set(ForgeItems.DATA, new ForgeData(List.of("tiro_duplo"), 0));

			for (int i = 0; i < shots; i++) {
				AbstractArrow arrow = new Arrow(player.level(), player, new ItemStack(Items.ARROW), bow);
				arrow.setPos(player.getX(), player.getY() + 100, player.getZ());
				arrow.setNoGravity(true);
				arrow.setDeltaMovement(0, 1, 0);
				player.level().addFreshEntity(arrow);
			}
		});
		context.waitTicks(16);
		int arrows = server.computeOnServer(running -> player(running).level().getEntitiesOfClass(AbstractArrow.class,
				player(running).getBoundingBox().inflate(200)).size());
		check(arrows > shots && arrows < shots * 1.5, "Cerca de 15% das flechas deveriam se repetir uma vez: " + arrows);
	}

	private void bossesDropCores() {
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

			for (int i = 0; i < 30; i++) {
				spawn(player, EntityTypes.ELDER_GUARDIAN, 3).hurtServer(player.level(), player.damageSources().playerAttack(player), 1000);
			}

			Item epic = ForgeItems.core(ForgeTier.EPIC);
			long dropped = player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(10)).stream().filter(item -> item.getItem().is(epic)).count();
			check(dropped + player.getInventory().countItem(epic) > 1, "Guardiões anciões deveriam soltar o núcleo épico");
		});
	}

	static LivingEntity spawn(ServerPlayer player, EntityType<? extends LivingEntity> type, double distance) {
		LivingEntity entity = type.create(player.level(), EntitySpawnReason.COMMAND);
		entity.setPos(player.position().add(distance, 0, 0));

		if (entity instanceof Mob mob) {
			mob.setNoAi(true);
		}

		player.level().addFreshEntity(entity);
		return entity;
	}

	private static ItemStack sword(List<String> powers) {
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		sword.set(ForgeItems.DATA, new ForgeData(powers, 0));
		return sword;
	}

	/** Põe na mão uma arma já forjada, com a primeira opção de cada nível. */
	private void hold(ItemStack stack, int level, int motion) {
		server.runOnServer(running -> player(running).setItemInHand(InteractionHand.MAIN_HAND, forged(stack, level, motion)));
	}

	static ItemStack forged(ItemStack stack, int level, int motion) {
		List<String> powers = ServidorSurvival.config().forge().weapon(stack).orElseThrow().choices().stream().limit(level).map(choices ->
				choices.stream().max(Comparator.comparing(id -> id.equals("brasa"))).orElseThrow()).toList();
		stack.set(ForgeItems.DATA, new ForgeData(powers, Math.min(motion, level - 1)));
		return stack;
	}

	private void strikes() {
		for (int i = 0; i < 3; i++) {
			clickAt(ForgeScreen::stagePosition);
			context.waitTicks(12);
		}
	}

	private void hover(Function<ForgeScreen, ScreenPosition> place) {
		double scale = context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
		ScreenPosition position = context.computeOnClient(client -> place.apply((ForgeScreen) client.gui.screen()));
		context.getInput().setCursorPos(position.x() * scale, position.y() * scale);
		context.waitTicks(2);
	}

	private void clickAt(Function<ForgeScreen, ScreenPosition> place) {
		context.runOnClient(client -> {
			ForgeScreen screen = (ForgeScreen) client.gui.screen();
			ScreenPosition position = place.apply(screen);
			MouseButtonEvent event = new MouseButtonEvent(position.x(), position.y(), new MouseButtonInfo(0, 0));
			screen.mouseClicked(event, false);
			screen.mouseReleased(event);
		});
		context.waitTicks(3);
	}

	private ForgeData forged(int slot) {
		return server.computeOnServer(running -> ForgeItems.data(player(running).getInventory().getItem(slot)));
	}

	private int count(Item item) {
		return server.computeOnServer(running -> player(running).getInventory().countItem(item));
	}

	private void screenshot(String name) {
		context.waitTicks(3);
		context.takeScreenshot(name);
	}

	private void waitForProfile(Predicate<ServerPayloads.Profile> matches) {
		context.waitFor(client -> ClientState.profile() != null && matches.test(ClientState.profile()));
	}

	private static void sql(String sql) {
		ServidorSurvival.database().transaction(connection -> {
			try (Statement statement = connection.createStatement()) {
				return statement.executeUpdate(sql);
			}
		}).join();
	}

	static ServerPlayer player(MinecraftServer running) {
		return running.getPlayerList().getPlayers().getFirst();
	}

	static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
