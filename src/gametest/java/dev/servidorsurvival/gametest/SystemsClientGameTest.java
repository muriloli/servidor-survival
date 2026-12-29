package dev.servidorsurvival.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.HeartService;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.graphics.GraphicsPreset;
import dev.servidorsurvival.client.screen.ClanScreen;
import dev.servidorsurvival.client.screen.ClassScreen;
import dev.servidorsurvival.client.screen.ContractsScreen;
import dev.servidorsurvival.client.screen.GraphicsScreen;
import dev.servidorsurvival.client.screen.HotbarHider;
import dev.servidorsurvival.client.screen.MarketScreen;
import dev.servidorsurvival.client.screen.ProfileScreen;
import dev.servidorsurvival.client.screen.QuestsScreen;
import dev.servidorsurvival.client.screen.SellScreen;
import dev.servidorsurvival.client.screen.SkillsScreen;
import dev.servidorsurvival.client.screen.StatusScreen;
import dev.servidorsurvival.contract.ContractStore;
import dev.servidorsurvival.market.ItemStorage;
import dev.servidorsurvival.market.Mailbox;
import dev.servidorsurvival.market.MarketService;
import dev.servidorsurvival.market.MarketStore;
import dev.servidorsurvival.market.StoredItem;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.player.PlayerRepository;
import dev.servidorsurvival.season.WardenDepths;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Percorre os sistemas em um cliente real, clicando nas telas. */
public final class SystemsClientGameTest implements FabricClientGameTest {
	private static final UUID SELLER = new UUID(0, 42);

