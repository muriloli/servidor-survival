package dev.servidorsurvival.gametest;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.firearm.Firearm;
import dev.servidorsurvival.firearm.FirearmArmor;
import dev.servidorsurvival.firearm.Firearms;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

/** Veste cada armadura do atirador, confere a proteção, os bônus e as receitas e fotografa de vários lados. */
public final class FirearmArmorClientGameTest implements FabricClientGameTest {
	private static final List<Float> TURNS = List.of(180f, 215f, 270f, 0f);

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(client -> ClientState.config() != null);
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("gamerule spawn_mobs false");
			context.runOnClient(client -> client.options.fov().set(50));

			for (FirearmArmor armor : FirearmArmor.values()) {
				world.getServer().runOnServer(running -> {
					ServerPlayer player = ShootingRange.player(running);
					player.getInventory().clearContent();
					wear(player, armor, false);
					player.connection.teleport(0.5, player.getY(), 0.5, 0, 4);
					clear(player);

					for (int i = 0; i < TURNS.size(); i++) {
						show(EntityTypes.MANNEQUIN.create(player.level(), EntitySpawnReason.COMMAND), player, armor, 2.6 - i * 1.4, TURNS.get(i), false);
					}

					Mannequin crouched = EntityTypes.MANNEQUIN.create(player.level(), EntitySpawnReason.COMMAND);
					crouched.setPose(Pose.CROUCHING);
					crouched.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ShootingRange.item(Firearm.LONG_FLINTLOCK)));
					show(crouched, player, armor, -3, 215, true);

					for (Item item : Firearms.armor(armor)) {
						ResourceKey<Recipe<?>> recipe = ResourceKey.create(Registries.RECIPE, BuiltInRegistries.ITEM.getKey(item));

						if (running.getRecipeManager().byKey(recipe).isEmpty()) {
							throw new AssertionError("Sem receita: " + recipe);
						}
					}
				});
				context.waitTicks(15);
				world.getServer().runOnServer(running -> {
					ServerPlayer player = ShootingRange.player(running);
					check(armor, "armor", armor == FirearmArmor.EXO ? 15 : 10, player.getAttributeValue(Attributes.ARMOR));
					boolean rpg = BuiltInRegistries.ATTRIBUTE.containsKey(ranged("damage"));
					check(armor, "damage", rpg ? List.of(0.12, 0.2, 0.24, 0.28).get(armor.ordinal()) : 0, bonus(player, "damage"));
					check(armor, "haste", rpg ? List.of(0.1, 0.2, 0.24, 0.28).get(armor.ordinal()) : 0, bonus(player, "haste"));
				});
				context.takeScreenshot("armadura-" + armor.key());
				context.runOnClient(client -> client.setScreenAndShow(new InventoryScreen(client.player)));
				context.waitTicks(5);
				context.takeScreenshot("inventario-" + armor.key());
				context.runOnClient(client -> client.setScreenAndShow(null));
			}

			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(5);
			context.takeScreenshot("costas-de-quem-joga");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			othersWearing(context, world);
			brightSkin(context, world);
		}
	}

	/** Por fora a skin é toda rosa: onde ela atravessar a armadura, a foto mostra. */
	private static void brightSkin(ClientGameTestContext context, TestSingleplayerContext world) {
		for (float turn : TURNS) {
			world.getServer().runOnServer(running -> clear(ShootingRange.player(running)));
			world.getServer().runCommand("execute at @p run summon mannequin ~2.8 ~ ~4.5 {profile:{texture:\"servidorsurvival-gametest:bright\",model:\"wide\"},NoGravity:1b,Rotation:[%sf,0f]}".formatted(turn));

			for (FirearmArmor armor : FirearmArmor.values()) {
				String worn = String.join(",", FirearmArmor.PIECES.stream().map(piece -> piece.getSlot().getName())
						.map(slot -> slot + ":{id:\"servidorsurvival:" + armor.key() + "_" + slot + "\"}").toList());
				world.getServer().runCommand("execute at @p run summon mannequin ~%s ~ ~4.5 {profile:{texture:\"servidorsurvival-gametest:bright\",model:\"wide\"},NoGravity:1b,Rotation:[%sf,0f],equipment:{%s}}"
						.formatted(1.4 - armor.ordinal() * 1.4, turn, worn));
			}

			context.waitTicks(15);
			context.takeScreenshot("skin-rosa-" + (int) turn);
		}
	}

	private static void othersWearing(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runOnServer(running -> {
			ServerPlayer player = ShootingRange.player(running);
			clear(player);
			var stand = EntityTypes.ARMOR_STAND.create(player.level(), EntitySpawnReason.COMMAND);
			show(stand, player, FirearmArmor.SHOOTER, 2, 180, true);
			var husk = EntityTypes.HUSK.create(player.level(), EntitySpawnReason.COMMAND);
			husk.setNoAi(true);
			show(husk, player, FirearmArmor.HUNTER, 0.5, 180, false);
			var small = EntityTypes.ARMOR_STAND.create(player.level(), EntitySpawnReason.COMMAND);
			small.getEntityData().set(ArmorStand.DATA_CLIENT_FLAGS, (byte) 1);
			show(small, player, FirearmArmor.BRASS, -1, 180, false);
		});
		context.waitTicks(15);
		context.takeScreenshot("suportes-e-monstro");
	}

	private static void clear(ServerPlayer player) {
		player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(20), entity -> entity != player).forEach(Entity::discard);
	}

	private static void show(LivingEntity entity, ServerPlayer player, FirearmArmor armor, double x, float yaw, boolean enchanted) {
		wear(entity, armor, enchanted);
		entity.setPos(x, player.getY(), 6);
		entity.setNoGravity(true);
		entity.setYRot(yaw);
		entity.setYBodyRot(yaw);
		entity.setYHeadRot(yaw);
		player.level().addFreshEntity(entity);
	}

	private static void wear(LivingEntity entity, FirearmArmor armor, boolean enchanted) {
		for (int i = 0; i < FirearmArmor.PIECES.size(); i++) {
			ItemStack stack = new ItemStack(Firearms.armor(armor).get(i));

			if (enchanted) {
				stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			}

			entity.setItemSlot(FirearmArmor.PIECES.get(i).getSlot(), stack);
		}
	}

	private static double bonus(ServerPlayer player, String name) {
		return BuiltInRegistries.ATTRIBUTE.get(ranged(name)).map(player::getAttribute)
				.map(attribute -> attribute.getModifiers().stream().filter(modifier -> modifier.id().getNamespace().equals("servidorsurvival"))
						.mapToDouble(modifier -> modifier.amount()).sum()).orElse(0.0);
	}

	private static Identifier ranged(String name) {
		return Identifier.fromNamespaceAndPath("ranged_weapon", name);
	}

	private static void check(FirearmArmor armor, String what, double expected, double actual) {
		if (Math.abs(expected - actual) > 0.001) {
			throw new AssertionError(armor + " " + what + ": esperado " + expected + ", veio " + actual);
		}
	}
}
