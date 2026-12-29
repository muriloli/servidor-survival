package dev.servidorsurvival.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;

public final class ModPayloads {
	/** Aumentar sempre que uma mensagem mudar de formato, for criada ou for removida. */
	public static final int PROTOCOL_VERSION = 8;

	private ModPayloads() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundConfiguration().register(HelloPayload.TYPE, HelloPayload.CODEC);
		PayloadTypeRegistry.serverboundConfiguration().register(HelloReplyPayload.TYPE, HelloReplyPayload.CODEC);

		PayloadTypeRegistry<RegistryFriendlyByteBuf> toClient = PayloadTypeRegistry.clientboundPlay();
		toClient.register(ServerPayloads.Config.TYPE, ServerPayloads.Config.CODEC);
		toClient.register(ServerPayloads.Season.TYPE, ServerPayloads.Season.CODEC);
		toClient.register(ServerPayloads.Profile.TYPE, ServerPayloads.Profile.CODEC);
		toClient.register(ServerPayloads.Notice.TYPE, ServerPayloads.Notice.CODEC);
		toClient.register(ServerPayloads.MarketPage.TYPE, ServerPayloads.MarketPage.CODEC);
		toClient.register(ServerPayloads.Quests.TYPE, ServerPayloads.Quests.CODEC);
		toClient.register(ServerPayloads.ClanInfo.TYPE, ServerPayloads.ClanInfo.CODEC);
		toClient.register(ServerPayloads.ContractPage.TYPE, ServerPayloads.ContractPage.CODEC);
		toClient.register(ServerPayloads.MapInfo.TYPE, ServerPayloads.MapInfo.CODEC);
		toClient.register(ServerPayloads.FirearmUse.TYPE, ServerPayloads.FirearmUse.CODEC);
		toClient.register(DungeonPayloads.Enter.TYPE, DungeonPayloads.Enter.CODEC);
		toClient.register(DungeonPayloads.Leave.TYPE, DungeonPayloads.Leave.CODEC);
		toClient.register(DungeonPayloads.Status.TYPE, DungeonPayloads.Status.CODEC);
		toClient.register(DungeonPayloads.Message.TYPE, DungeonPayloads.Message.CODEC);
		toClient.register(DungeonPayloads.Question.TYPE, DungeonPayloads.Question.CODEC);
		toClient.register(DungeonPayloads.Found.TYPE, DungeonPayloads.Found.CODEC);
		toClient.register(DungeonPayloads.MapView.TYPE, DungeonPayloads.MapView.CODEC);
		toClient.register(DungeonPayloads.Zone.TYPE, DungeonPayloads.Zone.CODEC);
		toClient.register(DungeonPayloads.ZoneMove.TYPE, DungeonPayloads.ZoneMove.CODEC);
		toClient.register(DungeonPayloads.ZoneGone.TYPE, DungeonPayloads.ZoneGone.CODEC);
		toClient.register(DungeonPayloads.Titan.TYPE, DungeonPayloads.Titan.CODEC);
		toClient.register(DungeonPayloads.Push.TYPE, DungeonPayloads.Push.CODEC);
		toClient.register(DungeonPayloads.Mood.TYPE, DungeonPayloads.Mood.CODEC);
		toClient.register(DungeonPayloads.Portals.TYPE, DungeonPayloads.Portals.CODEC);

		PayloadTypeRegistry<RegistryFriendlyByteBuf> toServer = PayloadTypeRegistry.serverboundPlay();
		toServer.register(ClientPayloads.SimpleRequest.TYPE, ClientPayloads.SimpleRequest.CODEC);
		toServer.register(ClientPayloads.MarketSearch.TYPE, ClientPayloads.MarketSearch.CODEC);
		toServer.register(ClientPayloads.MarketSell.TYPE, ClientPayloads.MarketSell.CODEC);
		toServer.register(ClientPayloads.MarketOffer.TYPE, ClientPayloads.MarketOffer.CODEC);
		toServer.register(ClientPayloads.MarketBuy.TYPE, ClientPayloads.MarketBuy.CODEC);
		toServer.register(ClientPayloads.MarketCancel.TYPE, ClientPayloads.MarketCancel.CODEC);
		toServer.register(ClientPayloads.BuyStatus.TYPE, ClientPayloads.BuyStatus.CODEC);
		toServer.register(ClientPayloads.UnlockSkill.TYPE, ClientPayloads.UnlockSkill.CODEC);
		toServer.register(ClientPayloads.ChooseClass.TYPE, ClientPayloads.ChooseClass.CODEC);
		toServer.register(ClientPayloads.DeliverQuest.TYPE, ClientPayloads.DeliverQuest.CODEC);
		toServer.register(ClientPayloads.ContractSearch.TYPE, ClientPayloads.ContractSearch.CODEC);
		toServer.register(ClientPayloads.ContractCreate.TYPE, ClientPayloads.ContractCreate.CODEC);
		toServer.register(ClientPayloads.ContractFulfill.TYPE, ClientPayloads.ContractFulfill.CODEC);
		toServer.register(ClientPayloads.ContractCancel.TYPE, ClientPayloads.ContractCancel.CODEC);
		toServer.register(ClientPayloads.ForgeWeapon.TYPE, ClientPayloads.ForgeWeapon.CODEC);
		toServer.register(ClientPayloads.ForgeMotion.TYPE, ClientPayloads.ForgeMotion.CODEC);
		toServer.register(ClientPayloads.FirearmTrigger.TYPE, ClientPayloads.FirearmTrigger.CODEC);
		toServer.register(DungeonPayloads.Answer.TYPE, DungeonPayloads.Answer.CODEC);
	}
}
