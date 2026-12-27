package dev.servidorsurvival.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

class PayloadCodecTest {
	@Test
	void payloadsSurviveTheRoundTrip() {
		assertRoundTrip(HelloPayload.CODEC, new HelloPayload(1));
		assertRoundTrip(HelloReplyPayload.CODEC, new HelloReplyPayload(Integer.MAX_VALUE));
		assertRoundTrip(ProfileRequestPayload.CODEC, new ProfileRequestPayload());
		assertRoundTrip(ProfilePayload.CODEC, new ProfilePayload(Long.MAX_VALUE));
	}

	private static <T> void assertRoundTrip(StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T payload) {
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		codec.encode(buffer, payload);

		assertEquals(payload, codec.decode(buffer));
		assertEquals(0, buffer.readableBytes());
	}
}
