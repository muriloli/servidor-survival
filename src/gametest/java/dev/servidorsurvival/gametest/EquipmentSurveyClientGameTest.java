package dev.servidorsurvival.gametest;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.servidorsurvival.client.ClientState;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Exporta números, receitas e fotos dos equipamentos das classes, para comparar e balancear. */
public final class EquipmentSurveyClientGameTest implements FabricClientGameTest {
	private static final Set<String> MODS = Set.of("servidorsurvival", "archers", "paladins", "rogues", "wizards", "arsenal", "armory_rpgs");
	private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
	private static final int BACKGROUND = 0xFFFF00FF;
	private static final int COLUMNS = 10;
	private static final int PER_PAGE = 50;
	private static final int CELL = 24;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(client -> ClientState.config() != null);
			world.getServer().runOnServer(EquipmentSurveyClientGameTest::export);
			context.getInput().resizeWindow(1920, 1080);
			context.runOnClient(client -> client.options.guiScale().set(1));
			armorPhotos(context);
			context.runOnClient(client -> client.options.guiScale().set(4));
			itemPhotos(context);
		}
	}

	private static void export(MinecraftServer server) {
		var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		ServerPlayer player = ShootingRange.player(server);
		player.getInventory().clearContent();
		JsonObject items = new JsonObject();

		for (Item item : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			ItemStack stack = new ItemStack(item);

			if (MODS.contains(id.getNamespace()) || stack.isDamageableItem()) {
				JsonObject data = new JsonObject();
				data.addProperty("name", stack.getHoverName().getString());
				data.add("components", DataComponentMap.CODEC.encodeStart(ops, item.components()).resultOrPartial().orElseGet(JsonObject::new));
				data.add("values", values(player, stack));
				items.add(id.toString(), data);
			}
		}

		JsonObject recipes = new JsonObject();

		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			Recipe.CODEC.encodeStart(ops, holder.value()).ifSuccess(json -> recipes.add(holder.id().identifier().toString(), json));
		}

		JsonObject tags = new JsonObject();
		BuiltInRegistries.ITEM.getTags().forEach(tag -> {
			JsonArray members = new JsonArray();
			tag.stream().forEach(member -> members.add(member.getRegisteredName()));
			tags.add(tag.key().location().toString(), members);
		});

		JsonObject base = new JsonObject();
		BuiltInRegistries.ATTRIBUTE.listElements().filter(player.getAttributes()::hasAttribute)
				.forEach(attribute -> base.addProperty(attribute.getRegisteredName(), player.getAttributeValue(attribute)));

		JsonObject all = new JsonObject();
		all.add("base", base);
		all.add("items", items);
		all.add("recipes", recipes);
		all.add("tags", tags);
		write("equipamentos.json", all);
	}

	/** Valor de cada atributo no jogador com o item na mão ou vestido. */
	private static JsonObject values(ServerPlayer player, ItemStack stack) {
		JsonObject slots = new JsonObject();

		for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
			JsonObject changed = new JsonObject();
			List<Runnable> undo = new ArrayList<>();
			Set<AttributeInstance> touched = new LinkedHashSet<>();
			stack.forEachModifier(slot, (attribute, modifier) -> {
				AttributeInstance instance = player.getAttribute(attribute);

				if (instance != null) {
					instance.addOrUpdateTransientModifier(modifier);
					undo.add(() -> instance.removeModifier(modifier));
					touched.add(instance);
				}
			});
			touched.forEach(instance -> changed.addProperty(instance.getAttribute().getRegisteredName(), instance.getValue()));
			undo.forEach(Runnable::run);

			if (!changed.isEmpty()) {
				slots.add(slot.getName(), changed);
			}
		}

		return slots;
	}

	private static void armorPhotos(ClientGameTestContext context) {
		for (String set : sets()) {
			for (boolean back : new boolean[] {false, true}) {
				context.runOnClient(client -> client.setScreenAndShow(new Portrait(dressed(client, set), back)));
				context.waitTicks(2);
				context.takeScreenshot("conjunto-" + set.replace(':', '.') + (back ? "-costas" : "-frente"));
			}
		}

		context.runOnClient(client -> client.setScreenAndShow(null));
	}

	private static Set<String> sets() {
		Set<String> sets = new TreeSet<>();
		BuiltInRegistries.ITEM.keySet().stream().filter(id -> MODS.contains(id.getNamespace()) && id.getPath().endsWith("_chest"))
				.forEach(id -> sets.add(id.toString().replaceAll("_chest$", "")));
		List.of("leather", "iron", "diamond", "netherite").forEach(material -> sets.add("minecraft:" + material));
		return sets;
	}

	private static LivingEntity dressed(Minecraft client, String set) {
		Mannequin mannequin = EntityTypes.MANNEQUIN.create(client.level, EntitySpawnReason.COMMAND);

		mannequin.setId(-1000);

		for (EquipmentSlot slot : ARMOR) {
			String piece = set.startsWith("minecraft:")
					? switch (slot) {
						case HEAD -> "_helmet";
						case CHEST -> "_chestplate";
						case LEGS -> "_leggings";
						default -> "_boots";
					} : "_" + slot.getName();
			mannequin.setItemSlot(slot, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(set + piece))));
		}

		return mannequin;
	}

	private static void itemPhotos(ClientGameTestContext context) {
		List<Item> items = BuiltInRegistries.ITEM.stream().filter(item -> {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			return MODS.contains(id.getNamespace()) || id.getNamespace().equals("runes") || id.getNamespace().equals("minecraft");
		}).toList();
		JsonObject places = new JsonObject();

		for (int page = 0; page * PER_PAGE < items.size(); page++) {
			List<Item> shown = items.subList(page * PER_PAGE, Math.min(items.size(), (page + 1) * PER_PAGE));
			context.runOnClient(client -> client.setScreenAndShow(new Shelf(shown)));
			context.waitTicks(2);
			context.takeScreenshot("itens-" + page);

			for (int i = 0; i < shown.size(); i++) {
				JsonArray place = new JsonArray();
				List.of(page, i % COLUMNS, i / COLUMNS).forEach(place::add);
				places.add(BuiltInRegistries.ITEM.getKey(shown.get(i)).toString(), place);
			}
		}

		write("icones.json", places);
	}

	private static void write(String name, JsonElement json) {
		try {
			Files.writeString(FabricLoader.getInstance().getGameDir().resolve(name), new GsonBuilder().create().toJson(json));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static final class Portrait extends Screen {
		private final LivingEntity entity;
		private final boolean back;

		private Portrait(LivingEntity entity, boolean back) {
			super(Component.empty());
			this.entity = entity;
			this.back = back;
		}

		@Override
		public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			graphics.fill(0, 0, width, height, BACKGROUND);
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
			var state = (LivingEntityRenderState) renderer.createRenderState(entity, 1);
			state.shadowPieces.clear();
			state.outlineColor = 0;
			state.lightCoords = 0xF000F0;
			state.bodyRot = back ? 25 : 205;
			state.yRot = 0;
			state.xRot = 0;
			state.nameTag = null;
			int side = Math.min(width, height);
			int x = (width - side) / 2;
			graphics.entity(state, side * 0.38f, new Vector3f(0, state.boundingBoxHeight / 2 + 0.05f, 0), new Quaternionf().rotateZ((float) Math.PI).rotateX(0.12f),
					null, x, 0, x + side, side);
		}
	}

	private static final class Shelf extends Screen {
		private final List<Item> items;

		private Shelf(List<Item> items) {
			super(Component.empty());
			this.items = items;
		}

		@Override
		public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			graphics.fill(0, 0, width, height, BACKGROUND);
		}

		@Override
		public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
			for (int i = 0; i < items.size(); i++) {
				graphics.item(new ItemStack(items.get(i)), i % COLUMNS * CELL + 4, i / COLUMNS * CELL + 4);
			}
		}
	}
}
