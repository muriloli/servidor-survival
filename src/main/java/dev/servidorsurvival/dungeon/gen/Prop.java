package dev.servidorsurvival.dungeon.gen;

/** Objeto com que se interage dentro da masmorra. */
public final class Prop {
	public int id;
	public String type;
	public int room;
	public int x, y, z;
	public int hp;
	public int maxHp;
	public boolean solid;
	public int order;
	public int[] home;
	public int[] solution;
	public boolean reset;
	public String loot;
	public boolean mimic;
	public int slot;
	public int link = -1;
	public int pair = -1;

	Prop loot(String table) {
		loot = table;
		return this;
	}
}
