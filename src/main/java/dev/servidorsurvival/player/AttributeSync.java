package dev.servidorsurvival.player;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/** Aplica no personagem os bônus de status, habilidades e classe. */
public final class AttributeSync {
	private AttributeSync() {
	}

	public static void apply(ServerPlayer player, PlayerProfile profile, GameConfig config) {
		removeAll(player);
		HealingAura.update(player, profile, config);
		HolySpells.update(player, profile, config);

		profile.statuses().forEach((id, level) -> config.status(id).ifPresent(status ->
				add(player, "status/" + id, status.effect(), Math.min(level, status.maxLevel()))));
		profile.skills().forEach(id -> config.skill(id).ifPresent(node -> addAll(player, "skill/" + id, node.effects())));
		config.classById(profile.classId()).ifPresent(type -> addAll(player, "class/" + type.id(), type.effects()));

		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	/** Atributos de mods ausentes são ignorados no jogo, então o aviso ao ligar é o que revela um erro de digitação. */
	public static void warnUnknownAttributes(GameConfig config) {
		Set<String> unknown = new HashSet<>();

		Stream.of(
				config.statuses().statuses().stream().map(status -> status.effect()),
				config.skills().nodes().stream().flatMap(node -> node.effects().stream()),
				config.classes().classes().stream().flatMap(type -> type.effects().stream())
		).flatMap(effects -> effects).filter(effect -> effect.attribute() != null).forEach(effect -> {
			operation(effect);

			if (find(effect).isEmpty()) {
				unknown.add(effect.attribute());
			}
		});

		if (!unknown.isEmpty()) {
			ServidorSurvival.LOGGER.warn("Atributos sem efeito, porque nenhum mod instalado os registra: {}", unknown);
		}
	}

	private static void addAll(ServerPlayer player, String source, List<Effect> effects) {
		for (int i = 0; i < effects.size(); i++) {
			add(player, source + "/" + i, effects.get(i), 1);
		}
	}

	private static void add(ServerPlayer player, String source, Effect effect, int multiplier) {
		if (effect.attribute() == null) {
			return;
		}

		find(effect).map(player::getAttribute).ifPresent(instance -> instance.addOrReplacePermanentModifier(
				new AttributeModifier(ServidorSurvival.id(source), effect.amount() * multiplier, operation(effect))));
	}

	private static void removeAll(ServerPlayer player) {
		BuiltInRegistries.ATTRIBUTE.listElements().forEach(attribute -> {
			AttributeInstance instance = player.getAttribute(attribute);

			if (instance != null) {
				instance.getModifiers().stream()
						.map(AttributeModifier::id)
						.filter(id -> id.getNamespace().equals(ServidorSurvival.MOD_ID))
						.toList()
						.forEach(instance::removeModifier);
			}
		});
	}

	private static Optional<Holder.Reference<Attribute>> find(Effect effect) {
		return BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(effect.attribute()));
	}

	private static AttributeModifier.Operation operation(Effect effect) {
		return effect.operation() == null
				? AttributeModifier.Operation.ADD_VALUE
				: AttributeModifier.Operation.valueOf(effect.operation().toUpperCase(Locale.ROOT));
	}
}
