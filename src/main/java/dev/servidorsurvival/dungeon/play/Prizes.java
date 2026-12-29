package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.DungeonRules;
import dev.servidorsurvival.dungeon.gen.Catalog;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.jspecify.annotations.Nullable;

/** Bênçãos, pactos, medalhas e o sorteio dos baús. */
final class Prizes {
	/** Quanto antes terminar, melhor o baú. O tempo nunca expulsa ninguém. */
	record Medal(String id, double share, int chests) {
	}

	private static final List<Medal> MEDALS = List.of(new Medal("ouro", 0.6, 3), new Medal("prata", 0.8, 2), new Medal("bronze", 1, 1));
	private static final int RARE = 3;

	private Prizes() {
	}

	static @Nullable Medal medal(double share) {
		return MEDALS.stream().filter(medal -> share <= medal.share).findFirst().orElse(null);
	}

	static void offerBlessing(Run run, Hunter hunter) {
		List<Choice.Option> options = run.rng.shuffle(run.catalog.blessings()).stream().limit(3)
				.map(perk -> Choice.Option.of(Say.plain(perk.name()), Say.plain(perk.text()), perk.icon(), () -> hunter.bless(perk.id()))).toList();
		run.askFirmly(hunter, Say.of("blessing.title"), Say.of("blessing.note"), options);
	}

	/** O pacto pesa sobre o grupo inteiro e aumenta o prêmio de todos. */
	static void offerPact(Run run, Hunter hunter) {
		List<Choice.Option> options = new ArrayList<>(run.rng.shuffle(run.catalog.pacts()).stream().filter(pact -> !pact.boss() || run.dungeon.type().boss != null).limit(2)
				.map(pact -> Choice.Option.of(Say.plain(pact.name()), Say.of("pact.text", pact.text(), pact.reward()), "", () -> seal(run, pact))).toList());
		options.add(Choice.Option.of(Say.of("pact.refuse"), () -> {
		}));
		run.askFirmly(hunter, Say.of("pact.title"), Say.of("pact.note"), options);
	}

	private static void seal(Run run, Catalog.Pact pact) {
		run.bonus += pact.reward();
		switch (pact.id()) {
			case "vidro" -> run.members().forEach(hunter -> hunter.armor *= 1.3);
			case "pressa" -> run.speedRate *= 1.2;
			case "multidao" -> run.countRate *= 1.3;
			case "sede" -> run.members().forEach(hunter -> hunter.flasks = Math.max(0, hunter.flasks - 1));
			case "tirano" -> run.bossRate *= 1.35;
			case "elite" -> run.eliteRate *= 2;
			default -> ServidorSurvival.LOGGER.warn("Pacto desconhecido: {}", pact.id());
		}
		run.message(Say.plain(pact.name()), Say.plain(pact.text()));
	}

	/** Baú que morde: aparece no lugar do baú de verdade. */
	static void mimic(Run run, Place place, Fixture chest) {
		Foe foe = run.spawn(Spawn.of("mimic").at(chest.center().add(0, -0.5, 0)).health(1.6).instant(), place);
		foe.mimic = true;
		foe.body.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CHEST));
		foe.body.setDropChance(EquipmentSlot.HEAD, 0);
		foe.body.setInvisible(true);
		foe.body.setCustomName(Say.of("mimic"));
		run.level.sendParticles(ParticleTypes.CLOUD, foe.x(), foe.y() + 0.8, foe.z(), 20, 0.5, 0.5, 0.5, 0.05);
		run.sound("roar", foe.at());
	}

	/** Sorteio com piedade: cada baú sem nada épico aumenta a chance do próximo. */
	static void give(Run run, Hunter hunter, int count, double luck) {
		List<DungeonRules.Tier> tiers = ServidorSurvival.config().dungeons().loot();
		List<ItemStack> found = new ArrayList<>();
		for (int k = 0; k < count; k++) {
			double boost = 1 + run.rank() * 0.45 + luck + run.bonus / 100.0 + hunter.pity * 0.25;
			DungeonRules.Tier tier = run.rng.weighted(tiers, option -> option.weight() * (tiers.indexOf(option) < 2 ? 1 : Math.pow(boost, tiers.indexOf(option) * 0.55)));
			hunter.pity = tiers.indexOf(tier) >= RARE ? 0 : hunter.pity + 1;
			ItemStack stack = make(run, run.rng.pick(tier.prizes()));
			if (!stack.isEmpty()) {
				found.add(stack);
			}
		}
		hunter.loot.addAll(found);
		run.board.found(hunter, found);
	}

	private static ItemStack make(Run run, DungeonRules.Prize prize) {
		Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(prize.item())).orElse(null);
		if (item == null) {
			ServidorSurvival.LOGGER.warn("Item desconhecido em dungeons.json: {}", prize.item());
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item == Items.ENCHANTED_BOOK ? Items.BOOK : item, run.rng.range(prize.min(), prize.max()));
		if (prize.enchant() <= 0) {
			return stack;
		}
		HolderLookup.RegistryLookup<Enchantment> enchantments = run.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		return EnchantmentHelper.enchantItem(run.level.getRandom(), stack, prize.enchant(), enchantments.getOrThrow(EnchantmentTags.ON_RANDOM_LOOT).stream());
	}

	static Component describe(ItemStack stack) {
		return stack.getCount() > 1 ? Say.of("loot.many", stack.getCount(), stack.getHoverName()) : stack.getHoverName();
	}
}