	private ClientGameTestContext context;
	private TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("MASMORRAS") != null || System.getenv("PORTAIS") != null) {
			return;
		}

		this.context = context;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			context.waitFor(client -> ClientState.config() != null);
			server.runOnServer(running -> player(running).setGameMode(GameType.SURVIVAL));

			opensWithTheKey();
			graphicsPresetsThroughTheScreen();
			hotbarHidesWhenIdle();
			storyQuestCountsBlocksAndPaysOnce();
			killsCountForQuests();
			sellingBelowTheLevelReturnsTheItem();
			buyingThroughTheScreen();
			sellingThroughTheScreen();
			contractsThroughTheScreen();
			statusSkillsAndClassChangeTheCharacter();
			clanAndHeart();
			seasonLocksDimensionsAndStrengthensMonsters();
			wardenDepthsEntranceAndReturn();
			adminCommands();
		}

		check(context.computeOnClient(client -> ClientState.profile() == null && ClientState.config() == null), "Os dados deveriam ser esquecidos ao sair");
	}

	private void hotbarHidesWhenIdle() {
		context.setScreen(() -> null);
		server.runOnServer(running -> {
			player(running).setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			player(running).setExperienceLevels(7);
		});
		give(Items.IRON_PICKAXE, 1);
		give(Items.COBBLESTONE, 10);
		context.waitTicks(10);
		check(!HotbarHider.isHidden(), "Um item novo deveria mostrar a hotbar");
		screenshot("hotbar_visivel");
		context.waitFor(client -> HotbarHider.isHidden());
		screenshot("hotbar_escondida");

		give(Items.COBBLESTONE, 5);
		context.waitTicks(10);
		check(HotbarHider.isHidden(), "Juntar blocos fora da mão não deveria mostrar a hotbar");

		context.getInput().pressKey(InputConstants.KEY_2);
		context.waitTicks(5);
		check(!HotbarHider.isHidden(), "Trocar de espaço deveria mostrar a hotbar");
		context.waitFor(client -> HotbarHider.isHidden());

		give(Items.COBBLESTONE, 5);
		context.waitTicks(10);
		check(!HotbarHider.isHidden(), "A quantidade do item na mão deveria mostrar a hotbar");
		context.waitFor(client -> HotbarHider.isHidden());

		context.getInput().pressKey(InputConstants.KEY_2);
		context.waitTicks(3);
		check(!HotbarHider.isHidden(), "Apertar o número do mesmo espaço deveria mostrar a hotbar");
		context.getInput().pressKey(InputConstants.KEY_1);
		server.runOnServer(running -> {
			player(running).getInventory().clearContent();
			player(running).setExperienceLevels(0);
		});
		context.waitTicks(5);
	}

	private void opensWithTheKey() {
		context.getInput().pressKey(InputConstants.KEY_R);
		context.waitForScreen(ProfileScreen.class);
		context.setScreen(ProfileScreen::new);
		waitForProfile(profile -> profile.balance() == 100 && profile.level() == 1);
		screenshot("perfil");
	}

	private void graphicsPresetsThroughTheScreen() {
		int before = renderDistance();
		open(GraphicsScreen::new);
		click("Leve");
		check(context.computeOnClient(client -> GraphicsPreset.current().equals(Optional.of(GraphicsPreset.LOW))), "O nível leve deveria estar ativo");
		int light = renderDistance();
		click("+");
		check(renderDistance() == light + 1, "O botão deveria aumentar os chunks carregados");
		check(context.computeOnClient(client -> GraphicsPreset.current().isEmpty()), "Mudar os chunks deveria deixar o nível personalizado");
		screenshot("graficos");
		context.runOnClient(client -> client.options.renderDistance().set(before));
	}

	private int renderDistance() {
		return context.computeOnClient(client -> client.options.renderDistance().get());
	}

	private void storyQuestCountsBlocksAndPaysOnce() {
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			BlockPos pos = player.blockPosition().above(3);

			for (int i = 0; i < 40; i++) {
				player.level().setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState());
				check(player.gameMode.destroyBlock(pos), "O tronco deveria quebrar");
			}
		});
		open(QuestsScreen::new);
		context.waitFor(client -> ClientState.quests() != null && ClientState.quests().entries().stream().anyMatch(entry -> entry.questId().equals("h_02")));
		open(ProfileScreen::new);
		waitForProfile(profile -> profile.seasonXp() == 200 && profile.balance() == 200 && profile.level() == 2);
		open(QuestsScreen::new);
		screenshot("quests");
	}

	private void killsCountForQuests() {
		int before = monsterProgress();
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			LivingEntity zombie = EntityTypes.ZOMBIE.create(player.level(), EntitySpawnReason.COMMAND);
			zombie.setPos(player.position().add(2, 0, 0));
			player.level().addFreshEntity(zombie);
			zombie.hurtServer(player.level(), player.damageSources().playerAttack(player), 1000);
		});
		context.waitTicks(50);
		open(QuestsScreen::new);
		context.waitFor(client -> monsterQuests() == 0 || progressNow() > before);
	}

	private void sellingBelowTheLevelReturnsTheItem() {
		give(Items.DIAMOND, 5);
		open(SellScreen::new);
		sellDiamonds(5, "500");
		context.waitFor(client -> ClientState.notice() != null && !ClientState.notice().success());
		check(count(Items.DIAMOND) == 5, "Os diamantes deveriam voltar ao inventário");
	}

	private void buyingThroughTheScreen() {
		sql("UPDATE players SET balance = 5000, level = 10");
		server.runOnServer(running -> {
			ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
			sword.set(DataComponents.CUSTOM_NAME, Component.literal("Lâmina da Vendedora"));
			StoredItem stored = ItemStorage.store(sword, running.registryAccess());
			StoredItem apples = ItemStorage.store(new ItemStack(Items.APPLE, 12), running.registryAccess());
			Instant now = Instant.now();
			ServidorSurvival.database().transaction(connection -> {
				PlayerRepository.recordJoin(connection, SELLER, "Vendedora", 0, now);
				MarketStore.sell(connection, SELLER, stored, 1000, 10, now, now.plus(Duration.ofHours(5)));
				return MarketStore.offerTrade(connection, SELLER, apples, "minecraft:diamond", 2, 10, now, now.plus(Duration.ofHours(72)));
			}).join();
		});
		open(ProfileScreen::new);
		waitForProfile(profile -> profile.balance() == 5000);
		open(MarketScreen::new);
		context.waitFor(client -> ClientState.market() != null && ClientState.market().entries().size() == 2);
		screenshot("mercado");

		click("Apple");
		click("Trocar");
		click("Confirmar?");
		context.waitFor(client -> ClientState.market().entries().size() == 1);
		click("Comprar");
		click("Confirmar?");
		context.waitFor(client -> ClientState.market().entries().isEmpty());
		context.waitTicks(10);

		check(count(Items.DIAMOND_SWORD) == 1, "A espada deveria estar no inventário");
		check(count(Items.APPLE) == 12, "As maçãs deveriam estar no inventário");
		check(count(Items.DIAMOND) == 3, "A troca deveria custar 2 diamantes");
		waitForProfile(profile -> profile.balance() == 4000);
		check(balance(SELLER) == 950, "A vendedora deveria receber 1000 menos 5%");
	}

	private void sellingThroughTheScreen() {
		open(SellScreen::new);
		sellDiamonds(3, "300");
		context.waitFor(client -> ClientState.notice().success() && ClientState.notice().message().getString().contains("anunciado"));
		check(count(Items.DIAMOND) == 0, "Os diamantes anunciados deveriam sair do inventário");
		screenshot("vender");

		open(MarketScreen::new);
		context.waitFor(client -> ClientState.market().entries().size() == 1);
		click("Cancelar");
		click("Confirmar?");
		context.waitFor(client -> ClientState.market().entries().isEmpty());
		context.waitTicks(10);
		check(count(Items.DIAMOND) == 3, "Cancelar deveria devolver os diamantes");
	}

	private void contractsThroughTheScreen() {
		long before = server.computeOnServer(running -> balance(player(running).getUUID()));
		open(ContractsScreen::new);
		context.waitTicks(5);
		type(0, "Diamond");
		type(1, "80");
		type(2, "50");
		click("Publicar");
		context.waitFor(client -> ClientState.contracts().entries().size() == 1);
		waitForProfile(profile -> profile.balance() == before - 50);
		screenshot("contratos");
		click("Cancelar");
		click("Confirmar?");
		context.waitFor(client -> ClientState.contracts().entries().isEmpty());
		waitForProfile(profile -> profile.balance() == before);

		sql("UPDATE players SET balance = 1000, level = 5 WHERE uuid = '" + SELLER + "'");
		server.runOnServer(running -> ServidorSurvival.database().transaction(connection -> ContractStore.create(connection,
				ServidorSurvival.config().contracts(), SELLER, "minecraft:gold_ingot", 80, 200, Instant.now())).join());
		give(Items.GOLD_INGOT, 64);
		open(ContractsScreen::new);
		click("Entregar");
		click("Confirmar?");
		context.waitFor(client -> !ClientState.notice().success());
		check(count(Items.GOLD_INGOT) == 64, "Entrega incompleta não pode gastar os itens");

		give(Items.GOLD_INGOT, 20);
		click("Entregar");
		click("Confirmar?");
		waitForProfile(profile -> profile.balance() == before + 190);
		check(count(Items.GOLD_INGOT) == 4, "A entrega deveria gastar só o que o contrato pede");
		server.runOnServer(running -> {
			player(running).getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.GOLD_INGOT), -1, player(running).inventoryMenu.getCraftSlots());
			int delivered = ServidorSurvival.database().transaction(connection -> Mailbox.take(connection, SELLER, 36)).join().stream()
					.filter(item -> item.itemId().equals("minecraft:gold_ingot")).mapToInt(StoredItem::count).sum();
			check(delivered == 80, "Os itens deveriam ir para as entregas do autor, mas chegaram " + delivered);
		});
		context.setScreen(() -> null);
	}

	private void statusSkillsAndClassChangeTheCharacter() {
		open(StatusScreen::new);
		context.waitTicks(5);
		screenshot("status_antes");
		clickFirst(button -> button.getMessage().getString().startsWith("$"));
		waitForProfile(profile -> profile.statuses().size() == 1);
		check(maxHealth() > 20, "O status de vida deveria aumentar os corações");
		screenshot("status");

		open(SkillsScreen::new);
		context.waitTicks(5);
		screenshot("arvore_antes");
		dragFromSkill("golpe_firme");
		clickSkill("maos_rapidas");
		check(context.computeOnClient(client -> ClientState.profile().skills().isEmpty()), "Arrastar ou clicar em habilidade trancada não deveria aprender nada");
		clickSkill("golpe_firme");
		waitForProfile(profile -> profile.skills().contains("golpe_firme"));

		open(ClassScreen::new);
		context.waitTicks(5);
		screenshot("classe");
		clickFirst(button -> button.getMessage().getString().equals("Escolher"));
		click("Confirmar? Não tem volta");
		waitForProfile(profile -> profile.classId().equals("guerreiro"));
		open(SkillsScreen::new);
		context.waitTicks(5);
		screenshot("arvore");
		hoverSkill("alcance", 7);
		screenshot("arvore_de_perto");
		open(SkillsScreen::new);
		context.waitTicks(5);
		hoverSkill("senhor_da_guerra", 0);
		screenshot("arvore_mestre");
		check(server.computeOnServer(running -> player(running).getAttributeValue(Attributes.ARMOR)) == 1, "A classe guerreiro deveria dar 1 de armadura");

		float before = maxHealth();
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			StoredItem emeralds = ItemStorage.store(new ItemStack(Items.EMERALD, 5), player.registryAccess());
			ServidorSurvival.database().transaction(connection -> {
				Mailbox.add(connection, player.getUUID(), emeralds, "test", Instant.now());
				return null;
			}).join();
			player.kill(player.level());
			MarketService.claimMailbox(player);
		});
		context.waitTicks(5);
		context.runOnClient(client -> client.player.respawn());
		context.waitFor(client -> client.player != null && client.player.isAlive());
		context.waitTicks(20);
		context.setScreen(() -> null);
		check(maxHealth() == before, "Os bônus deveriam continuar depois de morrer");
		check(count(Items.EMERALD) == 0, "Quem está morto não recebe entregas");
		server.runOnServer(running -> MarketService.claimMailbox(player(running)));
		context.waitTicks(10);
		check(count(Items.EMERALD) == 5, "A entrega deveria continuar guardada depois de morrer");
	}

	private void clanAndHeart() {
		sql("UPDATE players SET balance = 9000, level = 30");
		open(ClanScreen::new);
		context.waitFor(client -> ClientState.clan() != null);
		screenshot("cla_sem_cla");
		type(0, "LOB");
		type(1, "Lobos do Norte");
		click("Fundar");
		context.waitFor(client -> ClientState.clan().clan().isPresent());
		type(0, "1500");
		click("Guardar");
		context.waitFor(client -> ClientState.clan().clan().orElseThrow().vault() == 1500);
		click("Colocar coração aqui");
		context.waitFor(client -> ClientState.clan().clan().orElseThrow().heartHealth() > 0);
		context.waitTicks(5);
		screenshot("cla");
		context.setScreen(() -> null);

		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			BlockPos heart = BlockPos.betweenClosedStream(player.blockPosition().offset(-3, -3, -3), player.blockPosition().offset(3, 3, 3))
					.filter(pos -> player.level().getBlockState(pos).is(HeartService.BLOCK)).findFirst().orElseThrow().immutable();
			player.gameMode.destroyBlock(heart);
			check(player.level().getBlockState(heart).is(HeartService.BLOCK), "O coração não pode quebrar fora da guerra");
		});
		context.getInput().lookAt(0, 90);
		context.waitTicks(5);
		screenshot("coracao");
		open(ClanScreen::new);
		context.waitTicks(5);
		click("Recolher coração");
		context.waitFor(client -> ClientState.clan().clan().orElseThrow().heartHealth() == 0);
		context.setScreen(() -> null);
	}

	private void seasonLocksDimensionsAndStrengthensMonsters() {
		server.runOnServer(running -> running.getPlayerList().deop(player(running).nameAndId()));
		server.runOnServer(running -> tryNether(running));
		context.waitTicks(5);
		check(server.computeOnServer(running -> player(running).level().dimension()) == Level.OVERWORLD, "O Nether deveria estar fechado na semana 1");
		check(monsterHealth(EntityTypes.ZOMBIE) == 20, "Na semana 1 os monstros têm vida normal");

		changeWeek(3);
		check(monsterHealth(EntityTypes.ZOMBIE) > 20, "Na semana 3 os monstros deveriam ter mais vida");
		check(monsterHealth(EntityTypes.ENDER_DRAGON) == 200, "O dragão não recebe o bônus da semana");
		server.runOnServer(running -> tryNether(running));
		context.waitTicks(20);
		check(server.computeOnServer(running -> player(running).level().dimension()) == Level.NETHER, "O Nether deveria estar aberto na semana 3");
	}

	private void wardenDepthsEntranceAndReturn() {
		give(Items.ECHO_SHARD, 2);
		changeWeek(2);
		useReinforcedDeepslate();
		check(server.computeOnServer(running -> player(running).level().dimension()) != WardenDepths.DIMENSION, "As profundezas deveriam estar fechadas na semana 2");
		check(count(Items.ECHO_SHARD) == 2, "A entrada recusada não pode gastar o fragmento");

		changeWeek(3);
		useReinforcedDeepslate();
		check(server.computeOnServer(running -> player(running).level().dimension()).equals(WardenDepths.DIMENSION), "A entrada deveria levar às profundezas");
		check(count(Items.ECHO_SHARD) == 1, "A entrada deveria gastar um fragmento");
		context.waitTicks(40);
		context.setScreen(() -> null);
		context.getInput().lookAt(135, 20);
		screenshot("profundezas");
		useReinforcedDeepslate();
		check(server.computeOnServer(running -> player(running).level().dimension()) == Level.OVERWORLD, "A volta deveria levar ao ponto de renascimento");
	}

	private void changeWeek(int week) {
		server.runCommand("temporada semana " + week);
		context.waitFor(client -> ClientState.season() != null && ClientState.season().week() == week);
	}

	private void useReinforcedDeepslate() {
		server.runOnServer(running -> {
			ServerPlayer player = player(running);
			BlockPos pos = player.blockPosition().below();
			player.level().setBlockAndUpdate(pos, Blocks.REINFORCED_DEEPSLATE.defaultBlockState());
			player.getInventory().setSelectedSlot(Math.max(0, player.getInventory().findSlotMatchingItem(new ItemStack(Items.ECHO_SHARD))));
			UseBlockCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
		});
		context.waitTicks(20);
	}

	private void adminCommands() {
		String name = server.computeOnServer(running -> player(running).getGameProfile().name());
		sql("UPDATE players SET balance = 10, level = 1, season_xp = 0");
		server.runCommand("survival moedas " + name + " 90");
		server.runCommand("survival moedas " + name + " -500");
		server.runCommand("survival xp " + name + " 110");
		waitForProfile(profile -> profile.balance() == 100 && profile.level() == 2);
		context.setScreen(() -> null);
		screenshot("hotbar");
		server.runCommand("survival recarregar");
	}

	private static void tryNether(MinecraftServer running) {
		ServerPlayer player = player(running);
		ServerLevel nether = running.getLevel(Level.NETHER);
		player.teleport(new TeleportTransition(nether, new Vec3(0, 100, 0),
				Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
	}

	private float monsterHealth(EntityType<? extends LivingEntity> type) {
		return server.computeOnServer(running -> {
			ServerPlayer player = player(running);
			LivingEntity monster = type.create(player.level(), EntitySpawnReason.COMMAND);
			monster.setPos(player.position().add(8, 0, 0));
			player.level().addFreshEntity(monster);
			float health = monster.getMaxHealth();
			check(monster.getHealth() == health, "O monstro deveria nascer com a vida cheia");
			monster.discard();
			return health;
		});
	}

	private void sellDiamonds(int count, String price) {
		int slot = server.computeOnServer(running -> player(running).getInventory().findSlotMatchingItem(new ItemStack(Items.DIAMOND)));
		context.runOnClient(client -> {
			ScreenPosition position = ((SellScreen) client.gui.screen()).positionOf(slot);
			clickAt(client.gui.screen(), position.x(), position.y());
		});
		type(0, String.valueOf(count));
		type(1, price);
		context.waitTicks(2);
		click("Anunciar");
	}

	private void open(Supplier<Screen> screen) {
		context.setScreen(screen);
		context.waitTick();
	}

	private void type(int field, String text) {
		context.runOnClient(client -> client.gui.screen().children().stream()
				.filter(EditBox.class::isInstance).map(EditBox.class::cast).skip(field).findFirst().orElseThrow().setValue(text));
	}

	private void click(String label) {
		clickFirst(button -> button.getMessage().getString().equals(label));
	}

	private void clickSkill(String skill) {
		context.runOnClient(client -> {
			ScreenPosition position = ((SkillsScreen) client.gui.screen()).positionOf(skill).orElseThrow();
			clickAt(client.gui.screen(), position.x(), position.y());
			client.gui.screen().mouseReleased(click(position.x(), position.y()));
		});
		context.waitTicks(5);
	}

	private void hoverSkill(String skill, int zoom) {
		ScreenPosition position = context.computeOnClient(client -> {
			SkillsScreen screen = (SkillsScreen) client.gui.screen();
			ScreenPosition before = screen.positionOf(skill).orElseThrow();
			screen.mouseScrolled(before.x(), before.y(), 0, zoom);
			return screen.positionOf(skill).orElseThrow();
		});
		double scale = context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
		context.getInput().setCursorPos(position.x() * scale, position.y() * scale);
		context.waitTicks(2);
	}

	private void dragFromSkill(String skill) {
		context.runOnClient(client -> {
			ScreenPosition position = ((SkillsScreen) client.gui.screen()).positionOf(skill).orElseThrow();
			clickAt(client.gui.screen(), position.x(), position.y());
			client.gui.screen().mouseDragged(click(position.x() + 6, position.y() + 6), 6, 6);
			client.gui.screen().mouseReleased(click(position.x() + 6, position.y() + 6));
		});
		context.waitTicks(5);
	}

	private void clickFirst(Predicate<Button> matches) {
		context.waitFor(client -> client.gui.screen() != null && find(client.gui.screen(), matches) != null);
		context.runOnClient(client -> {
			Button button = find(client.gui.screen(), matches);
			clickAt(client.gui.screen(), button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
		});
		context.waitTicks(2);
	}

	private static Button find(Screen screen, Predicate<Button> matches) {
		return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
				.filter(button -> button.active && matches.test(button)).findFirst().orElse(null);
	}

	private static void clickAt(Screen screen, double x, double y) {
		screen.mouseClicked(click(x, y), false);
	}

	private static MouseButtonEvent click(double x, double y) {
		return new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0));
	}

	private void screenshot(String name) {
		context.waitTicks(3);
		context.takeScreenshot(name);
	}

	private void waitForProfile(Predicate<ServerPayloads.Profile> matches) {
		context.waitFor(client -> ClientState.profile() != null && matches.test(ClientState.profile()));
	}

	private int monsterProgress() {
		return context.computeOnClient(client -> progressNow());
	}

	private static int progressNow() {
		return ClientState.quests().entries().stream().filter(entry -> isMonsterQuest(entry.questId())).mapToInt(ServerPayloads.QuestEntry::progress).sum();
	}

	private static long monsterQuests() {
		return ClientState.quests().entries().stream().filter(entry -> isMonsterQuest(entry.questId())).count();
	}

	private static boolean isMonsterQuest(String id) {
		return ClientState.config().quest(id).filter(quest -> quest.target().equals("#monsters") || quest.target().equals("minecraft:zombie")).isPresent();
	}

	private void give(Item item, int count) {
		server.runOnServer(running -> player(running).getInventory().add(new ItemStack(item, count)));
		context.waitTicks(3);
	}

	private int count(Item item) {
		return server.computeOnServer(running -> player(running).getInventory().countItem(item));
	}

	private float maxHealth() {
		return server.computeOnServer(running -> player(running).getMaxHealth());
	}

	private static long balance(UUID player) {
		return ServidorSurvival.database().transaction(connection -> PlayerRepository.get(connection, player)).join().balance();
	}

	private static void sql(String sql) {
		ServidorSurvival.database().transaction(connection -> {
			try (Statement statement = connection.createStatement()) {
				return statement.executeUpdate(sql);
			}
		}).join();
	}

	private static ServerPlayer player(MinecraftServer running) {
		return running.getPlayerList().getPlayers().getFirst();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
