package dev.servidorsurvival.clan;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.database.SqlWork;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.player.PlayerRepository;
import dev.servidorsurvival.player.PlayerService;
import dev.servidorsurvival.progress.ProgressStore;
import dev.servidorsurvival.quest.QuestTracker;
import dev.servidorsurvival.season.SeasonService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Comandos {@code /cla}. A tela de clã usa os mesmos comandos. */
public final class ClanService {
	private record View(Optional<Clan> clan, List<String> invites) {
	}

	private ClanService() {
	}

	public static void register() {
		ClanDirectory.register();
		ClanTeleport.register();
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(Commands.literal("cla")
				.then(Commands.literal("criar").then(Commands.argument("sigla", StringArgumentType.word())
						.then(Commands.argument("nome", StringArgumentType.greedyString()).executes(ClanService::create))))
				.then(Commands.literal("convidar").then(playerName().executes(ClanService::invite)))
				.then(Commands.literal("aceitar").then(Commands.argument("sigla", StringArgumentType.word()).executes(ClanService::accept)))
				.then(Commands.literal("tp").then(playerName().executes(command -> withPlayer(command, player ->
						ClanTeleport.start(player, StringArgumentType.getString(command, "jogador"))))))
				.then(Commands.literal("sair").executes(ClanService::leave))
				.then(Commands.literal("expulsar").then(playerName().executes(ClanService::kick)))
				.then(Commands.literal("oficial").then(playerName().executes(ClanService::toggleOfficer)))
				.then(Commands.literal("lider").then(playerName().executes(ClanService::transfer)))
				.then(money("depositar", true))
				.then(money("sacar", false))
				.then(Commands.literal("desfazer").then(Commands.literal("confirmar").executes(ClanService::disband)))
				.then(Commands.literal("coracao")
						.then(Commands.literal("colocar").executes(command -> withPlayer(command, HeartService::place)))
						.then(Commands.literal("remover").executes(command -> withPlayer(command, HeartService::remove)))
						.then(Commands.literal("evoluir").executes(ClanService::upgradeHeart)))));
	}

	public static void send(ServerPlayer player) {
		UUID uuid = player.getUUID();

		Requests.execute(player, connection -> new View(ClanStore.of(connection, uuid), ClanStore.invites(connection, uuid)), view ->
				Requests.send(player, new ServerPayloads.ClanInfo(view.clan().map(clan -> toView(clan, uuid)), view.invites())));
	}

	/** Atualiza telas e quests de quem está ou estava no clã. */
	public static void refresh(MinecraftServer server, Clan clan) {
		for (Clan.Member member : clan.members()) {
			ServerPlayer player = server.getPlayerList().getPlayer(member.uuid());

			if (player != null) {
				refresh(player);
			}
		}
	}

	public static void tell(MinecraftServer server, Clan clan, Component message) {
		for (Clan.Member member : clan.members()) {
			ServerPlayer player = server.getPlayerList().getPlayer(member.uuid());

			if (player != null) {
				player.sendOverlayMessage(message);
			}
		}
	}

	private static void refresh(ServerPlayer player) {
		send(player);
		QuestTracker.refresh(player);
		PlayerService.sync(player);
	}

	private static int create(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		String tag = StringArgumentType.getString(command, "sigla");
		String name = StringArgumentType.getString(command, "nome");
		GameConfig config = ServidorSurvival.config();
		ServerPlayer player = command.getSource().getPlayerOrException();

		return run(player, connection -> {
			ProgressStore.requireUnlock(config, PlayerRepository.get(connection, player.getUUID()), Progression.CLAN_CREATE);
			return ClanStore.create(connection, config.clans(), player.getUUID(), name, tag, Instant.now());
		}, clan -> {
			player.level().getServer().getPlayerList().broadcastSystemMessage(
					Component.translatable("servidorsurvival.clan_created", player.getDisplayName(), clan.name(), clan.tag()), false);
			refresh(player);
		});
	}

	private static int invite(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		String name = StringArgumentType.getString(command, "jogador");

		return run(player, connection -> ClanStore.invite(connection, player.getUUID(), name, Instant.now()), target -> {
			Requests.succeed(player, "clan_invited", name);
			ServerPlayer invited = player.level().getServer().getPlayerList().getPlayer(target);

			if (invited != null) {
				invited.sendSystemMessage(Component.translatable("servidorsurvival.clan_invite_received", player.getDisplayName()));
				send(invited);
			}
		});
	}

	private static int accept(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		String tag = StringArgumentType.getString(command, "sigla");

		return run(player, connection -> ClanStore.accept(connection, ServidorSurvival.config().clans(), player.getUUID(), tag, Instant.now()), clan -> {
			tell(player.level().getServer(), clan, Component.translatable("servidorsurvival.clan_joined", player.getDisplayName()));
			refresh(player.level().getServer(), clan);
		});
	}

	private static int leave(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();

		return run(player, connection -> ClanStore.leave(connection, player.getUUID()), clan -> {
			Requests.succeed(player, "clan_left");
			refresh(player.level().getServer(), clan);
		});
	}

	private static int kick(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		String name = StringArgumentType.getString(command, "jogador");

		return run(player, connection -> ClanStore.kick(connection, player.getUUID(), name), target -> {
			Requests.succeed(player, "clan_kicked", name);
			send(player);
			ServerPlayer kicked = player.level().getServer().getPlayerList().getPlayer(target);

			if (kicked != null) {
				kicked.sendSystemMessage(Component.translatable("servidorsurvival.clan_you_were_kicked"));
				refresh(kicked);
			}
		});
	}

	private static int toggleOfficer(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		String name = StringArgumentType.getString(command, "jogador");

		return run(player, connection -> ClanStore.toggleOfficer(connection, player.getUUID(), name), role -> {
			Requests.succeed(player, role == Clan.Role.OFFICER ? "clan_promoted" : "clan_demoted", name);
			send(player);
		});
	}

	private static int transfer(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		String name = StringArgumentType.getString(command, "jogador");

		return run(player, connection -> {
			ClanStore.transfer(connection, player.getUUID(), name);
			return null;
		}, done -> {
			Requests.succeed(player, "clan_transferred", name);
			send(player);
		});
	}

	private static int disband(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		boolean war = SeasonService.isWarOpen();

		return run(player, connection -> {
			// Desfazer no meio da guerra salvaria o cofre de um coração quase destruído.
			if (war) {
				throw new Refusal("clan_during_war");
			}

			return ClanStore.disband(connection, player.getUUID(), Instant.now());
		}, clan -> {
			HeartService.clearBlock(player.level().getServer(), clan);
			player.level().getServer().getPlayerList().broadcastSystemMessage(Component.translatable("servidorsurvival.clan_disbanded", clan.name()), false);
			refresh(player.level().getServer(), clan);
		});
	}

	private static int upgradeHeart(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();

		return run(player, connection -> ClanStore.upgradeHeart(connection, ServidorSurvival.config().clans(), player.getUUID()), clan -> {
			Requests.succeed(player, "heart_upgraded", clan.heartLevel());
			send(player);
		});
	}

	private static LiteralArgumentBuilder<CommandSourceStack> money(String name, boolean deposit) {
		return Commands.literal(name).then(Commands.argument("valor", LongArgumentType.longArg(1)).executes(command -> {
			ServerPlayer player = command.getSource().getPlayerOrException();
			long amount = LongArgumentType.getLong(command, "valor");

			if (!deposit && SeasonService.isWarOpen()) {
				Requests.refuse(player, new Refusal("vault_during_war"));
				return 0;
			}

			return run(player, connection -> {
				if (deposit) {
					ClanStore.deposit(connection, player.getUUID(), amount, Instant.now());
				} else {
					ClanStore.withdraw(connection, player.getUUID(), amount, Instant.now());
				}

				return null;
			}, done -> {
				Requests.succeed(player, deposit ? "clan_deposited" : "clan_withdrawn", amount);
				send(player);
				PlayerService.sync(player);
			});
		}));
	}

	private static RequiredArgumentBuilder<CommandSourceStack, String> playerName() {
		return Commands.argument("jogador", StringArgumentType.word())
				.suggests((command, builder) -> SharedSuggestionProvider.suggest(command.getSource().getOnlinePlayerNames(), builder));
	}

	private static int withPlayer(CommandContext<CommandSourceStack> command, Consumer<ServerPlayer> action) throws CommandSyntaxException {
		action.accept(command.getSource().getPlayerOrException());
		return 1;
	}

	private static <T> int run(ServerPlayer player, SqlWork<T> work, Consumer<T> onSuccess) {
		Requests.execute(player, work, result -> {
			ClanDirectory.reload();
			onSuccess.accept(result);
		});
		return 1;
	}

	private static ServerPayloads.ClanView toView(Clan clan, UUID viewer) {
		return new ServerPayloads.ClanView(clan.name(), clan.tag(), clan.vault(), clan.heartLevel(), clan.heart() == null ? 0 : clan.heart().health(),
				clan.member(viewer).orElseThrow().role(),
				clan.members().stream().map(member -> new ServerPayloads.ClanMember(member.name(), member.role())).toList());
	}
}
