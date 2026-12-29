package dev.servidorsurvival.dungeon.play;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.servidorsurvival.dungeon.gen.Catalog;
import dev.servidorsurvival.dungeon.gen.DungeonType;
import dev.servidorsurvival.dungeon.gen.Rarity;
import dev.servidorsurvival.dungeon.portal.PortalKind;
import dev.servidorsurvival.dungeon.portal.Portals;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** {@code /survival masmorra}: abre uma masmorra escolhida sem precisar achar o portal. */
public final class DungeonCommands {
	private DungeonCommands() {
	}

	public static LiteralArgumentBuilder<CommandSourceStack> tree() {
		return Commands.literal("masmorra")
				.then(Commands.literal("sair").executes(DungeonCommands::leave))
				.then(Commands.literal("fechar-portais").executes(DungeonCommands::closePortals))
				.then(Commands.literal("portal").then(Commands.argument("portal", StringArgumentType.word())
						.suggests((command, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(PortalKind.values()).map(kind -> kind.id), builder))
						.executes(command -> portal(command, "cripta"))
						.then(Commands.argument("tipo", StringArgumentType.word())
								.suggests((command, builder) -> SharedSuggestionProvider.suggest(Runs.catalog().types().stream().filter(type -> !type.vast()).map(type -> type.id), builder))
								.executes(command -> portal(command, StringArgumentType.getString(command, "tipo"))))))
				.then(Commands.literal("abrir").then(Commands.argument("tipo", StringArgumentType.word())
						.suggests((command, builder) -> SharedSuggestionProvider.suggest(Runs.catalog().types().stream().map(type -> type.id), builder))
						.executes(command -> open(command, null, 1, ""))
						.then(Commands.argument("raridade", StringArgumentType.word())
								.suggests((command, builder) -> SharedSuggestionProvider.suggest(rarities(StringArgumentType.getString(command, "tipo")), builder))
								.executes(command -> open(command, StringArgumentType.getString(command, "raridade"), 1, ""))
								.then(Commands.argument("nivel", IntegerArgumentType.integer(1, 100))
										.executes(command -> open(command, StringArgumentType.getString(command, "raridade"), IntegerArgumentType.getInteger(command, "nivel"), ""))
										.then(Commands.argument("semente", StringArgumentType.word())
												.executes(command -> open(command, StringArgumentType.getString(command, "raridade"), IntegerArgumentType.getInteger(command, "nivel"), StringArgumentType.getString(command, "semente"))))))));
	}

	private static List<String> rarities(String typeId) {
		Catalog catalog = Runs.catalog();
		return catalog.types().stream().filter(type -> type.id.equals(typeId)).findFirst().map(type -> catalog.raritiesOf(type).stream().map(Rarity::id).toList()).orElse(List.of());
	}

	private static int open(CommandContext<CommandSourceStack> command, String rarityId, int level, String seed) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		String typeId = StringArgumentType.getString(command, "tipo");
		List<String> allowed = rarities(typeId);
		if (allowed.isEmpty() || rarityId != null && !allowed.contains(rarityId)) {
			command.getSource().sendFailure(Component.translatable("servidorsurvival.dungeon.admin.unknown", String.join(", ", allowed)));
			return 0;
		}
		Catalog catalog = Runs.catalog();
		DungeonType type = catalog.type(typeId);
		if (Runs.of(player) != null || !Runs.hasRoom(type)) {
			command.getSource().sendFailure(Component.translatable("servidorsurvival.dungeon.admin.busy"));
			return 0;
		}
		Rarity rarity = catalog.rarity(rarityId == null ? allowed.getFirst() : rarityId);
		String chosen = seed.isEmpty() ? Long.toString(System.nanoTime(), 36) : seed;
		command.getSource().sendSuccess(() -> Component.translatable("servidorsurvival.dungeon.admin.building", type.name, rarity.name(), level, chosen), true);
		Runs.start(player, type, rarity, level, chosen, run -> {
			if (run == null) {
				command.getSource().sendFailure(Component.translatable("servidorsurvival.dungeon.admin.failed"));
			}
		});
		return 1;
	}

	/** Um portal gigante leva sempre à própria masmorra. */
	private static int portal(CommandContext<CommandSourceStack> command, String typeId) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		Catalog catalog = Runs.catalog();
		PortalKind kind = PortalKind.of(StringArgumentType.getString(command, "portal"));
		DungeonType type = catalog.types().stream().filter(other -> other.vast() ? kind.id.equals(other.portal) : other.id.equals(typeId))
				.max(Comparator.comparing(DungeonType::vast)).orElse(null);
		if (type == null || DungeonDimension.is(player.level())) {
			command.getSource().sendFailure(Component.translatable("servidorsurvival.dungeon.admin.no_portal"));
			return 0;
		}
		Portals.place(player, kind, type, catalog.rarity(kind.rarity));
		return 1;
	}

	private static int closePortals(CommandContext<CommandSourceStack> command) {
		int count = Portals.closeAll(command.getSource().getServer());
		command.getSource().sendSuccess(() -> Component.translatable("servidorsurvival.dungeon.admin.portals_closed", count), true);
		return count;
	}

	private static int leave(CommandContext<CommandSourceStack> command) throws CommandSyntaxException {
		ServerPlayer player = command.getSource().getPlayerOrException();
		Run run = Runs.of(player);
		Hunter hunter = run == null ? null : run.hunter(player.getUUID());
		if (hunter == null) {
			command.getSource().sendFailure(Component.translatable("servidorsurvival.dungeon.admin.outside"));
			return 0;
		}
		run.leave(hunter, false);
		return 1;
	}
}
