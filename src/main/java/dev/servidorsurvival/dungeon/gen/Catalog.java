package dev.servidorsurvival.dungeon.gen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Tipos, raridades e regras das masmorras, lidos de `masmorras.json`. */
public record Catalog(List<Rarity> rarities, List<Affix> affixes, List<Perk> blessings, List<Pact> pacts, List<Trait> traits, Map<String, Mob> mobs, List<DungeonType> types) {
	public static final String RESOURCE = "/masmorras.json";
	private static final Set<String> BASIC = Set.of("comum", "incomum", "rara");

	/** Regra extra da masmorra. As marcadas com `boss` só saem onde há chefe. */
	public record Affix(String id, String name, String text, boolean boss) {
	}

	/** Bênção que vale só até sair da masmorra. */
	public record Perk(String id, String name, String icon, String text) {
	}

	/** Custo escolhido pelo grupo em troca de mais recompensa no baú final. */
	public record Pact(String id, String name, String text, int reward, boolean boss) {
	}

	public record Trait(String id, String name, String color, String text) {
	}

	/** Papel e força de cada mob na masmorra. O comportamento continua sendo o do jogo. */
	public record Mob(String role, double hp, double damage, double speed, int cost, String onHit, boolean own) {
	}

	private static final Gson GSON = new GsonBuilder().registerTypeAdapter(Mix.class, new Mix.Reader())
			.registerTypeAdapter(DungeonType.Decor.class, (JsonDeserializer<DungeonType.Decor>) (json, type, context) -> readDecor(json.getAsJsonArray())).create();

	private static DungeonType.Decor readDecor(JsonArray json) {
		List<String> blocks = new ArrayList<>();
		if (json.size() > 2) {
			JsonElement extra = json.get(2);
			if (extra.isJsonArray()) {
				extra.getAsJsonArray().forEach(block -> blocks.add(block.getAsString()));
			} else {
				blocks.add(extra.getAsString());
			}
		}
		return new DungeonType.Decor(json.get(0).getAsString(), json.get(1).getAsDouble(), List.copyOf(blocks));
	}

	public static Catalog load() {
		try (InputStream stream = Catalog.class.getResourceAsStream(RESOURCE); Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
			return GSON.fromJson(reader, Catalog.class);
		} catch (IOException e) {
			throw new IllegalStateException("Não foi possível ler " + RESOURCE, e);
		}
	}

	public DungeonType type(String id) {
		return types.stream().filter(type -> type.id.equals(id)).findFirst().orElse(null);
	}

	public Rarity rarity(String id) {
		return rarities.stream().filter(rarity -> rarity.id().equals(id)).findFirst().orElse(null);
	}

	/** As comuns param na rara. Da épica em diante, só as terras feitas para os portais. */
	public List<Rarity> raritiesOf(DungeonType type) {
		return rarities.stream().filter(r -> type.rarity != null ? r.id().equals(type.rarity) : BASIC.contains(r.id())).toList();
	}
}
