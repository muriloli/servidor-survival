package dev.servidorsurvival.season;

import dev.servidorsurvival.ServidorSurvival;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Entrada e saída das Profundezas do Warden. Um fragmento de eco usado na ardósia reforçada das cidades ancestrais leva
 * até lá; dentro, tocar na ardósia reforçada leva de volta ao ponto de renascimento, sem custo, para ninguém ficar preso.
 */
public final class WardenDepths {
	public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION, ServidorSurvival.id("warden_depths"));

	private static final int FLOOR_Y = 0;
	private static final int ROOM_RADIUS = 3;
	private static final int ROOM_HEIGHT = 4;

	private WardenDepths() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(player instanceof ServerPlayer serverPlayer) || hand != InteractionHand.MAIN_HAND || player.isSpectator()
					|| !level.getBlockState(hit.getBlockPos()).is(Blocks.REINFORCED_DEEPSLATE)) {
				return InteractionResult.PASS;
			}

			return use(serverPlayer, serverPlayer.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
	}

	private static boolean use(ServerPlayer player, ItemStack held) {
		if (player.level().dimension().equals(DIMENSION)) {
			player.teleport(player.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.PLAY_PORTAL_SOUND));
			return true;
		}

		ServerLevel depths = player.level().getServer().getLevel(DIMENSION);

		if (depths == null || !held.is(Items.ECHO_SHARD)) {
			return false;
		}

		if (!SeasonService.blocksEntry(player, depths)) {
			BlockPos floor = new BlockPos(player.getBlockX(), FLOOR_Y, player.getBlockZ());
			buildRoom(depths, floor);
			held.consume(1, player);
			player.teleport(new TeleportTransition(depths, Vec3.atBottomCenterOf(floor.offset(1, 1, 1)), Vec3.ZERO, player.getYRot(), 0,
					TeleportTransition.PLAY_PORTAL_SOUND));
		}

		return true;
	}

	/** Abre uma sala no lugar da chegada, com a ardósia reforçada da volta no centro. */
	private static void buildRoom(ServerLevel level, BlockPos floor) {
		if (level.getBlockState(floor).is(Blocks.REINFORCED_DEEPSLATE)) {
			return;
		}

		for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-ROOM_RADIUS, 0, -ROOM_RADIUS), floor.offset(ROOM_RADIUS, ROOM_HEIGHT, ROOM_RADIUS))) {
			level.setBlockAndUpdate(pos, (pos.getY() == FLOOR_Y ? Blocks.DEEPSLATE_TILES : Blocks.AIR).defaultBlockState());
		}

		level.setBlockAndUpdate(floor, Blocks.REINFORCED_DEEPSLATE.defaultBlockState());
		level.setBlockAndUpdate(floor.offset(-ROOM_RADIUS, 1, -ROOM_RADIUS), Blocks.SOUL_LANTERN.defaultBlockState());
	}
}
