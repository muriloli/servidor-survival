package dev.servidorsurvival.config;

/** Bônus passivo: um atributo do jogo ou de outro mod, ou uma vantagem ({@code perk}) aplicada pelas regras do servidor. */
public record Effect(String attribute, String operation, String perk, double amount) {
	public static final String PERK_MARKET_FEE = "market_fee";
	public static final String PERK_MARKET_LISTINGS = "market_listings";
	public static final String PERK_QUEST_MONEY = "quest_money";
	public static final String PERK_CONTRACT_FEE = "contract_fee";
	public static final String PERK_LISTING_HOURS = "listing_hours";
	public static final String PERK_HEALING_AURA = "healing_aura";

	public Effect {
		Checks.require((attribute == null) != (perk == null), "Cada efeito precisa de attribute ou perk, e só um deles");
		Checks.require(Double.isFinite(amount), "amount inválido");
	}
}
