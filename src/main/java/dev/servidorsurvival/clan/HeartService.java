package dev.servidorsurvival.clan;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.season.SeasonService;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

/** O bloco do coração no mundo. A vida fica no banco; na guerra, cada quebra completa tira um pouco dela. */
public final class HeartService {
	public static final Block BLOCK = register(ResourceKey.create(Registries.BLOCK, ServidorSurvival.id("clan_heart")));

	private static final Map<GlobalPos, Long> HEARTS = new HashMap<>();

	private HeartService() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			HEARTS.clear();
			HEARTS.putAll(ServidorSurvival.database().transaction(HeartService::load).join());
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			Long clanId = state.is(BLOCK) && level instanceof ServerLevel ? HEARTS.get(GlobalPos.of(level.dimension(), pos)) : null;

			if (clanId == null) {
				return true;
			}

			attack((ServerPlayer) player, clanId, pos);
			return false;
		});
	}

	public static void place(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos pos = player.blockPosition();

		if (!level.getBlockState(pos).canBeReplaced() || level.getBlockState(pos.below()).isAir()) {
			Requests.refuse(player, new Refusal("heart_bad_place"));
			return;
		}

		Requests.execute(player, connection -> ClanStore.placeHeart(connection, ServidorSurvival.config().clans(), player.getUUID(),
				level.dimension().identifier().toString(), pos.getX(), pos.getY(), pos.getZ()), clan -> {
			HEARTS.put(GlobalPos.of(level.dimension(), pos), clan.id());
			level.setBlockAndUpdate(pos, BLOCK.defaultBlockState());
			player.teleportTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
			ClanDirectory.reload();
			Requests.succeed(player, "heart_placed");
			ClanService.refresh(player.level().getServer(), clan);
		});
	}

	public static void remove(ServerPlayer player) {
		if (SeasonService.isWarOpen()) {
			Requests.refuse(player, new Refusal("heart_during_war"));
			return;
		}

		Requests.execute(player, connection -> ClanStore.removeHeart(connection, player.getUUID()), clan -> {
			clearBlock(player.level().getServer(), clan);
			ClanDirectory.reload();
			Requests.succeed(player, "heart_removed");
			ClanService.refresh(player.level().getServer(), clan);
		});
	}

	/** {@code clan} é o retrato de antes de o coração sair do banco. */
	public static void clearBlock(MinecraftServer server, Clan clan) {
		if (clan.heart() == null) {
			return;
		}

		ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(clan.heart().dimension()));
		BlockPos pos = new BlockPos(clan.heart().x(), clan.heart().y(), clan.heart().z());
		HEARTS.remove(GlobalPos.of(dimension, pos));
		ServerLevel level = server.getLevel(dimension);

		if (level != null && level.getBlockState(pos).is(BLOCK)) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
	}

	public static void warChanged(MinecraftServer server, boolean open) {
		if (!open) {
			return;
		}

		HEARTS.keySet().forEach(position -> restoreBlock(server, position));
		ServidorSurvival.database().transaction(connection -> {
			ClanStore.healHearts(connection, ServidorSurvival.config().clans());
			return null;
		}).exceptionally(error -> {
			ServidorSurvival.LOGGER.error("Falha ao recuperar os corações", error);
			return null;
		});
	}

	/** Um coração sem bloco não poderia ser atacado, então ele volta ao lugar antes de cada guerra. */
	private static void restoreBlock(MinecraftServer server, GlobalPos position) {
		ServerLevel level = server.getLevel(position.dimension());

		if (level != null && !level.getBlockState(position.pos()).is(BLOCK)) {
			level.setBlockAndUpdate(position.pos(), BLOCK.defaultBlockState());
		}
	}

	private static void attack(ServerPlayer player, long clanId, BlockPos pos) {
		if (!SeasonService.isWarOpen()) {
			Requests.refuse(player, new Refusal("heart_no_war"));
			return;
		}

		ServerLevel level = player.level();

		Requests.execute(player, connection -> ClanStore.hitHeart(connection, ServidorSurvival.config().clans(), player.getUUID(), clanId, Instant.now()), hit -> {
			MinecraftServer server = level.getServer();
			level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 12, 0.4, 0.4, 0.4, 0.1);
			level.playSound(null, pos, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 2, 1);

			if (!hit.destroyed()) {
				player.sendOverlayMessage(Component.translatable("servidorsurvival.heart_health", hit.remainingHealth()));
				ClanService.tell(server, hit.clan(), Component.translatable("servidorsurvival.heart_under_attack", hit.remainingHealth()));
				return;
			}

			clearBlock(server, hit.clan());
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0, 0, 0, 0);
			level.playSound(null, pos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4, 1);
			server.getPlayerList().broadcastSystemMessage(Component.translatable("servidorsurvival.heart_destroyed",
					hit.clan().name(), player.getDisplayName(), hit.loot()), false);
			ClanDirectory.reload();
			ClanService.refresh(server, hit.clan());
			ClanService.send(player);
		});
	}

	private static Map<GlobalPos, Long> load(Connection connection) throws SQLException {
		Map<GlobalPos, Long> hearts = new HashMap<>();

		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("SELECT id, heart_dimension, heart_x, heart_y, heart_z FROM clans WHERE heart_dimension IS NOT NULL")) {
			while (result.next()) {
				ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(result.getString(2)));
				hearts.put(GlobalPos.of(dimension, new BlockPos(result.getInt(3), result.getInt(4), result.getInt(5))), result.getLong(1));
			}
		}

		return hearts;
	}

	private static Block register(ResourceKey<Block> key) {
		return Registry.register(BuiltInRegistries.BLOCK, key, new Block(BlockBehaviour.Properties.of()
				.setId(key)
				.strength(2, 3_600_000)
				.lightLevel(state -> 10)
				.sound(SoundType.AMETHYST)
				.pushReaction(PushReaction.BLOCK)
				.noLootTable()));
	}
}
