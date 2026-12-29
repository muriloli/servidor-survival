package dev.servidorsurvival.dungeon.play;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.DungeonRules;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.DungeonType;
import dev.servidorsurvival.dungeon.gen.Generator;
import dev.servidorsurvival.dungeon.gen.Rarity;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.dungeon.world.Site;
import dev.servidorsurvival.market.Deliveries;
import dev.servidorsurvival.market.ItemStorage;
import dev.servidorsurvival.market.Mailbox;
import dev.servidorsurvival.market.StoredItem;
import dev.servidorsurvival.network.ServerTasks;
import dev.servidorsurvival.player.PlayerService;
import dev.servidorsurvival.economy.Wallet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Todas as partidas abertas: quem entra, quem sai e quem perdeu a conexão no meio. */
public final class Runs {
	/** De onde o jogador veio, para voltar ao mesmo lugar mesmo se o servidor cair. */
	private record Home(ResourceKey<Level> dimension, Vec3 at, float yaw) {
		static final Codec<Home> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Home::dimension),
				Vec3.CODEC.fieldOf("at").forGetter(Home::at),
				Codec.FLOAT.fieldOf("yaw").forGetter(Home::yaw)).apply(instance, Home::new));
	}

	private static final AttachmentType<Home> HOME = AttachmentRegistry.create(ServidorSurvival.id("dungeon_home"), builder -> builder.persistent(Home.CODEC).copyOnDeath());
	private static final int LEVELS_DEEPER = 5;

	private static final List<Run> RUNS = new ArrayList<>();
	/** Masmorras que terminaram de ser geradas fora da linha principal e esperam o grupo entrar. */
	private static final ConcurrentLinkedQueue<Runnable> READY = new ConcurrentLinkedQueue<>();
	private static @Nullable Catalog catalog;
	private static int building;

	private Runs() {
	}

	public static void register() {
		Blows.register();
		Guard.register();
		ServerTickEvents.START_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			RUNS.clear();
			READY.clear();
			building = 0;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> List.copyOf(RUNS).forEach(run -> run.everyone().forEach(hunter -> run.leave(hunter, false))));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Run run = of(handler.getPlayer());
			Hunter hunter = run == null ? null : run.hunter(handler.getPlayer().getUUID());
			if (hunter != null) {
				hunter.restoreAll();
				hunter.offlineSince = run.tick;
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> returned(handler.getPlayer()));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (DungeonDimension.is(level) && entity instanceof Mob mob) {
				Run run = at(mob.getX());
				if (run != null) {
					run.adopt(mob);
				} else {
					mob.discard();
				}
			}
		});
	}

	public static Catalog catalog() {
		if (catalog == null) {
			catalog = Catalog.load();
		}
		return catalog;
	}

	private static void tick() {
		for (Runnable task = READY.poll(); task != null; task = READY.poll()) {
			task.run();
		}
		int patience = ServidorSurvival.config().dungeons().emptyMinutes() * 60 * 20;
		for (Run run : List.copyOf(RUNS)) {
			run.tick();
			for (Hunter hunter : run.everyone()) {
				boolean gone = hunter.offlineSince >= 0 && run.tick - hunter.offlineSince > patience;
				boolean elsewhere = hunter.present() && !DungeonDimension.is(hunter.player().level());
				if (gone || elsewhere) {
					run.leave(hunter, false);
				}
			}
			if (run.everyone().isEmpty()) {
				close(run);
			}
		}
	}

	private static void close(Run run) {
		RUNS.remove(run);
		run.close();
	}

	private static @Nullable Run at(double x) {
		return RUNS.stream().filter(run -> x >= run.site.originX - 32 && x < run.site.originX + 992).findFirst().orElse(null);
	}

	/** A partida onde essa criatura está, ou nulo fora da dimensão das masmorras. */
	public static @Nullable Run of(@Nullable Entity body) {
		if (body == null || RUNS.isEmpty() || body.level().isClientSide()) {
			return null;
		}
		for (Run run : RUNS) {
			if (run.level == body.level() && (body instanceof ServerPlayer ? run.hunter(body.getUUID()) != null : at(body.getX()) == run)) {
				return run;
			}
		}
		return null;
	}

	public static boolean isOurs(@Nullable LivingEntity body) {
		Run run = of(body);
		return run != null && run.foe(body) != null;
	}

	/** Um inimigo nosso não some da própria sala. */
	public static boolean blocksWarp(LivingEntity body, double x, double z) {
		Run run = of(body);
		Foe foe = run == null ? null : run.foe(body);
		return foe != null && !foe.home.holds(x, z);
	}

	public static void drink(ServerPlayer player) {
		Run run = of(player);
		Hunter hunter = run == null ? null : run.hunter(player.getUUID());
		if (hunter != null) {
			run.drink(hunter);
		}
	}

	/** Resposta a uma pergunta feita dentro da masmorra. */
	public static void answer(ServerPlayer player, int question, int option) {
		Run run = of(player);
		Hunter hunter = run == null ? null : run.hunter(player.getUUID());
		if (hunter != null) {
			Board.answer(hunter, question, option);
		}
	}

	public static List<Run> all() {
		return List.copyOf(RUNS);
	}

	/** Há lugar para mais uma partida desse tipo? */
	public static boolean hasRoom(DungeonType type) {
		DungeonRules rules = ServidorSurvival.config().dungeons();
		return RUNS.size() + building < rules.maxRuns() && (!type.vast() || RUNS.stream().filter(run -> run.dungeon.type().vast()).count() < rules.maxVast());
	}

	/** Gera a planta fora da linha principal e chama de volta quando ela estiver pronta. */
	private static void build(DungeonType type, Rarity rarity, int level, String seed, Consumer<Site> onReady, Runnable onFail) {
		building++;
		Catalog known = catalog();
		CompletableFuture.supplyAsync(() -> Site.prepare(Generator.generate(known, type, rarity, level, seed)), Util.backgroundExecutor()).whenComplete((site, error) -> READY.add(() -> {
			building--;
			if (error == null) {
				onReady.accept(site);
			} else {
				ServidorSurvival.LOGGER.error("Falha ao gerar a masmorra {} com a semente {}", type.id, seed, error);
				onFail.run();
			}
		}));
	}

	/** {@code onDone} recebe a partida, ou nulo se não deu para abrir. */
	public static void start(ServerPlayer leader, DungeonType type, Rarity rarity, int level, String seed, Consumer<@Nullable Run> onDone) {
		MinecraftServer server = leader.level().getServer();
		build(type, rarity, level, seed, site -> {
			ServerPlayer player = server.getPlayerList().getPlayer(leader.getUUID());
			ServerLevel dimension = DungeonDimension.level(server);
			if (player == null || !player.isAlive() || dimension == null || of(player) != null) {
				site.release();
				onDone.accept(null);
				return;
			}
			remember(player);
			Run run = new Run(site, dimension, catalog(), List.of(new Hunter(player)), 1);
			RUNS.add(run);
			onDone.accept(run);
		}, () -> onDone.accept(null));
	}

	/** Entra em uma partida já aberta. */
	public static boolean join(Run run, ServerPlayer player) {
		if (!RUNS.contains(run) || run.won || of(player) != null) {
			return false;
		}
		remember(player);
		run.add(new Hunter(player));
		return true;
	}

	public static boolean isOpen(Run run) {
		return RUNS.contains(run) && !run.won;
	}

	private static void remember(ServerPlayer player) {
		player.setAttached(HOME, new Home(player.level().dimension(), player.position(), player.getYRot()));
	}

	/** Mais um andar: masmorra nova, mais forte, com tudo o que cada um já juntou em jogo. */
	static void deeper(Run run) {
		if (run.descending) {
			return;
		}
		run.descending = true;
		run.message(Say.of("deeper.going"), Component.empty());
		int level = run.dungeon.level() + LEVELS_DEEPER;
		String seed = run.dungeon.seed() + "/" + (run.floor + 1);
		build(run.dungeon.type(), run.dungeon.rarity(), level, seed, site -> {
			List<Hunter> group = run.members();
			if (group.isEmpty() || !RUNS.contains(run)) {
				site.release();
				return;
			}
			group.forEach(hunter -> {
				run.release(hunter);
				hunter.nextFloor();
			});
			Run next = new Run(site, run.level, run.catalog, group, run.floor + 1);
			next.bonus = run.bonus;
			RUNS.add(next);
		}, () -> run.descending = false);
	}

	/** Volta para casa e recebe o que juntou. */
	static void sendHome(Run run, Hunter hunter, boolean finished) {
		run.board.leave(hunter, finished);
		if (hunter.present()) {
			hunter.restoreAll();
			returnHome(hunter.player());
		}
		pay(run, hunter);
	}

	private static void returnHome(ServerPlayer player) {
		if (!DungeonDimension.is(player.level())) {
			player.removeAttached(HOME);
			return;
		}
		Home home = player.removeAttached(HOME);
		ServerLevel level = home == null ? null : player.level().getServer().getLevel(home.dimension());
		player.resetFallDistance();
		if (level == null) {
			player.teleport(player.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.PLAY_PORTAL_SOUND));
		} else {
			player.teleport(new TeleportTransition(level, home.at(), Vec3.ZERO, home.yaw(), 0, TeleportTransition.PLAY_PORTAL_SOUND));
		}
	}

	/** Quem está fora recebe os itens nas entregas do mercado. */
	private static void pay(Run run, Hunter hunter) {
		long money = Math.round(hunter.coins * ServidorSurvival.config().dungeons().moneyPerCoin());
		UUID owner = hunter.id;
		boolean here = hunter.present();
		List<StoredItem> stored = new ArrayList<>();
		for (ItemStack stack : hunter.loot) {
			if (here) {
				Deliveries.giveBack(hunter.player(), stack.copy());
			} else {
				stored.add(ItemStorage.store(stack, run.level.registryAccess()));
			}
		}
		if (here) {
			Deliveries.save(hunter.player());
		}
		if (money <= 0 && stored.isEmpty()) {
			return;
		}
		ServerTasks.transaction(connection -> {
			for (StoredItem item : stored) {
				Mailbox.add(connection, owner, item, "dungeon", Instant.now());
			}
			if (money > 0) {
				Wallet.credit(connection, owner, money, "dungeon", Instant.now());
			}
			return null;
		}, (done, error) -> {
			if (error != null) {
				ServidorSurvival.LOGGER.error("Prêmio da masmorra não foi entregue a {}: {} moedas e {} itens", owner, money, stored.size(), error);
			} else if (hunter.present()) {
				PlayerService.sync(hunter.player());
			}
		});
	}

	/** Quem caiu da conexão volta à partida; se ela já acabou, volta para casa. */
	private static void returned(ServerPlayer player) {
		Run run = RUNS.stream().filter(open -> open.hunter(player.getUUID()) != null).findFirst().orElse(null);
		if (run != null && DungeonDimension.is(player.level())) {
			run.rejoin(player);
		} else if (DungeonDimension.is(player.level())) {
			returnHome(player);
		}
	}
}
