package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.ServidorSurvival;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Qual regra cada masmorra usa. */
final class Mechanics {
	private static final Map<String, Supplier<Mechanic>> ALL = new HashMap<>();

	static {
		LandMechanics.addTo(ALL);
		DeepMechanics.addTo(ALL);
		GiantMechanics.addTo(ALL);
	}

	private Mechanics() {
	}

	static Mechanic of(String id) {
		Supplier<Mechanic> maker = ALL.get(id);
		if (maker == null) {
			ServidorSurvival.LOGGER.warn("Masmorra com regra desconhecida: {}", id);
			return new Mechanic() {
			};
		}
		return maker.get();
	}

	static Set<String> known() {
		return ALL.keySet();
	}
}
