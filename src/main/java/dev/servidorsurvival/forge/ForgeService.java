package dev.servidorsurvival.forge;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.ForgeRules;
import dev.servidorsurvival.market.Deliveries;
import dev.servidorsurvival.market.MarketService;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.player.AttributeSync;
import dev.servidorsurvival.player.PlayerService;
import dev.servidorsurvival.quest.QuestTracker;
import dev.servidorsurvival.season.SeasonService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Evolui armas: confere tudo, cobra o núcleo e as moedas e grava o poder escolhido no item. */
public final class ForgeService {
	private ForgeService() {
	}

	public static void register() {
		ForgeItems.register();
		ForgeCombat.register();
		SpellBooks.register();
		Requests.on(ClientPayloads.ForgeWeapon.TYPE, ForgeService::forge);
		Requests.on(ClientPayloads.ForgeMotion.TYPE, ForgeService::changeMotion);
		ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, previous, next) -> {
			if (slot == EquipmentSlot.MAINHAND && entity instanceof ServerPlayer player) {
				applyBonuses(player);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer && entity.level() instanceof ServerLevel level) {
				dropCores(level, entity);
			}
		});
	}

	private static void forge(ServerPlayer player, ClientPayloads.ForgeWeapon request) {
		ForgeRules rules = ServidorSurvival.config().forge();
		Inventory inventory = player.getInventory();
		ItemStack weapon = weaponAt(player, request.slot(), request.item());
		ForgeData data = ForgeItems.data(weapon);
		ForgeRules.Weapon group = rules.weapon(weapon).orElse(null);

		if (weapon.isEmpty() || weapon.getCount() != 1 || data.level() != request.level() - 1) {
			Requests.refuse(player, new Refusal("item_changed"));
			return;
		} else if (group == null) {
			Requests.refuse(player, new Refusal("forge_not_a_weapon"));
			return;
		} else if (data.level() >= ForgeTier.MAX_LEVEL) {
			Requests.refuse(player, new Refusal("forge_maxed"));
			return;
		} else if (!group.choices().get(data.level()).contains(request.power())) {
			Requests.refuse(player, new Refusal("unknown_option"));
			return;
		}

		ForgeTier tier = ForgeTier.ofLevel(request.level());
		ItemStack core = new ItemStack(ForgeItems.core(tier));

		if (!MarketService.removeExactly(inventory, core)) {
			Requests.refuse(player, new Refusal("forge_missing_core", core.getHoverName()));
			return;
		}

		ItemStack taken = weapon.copy();
		inventory.setItem(request.slot(), ItemStack.EMPTY);

		Requests.execute(player, connection -> {
			ForgeStore.pay(connection, player.getUUID(), rules.level(tier), Instant.now());
			return data.with(request.power());
		}, forged -> {
			taken.set(ForgeItems.DATA, forged);
			SpellContainers.refresh(taken, spells(rules, forged));
			putBack(player, request.slot(), taken);
			Deliveries.save(player);
			PlayerService.sync(player);
			player.level().playSound(null, player.blockPosition(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 1, 0.8f + 0.08f * forged.level());
			Requests.succeed(player, "forged", tier.displayName(), rules.power(request.power()).map(ForgeRules.Power::name).orElse(request.power()));
		}, () -> {
			putBack(player, request.slot(), taken);
			Deliveries.giveBack(player, core);
		});
	}

	private static void changeMotion(ServerPlayer player, ClientPayloads.ForgeMotion request) {
		ItemStack weapon = weaponAt(player, request.slot(), request.item());
		ForgeData data = ForgeItems.data(weapon);

		if (request.motion() < 0 || request.motion() >= data.level()) {
			Requests.refuse(player, new Refusal("item_changed"));
			return;
		}

		weapon.set(ForgeItems.DATA, data.withMotion(request.motion()));
		player.getInventory().setChanged();
	}

	private static ItemStack weaponAt(ServerPlayer player, int slot, Identifier item) {
		if (player.isDeadOrDying() || slot < 0 || slot >= player.getInventory().getNonEquipmentItems().size()) {
			return ItemStack.EMPTY;
		}

		ItemStack stack = player.getInventory().getItem(slot);
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(item) ? stack : ItemStack.EMPTY;
	}

	/** Volta ao mesmo espaço quando ele continua livre; senão segue o caminho das outras devoluções. */
	private static void putBack(ServerPlayer player, int slot, ItemStack stack) {
		boolean present = !player.hasDisconnected() && !player.isDeadOrDying() && !player.isRemoved();

		if (present && player.getInventory().getItem(slot).isEmpty()) {
			player.getInventory().setItem(slot, stack);
		} else {
			Deliveries.giveBack(player, stack);
		}
	}

	/** Bônus e magias valem só com a arma na mão principal, e seguem a configuração atual. */
	public static void applyBonuses(ServerPlayer player) {
		ForgeRules rules = ServidorSurvival.config().forge();
		ItemStack weapon = player.getMainHandItem();
		ForgeData data = ForgeItems.data(weapon);
		List<Effect> effects = new ArrayList<>();

		if (data.level() > 0) {
			double bonus = rules.level(ForgeTier.ofLevel(data.level())).bonusPercent() / 100;
			rules.weapon(weapon).ifPresent(group -> group.bonusAttributes().forEach(attribute ->
					effects.add(new Effect(attribute, "add_multiplied_total", null, bonus))));
			powers(rules, data).stream().map(ForgeRules.Power::effect).filter(Objects::nonNull).forEach(effects::add);
			SpellContainers.refresh(weapon, spells(rules, data));
		}

		AttributeSync.applyWeapon(player, effects);
	}

	/** Poder retirado da configuração deixa de valer, mas continua gravado na arma. */
	static List<ForgeRules.Power> powers(ForgeRules rules, ForgeData data) {
		return data.powers().stream().flatMap(id -> rules.power(id).stream()).toList();
	}

	private static List<String> spells(ForgeRules rules, ForgeData data) {
		return powers(rules, data).stream().map(ForgeRules.Power::spell).filter(Objects::nonNull).toList();
	}

	private static void dropCores(ServerLevel level, LivingEntity entity) {
		String dimension = level.dimension().identifier().toString();

		for (ForgeRules.Drop drop : ServidorSurvival.config().forge().drops()) {
			boolean here = drop.dimension() == null || drop.dimension().equals(dimension);

			if (here && SeasonService.week() >= drop.week() && QuestTracker.matchesEntity(drop.target(), entity) && level.getRandom().nextDouble() < drop.chance()) {
				entity.spawnAtLocation(level, new ItemStack(ForgeItems.core(drop.tier())));
			}
		}
	}
}
