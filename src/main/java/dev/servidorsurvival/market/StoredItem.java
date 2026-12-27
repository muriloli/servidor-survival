package dev.servidorsurvival.market;

/** Item guardado no banco. {@code data} é o item completo em NBT, com encantamentos e nome. */
public record StoredItem(String itemId, int count, byte[] data) {
}
