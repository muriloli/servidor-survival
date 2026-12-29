package dev.servidorsurvival.forge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** O que a Forja gravou na arma: um poder por nível e de qual deles a aura copia o movimento. */
public record ForgeData(List<String> powers, int motion) {
	public static final ForgeData EMPTY = new ForgeData(List.of(), 0);
	public static final Codec<ForgeData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.string(1, 64).listOf(0, ForgeTier.MAX_LEVEL).fieldOf("powers").forGetter(ForgeData::powers),
			Codec.intRange(0, ForgeTier.MAX_LEVEL - 1).optionalFieldOf("motion", 0).forGetter(ForgeData::motion)
	).apply(instance, ForgeData::new));
	public static final StreamCodec<ByteBuf, ForgeData> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(ForgeTier.MAX_LEVEL)), ForgeData::powers,
			ByteBufCodecs.VAR_INT, ForgeData::motion,
			ForgeData::new);

	public ForgeData {
		powers = List.copyOf(powers);
	}

	public int level() {
		return powers.size();
	}

	/** O poder novo assume a aura, para o jogador ver o que acabou de ganhar. */
	public ForgeData with(String power) {
		return new ForgeData(Stream.concat(powers.stream(), Stream.of(power)).toList(), powers.size());
	}

	public ForgeData withMotion(int index) {
		return new ForgeData(powers, index);
	}
}
