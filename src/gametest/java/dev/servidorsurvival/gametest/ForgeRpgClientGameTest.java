package dev.servidorsurvival.gametest;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.ForgeRules;
import dev.servidorsurvival.forge.ForgeData;
import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Confere a Forja com as armas e as magias da RPG Series. Só roda com esses mods presentes ({@code -Dfabric.addMods}). */
public final class ForgeRpgClientGameTest implements FabricClientGameTest {
	private static final Set<String> MODS = Set.of("wizards", "paladins", "rogues", "archers");
	private static final Map<String, String> EXAMPLES = new TreeMap<>(Map.of(
			"atirador", "servidorsurvival:hand_cannon",
			"arqueiro", "archers:composite_longbow",
			"sacerdote", "paladins:holy_staff",
			"fogo", "wizards:staff_fire",
			"gelo", "wizards:staff_frost",
			"arcano", "wizards:staff_arcane",
			"ladino", "rogues:iron_dagger",
			"paladino", "paladins:iron_claymore",
			"guerreiro", "rogues:iron_double_axe"));

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("spell_engine")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(client -> ClientState.config() != null);
			world.getServer().runCommand("time set 6000");
			List<String> problems = new ArrayList<>();
			world.getServer().runOnServer(running -> {
				ServerPlayer player = running.getPlayerList().getPlayers().getFirst();
				ForgeRules rules = ServidorSurvival.config().forge();
				Registry<?> spells = running.registryAccess().lookupOrThrow(ResourceKey.createRegistryKey(Identifier.withDefaultNamespace("spell")));

				rules.powers().stream().map(ForgeRules.Power::spell).filter(Objects::nonNull).filter(spell -> !spells.containsKey(Identifier.parse(spell)))
						.forEach(spell -> problems.add("magia inexistente: " + spell));

				for (Item item : BuiltInRegistries.ITEM) {
					Identifier id = BuiltInRegistries.ITEM.getKey(item);
					ItemStack stack = new ItemStack(item);
					boolean weapon = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers().stream()
							.anyMatch(entry -> entry.attribute().is(Attributes.ATTACK_DAMAGE) && entry.slot().test(EquipmentSlot.MAINHAND));

					if (MODS.contains(id.getNamespace()) && (weapon || rules.weapon(stack).isPresent())) {
						System.out.println("FORJA-ARMA " + rules.weapon(stack).map(ForgeRules.Weapon::id).orElse("NENHUM") + " " + id);
					}
				}

				checkNoSpellBooks(player, problems);
				EXAMPLES.forEach((group, item) -> check(player, rules, group, item, problems));
			});

			for (String group : EXAMPLES.keySet()) {
				world.getServer().runOnServer(running -> {
					ServerPlayer player = running.getPlayerList().getPlayers().getFirst();
					player.setItemInHand(InteractionHand.MAIN_HAND, forged(ServidorSurvival.config().forge(), EXAMPLES.get(group), 0));
				});
				context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
				context.waitTicks(25);
				context.takeScreenshot("rpg-" + group);
				context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
				context.waitTicks(15);
				context.takeScreenshot("rpg-" + group + "-fora");
			}

			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

			oldBooksDoNothing(context, world.getServer(), problems);
			fightAndCast(context, world.getServer(), problems);

