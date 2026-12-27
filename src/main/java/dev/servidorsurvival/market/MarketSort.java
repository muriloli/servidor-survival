package dev.servidorsurvival.market;

public enum MarketSort {
	NEWEST("l.id DESC"),
	CHEAPEST("l.price IS NULL, l.price * 1.0 / l.item_count, l.id"),
	ENDING("l.expires_at, l.id");

	final String orderBy;

	MarketSort(String orderBy) {
		this.orderBy = orderBy;
	}
}
