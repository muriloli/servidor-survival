package dev.servidorsurvival;

import net.minecraft.network.chat.Component;

/** Pedido válido que as regras do jogo recusam. Desfaz a transação e vira aviso para o jogador, não erro no log. */
public final class Refusal extends RuntimeException {
	private final transient Object[] arguments;

	public Refusal(String key, Object... arguments) {
		super(key, null, false, false);
		this.arguments = arguments;
	}

	public Component toComponent() {
		return Component.translatable("servidorsurvival.refusal." + getMessage(), arguments);
	}
}
