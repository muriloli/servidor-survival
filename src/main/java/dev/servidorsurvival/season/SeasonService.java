package dev.servidorsurvival.season;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.HeartService;
import dev.servidorsurvival.config.SeasonRules;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.network.ServerTasks;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Optional;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;

/** Semana da temporada: dimensões liberadas, força dos monstros e horário de guerra. */
public final class SeasonService {
	private static final int CHECK_INTERVAL_TICKS = 20 * 10;
	private static final Identifier DIFFICULTY_ID = ServidorSurvival.id("season_difficulty");

	private static Instant startedAt;
	private static int week = 1;
	private static boolean warOpen;

	private SeasonService() {
	}

	public static void register() {
		WardenDepths.register();
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			startedAt = ServidorSurvival.database().transaction(SeasonStore::startedAt).join().orElse(null);
			week = SeasonStore.week(startedAt, Instant.now());
			warOpen = isWarTime();
			ServidorSurvival.LOGGER.info("Temporada na semana {}{}", week, startedAt == null ? " (ainda não iniciada)" : "");
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_INTERVAL_TICKS == 0) {
				update(server);
			}
		});
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> Requests.send(listener.player, state()));
		ServerEntityEvents.ENTITY_LOAD.register(SeasonService::strengthen);
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(Commands.literal("temporada")
				.executes(command -> show(command.getSource()))
				.then(Commands.literal("iniciar")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.executes(command -> setWeek(command.getSource(), 1)))
				.then(Commands.literal("semana")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.argument("numero", IntegerArgumentType.integer(1, 520))
								.executes(command -> setWeek(command.getSource(), IntegerArgumentType.getInteger(command, "numero")))))));
	}

	public static int week() {
		return week;
	}

	/** Vazio enquanto a temporada não começou. Só na thread do servidor. */
	public static Optional<Instant> startedAt() {
		return Optional.ofNullable(startedAt);
	}

	public static boolean isWarOpen() {
		return warOpen;
	}

	/** Administradores passam, para poder preparar e consertar as dimensões. */
	public static boolean blocksEntry(ServerPlayer player, ServerLevel destination) {
		if (!isClosedFor(player, destination)) {
			return false;
		}

		player.setPortalCooldown();
		player.sendOverlayMessage(Component.translatable("servidorsurvival.dimension_locked", opensInWeek(destination)));
		return true;
	}

	/** Igual a {@link #blocksEntry}, sem avisar o jogador. */
	public static boolean isClosedFor(ServerPlayer player, ServerLevel destination) {
		return !destination.dimension().equals(player.level().dimension()) && opensInWeek(destination) > week
				&& !Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
	}

	private static int opensInWeek(ServerLevel level) {
		return ServidorSurvival.config().season().opensInWeek(level.dimension().identifier().toString());
	}

	private static void update(MinecraftServer server) {
		int newWeek = SeasonStore.week(startedAt, Instant.now());
		boolean weekChanged = newWeek != week;
		week = newWeek;
		boolean newWarOpen = isWarTime();
		boolean warChanged = newWarOpen != warOpen;
		warOpen = newWarOpen;

		if (weekChanged) {
			broadcast(server, Component.translatable("servidorsurvival.week_started", week));
			ServidorSurvival.config().season().rules(week).opens().forEach(dimension ->
					broadcast(server, Component.translatable("servidorsurvival.dimension_opened", dimensionName(dimension))));
		}

		if (warChanged) {
			HeartService.warChanged(server, warOpen);
			broadcast(server, Component.translatable(warOpen ? "servidorsurvival.war_opened" : "servidorsurvival.war_closed"));
		}

		if (weekChanged || warChanged) {
			server.getPlayerList().getPlayers().forEach(player -> Requests.send(player, state()));
		}
	}

	private static Component dimensionName(String dimension) {
		return Component.translatableWithFallback("servidorsurvival.dimension." + dimension.replace(':', '.'), dimension);
	}

	private static boolean isWarTime() {
		SeasonRules season = ServidorSurvival.config().season();
		return ServidorSurvival.config().clans().war().isOpen(ZonedDateTime.now(season.zone()), week);
	}

	private static ServerPayloads.Season state() {
		return new ServerPayloads.Season(week, startedAt != null, warOpen);
	}

	private static void broadcast(MinecraftServer server, Component message) {
		server.getPlayerList().broadcastSystemMessage(message, false);
	}

	private static int show(CommandSourceStack source) {
		SeasonRules.Week rules = ServidorSurvival.config().season().rules(week);
		source.sendSuccess(() -> Component.translatable(startedAt == null ? "servidorsurvival.season_not_started" : "servidorsurvival.season_status",
				week, rules.mobHealthPercent(), rules.mobDamagePercent()), false);
		return week;
	}

	private static int setWeek(CommandSourceStack source, int number) {
		Instant start = Instant.now().minus(Duration.ofDays(7L * (number - 1)));

		ServerTasks.transaction(connection -> {
			SeasonStore.start(connection, start);
			return null;
		}, (done, error) -> {
			if (error != null) {
				ServidorSurvival.LOGGER.error("Falha ao mudar a semana da temporada", error);
				source.sendFailure(Component.translatable("servidorsurvival.refusal.internal"));
				return;
			}

			startedAt = start;
			update(source.getServer());
			show(source);
		});
		return number;
	}

	/** O dragão fica de fora: os ataques do Ender Dragon Fight Remastered só começam abaixo da vida máxima que o próprio mod define. */
	private static void strengthen(Entity entity, ServerLevel level) {
		if (!(entity instanceof Enemy) || !(entity instanceof LivingEntity monster) || entity instanceof EnderDragon) {
			return;
		}

		SeasonRules.Week rules = ServidorSurvival.config().season().rules(week);
		add(monster, Attributes.ATTACK_DAMAGE, rules.mobDamagePercent());

		if (add(monster, Attributes.MAX_HEALTH, rules.mobHealthPercent())) {
			monster.setHealth(monster.getMaxHealth());
		}
	}

	/** Aplica uma vez só, para o monstro não ficar mais forte cada vez que o terreno recarrega. */
	private static boolean add(LivingEntity monster, Holder<Attribute> attribute, int percent) {
		AttributeInstance instance = monster.getAttribute(attribute);

		if (percent == 0 || instance == null || instance.hasModifier(DIFFICULTY_ID)) {
			return false;
		}

		instance.addPermanentModifier(new AttributeModifier(DIFFICULTY_ID, percent / 100.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		return true;
	}
}
