package dev.servidorsurvival.dungeon.play;

import java.util.List;
import net.minecraft.network.chat.Component;

/** Pergunta aberta na tela de um jogador. Só vale a resposta com o mesmo número, e {@code firm} não deixa fechar sem responder. */
record Choice(int id, Component title, Component note, List<Option> options, boolean firm) {
	record Option(Component name, Component text, String icon, Runnable action) {
		static Option of(Component name, Component text, String icon, Runnable action) {
			return new Option(name, text, icon, action);
		}

		static Option of(Component name, Runnable action) {
			return new Option(name, Component.empty(), "", action);
		}
	}
}
