package dev.servidorsurvival.config;

public record ContractRules(int minLevel, int feePercent, int hours, int maxPerPlayer, int maxItems) {
	public ContractRules {
		Checks.require(feePercent >= 0 && feePercent <= 100, "contracts.json: feePercent deve ficar entre 0 e 100");
		Checks.require(hours > 0 && maxPerPlayer > 0 && maxItems > 0, "contracts.json: hours, maxPerPlayer e maxItems devem ser maiores que zero");
	}
}
