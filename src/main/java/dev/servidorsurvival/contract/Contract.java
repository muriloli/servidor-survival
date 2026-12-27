package dev.servidorsurvival.contract;

import java.util.UUID;

/** Pedido de itens com o pagamento já retido. */
public record Contract(long id, UUID author, String authorName, String itemId, int itemCount, long reward, long expiresAt) {
}
