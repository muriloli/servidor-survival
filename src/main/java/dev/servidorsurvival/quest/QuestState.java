package dev.servidorsurvival.quest;

public record QuestState(QuestOffer offer, int progress, boolean completed) {
	public int remaining() {
		return offer.quest().count() - progress;
	}
}
