package dev.servidorsurvival.quest;

import dev.servidorsurvival.config.QuestDefinition;

/** Uma quest disponível em um período. {@code owner} é o jogador ou, nas de clã, {@code clan:id}. */
public record QuestOffer(QuestDefinition quest, String period, String owner) {
}
