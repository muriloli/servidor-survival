package dev.servidorsurvival.network;

import dev.servidorsurvival.ServidorSurvival;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Servidor para cliente, antes de entrar no mundo: pergunta a versão do contrato. */
public record HelloPayload(int protocolVersion) implements CustomPacketPayload {
	public static final Type<HelloPayload> TYPE = new Type<>(ServidorSurvival.id("hello"));
	public static final StreamCodec<FriendlyByteBuf, HelloPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, HelloPayload::protocolVersion,
			HelloPayload::new
	);

	@Override
	public Type<HelloPayload> type() {
		return TYPE;
	}
}