			if (!problems.isEmpty()) {
				throw new AssertionError(String.join("\n", problems));
			}
		}
	}

	/** As magias só podem vir da Forja: nem mesa, nem livro, nem pergaminho em baú, nem conquista impossível. */
	private static void checkNoSpellBooks(ServerPlayer player, List<String> problems) {
		ServerLevel level = player.level();
		MinecraftServer running = level.getServer();
		Block table = BuiltInRegistries.BLOCK.getValue(Identifier.parse("spell_engine:spell_binding"));

		if (running.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, Identifier.parse("spell_engine:spell_binding_table"))).isPresent()) {
			problems.add("a mesa de magias ainda tem receita");
		}

		if (running.getAdvancements().get(Identifier.parse("rpg_series:path_choose_fire")) != null || running.getAdvancements().get(Identifier.parse("rpg_series:misc_items")) == null) {
			problems.add("as conquistas dos livros deveriam sair, e só elas");
		}

		LootTable chest = running.reloadableRegistries().getLootTable(BuiltInLootTables.DESERT_PYRAMID);
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, player.position()).create(LootContextParamSets.CHEST);
		long scrolls = IntStream.range(0, 200).mapToObj(i -> chest.getRandomItems(params)).flatMap(List::stream)
				.filter(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().startsWith("spell_")).count();

		if (scrolls > 0) {
			problems.add(scrolls + " pergaminhos em 200 baús");
		}

		BlockPos pos = player.blockPosition().offset(2, 0, 0);
		level.setBlockAndUpdate(pos, table.defaultBlockState());
		player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));

		if (player.containerMenu != player.inventoryMenu) {
			problems.add("a mesa de magias ainda abre");
			player.closeContainer();
		}

		level.removeBlock(pos, false);

		if (trinketSlots(player).contains("book")) {
			problems.add("ainda existe o espaço do livro: " + trinketSlots(player));
		}
	}

	/** Um livro que já existia, na mão secundária, não pode somar magias às do cajado. */
	private static void oldBooksDoNothing(ClientGameTestContext context, TestServerContext server, List<String> problems) {
		server.runOnServer(running -> {
			ServerPlayer player = running.getPlayerList().getPlayers().getFirst();
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("wizards:staff_fire"))));
			player.setItemInHand(InteractionHand.OFF_HAND, oldBook());
		});
		context.waitTicks(20);
		server.runOnServer(running -> {
			ServerPlayer player = running.getPlayerList().getPlayers().getFirst();

			try {
				List<?> spells = (List<?>) Class.forName("net.spell_engine.internals.container.SpellContainerSource").getMethod("activeSpellsOf", Player.class).invoke(null, player);
				List<String> names = spells.stream().map(spell -> ((Holder<?>) spell).getRegisteredName()).toList();
				System.out.println("FORJA-LIVRO " + names);

				if (names.isEmpty() || names.contains("wizards:fire_breath")) {
					problems.add("o cajado deveria lançar só a própria magia, e não a do livro antigo: " + names);
				}
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}

			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		});
	}

	@SuppressWarnings("unchecked")
	private static ItemStack oldBook() {
		try {
			ItemStack book = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("spell_engine:spell_book")));
			TagKey<?> pool = TagKey.create(ResourceKey.createRegistryKey(Identifier.withDefaultNamespace("spell")), Identifier.parse("wizards:spell_book/fire"));
			Class.forName("net.spell_engine.item.UniversalSpellBookItem").getMethod("applyFromTag", ItemStack.class, TagKey.class).invoke(null, book, pool);
			DataComponentType<Object> type = (DataComponentType<Object>) BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("spell_engine:spell_container"));
			Object container = book.get(type);
			book.set(type, container.getClass().getMethod("withAdditionalSpell", List.class).invoke(container, List.of("wizards:fire_breath")));
			return book;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static String trinketSlots(ServerPlayer player) {
		try {
			Object attachment = Class.forName("eu.pb4.trinkets.api.TrinketsApi").getMethod("getAttachment", LivingEntity.class).invoke(null, player);
			return ((Map<?, ?>) Class.forName("eu.pb4.trinkets.api.TrinketAttachment").getMethod("getInventories").invoke(attachment)).keySet().toString();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	/** Bate e lança magias pelas teclas, como um jogador, em um husk parado na frente. */
	private static void fightAndCast(ClientGameTestContext context, TestServerContext server, List<String> problems) {
		server.runOnServer(running -> {
			ServerPlayer player = running.getPlayerList().getPlayers().getFirst();
			player.setGameMode(GameType.SURVIVAL);
			player.teleportTo(0.5, player.getY(), 0.5);
			player.setItemInHand(InteractionHand.MAIN_HAND, forged(ServidorSurvival.config().forge(), EXAMPLES.get("paladino"), 0));
			BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals("runes") && id.getPath().endsWith("_stone"))
					.forEach(id -> player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.getValue(id), 64)));
			Husk husk = EntityTypes.HUSK.create(player.level(), EntitySpawnReason.COMMAND);
			husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
			husk.setHealth(500);
			husk.setNoAi(true);
			husk.setPos(0.5, player.getY(), 3.2);
			player.level().addFreshEntity(husk);
		});
		context.runOnClient(client -> client.player.setYRot(0));
		context.runOnClient(client -> client.player.setXRot(0));
		context.waitTicks(30);

		for (CameraType camera : new CameraType[] {CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_BACK}) {
			context.runOnClient(client -> client.options.setCameraType(camera));
			context.waitTicks(20);
			float before = targetHealth(server);
			context.getInput().pressKey(options -> options.keyAttack);

			for (int i = 0; i < 5; i++) {
				context.waitTicks(3);
				context.takeScreenshot("rpg-golpe-" + (camera.isFirstPerson() ? "dentro" : "fora") + "-" + i);
			}

			if (targetHealth(server) >= before) {
				problems.add("o golpe não acertou em " + camera);
			}

			context.waitTicks(20);
		}

		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		server.runOnServer(running -> running.getPlayerList().getPlayers().getFirst()
				.setItemInHand(InteractionHand.MAIN_HAND, forged(ServidorSurvival.config().forge(), EXAMPLES.get("fogo"), 0)));
		context.waitTicks(20);
		// No cajado, a tecla 2 é a primeira magia da Forja: Sopro de fogo.
		float before = targetHealth(server);
		context.getInput().holdKeyFor(options -> options.keyHotbarSlots[1], 40);
		context.takeScreenshot("rpg-magia");
		context.waitTicks(10);
		System.out.println("FORJA-GRUPO magia " + before + " -> " + targetHealth(server));

		if (targetHealth(server) >= before) {
			problems.add("a magia da Forja não atingiu o alvo");
		}
	}

	private static float targetHealth(TestServerContext server) {
		return server.computeOnServer(running -> running.overworld().getEntitiesOfClass(Husk.class, new AABB(-20, -80, -20, 20, 100, 20)).getFirst().getHealth());
	}

	private static void check(ServerPlayer player, ForgeRules rules, String group, String item, List<String> problems) {
		ItemStack plain = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item)));

		if (plain.isEmpty() || rules.weapon(plain).filter(weapon -> weapon.id().equals(group)).isEmpty()) {
			problems.add(item + " deveria ser do grupo " + group + ": " + rules.weapon(plain).map(ForgeRules.Weapon::id));
			return;
		}

		for (int option = 0; option < 2; option++) {
			Map<String, Double> before = values(player, rules, plain);
			ItemStack forged = forged(rules, item, option);
			Map<String, Double> after = values(player, rules, forged);
			String container = String.valueOf(forged.get(spellContainer()));
			System.out.println("FORJA-GRUPO " + group + " " + before + " -> " + after + " " + container);

			for (String attribute : rules.weapon(plain).orElseThrow().bonusAttributes()) {
				double expected = before.get(attribute) * 1.3;

				if (before.get(attribute) > 0 && Math.abs(after.get(attribute) - expected) > 0.01) {
					problems.add(group + " " + attribute + ": " + after.get(attribute) + " em vez de " + expected);
				}
			}

			for (String power : ForgeItems.data(forged).powers()) {
				String spell = rules.power(power).orElseThrow().spell();

				if (spell != null && !container.contains(spell)) {
					problems.add(item + " ficou sem a magia " + spell);
				}
			}
		}
	}

	private static DataComponentType<?> spellContainer() {
		return BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.parse("spell_engine:spell_container"));
	}

	private static ItemStack forged(ForgeRules rules, String item, int option) {
		ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item)));
		List<String> powers = rules.weapon(stack).orElseThrow().choices().stream().map(choices -> choices.get(option)).toList();
		stack.set(ForgeItems.DATA, new ForgeData(powers, ForgeTier.MAX_LEVEL - 1));
		return stack;
	}

	private static Map<String, Double> values(ServerPlayer player, ForgeRules rules, ItemStack stack) {
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		player.doTick();
		return rules.weapon(stack).orElseThrow().bonusAttributes().stream().collect(Collectors.toMap(id -> id, id -> {
			Holder<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(id)).orElseThrow();
			return player.getAttributeValue(attribute);
		}));
	}
}
