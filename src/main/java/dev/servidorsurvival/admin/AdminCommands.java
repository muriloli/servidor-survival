package dev.servidorsurvival.admin;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.ClanDirectory;
import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.database.SqlWork;
import dev.servidorsurvival.dungeon.play.DungeonCommands;
import dev.servidorsurvival.economy.Wallet;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.network.ServerTasks;
import dev.servidorsurvival.player.PlayerRepository;
import dev.servidorsurvival.player.PlayerService;
import dev.servidorsurvival.progress.Xp;
import dev.servidorsurvival.quest.QuestTracker;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Comandos {@code /survival}, só para administradores e para o console. Funcionam também com o jogador desligado. */
public final class AdminCommands {
	private AdminCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(Commands.literal("survival")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("recarregar").executes(AdminCommands::reload))
				.then(withPlayer("moedas", Long.MIN_VALUE, AdminCommands::changeMoney))
				.then(withPlayer("xp", 1, AdminCommands::grantXp))
				.then(DungeonCommands.tree())));
	}

	/** Valor negativo retira, e é recusado se o jogador não tiver tudo. */
	private static int changeMoney(CommandContext<CommandSourceStack> command, String name, long amount) {
		return run(command.getSource(), connection -> {
			UUID uuid = find(connection, name);

			if (amount < 0) {
				Wallet.debit(connection, uuid, Math.negateExact(amount), "admin", Instant.now());
			} else if (amount > 0) {
				Wallet.credit(connection, uuid, amount, "admin", Instant.now());
			}

			return PlayerRepository.get(connection, uuid);
		}, profile -> {
			command.getSource().sendSuccess(() -> Component.translatable("servidorsurvival.admin.balance", profile.name(), profile.balance()), true);
			ServerPlayer player = command.getSource().getServer().getPlayerList().getPlayer(profile.uuid());

			if (player != null) {
				PlayerService.sync(player);
			}
		});
	}

	private static int grantXp(CommandContext<CommandSourceStack> command, String name, long amount) {
		return run(command.getSource(), connection -> Xp.grant(connection, ServidorSurvival.config(), find(connection, name), amount), gain -> {
			MinecraftServer server = command.getSource().getServer();
			command.getSource().sendSuccess(() -> Component.translatable("servidorsurvival.admin.level", name, gain.newLevel()), true);
			PlayerService.announce(server, List.of(gain));
			ServerPlayer player = server.getPlayerList().getPlayer(gain.player());

			if (player != null) {
				QuestTracker.refresh(player);
			}
		});
	}

	private static int reload(CommandContext<CommandSourceStack> command) {
		CommandSourceStack source = command.getSource();

		try {
			ServidorSurvival.reloadConfig();
		} catch (IOException e) {
			source.sendFailure(Component.translatable("servidorsurvival.admin.reload_failed", e.getMessage()));
			return 0;
		}

		ServerPayloads.Config payload = new ServerPayloads.Config(ConfigFiles.toJson(ServidorSurvival.config()));

		for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
			Requests.send(player, payload);
			PlayerService.sync(player);
			QuestTracker.refresh(player);
		}

		ClanDirectory.reload();
		source.sendSuccess(() -> Component.translatable("servidorsurvival.admin.reloaded"), true);
		return 1;
	}

	private static LiteralArgumentBuilder<CommandSourceStack> withPlayer(String name, long minimum, Action action) {
		return Commands.literal(name).then(Commands.argument("jogador", StringArgumentType.word())
				.suggests((command, builder) -> SharedSuggestionProvider.suggest(command.getSource().getOnlinePlayerNames(), builder))
				.then(Commands.argument("valor", LongArgumentType.longArg(minimum)).executes(command ->
						action.run(command, StringArgumentType.getString(command, "jogador"), LongArgumentType.getLong(command, "valor")))));
	}

	private static UUID find(Connection connection, String name) throws SQLException {
		return PlayerRepository.findByName(connection, name).orElseThrow(() -> new Refusal("unknown_player", name));
	}

	private static <T> int run(CommandSourceStack source, SqlWork<T> work, Consumer<T> onSuccess) {
		ServerTasks.transaction(work, (result, error) -> {
			if (error == null) {
				onSuccess.accept(result);
			} else if (error instanceof Refusal refusal) {
				source.sendFailure(refusal.toComponent());
			} else {
				ServidorSurvival.LOGGER.error("Falha em um comando de administração", error);
				source.sendFailure(Component.translatable("servidorsurvival.refusal.internal"));
			}
		});
		return 1;
	}

	@FunctionalInterface
	private interface Action {
		int run(CommandContext<CommandSourceStack> command, String player, long value);
	}
}
