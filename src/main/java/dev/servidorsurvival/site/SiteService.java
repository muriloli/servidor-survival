package dev.servidorsurvival.site;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.clan.ClanDirectory;
import dev.servidorsurvival.compat.ClaimsCompat;
import dev.servidorsurvival.compat.LoginCompat;
import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.MapRules;
import dev.servidorsurvival.player.PlayerRepository;
import dev.servidorsurvival.season.SeasonService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/** Site do servidor: painel do jogador e mapa. A entrada é com a senha do jogo ou com o link do {@code /mapa}. */
public final class SiteService {
	private static @Nullable Running running;

	private record Running(MapRules rules, SiteSessions sessions, SiteServer server, GameAssets assets) {
	}

	private SiteService() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			if (server.isDedicatedServer()) {
				start(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (running != null) {
				running.server().stop();
				close(running.assets());
				running = null;
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) ->
				dispatcher.register(Commands.literal("mapa").executes(SiteService::sendLink)));
	}

	private static void start(MinecraftServer server) {
		Path config = FabricLoader.getInstance().getConfigDir().resolve(ServidorSurvival.MOD_ID);
		MapRules rules;

		try {
			rules = ConfigFiles.loadMap(config);
		} catch (IOException e) {
			throw new UncheckedIOException(e.getMessage(), e);
		}

		if (!rules.enabled()) {
			return;
		}

		Path files = FabricLoader.getInstance().getGameDir().resolve(rules.files());
		SiteSessions sessions = new SiteSessions(Duration.ofMinutes(rules.linkMinutes()), Duration.ofHours(rules.sessionHours()));

		try {
			GameAssets assets = GameAssets.of(files);
			SiteServer web = new SiteServer(rules, files, sessions, new LiveView(server, rules, files, SiteTexts.load(config)), assets, LoginCompat.isAvailable());
			web.start();
			running = new Running(rules, sessions, web, assets);
			ServidorSurvival.LOGGER.info("Site em {}", rules.publicUrl());
		} catch (IOException e) {
			ServidorSurvival.LOGGER.error("Não foi possível abrir o site em {}:{}. O servidor web do BlueMap precisa ficar desligado", rules.address(), rules.port(), e);
		}
	}

	private static void close(GameAssets assets) {
		try {
			assets.close();
		} catch (IOException e) {
			ServidorSurvival.LOGGER.warn("Falha ao fechar os arquivos do jogo", e);
		}
	}

	private static int sendLink(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();

		if (running == null) {
			command.getSource().sendFailure(new Refusal("map_off").toComponent());
			return 0;
		}

		URI link = URI.create(running.rules().publicUrl() + "/entrar?codigo=" + running.sessions().createLink(player.getUUID(), Instant.now()));
		player.sendSystemMessage(Component.translatable("servidorsurvival.map_link", Component.translatable("servidorsurvival.map_open")
				.withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true).withClickEvent(new ClickEvent.OpenUrl(link))),
				running.rules().linkMinutes()));
		return 1;
	}

	/** Lê o jogo na thread do servidor. As respostas ficam guardadas por instantes, porque abrir o mapa pede dezenas de peças. */
	private static final class LiveView implements SiteView {
		private static final Duration ANSWER_AGE = Duration.ofSeconds(3);
		private static final long TIMEOUT_SECONDS = 5;

		private final MinecraftServer server;
		private final int surroundingChunks;
		private final PanelReader reader;
		private final TimedCache<UUID, Land> lands = new TimedCache<>(ANSWER_AGE);
		private final TimedCache<UUID, Panel> panels = new TimedCache<>(ANSWER_AGE);
		private final TimedCache<UUID, Shop> shops = new TimedCache<>(ANSWER_AGE);

		private record Land(Territory territory, Territory visible) {
		}

		private LiveView(MinecraftServer server, MapRules rules, Path files, SiteTexts texts) {
			this.server = server;
			this.surroundingChunks = rules.surroundingChunks();
			this.reader = new PanelReader(texts, server.registryAccess(), new MapPages(rules, files, this)::address);
		}

		@Override
		public Optional<UUID> login(String name, String password) throws IOException {
			Optional<LoginCompat.Account> account = onServer(() -> LoginCompat.find(name)).filter(found -> found.password().test(password));
			return account.isEmpty() ? Optional.empty()
					: finished(ServidorSurvival.database().transaction(connection -> PlayerRepository.findByExactName(connection, account.get().name())));
		}

		@Override
		public Panel panel(UUID player) throws IOException {
			return panels.get(player, () -> {
				GameConfig config = ServidorSurvival.config();
				Instant now = Instant.now();
				Territory shared = territory(player);
				PanelReader.Game game = onServer(() -> new PanelReader.Game(
						server.getPlayerList().getPlayers().stream().map(online -> online.getGameProfile().name()).sorted(String.CASE_INSENSITIVE_ORDER).toList(),
						ClaimsCompat.territoryOf(server, player), shared, ClaimsCompat.claimLimit(server, player),
						SeasonService.startedAt(), SeasonService.isWarOpen(),
						server.levelKeys().stream().map(level -> level.identifier().toString()).collect(Collectors.toSet())));
				return reader.build(config, game, finished(ServidorSurvival.database().transaction(connection -> PanelReader.read(connection, config, player, now))), now);
			});
		}

		@Override
		public Shop shop(UUID player) throws IOException {
			return shops.get(player, () -> reader.shop(finished(ServidorSurvival.database().transaction(connection -> PanelReader.readShop(connection, player, Instant.now())))));
		}

		@Override
		public Territory territory(UUID player) throws IOException {
			return land(player).territory();
		}

		@Override
		public Territory visible(UUID player) throws IOException {
			return land(player).visible();
		}

		@Override
		public List<PlayerOnMap> players(UUID viewer, String dimension) throws IOException {
			Set<ChunkPos> visible = visible(viewer).in(dimension);
			return onServer(() -> group(viewer).map(server.getPlayerList()::getPlayer)
					.filter(player -> player != null && !player.isSpectator())
					.filter(player -> player.level().dimension().identifier().toString().equals(dimension))
					.filter(player -> visible.contains(player.chunkPosition()))
					.map(player -> new PlayerOnMap(player.getUUID(), player.getGameProfile().name(), false,
							new PlayerOnMap.Position(player.getX(), player.getY(), player.getZ()),
							new PlayerOnMap.Rotation(player.getXRot(), player.getYRot(), 0)))
					.toList());
		}

		private Land land(UUID player) throws IOException {
			return lands.get(player, () -> onServer(() -> readLand(player)));
		}

		private Land readLand(UUID player) {
			Set<UUID> group = group(player).collect(Collectors.toSet());
			Territory territory = group.stream().map(member -> ClaimsCompat.territoryOf(server, member)).reduce(Territory.EMPTY, Territory::plus);
			return new Land(territory, territory.withSurroundings(surroundingChunks, (dimension, chunk) -> ClaimsCompat.belongsToOthers(server, dimension, chunk, group)));
		}

		private static Stream<UUID> group(UUID player) {
			return ClanDirectory.of(player).map(clan -> clan.members().stream().map(Clan.Member::uuid)).orElseGet(() -> Stream.of(player));
		}

		private <T> T onServer(Supplier<T> task) throws IOException {
			return finished(server.submit(task));
		}

		private static <T> T finished(CompletableFuture<T> answer) throws IOException {
			try {
				return answer.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IOException("O servidor está desligando", e);
			} catch (ExecutionException | TimeoutException e) {
				throw new IOException("O servidor do jogo não respondeu ao site", e);
			}
		}
	}
}
