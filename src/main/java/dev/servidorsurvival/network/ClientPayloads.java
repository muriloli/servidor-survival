package dev.servidorsurvival.network;

import dev.servidorsurvival.market.MarketSort;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Pedidos do cliente para o servidor. São só intenções: o servidor confere tudo de novo. */
public final class ClientPayloads {
	public static final int MAX_SEARCH_ITEMS = 256;

	private ClientPayloads() {
	}

	/** Pedidos sem campos, porque o dono é sempre quem enviou. */
	public enum Simple {
		PROFILE, QUESTS, CLAN, CLAIM_MAILBOX, RESET_SKILLS, MAP, SORT_BAG, DRINK_FLASK
	}

	public record SimpleRequest(Simple request) implements CustomPacketPayload {
		public static final Type<SimpleRequest> TYPE = Codecs.type("simple_request");
		public static final StreamCodec<RegistryFriendlyByteBuf, SimpleRequest> CODEC = StreamCodec.composite(
				Codecs.enumCodec(Simple.class), SimpleRequest::request,
				SimpleRequest::new);

		@Override
		public Type<SimpleRequest> type() {
			return TYPE;
		}
	}

	/** O nome digitado vira ids no cliente, que conhece o idioma do jogador. */
	public record MarketSearch(List<Identifier> items, boolean onlyOwn, MarketSort sort, int page) implements CustomPacketPayload {
		public static final Type<MarketSearch> TYPE = Codecs.type("market_search");
		public static final StreamCodec<RegistryFriendlyByteBuf, MarketSearch> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_SEARCH_ITEMS)), MarketSearch::items,
				ByteBufCodecs.BOOL, MarketSearch::onlyOwn,
				Codecs.enumCodec(MarketSort.class), MarketSearch::sort,
				ByteBufCodecs.VAR_INT, MarketSearch::page,
				MarketSearch::new);

		@Override
		public Type<MarketSearch> type() {
			return TYPE;
		}
	}

	/** {@code item} serve só para recusar se o espaço mudou desde que a tela foi desenhada. */
	public record MarketSell(int slot, Identifier item, int count, long price) implements CustomPacketPayload {
		public static final Type<MarketSell> TYPE = Codecs.type("market_sell");
		public static final StreamCodec<RegistryFriendlyByteBuf, MarketSell> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, MarketSell::slot,
				Identifier.STREAM_CODEC, MarketSell::item,
				ByteBufCodecs.VAR_INT, MarketSell::count,
				ByteBufCodecs.VAR_LONG, MarketSell::price,
				MarketSell::new);

		@Override
		public Type<MarketSell> type() {
			return TYPE;
		}
	}

	public record MarketOffer(int slot, Identifier item, int count, Identifier wantedItem, int wantedCount) implements CustomPacketPayload {
		public static final Type<MarketOffer> TYPE = Codecs.type("market_offer");
		public static final StreamCodec<RegistryFriendlyByteBuf, MarketOffer> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, MarketOffer::slot,
				Identifier.STREAM_CODEC, MarketOffer::item,
				ByteBufCodecs.VAR_INT, MarketOffer::count,
				Identifier.STREAM_CODEC, MarketOffer::wantedItem,
				ByteBufCodecs.VAR_INT, MarketOffer::wantedCount,
				MarketOffer::new);

		@Override
		public Type<MarketOffer> type() {
			return TYPE;
		}
	}

	public record MarketBuy(long listingId) implements CustomPacketPayload {
		public static final Type<MarketBuy> TYPE = Codecs.type("market_buy");
		public static final StreamCodec<RegistryFriendlyByteBuf, MarketBuy> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, MarketBuy::listingId,
				MarketBuy::new);

		@Override
		public Type<MarketBuy> type() {
			return TYPE;
		}
	}

	public record MarketCancel(long listingId) implements CustomPacketPayload {
		public static final Type<MarketCancel> TYPE = Codecs.type("market_cancel");
		public static final StreamCodec<RegistryFriendlyByteBuf, MarketCancel> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, MarketCancel::listingId,
				MarketCancel::new);

		@Override
		public Type<MarketCancel> type() {
			return TYPE;
		}
	}

	public record BuyStatus(String statusId) implements CustomPacketPayload {
		public static final Type<BuyStatus> TYPE = Codecs.type("buy_status");
		public static final StreamCodec<RegistryFriendlyByteBuf, BuyStatus> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, BuyStatus::statusId,
				BuyStatus::new);

		@Override
		public Type<BuyStatus> type() {
			return TYPE;
		}
	}

	public record UnlockSkill(String skillId) implements CustomPacketPayload {
		public static final Type<UnlockSkill> TYPE = Codecs.type("unlock_skill");
		public static final StreamCodec<RegistryFriendlyByteBuf, UnlockSkill> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, UnlockSkill::skillId,
				UnlockSkill::new);

		@Override
		public Type<UnlockSkill> type() {
			return TYPE;
		}
	}

	/** {@code weapon} fica vazio nas classes sem armas para escolher. */
	public record ChooseClass(String classId, String weapon) implements CustomPacketPayload {
		public static final Type<ChooseClass> TYPE = Codecs.type("choose_class");
		public static final StreamCodec<RegistryFriendlyByteBuf, ChooseClass> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, ChooseClass::classId,
				Codecs.SHORT_TEXT, ChooseClass::weapon,
				ChooseClass::new);

		@Override
		public Type<ChooseClass> type() {
			return TYPE;
		}
	}

	/** Entrega do inventário tudo o que a quest ainda precisa. */
	public record DeliverQuest(String questId, String period) implements CustomPacketPayload {
		public static final Type<DeliverQuest> TYPE = Codecs.type("deliver_quest");
		public static final StreamCodec<RegistryFriendlyByteBuf, DeliverQuest> CODEC = StreamCodec.composite(
				Codecs.SHORT_TEXT, DeliverQuest::questId,
				Codecs.SHORT_TEXT, DeliverQuest::period,
				DeliverQuest::new);

		@Override
		public Type<DeliverQuest> type() {
			return TYPE;
		}
	}

	public record ContractSearch(boolean onlyOwn, int page) implements CustomPacketPayload {
		public static final Type<ContractSearch> TYPE = Codecs.type("contract_search");
		public static final StreamCodec<RegistryFriendlyByteBuf, ContractSearch> CODEC = StreamCodec.composite(
				ByteBufCodecs.BOOL, ContractSearch::onlyOwn,
				ByteBufCodecs.VAR_INT, ContractSearch::page,
				ContractSearch::new);

		@Override
		public Type<ContractSearch> type() {
			return TYPE;
		}
	}

	public record ContractCreate(Identifier item, int count, long reward) implements CustomPacketPayload {
		public static final Type<ContractCreate> TYPE = Codecs.type("contract_create");
		public static final StreamCodec<RegistryFriendlyByteBuf, ContractCreate> CODEC = StreamCodec.composite(
				Identifier.STREAM_CODEC, ContractCreate::item,
				ByteBufCodecs.VAR_INT, ContractCreate::count,
				ByteBufCodecs.VAR_LONG, ContractCreate::reward,
				ContractCreate::new);

		@Override
		public Type<ContractCreate> type() {
			return TYPE;
		}
	}

	public record ContractFulfill(long contractId) implements CustomPacketPayload {
		public static final Type<ContractFulfill> TYPE = Codecs.type("contract_fulfill");
		public static final StreamCodec<RegistryFriendlyByteBuf, ContractFulfill> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, ContractFulfill::contractId,
				ContractFulfill::new);

		@Override
		public Type<ContractFulfill> type() {
			return TYPE;
		}
	}

	public record ContractCancel(long contractId) implements CustomPacketPayload {
		public static final Type<ContractCancel> TYPE = Codecs.type("contract_cancel");
		public static final StreamCodec<RegistryFriendlyByteBuf, ContractCancel> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_LONG, ContractCancel::contractId,
				ContractCancel::new);

		@Override
		public Type<ContractCancel> type() {
			return TYPE;
		}
	}

	/** {@code level} é o nível que o jogador viu na tela, para um clique repetido nunca subir dois. */
	public record ForgeWeapon(int slot, Identifier item, int level, String power) implements CustomPacketPayload {
		public static final Type<ForgeWeapon> TYPE = Codecs.type("forge_weapon");
		public static final StreamCodec<RegistryFriendlyByteBuf, ForgeWeapon> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, ForgeWeapon::slot,
				Identifier.STREAM_CODEC, ForgeWeapon::item,
				ByteBufCodecs.VAR_INT, ForgeWeapon::level,
				Codecs.SHORT_TEXT, ForgeWeapon::power,
				ForgeWeapon::new);

		@Override
		public Type<ForgeWeapon> type() {
			return TYPE;
		}
	}

	/** Escolhe qual poder já forjado dá o movimento da aura. */
	public record ForgeMotion(int slot, Identifier item, int motion) implements CustomPacketPayload {
		public static final Type<ForgeMotion> TYPE = Codecs.type("forge_motion");
		public static final StreamCodec<RegistryFriendlyByteBuf, ForgeMotion> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, ForgeMotion::slot,
				Identifier.STREAM_CODEC, ForgeMotion::item,
				ByteBufCodecs.VAR_INT, ForgeMotion::motion,
				ForgeMotion::new);

		@Override
		public Type<ForgeMotion> type() {
			return TYPE;
		}
	}

	/** O gatilho da arma de fogo na mão foi apertado ou solto. */
	public record FirearmTrigger(boolean held) implements CustomPacketPayload {
		public static final Type<FirearmTrigger> TYPE = Codecs.type("firearm_trigger");
		public static final StreamCodec<RegistryFriendlyByteBuf, FirearmTrigger> CODEC = StreamCodec.composite(
				ByteBufCodecs.BOOL, FirearmTrigger::held,
				FirearmTrigger::new);

		@Override
		public Type<FirearmTrigger> type() {
			return TYPE;
		}
	}
}
