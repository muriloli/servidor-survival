package dev.servidorsurvival.progress;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.market.Deliveries;
import dev.servidorsurvival.market.ItemStorage;
import dev.servidorsurvival.market.Mailbox;
import dev.servidorsurvival.market.StoredItem;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.player.PlayerService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

public final class ProgressService {
	private ProgressService() {
	}

	public static void register() {
		Requests.on(ClientPayloads.BuyStatus.TYPE, ProgressService::buyStatus);
		Requests.on(ClientPayloads.UnlockSkill.TYPE, ProgressService::unlockSkill);
		Requests.on(ClientPayloads.ChooseClass.TYPE, ProgressService::chooseClass);
	}

	public static void resetSkills(ServerPlayer player) {
		Requests.execute(player, connection -> {
			ProgressStore.resetSkills(connection, ServidorSurvival.config(), player.getUUID(), Instant.now());
			return null;
		}, done -> finish(player, "skills_reset"));
	}

	private static void buyStatus(ServerPlayer player, ClientPayloads.BuyStatus request) {
		Requests.execute(player, connection -> {
			ProgressStore.buyStatus(connection, ServidorSurvival.config(), player.getUUID(), request.statusId(), Instant.now());
			return null;
		}, done -> finish(player, "status_bought"));
	}

	private static void unlockSkill(ServerPlayer player, ClientPayloads.UnlockSkill request) {
		Requests.execute(player, connection -> {
			ProgressStore.unlockSkill(connection, ServidorSurvival.config(), player.getUUID(), request.skillId());
			return null;
		}, done -> finish(player, "skill_unlocked"));
	}

	private static void chooseClass(ServerPlayer player, ClientPayloads.ChooseClass request) {
		GameConfig config = ServidorSurvival.config();
		UUID uuid = player.getUUID();
		ClassDefinition chosen = config.classById(request.classId()).orElse(null);

		if (chosen != null && !chosen.startingWeapons().isEmpty() && chosen.startingWeapon(request.weapon()).isEmpty()) {
			Requests.refuse(player, new Refusal("choose_weapon"));
			return;
		}

		List<StoredItem> items = chosen == null ? List.of() : startingItems(player, chosen, request.weapon());

		Requests.execute(player, connection -> {
			ClassDefinition type = ProgressStore.chooseClass(connection, config, uuid, request.classId());

			for (StoredItem item : items) {
				Mailbox.add(connection, uuid, item, "class_start", Instant.now());
			}

			return type;
		}, type -> {
			player.level().getServer().getPlayerList().broadcastSystemMessage(
					Component.translatable("servidorsurvival.class_chosen", player.getDisplayName(), type.name()), false);
			player.level().sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1, player.getZ(), 120, 0.6, 1, 0.6, 0.5);
			player.level().playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 1, 1);
			Deliveries.claim(player, remaining -> {
			});
			finish(player, "class_chosen");
		});
	}

	// Itens de um mod ausente ficam de fora, para a escolha de classe funcionar mesmo sem ele.
	private static List<StoredItem> startingItems(ServerPlayer player, ClassDefinition type, String weapon) {
		List<ClassDefinition.ItemGrant> grants = new ArrayList<>(type.startingItems());
		type.startingWeapon(weapon).ifPresent(chosen -> grants.addAll(List.of(new ClassDefinition.ItemGrant(chosen.item(), 1), chosen.ammo())));
		List<StoredItem> items = new ArrayList<>();

		for (ClassDefinition.ItemGrant grant : grants) {
			BuiltInRegistries.ITEM.getOptional(Identifier.parse(grant.item())).ifPresentOrElse(
					item -> items.add(ItemStorage.store(new ItemStack(item, grant.count()), player.registryAccess())),
					() -> ServidorSurvival.LOGGER.warn("Item inicial da classe {} não existe: {}", type.id(), grant.item()));
		}

		return items;
	}

	private static void finish(ServerPlayer player, String notice) {
		Requests.succeed(player, notice);
		PlayerService.sync(player);
	}
}
