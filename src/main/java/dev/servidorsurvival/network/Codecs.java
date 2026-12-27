package dev.servidorsurvival.network;

import dev.servidorsurvival.ServidorSurvival;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

final class Codecs {
	/** Ids dos arquivos de configuração e outros textos curtos. */
	static final StreamCodec<ByteBuf, String> SHORT_TEXT = ByteBufCodecs.stringUtf8(64);

	private Codecs() {
	}

	static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path) {
		return new CustomPacketPayload.Type<>(ServidorSurvival.id(path));
	}

	static <E extends Enum<E>> StreamCodec<ByteBuf, E> enumCodec(Class<E> type) {
		E[] values = type.getEnumConstants();

		return ByteBufCodecs.VAR_INT.map(ordinal -> {
			if (ordinal < 0 || ordinal >= values.length) {
				throw new DecoderException("Valor inválido para " + type.getSimpleName() + ": " + ordinal);
			}

			return values[ordinal];
		}, Enum::ordinal);
	}
}
