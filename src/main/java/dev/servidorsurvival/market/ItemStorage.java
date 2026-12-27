package dev.servidorsurvival.market;

import dev.servidorsurvival.ServidorSurvival;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;

/** Converte itens do jogo para o formato do banco e de volta. */
public final class ItemStorage {
	private ItemStorage() {
	}

	public static StoredItem store(ItemStack stack, HolderLookup.Provider registries) {
		CompoundTag tag = (CompoundTag) ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try {
			NbtIo.write(tag, new DataOutputStream(bytes));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}

		return new StoredItem(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), bytes.toByteArray());
	}

	/** Vazio se o item não existe mais, por exemplo depois de remover um mod. */
	public static Optional<ItemStack> load(StoredItem item, HolderLookup.Provider registries) {
		try {
			CompoundTag tag = NbtIo.read(new DataInputStream(new ByteArrayInputStream(item.data())));
			return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag)
					.resultOrPartial(error -> ServidorSurvival.LOGGER.warn("Item {} guardado não pôde ser lido: {}", item.itemId(), error));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
