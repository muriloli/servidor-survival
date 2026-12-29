package dev.servidorsurvival.site;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Tudo o que a loja mostra. Só para consulta: comprar e vender continuam no jogo. */
record Shop(String name, long balance, List<Offer> market, List<Job> contracts, List<Price> prices) {
	enum Category {
		BLOCKS, GEAR, ARMOR, FOOD, MAGIC, MATERIALS
	}

	/** Venda, com {@code price}, ou troca, com {@code wanted}. {@code average} é o preço médio de uma unidade, ou 0 sem vendas recentes. */
	record Offer(String itemId, String item, int count, List<String> details, Category category, String seller, long price, double average,
			@Nullable String wantedId, @Nullable String wanted, int wantedCount, long expiresAt) {
	}

	record Job(String itemId, String item, int count, String author, long reward, long expiresAt) {
	}

	record Price(String itemId, String item, double average, int sold) {
	}
}
