package dev.servidorsurvival.quest;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.QuestDefinition;
import dev.servidorsurvival.market.Deliveries;
import dev.servidorsurvival.market.MarketService;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.player.PlayerService;
import dev.servidorsurvival.progress.XpGain;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Conta mortes e blocos na memória e grava em lotes. Uma queda do servidor perde no máximo
 * alguns segundos de progresso, nunca uma recompensa já entregue.
 */
public final class QuestTracker {
	private static final int FLUSH_INTERVAL_TICKS = 40;
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	private static final class Session {
		private LocalDate day;
		private List<Tracked> quests = List.of();
	}

	private static final class Tracked {
		private QuestState state;
		private int pending;

		private Tracked(QuestState state) {
			this.state = state;
		}
	}

	private record Step(Tracked tracked, int amount) {
	}

	private QuestTracker() {
	}

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> {
			SESSIONS.put(listener.player.getUUID(), new Session());
			refresh(listener.player);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> {
			flush(listener.player);
			SESSIONS.remove(listener.player.getUUID());
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % FLUSH_INTERVAL_TICKS == 0) {
				server.getPlayerList().getPlayers().forEach(QuestTracker::tick);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player) {
				count(player, QuestDefinition.Objective.KILL, target -> matchesEntity(target, entity));
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer) {
				count(serverPlayer, QuestDefinition.Objective.MINE, target -> matchesBlock(target, state));
			}
		});
		Requests.on(ClientPayloads.DeliverQuest.TYPE, QuestTracker::deliver);
	}

	/** Uma masmorra vencida conta para o tipo dela, para a raridade ou para qualquer uma. */
	public static void dungeon(ServerPlayer player, String type, String rarity) {
		count(player, QuestDefinition.Objective.DUNGEON, target -> target.equals(QuestDefinition.ANY_DUNGEON) || target.equals(type) || target.equals("#" + rarity));
	}

	/** Relê as quests do banco, por exemplo ao subir de nível, trocar de clã ou virar o dia. */
	public static void refresh(ServerPlayer player) {
		GameConfig config = ServidorSurvival.config();
		Instant now = Instant.now();

		Requests.execute(player, connection -> QuestStore.available(connection, config, player.getUUID(), now, config.season().zone()), states -> {
			Session session = SESSIONS.get(player.getUUID());

			if (session == null) {
				return;
			}

			Map<QuestOffer, Integer> pending = new HashMap<>();
			session.quests.forEach(tracked -> pending.put(tracked.state.offer(), tracked.pending));
			session.day = now.atZone(config.season().zone()).toLocalDate();
			session.quests = states.stream().map(Tracked::new).toList();
			session.quests.forEach(tracked -> tracked.pending = pending.getOrDefault(tracked.state.offer(), 0));
			send(player);
		});
	}

	public static void send(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());

		if (session != null) {
			Requests.send(player, new ServerPayloads.Quests(session.quests.stream()
					.map(tracked -> new ServerPayloads.QuestEntry(tracked.state.offer().quest().id(), tracked.state.offer().period(),
							Math.min(tracked.state.offer().quest().count(), tracked.state.progress() + tracked.pending), tracked.state.completed()))
					.toList()));
		}
	}

	private static void tick(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());

		if (session == null || session.day == null) {
			return;
		}

		flush(player);

		if (!session.day.equals(LocalDate.now(ServidorSurvival.config().season().zone()))) {
			refresh(player);
		}
	}

	private static void count(ServerPlayer player, QuestDefinition.Objective objective, Predicate<String> matches) {
		Session session = SESSIONS.get(player.getUUID());

		if (session == null || player.isCreative()) {
			return;
		}

		boolean finished = false;

		for (Tracked tracked : session.quests) {
			QuestDefinition quest = tracked.state.offer().quest();

			if (!tracked.state.completed() && quest.objective() == objective && matches.test(quest.target())) {
				tracked.pending++;
				finished |= tracked.pending >= tracked.state.remaining();
			}
		}

		if (finished) {
			flush(player);
		}
	}

	private static void flush(ServerPlayer player) {
		Session session = SESSIONS.get(player.getUUID());

		if (session == null) {
			return;
		}

		List<Step> steps = session.quests.stream()
				.filter(tracked -> tracked.pending > 0)
				.map(tracked -> new Step(tracked, tracked.pending))
				.toList();

		if (steps.isEmpty()) {
			return;
		}

		steps.forEach(step -> step.tracked.pending = 0);
		advance(player, steps, () -> steps.forEach(step -> step.tracked.pending += step.amount));
	}

	private static void advance(ServerPlayer player, List<Step> steps, Runnable onFailure) {
		GameConfig config = ServidorSurvival.config();
		MinecraftServer server = player.level().getServer();
		UUID uuid = player.getUUID();
		List<QuestOffer> offers = steps.stream().map(step -> step.tracked.state.offer()).toList();

		Requests.execute(player, connection -> {
			List<QuestStore.Advance> advances = new ArrayList<>();

			for (int i = 0; i < steps.size(); i++) {
				advances.add(QuestStore.advance(connection, config, offers.get(i), uuid, steps.get(i).amount(), Instant.now()));
			}

			return advances;
		}, advances -> {
			List<XpGain> gains = new ArrayList<>();

			for (int i = 0; i < steps.size(); i++) {
				QuestStore.Advance advance = advances.get(i);
				steps.get(i).tracked().state = advance.state();

				if (!advance.gains().isEmpty()) {
					gains.addAll(advance.gains());
					celebrate(server, advance);
				}
			}

			if (!gains.isEmpty()) {
				PlayerService.announce(server, gains);
				gains.stream().map(XpGain::player).distinct().map(server.getPlayerList()::getPlayer)
						.filter(online -> online != null).forEach(QuestTracker::refresh);
			}
		}, onFailure);
	}

	private static void celebrate(MinecraftServer server, QuestStore.Advance advance) {
		QuestDefinition quest = advance.state().offer().quest();
		boolean shared = quest.kind() == QuestDefinition.Kind.CLAN;

		for (XpGain gain : shared ? advance.gains() : advance.gains().subList(0, 1)) {
			ServerPlayer player = server.getPlayerList().getPlayer(gain.player());

			if (player != null) {
				player.sendSystemMessage(Component.translatable("servidorsurvival.quest_completed", quest.name(), quest.xp(), quest.money()));
			}
		}
	}

	private static void deliver(ServerPlayer player, ClientPayloads.DeliverQuest request) {
		Session session = SESSIONS.get(player.getUUID());
		Tracked tracked = session == null ? null : session.quests.stream()
				.filter(candidate -> candidate.state.offer().quest().id().equals(request.questId()) && candidate.state.offer().period().equals(request.period()))
				.findFirst().orElse(null);

		if (tracked == null || tracked.state.completed() || tracked.state.offer().quest().objective() != QuestDefinition.Objective.DELIVER) {
			Requests.refuse(player, new Refusal("quest_unavailable"));
			return;
		}

		ItemStack wanted = BuiltInRegistries.ITEM.getOptional(Identifier.parse(tracked.state.offer().quest().target())).map(ItemStack::new).orElse(ItemStack.EMPTY);
		int amount = wanted.isEmpty() ? 0 : Math.min(tracked.state.remaining(), MarketService.countPlain(player.getInventory(), wanted));

		if (amount == 0) {
			Requests.refuse(player, new Refusal("nothing_to_deliver", wanted.getHoverName()));
			return;
		}

		MarketService.removePlain(player.getInventory(), wanted, amount);
		tracked.state = new QuestState(tracked.state.offer(), tracked.state.progress() + amount, tracked.state.completed());

		advance(player, List.of(new Step(tracked, amount)), () -> {
			refresh(player);
			Deliveries.split(wanted, amount).forEach(stack -> Deliveries.giveBack(player, stack));
		});
		Deliveries.save(player);
		Requests.succeed(player, "delivered", amount, wanted.getHoverName());
		send(player);
	}

	private static boolean matchesEntity(String target, LivingEntity entity) {
		return target.equals(QuestDefinition.ANY_MONSTER)
				? entity instanceof Enemy
				: BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(target);
	}

	private static boolean matchesBlock(String target, BlockState state) {
		return target.startsWith("#")
				? state.is(TagKey.create(Registries.BLOCK, Identifier.parse(target.substring(1))))
				: BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(target);
	}
}
