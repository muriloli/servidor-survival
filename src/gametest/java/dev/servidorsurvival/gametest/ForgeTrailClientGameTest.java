package dev.servidorsurvival.gametest;

import static dev.servidorsurvival.gametest.ForgeClientGameTest.check;
import static dev.servidorsurvival.gametest.ForgeClientGameTest.forged;
import static dev.servidorsurvival.gametest.ForgeClientGameTest.player;
import static dev.servidorsurvival.gametest.ForgeClientGameTest.spawn;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.forge.ForgeTier;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A aura vista de fora: o rastro da corrida, em outro jogador e no próprio, e o giro parado. */
public final class ForgeTrailClientGameTest implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			server = world.getServer();
			context.waitFor(client -> ClientState.config() != null);
			server.runCommand("time set 6000");
			server.runCommand("gamerule spawn_mobs false");
			trailFollowsTheRunner();
		}
	}

	/** Um manequim corre de lado para a câmera, como outro jogador, e depois o próprio jogador corre. */
	private void trailFollowsTheRunner() {
		for (ForgeTier tier : List.of(ForgeTier.RARE, ForgeTier.EPIC, ForgeTier.LEGENDARY, ForgeTier.MYTHIC)) {
			runBy("corrida-" + tier.key(), tier.ordinal() + 1, 2);
		}

		for (int motion : new int[] {0, 1, 3, 4, 5}) {
			runBy("corrida-mythic-" + motion, 6, motion);
		}

		hold(new ItemStack(Items.DIAMOND_SWORD), 6, 2);

		for (CameraType camera : List.of(CameraType.THIRD_PERSON_BACK, CameraType.THIRD_PERSON_FRONT, CameraType.FIRST_PERSON)) {
			context.runOnClient(client -> client.options.setCameraType(camera));
			context.getInput().holdKey(options -> options.keyUp);
			context.getInput().holdKey(options -> options.keySprint);
			context.waitTicks(30);
			check(context.computeOnClient(client -> client.player.isSprinting()), "O jogador deveria estar correndo");
			context.takeScreenshot("corrida-propria-" + camera.name().toLowerCase(Locale.ROOT));
			context.getInput().releaseKey(options -> options.keySprint);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(10);
		}

		context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		context.runOnClient(client -> client.player.setXRot(35));

		for (int motion = 0; motion < 5; motion++) {
			hold(new ItemStack(Items.BOW), 5, motion);
			context.waitTicks(20);
			context.takeScreenshot("parado-arco-" + motion);

			for (int i = 0; i < 8; i++) {
				context.runOnClient(client -> client.player.setYRot(client.player.getYRot() + 14));
				context.waitTick();
			}

			context.takeScreenshot("giro-arco-" + motion);
		}

		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
	}

	private void runBy(String name, int level, int motion) {
		context.runOnClient(client -> client.player.setYRot(0));
		context.runOnClient(client -> client.player.setXRot(5));
		UUID runner = server.computeOnServer(running -> {
			ServerPlayer player = player(running);
			LivingEntity mannequin = spawn(player, EntityTypes.MANNEQUIN, 0);
			mannequin.setItemInHand(InteractionHand.MAIN_HAND, forged(new ItemStack(Items.DIAMOND_SWORD), level, motion));
			mannequin.snapTo(player.getX() + 9, player.getY(), player.getZ() + 5, 90, 0);
			mannequin.setYHeadRot(90);
			mannequin.setYBodyRot(90);
			mannequin.setSprinting(true);
			return mannequin.getUUID();
		});
		context.waitTicks(5);

		for (int i = 0; i < 42; i++) {
			server.runOnServer(running -> {
				Entity mannequin = player(running).level().getEntity(runner);
				mannequin.setPos(mannequin.position().add(-0.28, 0, 0));
			});
			context.waitTick();
		}

		context.takeScreenshot(name);
		server.runOnServer(running -> player(running).level().getEntity(runner).discard());
	}

	private void hold(ItemStack stack, int level, int motion) {
		server.runOnServer(running -> player(running).setItemInHand(InteractionHand.MAIN_HAND, forged(stack, level, motion)));
	}
}
