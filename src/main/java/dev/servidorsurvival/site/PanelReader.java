package dev.servidorsurvival.site;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.clan.ClanStore;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.QuestDefinition;
import dev.servidorsurvival.config.SeasonRules;
import dev.servidorsurvival.config.StatusDefinition;
import dev.servidorsurvival.contract.Contract;
import dev.servidorsurvival.contract.ContractStore;
import dev.servidorsurvival.market.ItemStorage;
import dev.servidorsurvival.market.Listing;
import dev.servidorsurvival.market.Mailbox;
import dev.servidorsurvival.market.MarketStore;
import dev.servidorsurvival.player.PlayerProfile;
import dev.servidorsurvival.player.PlayerRepository;
import dev.servidorsurvival.quest.QuestState;
import dev.servidorsurvival.quest.QuestStore;
import dev.servidorsurvival.quest.TargetNames;
import dev.servidorsurvival.season.SeasonStore;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** Monta o painel e a loja de um jogador com o que veio do jogo e do banco. */
final class PanelReader {
	private static final int NEWS = 6;
	private static final int LISTINGS = 500;
	private static final int CONTRACTS = 200;
	private static final int RANKING = 10;
	private static final int PRICES = 500;
	private static final int MOVEMENTS = 12;
	private static final int BASES = 6;
	private static final Duration PRICE_WINDOW = Duration.ofDays(30);

	private final SiteTexts texts;
	private final HolderLookup.Provider registries;
	private final Function<Territory.Base, Optional<String>> mapAddress;

	/** Lido na thread do servidor. {@code shared} junta o terreno do clã e {@code dimensions} são as que existem neste servidor. */
	record Game(List<String> online, Territory own, Territory shared, int claimLimit, Optional<Instant> seasonStart, boolean warOpen, Set<String> dimensions) {
	}

	record Saved(PlayerProfile profile, int mailbox, int rank, Optional<Clan> clan, List<String> invites, List<QuestState> quests, Goods news,
			List<Panel.PlayerRank> players, List<Panel.QuestRank> questers,
			List<Panel.ClanRank> clans, List<PanelStore.Entry> money) {
	}

	record Goods(String name, long balance, List<Listing> listings, List<Contract> contracts, List<PanelStore.AveragePrice> prices) {
	}

	PanelReader(SiteTexts texts, HolderLookup.Provider registries, Function<Territory.Base, Optional<String>> mapAddress) {
		this.texts = texts;
		this.registries = registries;
		this.mapAddress = mapAddress;
	}

	static Saved read(Connection connection, GameConfig config, UUID player, Instant now) throws SQLException {
		PlayerProfile profile = PlayerRepository.get(connection, player);
		return new Saved(profile, Mailbox.count(connection, player), PanelStore.rank(connection, profile.seasonXp()),
				ClanStore.of(connection, player), ClanStore.invites(connection, player),
				QuestStore.available(connection, config, player, now, config.season().zone()),
				readGoods(connection, profile, NEWS, now), PanelStore.topPlayers(connection, RANKING),
				PanelStore.topQuesters(connection, SeasonStore.startedAt(connection).orElse(Instant.EPOCH), RANKING), PanelStore.topClans(connection, RANKING),
				PanelStore.statement(connection, player, MOVEMENTS));
	}

	static Goods readShop(Connection connection, UUID player, Instant now) throws SQLException {
		return readGoods(connection, PlayerRepository.get(connection, player), LISTINGS, now);
	}

	private static Goods readGoods(Connection connection, PlayerProfile profile, int listings, Instant now) throws SQLException {
		return new Goods(profile.name(), profile.balance(), MarketStore.newest(connection, listings, now), ContractStore.newest(connection, CONTRACTS, now),
				PanelStore.averagePrices(connection, now.minus(PRICE_WINDOW), PRICES));
	}

	Shop shop(Goods goods) {
		Map<String, Double> averages = goods.prices().stream().collect(Collectors.toMap(PanelStore.AveragePrice::itemId, PanelStore.AveragePrice::average));
		return new Shop(goods.name(), goods.balance(),
				goods.listings().stream().map(listing -> offer(listing, averages.getOrDefault(listing.item().itemId(), 0.0))).toList(),
				goods.contracts().stream().map(contract -> new Shop.Job(contract.itemId(), itemName(contract.itemId()), contract.itemCount(), contract.authorName(), contract.reward(), contract.expiresAt())).toList(),
				goods.prices().stream().map(price -> new Shop.Price(price.itemId(), itemName(price.itemId()), price.average(), price.sold())).toList());
	}

	Panel build(GameConfig config, Game game, Saved saved, Instant now) {
		return new Panel(me(config, saved), bases(game), new Panel.Land(game.own().size(), game.claimLimit()),
				saved.clan().map(clan -> clan(config, clan, game.online())).orElse(null), saved.invites(), season(config, game, now),
				saved.quests().stream().map(this::quest).toList(), shop(saved.news()).market(),
				saved.players(), saved.questers(), saved.clans(),
				saved.money().stream().map(entry -> new Panel.Movement(entry.amount(), reason(config, entry.reason()), entry.at())).toList(), game.online());
	}

	private static Panel.Me me(GameConfig config, Saved saved) {
		PlayerProfile profile = saved.profile();
		int level = profile.level();
		return new Panel.Me(profile.name(), level, Math.max(0, profile.seasonXp() - config.progression().xpToReach(level)),
				level >= config.progression().maxLevel() ? 0 : config.progression().xpToNext(level), profile.balance(),
				config.classById(profile.classId()).map(ClassDefinition::name).orElse(null), profile.availablePoints(config), saved.mailbox(), saved.rank());
	}

