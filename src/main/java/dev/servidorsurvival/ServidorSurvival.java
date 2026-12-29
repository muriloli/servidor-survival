package dev.servidorsurvival;

import dev.servidorsurvival.admin.AdminCommands;
import dev.servidorsurvival.bag.BagSorter;
import dev.servidorsurvival.clan.ClanService;
import dev.servidorsurvival.clan.HeartService;
import dev.servidorsurvival.compat.ClaimsCompat;
import dev.servidorsurvival.compat.WardenLoot;
import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.contract.ContractService;
import dev.servidorsurvival.database.Database;
import dev.servidorsurvival.dungeon.play.Runs;
import dev.servidorsurvival.dungeon.portal.Portals;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.firearm.Firearms;
import dev.servidorsurvival.forge.ForgeService;
import dev.servidorsurvival.map.MapService;
import dev.servidorsurvival.site.SiteService;
import dev.servidorsurvival.market.MarketService;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.Handshake;
import dev.servidorsurvival.network.ModPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerTasks;
import dev.servidorsurvival.player.AttributeSync;
import dev.servidorsurvival.player.PlayerService;
import dev.servidorsurvival.progress.ProgressService;
import dev.servidorsurvival.quest.QuestTracker;
import dev.servidorsurvival.season.SeasonService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.sql.SQLException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ServidorSurvival implements ModInitializer {
	public static final String MOD_ID = "servidorsurvival";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final String DATABASE_FILE = MOD_ID + ".db";

	private static Database database;
	private static GameConfig config;

	@Override
	public void onInitialize() {
		ModPayloads.register();
		Handshake.register();
		Requests.register();
		ServerTasks.register();
		ClaimsCompat.register();
		Firearms.register();
		WardenLoot.register();

		// A abertura do banco e da configuração vem antes, porque os serviços abaixo já os usam ao ligar.
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			try {
				reloadConfig();
			} catch (IOException e) {
				throw new UncheckedIOException(e.getMessage(), e);
			}

			openDatabase(server);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> closeDatabase());

		PlayerService.register();
		MarketService.register();
		ProgressService.register();
		QuestTracker.register();
		HeartService.register();
		ClanService.register();
		SeasonService.register();
		ContractService.register();
		ForgeService.register();
		SiteService.register();
		DungeonDimension.register();
		Runs.register();
		Portals.register();
		AdminCommands.register();
		Requests.on(ClientPayloads.SimpleRequest.TYPE, (player, payload) -> {
			switch (payload.request()) {
				case PROFILE -> PlayerService.sync(player);
				case QUESTS -> QuestTracker.send(player);
				case CLAN -> ClanService.send(player);
				case CLAIM_MAILBOX -> MarketService.claimMailbox(player);
				case RESET_SKILLS -> ProgressService.resetSkills(player);
				case MAP -> MapService.send(player);
				case SORT_BAG -> BagSorter.sort(player);
				case DRINK_FLASK -> Runs.drink(player);
			}
		});
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** Só existe enquanto há um servidor ligado. */
	public static Database database() {
		if (database == null) {
			throw new IllegalStateException("O banco só existe com o servidor ligado");
		}

		return database;
	}

	public static GameConfig config() {
		if (config == null) {
			throw new IllegalStateException("A configuração só existe com o servidor ligado");
		}

		return config;
	}

	/** Se algum arquivo estiver errado, a configuração anterior continua valendo. */
	public static void reloadConfig() throws IOException {
		GameConfig loaded = ConfigFiles.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID));
		AttributeSync.warnUnknownAttributes(loaded);
		config = loaded;
	}

	// Fica na pasta do mundo para que o mesmo backup guarde itens e dinheiro do mesmo momento.
	private static void openDatabase(MinecraftServer server) {
		Path file = server.getWorldPath(LevelResource.ROOT).resolve(DATABASE_FILE).normalize();

		try {
			database = Database.open(file);
			LOGGER.info("Banco aberto em {}", file);
		} catch (SQLException e) {
			throw new IllegalStateException("Não foi possível abrir o banco em " + file, e);
		}
	}

	private static void closeDatabase() {
		if (database == null) {
			return;
		}

		try {
			database.close();
		} catch (SQLException e) {
			LOGGER.error("Falha ao fechar o banco", e);
		} finally {
			database = null;
		}
	}
}
