package dev.servidorsurvival.dungeon.gen;

/** Fileira de espinhos ou de chamas do corredor da morte. */
public record Trap(int room, boolean flame, int[][] cells, int period, int phase) {
}
