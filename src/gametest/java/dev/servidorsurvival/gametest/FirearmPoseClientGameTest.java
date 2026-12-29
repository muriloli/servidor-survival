package dev.servidorsurvival.gametest;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.firearm.Bullet;
import dev.servidorsurvival.firearm.Firearm;
import dev.servidorsurvival.firearm.Firearms;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Fotografa manequins com cada arma, vistos de vários lados e mirando para cima e para baixo, e balas lentas saindo dos canos. */
public final class FirearmPoseClientGameTest implements FabricClientGameTest {
	private record View(float yaw, float pitch) {
	}

	private static final List<View> VIEWS = List.of(new View(180, 0), new View(20, 0), new View(90, 0), new View(270, 0), new View(90, -45), new View(90, 45));

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitFor(client -> ClientState.config() != null);
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("gamerule spawn_mobs false");
			context.runOnClient(client -> client.options.fov().set(50));

			for (Firearm firearm : Firearm.values()) {
				world.getServer().runOnServer(running -> {
					ServerPlayer player = ShootingRange.player(running);
					player.getInventory().clearContent();
					player.connection.teleport(0.5, player.getY(), 0.5, 0, -4);
					player.level().getEntitiesOfClass(Mannequin.class, player.getBoundingBox().inflate(20)).forEach(Entity::discard);

					for (int i = 0; i < VIEWS.size(); i++) {
						View view = VIEWS.get(i);
						Mannequin mannequin = EntityTypes.MANNEQUIN.create(player.level(), EntitySpawnReason.COMMAND);
						ItemStack stack = new ItemStack(ShootingRange.item(firearm));
						stack.set(Firearms.ROUNDS, 1);
						mannequin.setItemInHand(InteractionHand.MAIN_HAND, stack);
						mannequin.setPos(3.3 - i % 3 * 2.8, player.getY() + i / 3 * 2.3, 8.5);
						mannequin.setNoGravity(true);
						mannequin.setYRot(view.yaw());
						mannequin.setYBodyRot(view.yaw());
						mannequin.setYHeadRot(view.yaw());
						mannequin.setXRot(view.pitch());
						player.level().addFreshEntity(mannequin);
					}
				});
				context.waitTicks(15);
				context.takeScreenshot("pose-" + firearm.key());
				world.getServer().runOnServer(running -> ShootingRange.player(running).level()
						.getEntitiesOfClass(Mannequin.class, ShootingRange.player(running).getBoundingBox().inflate(20)).forEach(FirearmPoseClientGameTest::fireSlowly));

				for (int i = 1; i <= 3; i++) {
					context.waitTicks(2);
					context.takeScreenshot("bala-" + firearm.key() + "-" + i);
				}

				world.getServer().runOnServer(running -> ShootingRange.player(running).level()
						.getEntitiesOfClass(Mannequin.class, ShootingRange.player(running).getBoundingBox().inflate(20))
						.forEach(mannequin -> mannequin.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ShootingRange.item(firearm)))));
				context.waitTicks(25);
				context.takeScreenshot("vazia-" + firearm.key());
				firesFromTheEyes(context, world, firearm);
			}
		}
	}

	private static void firesFromTheEyes(ClientGameTestContext context, TestSingleplayerContext world, Firearm firearm) {
		ItemStack stack = new ItemStack(ShootingRange.item(firearm));
		stack.set(Firearms.ROUNDS, 1);
		new ShootingRange(context, world.getServer()).hold(stack);
		world.getServer().runOnServer(running -> ShootingRange.player(running).connection.teleport(0.5, ShootingRange.player(running).getY(), 0.5, 180, 0));
		context.waitTicks(15);
		world.getServer().runOnServer(running -> fireSlowly(ShootingRange.player(running)));

		for (int i = 1; i <= 3; i++) {
			context.waitTicks(i == 1 ? 2 : 3);
			context.takeScreenshot("olho-" + firearm.key() + "-" + i);
		}
	}

	private static void fireSlowly(LivingEntity shooter) {
		Bullet bullet = new Bullet(Firearms.bullet(), shooter.level());
		Vec3 look = shooter.getLookAngle();
		bullet.setOwner(shooter);
		bullet.setNoGravity(true);
		bullet.setPos(shooter.getX(), shooter.getEyeY() - 0.1, shooter.getZ());
		bullet.shoot(look.x, look.y, look.z, 0.5f, 0);
		shooter.level().addFreshEntity(bullet);
		Requests.send(ShootingRange.player(shooter.level().getServer()), new ServerPayloads.FirearmUse(shooter.getId(), ServerPayloads.FirearmAction.SHOT, 0));
	}
}