	/** As do próprio jogador vêm primeiro. */
	private List<Panel.Base> bases(Game game) {
		return game.shared().bases().stream()
				.map(base -> new Panel.Base(!Collections.disjoint(base.chunks(), game.own().in(base.dimension())), dimensionName(base.dimension()),
						base.middle().getMiddleBlockX(), base.middle().getMiddleBlockZ(), base.chunks().size(), mapAddress.apply(base).orElse(null)))
				.sorted(Comparator.comparing(Panel.Base::own).reversed()).limit(BASES).toList();
	}

	private Panel.ClanInfo clan(GameConfig config, Clan clan, List<String> online) {
		Clan.Heart heart = clan.heart();
		return new Panel.ClanInfo(clan.name(), clan.tag(), clan.vault(), clan.heartLevel(), config.clans().heart().maxHealth(clan.heartLevel()),
				heart == null ? null : new Panel.Heart(dimensionName(heart.dimension()), heart.x(), heart.y(), heart.z(), heart.health()),
				clan.members().stream().map(member -> new Panel.Member(member.name(), member.role().name(), online.contains(member.name()))).toList());
	}

	private Panel.Season season(GameConfig config, Game game, Instant now) {
		SeasonRules rules = config.season();
		Instant start = game.seasonStart().orElse(null);
		int week = SeasonStore.week(start, now);
		SeasonRules.Week current = rules.rules(week);
		Long nextWar = start == null ? null : config.clans().war().nextStart(now.atZone(rules.zone()), moment -> SeasonStore.week(start, moment))
				.map(moment -> moment.toInstant().toEpochMilli()).orElse(null);
		List<Panel.Opening> openings = rules.weeks().stream().filter(next -> next.week() > week)
				.flatMap(next -> next.opens().stream().filter(game.dimensions()::contains).map(dimension -> new Panel.Opening(dimensionName(dimension), next.week(),
						start == null ? null : start.plus(Duration.ofDays(7L * (next.week() - 1))).toEpochMilli())))
				.toList();
		return new Panel.Season(start != null, week, current.mobHealthPercent(), current.mobDamagePercent(), game.warOpen(), nextWar, openings);
	}

	private Panel.Quest quest(QuestState state) {
		QuestDefinition quest = state.offer().quest();
		String objective = texts.of("servidorsurvival.screen.objective." + quest.objective().name().toLowerCase(Locale.ROOT), quest.count(), TargetNames.of(quest));
		return new Panel.Quest(quest.kind().name(), state.offer().period(), quest.name(), objective, state.progress(), quest.count(), quest.xp(), quest.money(), state.completed());
	}

	private Shop.Offer offer(Listing listing, double average) {
		String id = listing.item().itemId();
		Optional<ItemStack> item = ItemStorage.load(listing.item(), registries);
		return new Shop.Offer(id, item.map(stack -> texts.of(stack.getItemName())).orElse(id), listing.item().count(), item.map(this::details).orElse(List.of()),
				item.map(PanelReader::category).orElse(Shop.Category.MATERIALS), listing.sellerName(), listing.price(), average,
				listing.wantedItemId(), listing.isTrade() ? itemName(listing.wantedItemId()) : null, listing.wantedCount(), listing.expiresAt());
	}

	private static Shop.Category category(ItemStack stack) {
		if (stack.has(DataComponents.FOOD)) {
			return Shop.Category.FOOD;
		} else if (stack.has(DataComponents.WEAPON) || stack.has(DataComponents.TOOL) || stack.getItem() instanceof ProjectileWeaponItem) {
			return Shop.Category.GEAR;
		} else if (stack.has(DataComponents.POTION_CONTENTS) || stack.has(DataComponents.STORED_ENCHANTMENTS)) {
			return Shop.Category.MAGIC;
		} else if (stack.has(DataComponents.EQUIPPABLE) && stack.isDamageableItem()) {
			return Shop.Category.ARMOR;
		}

		return stack.getItem() instanceof BlockItem ? Shop.Category.BLOCKS : Shop.Category.MATERIALS;
	}

	/** O apelido fica junto dos encantamentos, para ninguém vender um item com o nome de outro. */
	private List<String> details(ItemStack stack) {
		Stream<String> nickname = Optional.ofNullable(stack.getCustomName()).map(name -> "“" + texts.of(name) + "”").stream();
		return Stream.concat(nickname, EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet().stream()
				.map(entry -> texts.of(Enchantment.getFullname(entry.getKey(), entry.getIntValue()))).sorted()).toList();
	}

	private String itemName(String id) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).map(item -> texts.of(new ItemStack(item).getHoverName())).orElse(id);
	}

	private String dimensionName(String dimension) {
		return texts.of(Component.translatableWithFallback("servidorsurvival.dimension." + dimension.replace(':', '.'), dimension));
	}

	/** O motivo é guardado como {@code tipo:detalhe}. */
	private String reason(GameConfig config, String reason) {
		String[] parts = reason.split(":");
		String detail = switch (parts[0]) {
			case "quest" -> config.quest(parts[1]).map(QuestDefinition::name).orElse(parts[1]);
			case "status" -> config.status(parts[1]).map(StatusDefinition::name).orElse(parts[1]);
			default -> "";
		};
		return texts.of(Component.translatableWithFallback("servidorsurvival.money." + parts[0], parts[0], detail));
	}
}
