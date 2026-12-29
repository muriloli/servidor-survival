package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.network.DungeonPayloads;
import dev.servidorsurvival.network.Requests;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Dentro da masmorra nada se quebra nem se constrói. Clicar serve para usar os objetos e golpear o que quebra. */
public final class Guard {
	private static final Set<Item> WARPS = Set.of(Items.ENDER_PEARL, Items.CHORUS_FRUIT, Items.WIND_CHARGE);
	private static final int SWING_TICKS = 6;

	private Guard() {
	}

	static void register() {
		EntityElytraEvents.ALLOW.register(entity -> !DungeonDimension.is(entity.level()));
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> !DungeonDimension.is(level));
		AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> {
			if (!DungeonDimension.is(level)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				hit(server, pos);
				return InteractionResult.FAIL;
			}
			return InteractionResult.SUCCESS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!DungeonDimension.is(level) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				boolean used = hand == InteractionHand.MAIN_HAND && use(server, hit.getBlockPos());
				return used ? InteractionResult.SUCCESS : builds(player.getItemInHand(hand).getItem()) || level.getBlockState(hit.getBlockPos()).hasBlockEntity() ? InteractionResult.FAIL : InteractionResult.PASS;
			}
			return builds(player.getItemInHand(hand).getItem()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> DungeonDimension.is(level) && WARPS.contains(player.getItemInHand(hand).getItem()) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	private static boolean builds(Item item) {
		return item instanceof BlockItem || item instanceof BucketItem || item instanceof FlintAndSteelItem || item instanceof FireChargeItem;
	}

	private static boolean use(ServerPlayer player, BlockPos pos) {
		Run run = Runs.of(player);
		Hunter hunter = run == null ? null : run.hunter(player.getUUID());
		if (hunter == null || !hunter.up() || player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) > 6) {
			return false;
		}
		Fixture fixture = run.fittings.at(pos);
		if (fixture != null) {
			run.fittings.use(fixture, hunter);
			return true;
		}
		Door door = run.gates.at(pos);
		if (door != null) {
			run.gates.use(door, hunter);
			return true;
		}
		return false;
	}

	private static void hit(ServerPlayer player, BlockPos pos) {
		Run run = Runs.of(player);
		Hunter hunter = run == null ? null : run.hunter(player.getUUID());
		if (hunter == null || !hunter.up() || run.tick - hunter.struckAt < SWING_TICKS || player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) > 6) {
			return;
		}
		hunter.struckAt = run.tick;
		run.mechanic.onSwing(hunter, 0);
		Fixture fixture = run.fittings.at(pos);
		if (fixture != null) {
			run.fittings.hurt(fixture, player.getAttributeValue(Attributes.ATTACK_DAMAGE) * hunter.melee);
			return;
		}
		Door door = run.gates.at(pos);
		if (door != null) {
			run.gates.hit(door);
		}
	}

	/** Flecha ou outro tiro que bateu em um bloco. */
	public static void shot(ServerPlayer owner, BlockPos pos, double damage) {
		Run run = Runs.of(owner);
		Hunter hunter = run == null ? null : run.hunter(owner.getUUID());
		Fixture fixture = hunter == null ? null : run.fittings.at(pos);
		if (fixture != null) {
			run.fittings.hurt(fixture, damage * hunter.ranged);
		}
	}
}
