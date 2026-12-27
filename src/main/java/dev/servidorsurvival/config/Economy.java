package dev.servidorsurvival.config;

public record Economy(long startingBalance, int marketFeePercent, int listingHours, int maxListingsPerPlayer, long maxPrice) {
	public Economy {
		Checks.require(startingBalance >= 0, "startingBalance não pode ser negativo");
		Checks.require(marketFeePercent >= 0 && marketFeePercent <= 100, "marketFeePercent deve ficar entre 0 e 100");
		Checks.require(listingHours > 0, "listingHours deve ser maior que zero");
		Checks.require(maxListingsPerPlayer > 0, "maxListingsPerPlayer deve ser maior que zero");
		Checks.require(maxPrice > 0 && maxPrice <= 1_000_000_000_000L, "maxPrice deve ficar entre 1 e 1 trilhão");
	}
}
