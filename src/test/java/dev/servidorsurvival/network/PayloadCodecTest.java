package dev.servidorsurvival.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.market.MarketSort;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class PayloadCodecTest {
	private static final Identifier DIAMOND = Identifier.withDefaultNamespace("diamond");

	@Test
	void payloadsSurviveTheRoundTrip() {
		assertRoundTrip(HelloPayload.CODEC, new HelloPayload(1));
		assertRoundTrip(HelloReplyPayload.CODEC, new HelloReplyPayload(Integer.MAX_VALUE));
		assertRoundTrip(ServerPayloads.Config.CODEC, new ServerPayloads.Config("{\"nome\": \"ação\"}"));
		assertRoundTrip(ServerPayloads.FirearmUse.CODEC, new ServerPayloads.FirearmUse(300, ServerPayloads.FirearmAction.RELOAD, 38));
		assertRoundTrip(ServerPayloads.Season.CODEC, new ServerPayloads.Season(3, true, false));
		assertRoundTrip(ServerPayloads.Profile.CODEC, new ServerPayloads.Profile(Long.MAX_VALUE, 70, 1, 2, "mago", Map.of("vida", 3), Set.of("folego")));
		assertRoundTrip(ServerPayloads.Quests.CODEC, new ServerPayloads.Quests(List.of(new ServerPayloads.QuestEntry("h_01", "story", 4, false))));
		assertRoundTrip(ServerPayloads.ClanInfo.CODEC, new ServerPayloads.ClanInfo(Optional.empty(), List.of("LOB")));
		assertRoundTrip(ServerPayloads.ClanInfo.CODEC, new ServerPayloads.ClanInfo(Optional.of(new ServerPayloads.ClanView("Lobos", "LOB", 10, 1, 0,
				Clan.Role.LEADER, List.of(new ServerPayloads.ClanMember("Ana", Clan.Role.LEADER)))), List.of()));
		assertRoundTrip(ServerPayloads.MapInfo.CODEC, new ServerPayloads.MapInfo(Identifier.parse("minecraft:overworld"), Optional.of(new BlockPos(-8, 64, 9)), Optional.empty(),
				List.of(new ServerPayloads.MapMember(new UUID(1, 2), "Ana", -300, 40)), List.of(new ChunkPos(-1, 2)), List.of()));
		assertRoundTrip(ClientPayloads.SimpleRequest.CODEC, new ClientPayloads.SimpleRequest(ClientPayloads.Simple.RESET_SKILLS));
		assertRoundTrip(ClientPayloads.MarketSearch.CODEC, new ClientPayloads.MarketSearch(List.of(DIAMOND), true, MarketSort.ENDING, 2));
		assertRoundTrip(ClientPayloads.MarketSell.CODEC, new ClientPayloads.MarketSell(4, DIAMOND, 64, 1_000_000_000L));
		assertRoundTrip(ClientPayloads.MarketOffer.CODEC, new ClientPayloads.MarketOffer(4, DIAMOND, 64, DIAMOND, 3));
		assertRoundTrip(ClientPayloads.MarketBuy.CODEC, new ClientPayloads.MarketBuy(9));
		assertRoundTrip(ClientPayloads.MarketCancel.CODEC, new ClientPayloads.MarketCancel(9));
		assertRoundTrip(ClientPayloads.BuyStatus.CODEC, new ClientPayloads.BuyStatus("vida"));
		assertRoundTrip(ClientPayloads.UnlockSkill.CODEC, new ClientPayloads.UnlockSkill("folego"));
		assertRoundTrip(ClientPayloads.ChooseClass.CODEC, new ClientPayloads.ChooseClass("atirador", "servidorsurvival:hand_cannon"));
		assertRoundTrip(ClientPayloads.DeliverQuest.CODEC, new ClientPayloads.DeliverQuest("d_trigo", "2026-12-27"));
		assertRoundTrip(ClientPayloads.ContractSearch.CODEC, new ClientPayloads.ContractSearch(true, 2));
		assertRoundTrip(ClientPayloads.ContractCreate.CODEC, new ClientPayloads.ContractCreate(DIAMOND, 128, 900));
		assertRoundTrip(ClientPayloads.ContractFulfill.CODEC, new ClientPayloads.ContractFulfill(9));
		assertRoundTrip(ClientPayloads.ContractCancel.CODEC, new ClientPayloads.ContractCancel(9));
		assertRoundTrip(ClientPayloads.ForgeWeapon.CODEC, new ClientPayloads.ForgeWeapon(4, DIAMOND, 1, "mao_leve"));
		assertRoundTrip(ClientPayloads.FirearmTrigger.CODEC, new ClientPayloads.FirearmTrigger(true));
		assertRoundTrip(ClientPayloads.ForgeMotion.CODEC, new ClientPayloads.ForgeMotion(4, DIAMOND, 5));
		assertRoundTrip(ServerPayloads.ContractPage.CODEC, new ServerPayloads.ContractPage(
				List.of(new ServerPayloads.ContractEntry(9, "Ana", true, DIAMOND, 128, 900, 60)), 0, 1));
	}

	@Test
	void dungeonPayloadsSurviveTheRoundTrip() {
		Component text = Component.translatable("servidorsurvival.dungeon.meter.cold");
		DungeonPayloads.Meter meter = new DungeonPayloads.Meter(text, 0.4F, -1, -1000, true);
		assertRoundTrip(DungeonPayloads.Enter.CODEC, new DungeonPayloads.Enter("Cripta", "Rara", 0x4a94e8, 20, 1, List.of("Tirânica"), new DungeonPayloads.Look(1, 2, 3, 4, 5, 6, true, false, true)));
		assertRoundTrip(DungeonPayloads.Leave.CODEC, new DungeonPayloads.Leave(true, "ouro", 300, 40, 1, 55, List.of()));
		assertRoundTrip(DungeonPayloads.Status.CODEC, new DungeonPayloads.Status(Optional.empty(), Optional.of(meter), Optional.of(text), new DungeonPayloads.Pouch(1, 2, 3, List.of("ouro"), true, 1, 3, 90, 480)));
		assertRoundTrip(DungeonPayloads.Message.CODEC, new DungeonPayloads.Message(text, Component.empty()));
		assertRoundTrip(DungeonPayloads.Question.CODEC, new DungeonPayloads.Question(-4, text, text, List.of(new DungeonPayloads.Option(text, text, "bow")), true));
		assertRoundTrip(DungeonPayloads.MapView.CODEC, new DungeonPayloads.MapView(List.of(new DungeonPayloads.RoomView(1, "horda", 40, 50, 6, 7, 2)), List.of(new DungeonPayloads.PathView("ouro", List.of(1, 2, 3, 4)))));
		assertRoundTrip(DungeonPayloads.Zone.CODEC, new DungeonPayloads.Zone(7, 3, 1, 2, 3, 4, 5, 6, 0.5F, 1.2F, 0, 24, 40, 0xff8a3c, "breath"));
		assertRoundTrip(DungeonPayloads.Titan.CODEC, new DungeonPayloads.Titan("abissal", 1, 2, 3, 1, 0.5F, 0, 1, 0, 0.3F, true, false, Optional.of(new DungeonPayloads.Arm(4, 5, 6, 0.2F, 0.7F))));
		assertRoundTrip(DungeonPayloads.Portals.CODEC, new DungeonPayloads.Portals(List.of(new DungeonPayloads.PortalView(3, "epica", new BlockPos(10, -20, 30), 2, 0xb04ae8))));
		assertRoundTrip(DungeonPayloads.Answer.CODEC, new DungeonPayloads.Answer(-4, 1));
	}

	@Test
	void refusesInvalidEnumValues() {
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		buffer.writeVarInt(99);
		assertThrows(DecoderException.class, () -> ClientPayloads.SimpleRequest.CODEC.decode(buffer));
	}

	private static <T> void assertRoundTrip(StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T payload) {
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		codec.encode(buffer, payload);

		assertEquals(payload, codec.decode(buffer));
		assertEquals(0, buffer.readableBytes());
	}
}
