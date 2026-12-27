package dev.servidorsurvival.network;

import dev.servidorsurvival.ServidorSurvival;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Servidor para cliente: estado atual do perfil, só para exibição. */
public record ProfilePayload(long balance) implements CustomPacketPayload {
	public static final Type<ProfilePayload> TYPE = new Type<>(ServidorSurvival.id("profile"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ProfilePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, ProfilePayload::balance,
			ProfilePayload::new
	);

	@Override
	public Type<ProfilePayload> type() {
		return TYPE;
	}
}
