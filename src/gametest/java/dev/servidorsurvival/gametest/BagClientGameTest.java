package dev.servidorsurvival.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.bag.Bag;
import dev.servidorsurvival.bag.ItemCategory;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.bag.BagScreen;
import dev.servidorsurvival.market.MarketService;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;

/** Usa a mochila com mouse e teclado de verdade e confere no servidor cada item que mudou de lugar. */
public final class BagClientGameTest implements FabricClientGameTest {
	private static final int FIRST_BAG = InventoryMenu.INV_SLOT_START;
	private static final int FIRST_HOTBAR = InventoryMenu.USE_ROW_SLOT_START;
	private static final int[][] WINDOWS = {{1920, 1080}, {1366, 768}, {1366, 650}, {2560, 1440}, {854, 480}};

	private static final int DOUBLE_CLICK_MILLIS = 260;
	private static final int HERO_X = 1015;
	private static final int HERO_Y = 330;

	private ClientGameTestContext context;
	private TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		TestWorldSave save;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			save = world.getWorldSave();
			context.waitFor(client -> ClientState.config() != null);
			context.getInput().resizeWindow(1366, 768);
			server.runCommand("time set 1000");
			server.runCommand("gamerule spawn_mobs false");
			server.runOnServer(running -> player(running).setGameMode(GameType.SURVIVAL));

			looksRightInEverySize();
			clicksMoveStacks();
			keysMoveStacks();
			craftsAndHoldsTheResult();
			recipeBookUsesTheExtraSlots();
			pagesAndCategories();
			extraSlotsTakePickups();
			sortsTheBag();
			wearsItemsOfOtherMods();
			deathDropsTheExtraSlots();
			creativeKeepsTheGameScreen();

