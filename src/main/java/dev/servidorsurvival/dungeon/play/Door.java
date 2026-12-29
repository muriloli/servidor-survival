package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Link;

/** Passagem entre duas salas: trancada por chave, por selo ou fechada enquanto há luta. */
public final class Door {
	public final Link link;
	public boolean open;
	public boolean barred;
	public boolean seen;
	final boolean[] closed = new boolean[2];

	Door(Link link) {
		this.link = link;
		open = link.lock == null;
	}

	boolean locked(String kind) {
		return kind.equals(link.lock);
	}
}
