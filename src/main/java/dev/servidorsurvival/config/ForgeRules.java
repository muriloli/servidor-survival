package dev.servidorsurvival.config;

import dev.servidorsurvival.forge.AuraMotion;
import dev.servidorsurvival.forge.ForgeTier;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

/** {@code weapons} é lido em ordem: vale o primeiro grupo que aceitar a arma. */
public record ForgeRules(List<Level> levels, List<Weapon> weapons, List<Power> powers, List<Drop> drops) {
	public record Level(double bonusPercent, long price, int level, String source) {
	}

	/**
	 * {@code items} aceita id ({@code minecraft:mace}), tag ({@code #minecraft:swords}) ou id com asterisco ({@code *:*_dagger}).
	 * {@code choices} tem uma lista de poderes para cada nível.
	 */
	public record Weapon(String id, List<String> items, String bonusName, List<String> bonusAttributes, List<List<String>> choices) {
		public Weapon {
			items = Checks.copy(items);
			bonusAttributes = Checks.copy(bonusAttributes);
			choices = Checks.copy(choices);
			Checks.require(choices.size() == ForgeTier.MAX_LEVEL && choices.stream().noneMatch(List::isEmpty),
					"forge.json: " + id + " precisa de opções nos " + ForgeTier.MAX_LEVEL + " níveis");
		}

		public boolean accepts(ItemStack stack) {
			String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
			return items.stream().anyMatch(item -> item.startsWith("#")
					? stack.is(TagKey.create(Registries.ITEM, Identifier.parse(item.substring(1))))
					: matches(item, id));
		}

		static boolean matches(String pattern, String id) {
			return id.matches(Pattern.quote(pattern).replace("*", "\\E.*\\Q"));
		}
	}

	/** Uma magia, um bônus de atributo ou um efeito de combate. O significado de {@code amount} e {@code limit} depende do gatilho. */
	public record Power(String id, String name, String description, AuraMotion motion, String spell, Effect effect, Trigger trigger,
			double chance, double amount, double limit) {
		public Power {
			Checks.require(name != null && description != null && motion != null, "forge.json: " + id + " precisa de name, description e motion");
			Checks.require(spell != null || effect != null || trigger != null, "forge.json: " + id + " precisa de spell, effect ou trigger");
			Checks.require(chance >= 0 && chance <= 1 && amount >= 0 && limit >= 0, "forge.json: números inválidos em " + id);
		}

		/** Sem chance escrita, acontece sempre. */
		public boolean happens(double roll) {
			return chance == 0 || roll < chance;
		}
	}

	public enum Trigger {
		/** Soma {@code amount} ao dano, como fração. */
		CRITICAL,
		/** Igual ao crítico, em alvo com a fração {@code limit} da vida ou menos. */
		EXECUTE,
		/** Igual ao crítico, nos {@code limit} segundos depois de bloquear com o escudo. */
		REVENGE,
		/** Igual ao crítico, em alvo a {@code limit} blocos ou mais. */
		LONG_SHOT,
		/** Soma {@code amount} pontos de dano com um raio. */
		LIGHTNING,
		/** Cura a fração {@code amount} do dano, até {@code limit} por golpe. */
		LIFESTEAL,
		/** Leva a fração {@code amount} do dano a outro monstro a até {@code limit} blocos. */
		CHAIN,
		/** Duram {@code amount} segundos. */
		BURN, SLOW, POISON,
		/** Repete a flecha logo em seguida. */
		DOUBLE_SHOT
	}

	/** {@code target} segue as quests: um id ou {@code #monsters}. Sem {@code dimension}, vale em todas. */
	public record Drop(ForgeTier tier, String target, String dimension, double chance, int week) {
		public Drop {
			Checks.require(tier != null && target != null, "forge.json: cada item de drops precisa de tier e target");
			Checks.require(chance > 0 && chance <= 1, "forge.json: chance de drops deve ficar entre 0 e 1");
		}
	}

	public ForgeRules {
		levels = Checks.copy(levels);
		weapons = Checks.copy(weapons);
		powers = Checks.copy(powers);
		drops = Checks.copy(drops);
		Checks.require(levels.size() == ForgeTier.MAX_LEVEL, "forge.json: levels precisa de " + ForgeTier.MAX_LEVEL + " níveis");
		Checks.require(levels.stream().allMatch(level -> level.price() >= 0 && level.bonusPercent() >= 0 && level.source() != null),
				"forge.json: price, bonusPercent e source são obrigatórios em levels");
		Checks.uniqueIds(powers, Power::id, "forge.json");
		Checks.uniqueIds(weapons, Weapon::id, "forge.json");

		List<String> known = powers.stream().map(Power::id).toList();

		for (Weapon weapon : weapons) {
			weapon.choices().stream().flatMap(List::stream).forEach(power ->
					Checks.require(known.contains(power), "forge.json: " + weapon.id() + " usa o poder " + power + ", que não existe"));
		}
	}

	public Level level(ForgeTier tier) {
		return levels.get(tier.ordinal());
	}

	public Optional<Weapon> weapon(ItemStack stack) {
		return stack.isEmpty() ? Optional.empty() : weapons.stream().filter(weapon -> weapon.accepts(stack)).findFirst();
	}

	public Optional<Power> power(String id) {
		return powers.stream().filter(power -> power.id().equals(id)).findFirst();
	}
}
