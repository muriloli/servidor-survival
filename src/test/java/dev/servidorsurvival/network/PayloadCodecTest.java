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
