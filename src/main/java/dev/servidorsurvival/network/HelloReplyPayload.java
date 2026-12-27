package dev.servidorsurvival.network;

import dev.servidorsurvival.ServidorSurvival;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Cliente para servidor, antes de entrar no mundo: responde com a versão do contrato que ele conhece. */
public record HelloReplyPayload(int protocolVersion) implements CustomPacketPayload {
	public static final Type<HelloReplyPayload> TYPE = new Type<>(ServidorSurvival.id("hello_reply"));
	public static final StreamCodec<FriendlyByteBuf, HelloReplyPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, HelloReplyPayload::protocolVersion,
			HelloReplyPayload::new
	);

	@Override
	public Type<HelloReplyPayload> type() {
		return TYPE;
	}
}
