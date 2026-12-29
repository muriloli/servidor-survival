package dev.servidorsurvival.dungeon.gen;

import java.util.List;

/** Passagem entre duas salas, com as portas de cada lado. */
public final class Link {
	/** Cada célula do caminho é x, y, z e direção. */
	public record Gate(int room, int[][] cells, int dir) {
	}

	public int index;
	public int a;
	public int b;
	public boolean required = true;
	public boolean bridge;
	public boolean portal;
	public boolean secret;
	/** Portão entre duas áreas de uma masmorra gigante. */
	public boolean pass;
	public String lock;
	public String key;
	public int seals;
	public int openFrom = -1;
	public int[][] path;
	public List<Gate> gates = List.of();

	Link(int a, int b) {
		this.a = a;
		this.b = b;
	}

	public int other(int room) {
		return room == a ? b : a;
	}

	boolean joins(int first, int second) {
		return a == first && b == second || a == second && b == first;
	}
}
