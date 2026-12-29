package dev.servidorsurvival.dungeon.gen;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Tipos de sala. `heat` é a intensidade: o gerador alterna picos e descansos. */
public record RoomKind(int heat, double weight, boolean last) {
	private static final Map<String, RoomKind> ALL = new LinkedHashMap<>();
	private static final Set<String> FIGHTS = Set.of("horda", "elite", "minichefe", "sobreviver", "totens", "defesa", "fenda", "ritual", "almas", "selo", "final", "chefe");

	static {
		add("entrada", 0, 0);
		add("campo", 0, 0);
		add("horda", 2, 10);
		add("elite", 3, 3);
		add("minichefe", 4, 0);
		add("sobreviver", 3, 3);
		add("totens", 3, 4);
		add("defesa", 3, 3);
		add("fenda", 3, 2);
		add("ritual", 3, 2);
		add("almas", 2, 2);
		add("armadilhas", 2, 3);
		add("sequencia", 0, 2);
		add("tochas", 0, 2);
		add("blocos", 0, 2);
		add("tesouro", 0, 0);
		add("segredo", 0, 0);
		add("fonte", -2, 0);
		add("mercador", -2, 0);
		add("altar", -1, 0);
		add("selo", 2, 0);
		ALL.put("final", new RoomKind(5, 0, true));
		ALL.put("chefe", new RoomKind(5, 0, true));
	}

	private static void add(String id, int heat, double weight) {
		ALL.put(id, new RoomKind(heat, weight, false));
	}

	public static RoomKind of(String id) {
		return ALL.get(id);
	}

	public static Set<String> ids() {
		return ALL.keySet();
	}

	public static boolean fight(String id) {
		return FIGHTS.contains(id);
	}
}
