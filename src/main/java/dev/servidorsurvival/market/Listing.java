package dev.servidorsurvival.market;

import java.util.UUID;

/** Anúncio por dinheiro ({@code price > 0}) ou por troca ({@code wantedItemId} preenchido), nunca os dois. */
public record Listing(long id, UUID seller, String sellerName, StoredItem item, long price, String wantedItemId, int wantedCount, long expiresAt) {
	public boolean isTrade() {
		return wantedItemId != null;
	}
}