			server.runOnServer(running -> {
				Inventory inventory = empty(running);
				inventory.setItem(Bag.LAST_SLOT, new ItemStack(Items.EMERALD, 7));
				inventory.setItem(Bag.FIRST_SLOT, damaged(Items.IRON_AXE, 30));
			});
			context.waitTicks(5);
		}

		try (TestSingleplayerContext world = save.open()) {
			server = world.getServer();
			context.waitFor(client -> ClientState.config() != null);
			check(at(Bag.LAST_SLOT).is(Items.EMERALD) && at(Bag.LAST_SLOT).getCount() == 7, "O último espaço extra deveria ser salvo com o mundo");
			check(at(Bag.FIRST_SLOT).getDamageValue() == 30, "O estrago do machado deveria ser salvo com o mundo");
			openBag();
			context.waitFor(client -> client.player.getInventory().getItem(Bag.LAST_SLOT).is(Items.EMERALD));
			closeBag();
		}
	}

	private void looksRightInEverySize() {
		server.runOnServer(running -> {
			Inventory inventory = empty(running);
			ItemStack sword = damaged(Items.IRON_SWORD, 90);
			sword.enchant(running.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 2);
			ItemStack bundle = new ItemStack(Items.BUNDLE);
			bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStackTemplate(Items.APPLE, 5), new ItemStackTemplate(Items.STRING, 9))));
			List<ItemStack> hotbar = List.of(sword, damaged(Items.DIAMOND_PICKAXE, 1200), new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 48), new ItemStack(Items.TORCH, 64),
					new ItemStack(Items.COOKED_BEEF, 12), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.CRAFTING_TABLE));
			List<ItemStack> bag = List.of(new ItemStack(Items.OAK_LOG, 32), new ItemStack(Items.BIRCH_LOG, 14), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.GRASS_BLOCK, 21),
					new ItemStack(Items.AMETHYST_BLOCK, 6), new ItemStack(Items.IRON_INGOT, 27), new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.COAL, 45),
					new ItemStack(Items.APPLE, 9), new ItemStack(Items.BREAD, 6), bundle, new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.SHEARS),
					new ItemStack(Items.BONE, 11), new ItemStack(Items.STRING, 18), new ItemStack(Items.LEATHER, 7), new ItemStack(Items.STICK, 33), new ItemStack(Items.LEVER, 2),
					new ItemStack(Items.AMETHYST_SHARD, 12), new ItemStack(Items.IRON_NUGGET, 40), new ItemStack(Items.GOLDEN_HELMET), new ItemStack(Items.STONE_AXE));

			for (int i = 0; i < hotbar.size(); i++) {
				inventory.setItem(i, hotbar.get(i));
			}

			for (int i = 0; i < bag.size(); i++) {
				inventory.setItem(9 + i, bag.get(i));
			}

			inventory.setItem(Bag.FIRST_SLOT + 3, new ItemStack(Items.EMERALD, 5));
			ServerPlayer player = player(running);
			player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
			player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
			player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			player.addEffect(new MobEffectInstance(MobEffects.SPEED, 3200, 1));
			player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 7400));
		});
		context.waitTicks(5);

		for (int[] window : WINDOWS) {
			context.getInput().resizeWindow(window[0], window[1]);
			context.waitTicks(3);
			String size = window[0] + "x" + window[1];
			openBag();
			hover(FIRST_HOTBAR);
			context.waitTicks(12);
			shot("mochila-" + size);

			if (window[0] == 1366) {
				hover(FIRST_BAG + 10);
				shot("mochila-bolsa-" + size);
			}

			closeBag();
		}

		context.getInput().resizeWindow(1366, 768);
		openBag();
		moveCursor(20, 500);
		context.waitTicks(3);
		shot("mochila-sem-escolha");
		context.getInput().resizeWindow(1920, 1080);
		context.waitTicks(5);
		hover(FIRST_BAG + 6);
		shot("mochila-janela-maior");
		context.getInput().resizeWindow(1366, 768);
		context.waitTicks(5);
		closeBag();
		int scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
		check(scale == context.computeOnClient(client -> client.getWindow().calculateScale(client.options.guiScale().get(), client.isEnforceUnicode())),
				"A escala do jogo deveria voltar ao fechar");
		shot("jogo-depois-de-fechar");
	}

	private void clicksMoveStacks() {
		fill(inventory -> inventory.setItem(9, new ItemStack(Items.COBBLESTONE, 40)));
		openBag();
		click(FIRST_BAG, 0);
		click(FIRST_BAG + 3, 0);
		check(at(12).getCount() == 40 && at(9).isEmpty(), "O clique deveria levar a pilha");
		click(FIRST_BAG + 3, 1);
		check(at(12).getCount() == 20, "O clique direito deveria pegar metade");
		drag(0, FIRST_BAG + 7, FIRST_BAG + 8, FIRST_BAG + 9, FIRST_BAG + 10);
		check(at(16).getCount() == 5 && at(17).getCount() == 5 && at(18).getCount() == 5 && at(19).getCount() == 5, "Arrastar deveria dividir por igual");
		click(FIRST_BAG + 7, 0);
		drag(1, FIRST_BAG + 20, FIRST_BAG + 21, FIRST_BAG + 22);
		check(at(29).getCount() == 1 && at(30).getCount() == 1 && at(31).getCount() == 1, "Arrastar com o botão direito deveria pôr um em cada");
		click(FIRST_BAG + 7, 0);
		hover(FIRST_BAG + 8);
		context.waitTicks(10);
		context.getInput().pressMouse(0);
		context.getInput().pressMouse(0);
		context.waitTicks(3);
		int gathered = server.computeOnServer(running -> player(running).containerMenu.getCarried().getCount());
		check(gathered == 40 || at(17).getCount() == 40, "O clique duplo deveria juntar as pilhas iguais: " + gathered);
		if (gathered > 0) {
			click(FIRST_BAG, 0);
		}

		extraPage();
		shiftClick(Bag.MENU_START + 5);
		check(at(9).getCount() + at(17).getCount() == 40, "Nada deveria mudar ao clicar em um espaço extra vazio");
		previousPage();
		int from = at(9).isEmpty() ? FIRST_BAG + 8 : FIRST_BAG;
		click(from, 0);
		extraPage();
		click(Bag.MENU_START + 5, 0);
		check(at(Bag.FIRST_SLOT + 5).getCount() == 40, "A pilha deveria ir para o espaço extra");
		shiftClick(Bag.MENU_START + 5);
		check(at(0).getCount() == 40, "Shift e clique deveria levar do espaço extra para a barra: " + contents());
		shiftClick(FIRST_HOTBAR);
		check(at(9).getCount() == 40, "Shift e clique deveria levar da barra para a mochila");
		previousPage();
		click(FIRST_BAG, 0);
		moveCursor(1000, 300);
		context.getInput().pressMouse(1);
		context.waitTicks(3);
		check(count(Items.COBBLESTONE) == 0 && ground(Items.COBBLESTONE) == 1, "O clique direito fora deveria soltar um só: " + ground(Items.COBBLESTONE));
		context.getInput().pressMouse(0);
		context.waitTicks(3);
		check(ground(Items.COBBLESTONE) == 40, "O clique fora deveria soltar a pilha");
		closeBag();
		sweep();
	}

	private void keysMoveStacks() {
		fill(inventory -> {
			inventory.setItem(9, new ItemStack(Items.TORCH, 10));
			inventory.setItem(10, new ItemStack(Items.IRON_HELMET));
			inventory.setItem(Bag.FIRST_SLOT + 40, new ItemStack(Items.IRON_BOOTS));
			inventory.setItem(11, new ItemStack(Items.BREAD, 4));
		});
		openBag();
		hover(FIRST_BAG);
		press(InputConstants.KEY_4);
		check(at(3).getCount() == 10, "A tecla 4 deveria trocar com a barra");
		press(InputConstants.KEY_4);
		hover(FIRST_BAG);
		press(InputConstants.KEY_F);
		check(at(Inventory.SLOT_OFFHAND).is(Items.TORCH) || at(9).is(Items.TORCH), "A tecla F deveria trocar com a segunda mão");
		press(InputConstants.KEY_F);
		hover(FIRST_BAG + 2);
		press(InputConstants.KEY_Q);
		check(at(11).getCount() == 3, "A tecla Q deveria soltar um");
		context.runOnClient(client -> client.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_Q, 0, InputConstants.MOD_CONTROL)));
		context.waitTicks(4);
		check(at(11).isEmpty(), "Ctrl e Q deveria soltar a pilha");
		shiftClick(FIRST_BAG + 1);
		check(server.computeOnServer(running -> player(running).getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)), "Shift e clique deveria vestir o elmo");
		press(InputConstants.KEY_PAGEDOWN);
		press(InputConstants.KEY_PAGEDOWN);
		context.waitTicks(8);
		shiftClick(Bag.MENU_START + 40);
		check(server.computeOnServer(running -> player(running).getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS)), "Shift e clique deveria vestir as botas do espaço extra");
		press(InputConstants.KEY_PAGEUP);
		press(InputConstants.KEY_PAGEUP);
		context.waitTicks(8);
		hover(FIRST_BAG + 1);
		press(InputConstants.KEY_LEFT);
		press(InputConstants.KEY_SPACE);
		press(InputConstants.KEY_RIGHT);
		press(InputConstants.KEY_SPACE);
		check(at(9).isEmpty() && at(10).is(Items.TORCH), "Setas e espaço deveriam levar a pilha sem o mouse");
		press(InputConstants.KEY_H);
		shot("mochila-comandos");
		press(InputConstants.KEY_H);
		closeBag();
		sweep();
	}

	private void craftsAndHoldsTheResult() {
		fill(inventory -> inventory.setItem(9, new ItemStack(Items.OAK_LOG, 3)));
		openBag();
		click(FIRST_BAG, 0);
		click(InventoryMenu.CRAFT_SLOT_START, 1);
		click(FIRST_BAG, 0);
		context.waitTicks(10);
		shot("mochila-fabricando");
		turnHero(80);
		shot("mochila-girada-para-a-direita");
		turnHero(-80);
		click(InventoryMenu.RESULT_SLOT, 0);
		context.waitTicks(10);
		shot("mochila-fabricado");
		check(server.computeOnServer(running -> player(running).containerMenu.getCarried().is(Items.OAK_PLANKS)), "O resultado deveria ir para o mouse");
		click(FIRST_BAG + 1, 0);
		check(at(10).getCount() == 4 && at(9).getCount() == 2, "Um tronco deveria virar quatro tábuas");
		click(FIRST_BAG + 1, 0);
		drag(1, InventoryMenu.CRAFT_SLOT_START, InventoryMenu.CRAFT_SLOT_START + 1, InventoryMenu.CRAFT_SLOT_START + 2, InventoryMenu.CRAFT_SLOT_START + 3);
		context.waitTicks(10);
		moveCursor(20, 500);
		shot("mochila-quatro-na-mao");
		shiftClick(InventoryMenu.RESULT_SLOT);
		check(count(Items.CRAFTING_TABLE) == 1, "Quatro tábuas deveriam virar a bancada");
		closeBag();
	}

	private void recipeBookUsesTheExtraSlots() {
		server.runCommand("recipe give @a *");
		fill(inventory -> inventory.setItem(Bag.FIRST_SLOT + 20, new ItemStack(Items.OAK_LOG, 5)));
		openBag();
		context.runOnClient(client -> {
			if (!client.player.getRecipeBook().isOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING)) {
				((BagScreen) client.gui.screen()).toggleRecipes();
			}
		});
		shot("mochila-livro");
		context.getInput().holdKey(InputConstants.KEY_T);
		context.getInput().typeChars("t");
		context.getInput().releaseKey(InputConstants.KEY_T);
		context.getInput().typeChars("oak planks");
		context.waitTicks(5);
		hoverRecipe(0);
		shot("mochila-receitas");
		context.getInput().pressMouse(0);
		context.waitTicks(5);
		check(server.computeOnServer(running -> player(running).inventoryMenu.getCraftSlots().getItem(0).is(Items.OAK_LOG)), "A receita deveria usar o tronco do espaço extra");
		check(at(Bag.FIRST_SLOT + 20).getCount() == 4, "O tronco deveria sair do espaço extra");
		press(InputConstants.KEY_RETURN);
		check(server.computeOnServer(running -> player(running).inventoryMenu.getCraftSlots().getItem(0).getCount()) == 2, "Enter deveria repetir a receita");
		context.runOnClient(client -> ((BagScreen) client.gui.screen()).toggleRecipes());
		closeBag();
		check(count(Items.OAK_LOG) == 5, "Ao fechar, os troncos deveriam voltar: " + count(Items.OAK_LOG));

		openBag();
		context.runOnClient(client -> ((BagScreen) client.gui.screen()).toggleRecipes());
		press(InputConstants.KEY_T);
		context.getInput().typeChars("torch");
		context.waitTicks(5);
		hoverRecipe(0);
		context.getInput().pressMouse(0);
		context.waitTicks(10);
		shot("mochila-receita-apagada");
		context.runOnClient(client -> ((BagScreen) client.gui.screen()).toggleRecipes());
		closeBag();
	}

	private void pagesAndCategories() {
		fill(inventory -> {
			inventory.setItem(0, new ItemStack(Items.IRON_SWORD));
			inventory.setItem(9, new ItemStack(Items.APPLE, 3));
			inventory.setItem(Bag.FIRST_SLOT + 60, new ItemStack(Items.BREAD, 2));
		});
		openBag();
		hover(FIRST_BAG);
		context.getInput().scroll(-1);
		context.waitTicks(2);
		shot("mochila-passando");
		context.waitTicks(8);
		check(position(FIRST_BAG) == null && position(Bag.MENU_START + 5) != null, "A roda do mouse deveria passar a página");
		shot("mochila-pagina-2");
		context.getInput().scroll(1);
		context.waitTicks(8);

		for (int i = 0; i < 5; i++) {
			press(InputConstants.KEY_D);
		}

		context.waitTicks(8);
		check(position(FIRST_BAG) != null && position(Bag.MENU_START + 60) != null && position(FIRST_HOTBAR) != null, "A comida deveria aparecer junta");
		hover(FIRST_BAG);
		shot("mochila-comida");

		for (int i = 0; i < 2; i++) {
			press(InputConstants.KEY_D);
		}

		context.waitTicks(8);
		check(position(FIRST_BAG + 1) != null, "A última categoria deveria voltar para a primeira");
		closeBag();
	}

	private void extraSlotsTakePickups() {
		fill(inventory -> {
			for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
				inventory.setItem(i, new ItemStack(Items.DIRT, 64));
			}

			check(inventory.add(new ItemStack(Items.DIAMOND, 5)), "O espaço extra deveria aceitar o item");
			check(inventory.add(damaged(Items.IRON_PICKAXE, 12)), "O espaço extra deveria aceitar a ferramenta gasta");
			check(inventory.add(new ItemStack(Items.DIAMOND, 6)), "O espaço extra deveria completar a pilha");
		});
		check(at(Bag.FIRST_SLOT).getCount() == 11 && at(Bag.FIRST_SLOT + 1).getDamageValue() == 12, "Os itens deveriam ficar em ordem nos espaços extras");
		check(count(Items.DIAMOND) == 11, "Contar itens deveria incluir os espaços extras");
		server.runOnServer(running -> {
			Inventory inventory = player(running).getInventory();
			check(MarketService.countPlain(inventory, new ItemStack(Items.DIAMOND)) == 11, "O mercado deveria enxergar os espaços extras");
			MarketService.removePlain(inventory, new ItemStack(Items.DIAMOND), 4);
			ServerPlayer player = player(running);
			ItemEntity dropped = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.EMERALD, 3));
			dropped.setNoPickUpDelay();
			player.level().addFreshEntity(dropped);
		});
		context.waitTicks(20);
		check(count(Items.DIAMOND) == 7, "O mercado deveria tirar dos espaços extras");
		check(count(Items.EMERALD) == 3, "O item do chão deveria ir para os espaços extras");
		check(context.computeOnClient(client -> client.player.getInventory().countItem(Items.EMERALD)) == 3, "O cliente deveria receber o item sem abrir a mochila");
		server.runCommand("clear @a");
		context.waitTicks(3);
		check(server.computeOnServer(running -> player(running).getInventory().isEmpty()), "O comando clear deveria limpar tudo");
	}

	private void sortsTheBag() {
		fill(inventory -> {
			inventory.setItem(3, new ItemStack(Items.STICK));
			inventory.setItem(12, new ItemStack(Items.COAL, 40));
			inventory.setItem(Bag.FIRST_SLOT + 70, new ItemStack(Items.COAL, 40));
			inventory.setItem(20, new ItemStack(Items.BREAD, 2));
			inventory.setItem(Bag.FIRST_SLOT + 2, new ItemStack(Items.DIAMOND_SWORD));
			inventory.setItem(30, new ItemStack(Items.OAK_LOG, 9));
			inventory.setItem(31, new ItemStack(Items.IRON_CHESTPLATE));
		});
		openBag();
		press(InputConstants.KEY_O);
		context.waitTicks(5);
		shot("mochila-organizada");
		check(at(3).is(Items.STICK), "A barra não deveria mudar ao organizar");
		check(at(9).is(Items.DIAMOND_SWORD) && at(10).is(Items.IRON_CHESTPLATE) && at(11).is(Items.OAK_LOG) && at(12).is(Items.BREAD)
				&& at(13).getCount() == 64 && at(14).getCount() == 16 && at(15).isEmpty(), "A mochila deveria ficar em ordem de categoria");
		closeBag();
		check(ItemCategory.of(new ItemStack(Items.REDSTONE)) == ItemCategory.MATERIAL && ItemCategory.of(new ItemStack(Items.CARVED_PUMPKIN)) == ItemCategory.BLOCK
				&& ItemCategory.of(new ItemStack(Items.SHIELD)) == ItemCategory.WEAPON && ItemCategory.of(new ItemStack(Items.IRON_AXE)) == ItemCategory.TOOL
				&& ItemCategory.of(new ItemStack(Items.ELYTRA)) == ItemCategory.ARMOR && ItemCategory.of(new ItemStack(Items.POTION)) == ItemCategory.FOOD,
				"Categoria errada em algum item");
	}

	/** Só roda com o modpack: os espaços são do Trinkets e os itens, dos mods de classe. */
	private void wearsItemsOfOtherMods() {
		if (!FabricLoader.getInstance().isModLoaded("trinkets")) {
			return;
		}

		fill(inventory -> {
			InventoryMenu menu = ((ServerPlayer) inventory.player).inventoryMenu;
			ItemStack worn = BuiltInRegistries.ITEM.stream().map(ItemStack::new)
					.filter(stack -> IntStream.range(Bag.MENU_END, menu.slots.size()).anyMatch(slot -> menu.getSlot(slot).mayPlace(stack))).findFirst().orElseThrow();
			inventory.setItem(Bag.FIRST_SLOT + 4, worn);
			inventory.setItem(9, worn.copy());
		});
		openBag();
		context.runOnClient(client -> ((BagScreen) client.gui.screen()).toggleExtras());
		extraPage();
		hover(Bag.MENU_START + 4);
		shot("mochila-acessorios");
		shiftClick(Bag.MENU_START + 4);
		int slot = server.computeOnServer(running -> {
			InventoryMenu menu = player(running).inventoryMenu;
			return IntStream.range(Bag.MENU_END, menu.slots.size()).filter(index -> menu.getSlot(index).hasItem()).findFirst().orElse(-1);
		});
		check(slot >= 0 && at(Bag.FIRST_SLOT + 4).isEmpty(), "Shift e clique deveria vestir o acessório do espaço extra");
		hover(slot);
		shot("mochila-acessorio-em-uso");
		click(slot, 0);
		previousPage();
		click(FIRST_BAG + 1, 0);
		check(!at(10).isEmpty(), "O acessório deveria voltar para a mochila");
		closeBag();
		check(contents().split(", ").length == 2, "Nenhum acessório deveria sumir: " + contents());
	}

	private void deathDropsTheExtraSlots() {
		server.runCommand("gamerule keep_inventory true");
		fill(inventory -> inventory.setItem(Bag.FIRST_SLOT + 50, new ItemStack(Items.GOLD_INGOT, 21)));
		dieAndRespawn();
		check(at(Bag.FIRST_SLOT + 50).getCount() == 21, "Com keep_inventory, o espaço extra deveria continuar com o jogador");
		server.runCommand("gamerule keep_inventory false");
		dieAndRespawn();
		context.waitTicks(5);
		check(count(Items.GOLD_INGOT) + ground(Items.GOLD_INGOT) == 21 && at(Bag.FIRST_SLOT + 50).isEmpty(), "Ao morrer, o espaço extra deveria cair no chão");
		sweep();
	}

	private void dieAndRespawn() {
		server.runCommand("kill @a");
		context.waitFor(client -> client.player.isDeadOrDying());
		context.waitTicks(2);
		context.runOnClient(client -> client.player.respawn());
		context.waitFor(client -> !client.player.isDeadOrDying());
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(5);
	}

	private void creativeKeepsTheGameScreen() {
		server.runOnServer(running -> player(running).setGameMode(GameType.CREATIVE));
		context.waitTicks(5);
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitForScreen(CreativeModeInventoryScreen.class);
		shot("criativo");
		server.runOnServer(running -> player(running).setGameMode(GameType.SURVIVAL));
		context.waitForScreen(BagScreen.class);
		server.runOnServer(running -> player(running).setGameMode(GameType.CREATIVE));
		context.waitForScreen(CreativeModeInventoryScreen.class);
		context.runOnClient(client -> client.gui.screen().onClose());
		server.runOnServer(running -> player(running).setGameMode(GameType.SURVIVAL));
		context.waitTicks(5);
	}

	private void openBag() {
		context.getInput().pressKey(options -> options.keyInventory);
		context.waitForScreen(BagScreen.class);
		context.waitTicks(3);
	}

	private void closeBag() {
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
		context.waitTicks(3);
	}

	private void extraPage() {
		press(InputConstants.KEY_PAGEDOWN);
		context.waitTicks(8);
	}

	private void previousPage() {
		press(InputConstants.KEY_PAGEUP);
		context.waitTicks(8);
	}

	private void press(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(3);
	}

	/** O teste do Fabric não envia Shift nem Ctrl junto com o clique, então o evento vai direto para a tela. */
	private void shiftClick(int menuSlot) {
		hover(menuSlot);
		ScreenPosition position = position(menuSlot);
		context.runOnClient(client -> {
			MouseButtonEvent event = new MouseButtonEvent(position.x(), position.y(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOD_SHIFT));
			client.gui.screen().mouseClicked(event, false);
			client.gui.screen().mouseReleased(event);
		});
		context.waitTicks(4);
	}

	private ScreenPosition position(int menuSlot) {
		return context.computeOnClient(client -> ((BagScreen) client.gui.screen()).positionOf(menuSlot));
	}

	private void hover(int menuSlot) {
		ScreenPosition position = position(menuSlot);
		check(position != null, "O espaço " + menuSlot + " deveria estar na página aberta");
		moveTo(position);
	}

	private void hoverRecipe(int index) {
		moveTo(context.computeOnClient(client -> ((BagScreen) client.gui.screen()).recipePosition(index)));
	}

	private void moveTo(ScreenPosition position) {
		int scale = context.computeOnClient(client -> client.getWindow().getGuiScale());
		moveCursor(position.x() * scale, position.y() * scale);
	}

	private void turnHero(int pixels) {
		moveCursor(HERO_X, HERO_Y);
		context.getInput().holdMouse(0);
		moveCursor(HERO_X + pixels / 2, HERO_Y);
		moveCursor(HERO_X + pixels, HERO_Y);
		context.getInput().releaseMouse(0);
		context.waitTicks(5);
	}

	private void moveCursor(double x, double y) {
		context.getInput().setCursorPos(x, y);
		context.waitTicks(2);
	}

	/** O jogo de teste corre mais que o relógio, e dois cliques seguidos virariam um clique duplo. */
	private void click(int menuSlot, int button) {
		hover(menuSlot);
		long before = Util.getMillis();
		context.waitFor(client -> Util.getMillis() - before > DOUBLE_CLICK_MILLIS);
		context.getInput().pressMouse(button);
		context.waitTicks(4);
	}

	private void drag(int button, int... menuSlots) {
		hover(menuSlots[0]);
		context.getInput().holdMouse(button);
		context.getInput().moveCursor(4, 4);
		context.waitTicks(2);

		for (int slot : menuSlots) {
			hover(slot);
		}

		context.getInput().releaseMouse(button);
		context.waitTicks(4);
	}

	private void fill(Consumer<Inventory> items) {
		server.runOnServer(running -> items.accept(empty(running)));
		context.waitTicks(5);
	}

	private static Inventory empty(MinecraftServer running) {
		Inventory inventory = player(running).getInventory();
		inventory.clearContent();
		return inventory;
	}

	private static ItemStack damaged(Item item, int damage) {
		ItemStack stack = new ItemStack(item);
		stack.setDamageValue(damage);
		return stack;
	}

	private ItemStack at(int slot) {
		return server.computeOnServer(running -> player(running).getInventory().getItem(slot).copy());
	}

	private int count(Item item) {
		return server.computeOnServer(running -> player(running).getInventory().countItem(item));
	}

	private int ground(Item item) {
		return server.computeOnServer(running -> player(running).level().getEntitiesOfClass(ItemEntity.class, player(running).getBoundingBox().inflate(30)).stream()
				.map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum());
	}

	private String contents() {
		return server.computeOnServer(running -> {
			Inventory inventory = player(running).getInventory();
			return IntStream.rangeClosed(0, Bag.LAST_SLOT).filter(slot -> !inventory.getItem(slot).isEmpty()).mapToObj(slot -> slot + "=" + inventory.getItem(slot))
					.collect(Collectors.joining(", "));
		});
	}

	private void sweep() {
		server.runCommand("kill @e[type=item]");
		context.waitTicks(2);
	}

	private void shot(String name) {
		context.waitTicks(3);
		context.takeScreenshot(name);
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
