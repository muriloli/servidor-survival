package dev.servidorsurvival.network;

import dev.servidorsurvival.clan.Clan;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

/** Mensagens do servidor para o cliente, só para exibição. */
public final class ServerPayloads {
	private static final int MAX_CONFIG_LENGTH = 1 << 18;

	private ServerPayloads() {
	}

	/** Os arquivos de configuração do servidor, enviados ao entrar. */
	public record Config(String json) implements CustomPacketPayload {
		public static final Type<Config> TYPE = Codecs.type("config");
		public static final StreamCodec<RegistryFriendlyByteBuf, Config> CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(MAX_CONFIG_LENGTH), Config::json,
				Config::new);

		@Override
		public Type<Config> type() {
			return TYPE;
		}
	}

	public record Season(int week, boolean started, boolean warOpen) implements CustomPacketPayload {
		public static final Type<Season> TYPE = Codecs.type("season");
		public static final StreamCodec<RegistryFriendlyByteBuf, Season> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Season::week,
				ByteBufCodecs.BOOL, Season::started,
				ByteBufCodecs.BOOL, Season::warOpen,
				Season::new);

		@Override
		public Type<Season> type() {
			return TYPE;
		}
	}

	public record Profile(long balance, int level, long seasonXp, long totalXp, String classId, Map<String, Integer> statuses,
			Set<String> skills) implements CustomPacketPayload {
		public static final Type<Profile> TYPE = Codecs.type("profile");
		public static final StreamCodec<RegistryFriendlyByteBuf, Profile> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, Profile::balance,
				ByteBufCodecs.VAR_INT, Profile::level,
				ByteBufCodecs.VAR_LONG, Profile::seasonXp,
				ByteBufCodecs.VAR_LONG, Profile::totalXp,
				Codecs.SHORT_TEXT, Profile::classId,
				ByteBufCodecs.map(HashMap::new, Codecs.SHORT_TEXT, ByteBufCodecs.VAR_INT), Profile::statuses,
				ByteBufCodecs.collection(HashSet::new, Codecs.SHORT_TEXT), Profile::skills,
				Profile::new);

		@Override
		public Type<Profile> type() {
			return TYPE;
		}
	}

	/** Resultado de um pedido, já traduzível no cliente. */
	public record Notice(boolean success, Component message) implements CustomPacketPayload {
		public static final Type<Notice> TYPE = Codecs.type("notice");
		public static final StreamCodec<RegistryFriendlyByteBuf, Notice> CODEC = StreamCodec.composite(
				ByteBufCodecs.BOOL, Notice::success,
				ComponentSerialization.STREAM_CODEC, Notice::message,
				Notice::new);

		@Override
		public Type<Notice> type() {
			return TYPE;
		}
	}

	/** {@code price} 0 indica troca; nesse caso {@code wanted} traz o item pedido. */
	public record MarketEntry(long id, String seller, boolean own, ItemStack item, long price, ItemStack wanted, long secondsLeft) {
		static final StreamCodec<RegistryFriendlyByteBuf, MarketEntry> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, MarketEntry::id,
				Codecs.SHORT_TEXT, MarketEntry::seller,
				ByteBufCodecs.BOOL, MarketEntry::own,
				ItemStack.STREAM_CODEC, MarketEntry::item,
				ByteBufCodecs.VAR_LONG, MarketEntry::price,
				ItemStack.OPTIONAL_STREAM_CODEC, MarketEntry::wanted,
				ByteBufCodecs.VAR_LONG, MarketEntry::secondsLeft,
				MarketEntry::new);
	}

	public record MarketPage(List<MarketEntry> entries, int page, int pageCount, int mailboxCount) implements CustomPacketPayload {
		public static final Type<MarketPage> TYPE = Codecs.type("market_page");
		public static final StreamCodec<RegistryFriendlyByteBuf, MarketPage> CODEC = StreamCodec.composite(
				MarketEntry.CODEC.apply(ByteBufCodecs.list()), MarketPage::entries,
				ByteBufCodecs.VAR_INT, MarketPage::page,
				ByteBufCodecs.VAR_INT, MarketPage::pageCount,
				ByteBufCodecs.VAR_INT, MarketPage::mailboxCount,
				MarketPage::new);

		@Override
		public Type<MarketPage> type() {
			return TYPE;
		}
	}

	public record QuestEntry(String questId, String period, int progress, boolean completed) {
		static final StreamCodec<RegistryFriendlyByteBuf, QuestEntry> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, QuestEntry::questId,
				Codecs.SHORT_TEXT, QuestEntry::period,
				ByteBufCodecs.VAR_INT, QuestEntry::progress,
				ByteBufCodecs.BOOL, QuestEntry::completed,
				QuestEntry::new);
	}

	public record Quests(List<QuestEntry> entries) implements CustomPacketPayload {
		public static final Type<Quests> TYPE = Codecs.type("quests");
		public static final StreamCodec<RegistryFriendlyByteBuf, Quests> CODEC = StreamCodec.composite(
				QuestEntry.CODEC.apply(ByteBufCodecs.list()), Quests::entries,
				Quests::new);

		@Override
		public Type<Quests> type() {
			return TYPE;
		}
	}

	public record ClanMember(String name, Clan.Role role) {
		static final StreamCodec<RegistryFriendlyByteBuf, ClanMember> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, ClanMember::name,
				Codecs.enumCodec(Clan.Role.class), ClanMember::role,
				ClanMember::new);
	}

	/** {@code heartHealth} 0 indica que o coração não está no mundo. */
	public record ClanView(String name, String tag, long vault, int heartLevel, int heartHealth, Clan.Role ownRole, List<ClanMember> members) {
		static final StreamCodec<RegistryFriendlyByteBuf, ClanView> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, ClanView::name,
				Codecs.SHORT_TEXT, ClanView::tag,
				ByteBufCodecs.VAR_LONG, ClanView::vault,
				ByteBufCodecs.VAR_INT, ClanView::heartLevel,
				ByteBufCodecs.VAR_INT, ClanView::heartHealth,
				Codecs.enumCodec(Clan.Role.class), ClanView::ownRole,
				ClanMember.CODEC.apply(ByteBufCodecs.list()), ClanView::members,
				ClanView::new);
	}

	/** Sem clã, {@code invites} traz as siglas dos convites recebidos. */
	public record ClanInfo(Optional<ClanView> clan, List<String> invites) implements CustomPacketPayload {
		public static final Type<ClanInfo> TYPE = Codecs.type("clan");
		public static final StreamCodec<RegistryFriendlyByteBuf, ClanInfo> CODEC = StreamCodec.composite(
				ByteBufCodecs.optional(ClanView.CODEC), ClanInfo::clan,
				Codecs.SHORT_TEXT.apply(ByteBufCodecs.list()), ClanInfo::invites,
				ClanInfo::new);

		@Override
		public Type<ClanInfo> type() {
			return TYPE;
		}
	}

	public record ContractEntry(long id, String author, boolean own, Identifier item, int count, long reward, long secondsLeft) {
		static final StreamCodec<RegistryFriendlyByteBuf, ContractEntry> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, ContractEntry::id,
				Codecs.SHORT_TEXT, ContractEntry::author,
				ByteBufCodecs.BOOL, ContractEntry::own,
				Identifier.STREAM_CODEC, ContractEntry::item,
				ByteBufCodecs.VAR_INT, ContractEntry::count,
				ByteBufCodecs.VAR_LONG, ContractEntry::reward,
				ByteBufCodecs.VAR_LONG, ContractEntry::secondsLeft,
				ContractEntry::new);
	}

	public record ContractPage(List<ContractEntry> entries, int page, int pageCount) implements CustomPacketPayload {
		public static final Type<ContractPage> TYPE = Codecs.type("contract_page");
		public static final StreamCodec<RegistryFriendlyByteBuf, ContractPage> CODEC = StreamCodec.composite(
				ContractEntry.CODEC.apply(ByteBufCodecs.list()), ContractPage::entries,
				ByteBufCodecs.VAR_INT, ContractPage::page,
				ByteBufCodecs.VAR_INT, ContractPage::pageCount,
				ContractPage::new);

		@Override
		public Type<ContractPage> type() {
			return TYPE;
		}
	}

	public record MapMember(UUID uuid, String name, int x, int z) {
		static final StreamCodec<RegistryFriendlyByteBuf, MapMember> CODEC = StreamCodec.composite(
				UUIDUtil.STREAM_CODEC, MapMember::uuid,
				Codecs.SHORT_TEXT, MapMember::name,
				ByteBufCodecs.VAR_INT, MapMember::x,
				ByteBufCodecs.VAR_INT, MapMember::z,
				MapMember::new);
	}

	/** O que o cliente não tem como saber sobre a dimensão em que o jogador está. O terreno do clã não repete o do jogador. */
	public record MapInfo(Identifier dimension, Optional<BlockPos> bed, Optional<BlockPos> heart, List<MapMember> members, List<ChunkPos> ownLand, List<ChunkPos> clanLand)
			implements CustomPacketPayload {
		public static final Type<MapInfo> TYPE = Codecs.type("map");
		public static final StreamCodec<RegistryFriendlyByteBuf, MapInfo> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, MapInfo::dimension,
				ByteBufCodecs.optional(BlockPos.STREAM_CODEC), MapInfo::bed,
				ByteBufCodecs.optional(BlockPos.STREAM_CODEC), MapInfo::heart,
				MapMember.CODEC.apply(ByteBufCodecs.list()), MapInfo::members,
				ChunkPos.STREAM_CODEC.apply(ByteBufCodecs.list()), MapInfo::ownLand,
				ChunkPos.STREAM_CODEC.apply(ByteBufCodecs.list()), MapInfo::clanLand,
				MapInfo::new);

		@Override
		public Type<MapInfo> type() {
			return TYPE;
		}
	}

	public enum FirearmAction {
		SHOT, RELOAD, SPIN, STOP
	}

	/**
	 * O que um jogador por perto faz com a arma de fogo, para a animação, o clarão e o coice. {@code ticks} é a duração da recarga.
	 * A bala não serve de aviso do tiro: de perto, ela acerta antes de chegar ao cliente.
	 */
	public record FirearmUse(int shooterId, FirearmAction action, int ticks) implements CustomPacketPayload {
		public static final Type<FirearmUse> TYPE = Codecs.type("firearm_use");
		public static final StreamCodec<RegistryFriendlyByteBuf, FirearmUse> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, FirearmUse::shooterId,
				Codecs.enumCodec(FirearmAction.class), FirearmUse::action,
				ByteBufCodecs.VAR_INT, FirearmUse::ticks,
				FirearmUse::new);

		@Override
		public Type<FirearmUse> type() {
			return TYPE;
		}
	}
}
