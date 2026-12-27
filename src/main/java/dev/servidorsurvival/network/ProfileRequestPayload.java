package dev.servidorsurvival.network;

import dev.servidorsurvival.ServidorSurvival;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Cliente para servidor: pede o próprio perfil. O dono é sempre quem enviou, por isso não há campos. */
public record ProfileRequestPayload() implements CustomPacketPayload {
	public static final Type<ProfileRequestPayload> TYPE = new Type<>(ServidorSurvival.id("profile_request"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ProfileRequestPayload> CODEC = StreamCodec.unit(new ProfileRequestPayload());

	@Override
	public Type<ProfileRequestPayload> type() {
		return TYPE;
	}
}
