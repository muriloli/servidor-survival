package dev.servidorsurvival.client.map;

import net.minecraft.core.BlockPos;

/** Lugar marcado no mapa. {@code name} vazio é um achado do cartógrafo, e preenchido é uma anotação do jogador. */
public record Place(Stamp stamp, String name, int x, int y, int z) {
	public boolean isNote() {
		return !name.isEmpty();
	}

	BlockPos pos() {
		return new BlockPos(x, y, z);
	}
}
