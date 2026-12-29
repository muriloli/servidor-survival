package dev.servidorsurvival.firearm;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** O botão esquerdo atira ou, sem tiros, recarrega. O direito mira. */
public final class FirearmItem extends Item {
	/** Tempo até os canos da gatling girarem na velocidade do tiro. */
	public static final int SPIN_UP_TICKS = 15;

	private static final int TICKS_PER_SHOT = 2;
	private static final int USE_DURATION = 72000;
	private static final double NETHERITE_BONUS = 1.15;
	private static final double GATLING_WEIGHT = -0.15;
	/** Valor do atributo de rapidez de quem não tem bônus nenhum. */
	private static final double NORMAL_HASTE = 100;

	private final Firearm firearm;
	private final double damage;

	FirearmItem(Firearm firearm, boolean netherite, Properties properties) {
		double damage = netherite ? Math.round(firearm.shot().damage() * NETHERITE_BONUS * 2) / 2.0 : firearm.shot().damage();
		super(properties(properties, firearm, netherite, damage));
		this.firearm = firearm;
		this.damage = damage;
	}

	private static Properties properties(Properties properties, Firearm firearm, boolean netherite, double damage) {
		ItemAttributeModifiers.Builder modifiers = ItemAttributeModifiers.builder();
		rangedAttribute("damage").ifPresent(attribute -> modifiers.add(attribute,
				new AttributeModifier(id("weapon_damage"), damage, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND));

		if (firearm == Firearm.IRON_GATLING) {
			modifiers.add(Attributes.MOVEMENT_SPEED,
					new AttributeModifier(id("weapon_weight"), GATLING_WEIGHT, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
		}

		properties.durability(netherite ? firearm.durability() * 2 : firearm.durability())
				.enchantable(netherite ? 15 : 10)
				.repairable(netherite ? Items.NETHERITE_INGOT : Items.IRON_INGOT)
				.component(Firearms.ROUNDS, 0)
				.component(DataComponents.USE_EFFECTS, new UseEffects(false, true, firearm.usingSpeed()))
				.attributes(modifiers.build());
		return netherite ? properties.fireResistant() : properties;
	}

	private static Identifier id(String path) {
		return ServidorSurvival.id(path);
	}

	/** Atributo do Ranged Weapon API, que é o mesmo das armas do Archers. Sem o mod, a arma usa os próprios números. */
	static Optional<Holder.Reference<Attribute>> rangedAttribute(String name) {
		return BuiltInRegistries.ATTRIBUTE.get(Identifier.fromNamespaceAndPath("ranged_weapon", name));
	}

	private static Optional<Double> rangedValue(LivingEntity shooter, String name) {
		return rangedAttribute(name).filter(attribute -> shooter.getAttributes().hasAttribute(attribute)).map(shooter::getAttributeValue);
	}

	public Firearm firearm() {
		return firearm;
	}

	private Item ammoItem() {
		return Firearms.ammo(firearm.magazine().ammo());
	}

	private ItemStack ammo() {
		return new ItemStack(ammoItem());
	}

	public static int rounds(ItemStack stack) {
		return stack.getOrDefault(Firearms.ROUNDS, 0);
	}

	public int reloadTicks(LivingEntity shooter) {
		double haste = rangedValue(shooter, "haste").orElse(NORMAL_HASTE);
		return Math.max(4, (int) Math.round(firearm.magazine().reloadTicks() * NORMAL_HASTE / Math.max(1, haste)));
	}

	/** O botão direito só mira. Quem atira e recarrega é o {@link FirearmTrigger}. */
	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}

		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	public static boolean isAiming(LivingEntity shooter) {
		return shooter.isUsingItem() && shooter.getUseItem().getItem() instanceof FirearmItem;
	}

	/** Sem balas para recarregar, avisa quantas faltam. */
	boolean canReload(Player player) {
		if (bulletsFor(player) > 0) {
			return true;
		}

		player.sendOverlayMessage(Component.translatable("servidorsurvival.firearm.no_ammo", firearm.automatic() ? 1 : firearm.magazine().bullets(), ammo().getHoverName()));
		return false;
	}

	/** Balas que esta recarga vai gastar. A gatling aceita um carregador incompleto, e as outras não. */
	private int bulletsFor(Player player) {
		int needed = firearm.magazine().bullets();

		if (player.hasInfiniteMaterials()) {
			return needed;
		}

		int carried = player.getInventory().clearOrCountMatchingItems(stack -> stack.is(ammoItem()), 0, player.inventoryMenu.getCraftSlots());
		return firearm.automatic() ? Math.min(needed, carried) : carried >= needed ? needed : 0;
	}

	/** Um tick da gatling com o gatilho apertado. */
	void spin(ServerLevel level, Player player, ItemStack stack, int elapsed) {
		if (elapsed >= SPIN_UP_TICKS && (elapsed - SPIN_UP_TICKS) % TICKS_PER_SHOT == 0) {
			fire(level, player, stack);
		}
	}

	void playReload(ServerLevel level, Player player, int elapsed, int total) {
		for (Firearm.Cue cue : firearm.cues()) {
			if (elapsed == (int) (cue.progress() * total)) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), Firearms.sound(firearm, cue.sound()), SoundSource.PLAYERS, 0.7f, cue.pitch());
			}
		}
	}

	void reload(ServerLevel level, Player player, ItemStack stack) {
		int bullets = bulletsFor(player);
		Firearm.Magazine magazine = firearm.magazine();

		// O encantamento Infinidade só conhece flechas, então a conta é feita como se a bala fosse uma.
		int spent = player.hasInfiniteMaterials() ? 0 : EnchantmentHelper.processAmmoUse(level, stack, new ItemStack(Items.ARROW), bullets);

		if (spent > 0) {
			player.getInventory().clearOrCountMatchingItems(item -> item.is(ammoItem()), spent, player.inventoryMenu.getCraftSlots());
		}

		stack.set(Firearms.ROUNDS, magazine.rounds() * bullets / magazine.bullets());
	}

	void fire(ServerLevel level, Player player, ItemStack stack) {
		Firearm.Shot shot = firearm.shot();
		float damage = (float) (rangedValue(player, "damage").orElse(this.damage) / shot.share());
		Vec3 look = player.getLookAngle();
		stack.set(Firearms.ROUNDS, rounds(stack) - 1);
		FirearmTrigger.announce(player, ServerPayloads.FirearmAction.SHOT, 0);
		float spread = isAiming(player) ? shot.spread() * firearm.aim().spread() : shot.spread();

		for (int i = 0; i < shot.pellets(); i++) {
			Projectile.spawnProjectile(new Bullet(level, player, stack, ammo(), damage, firearm.hitsTogether()), level, ammo(),
					bullet -> bullet.shoot(look.x, look.y, look.z, shot.speed(), spread));
		}

		playShot(level, player, firearm.automatic() ? 1 : 2);
		stack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
	}

	public void playShot(ServerLevel level, Player player, float volume) {
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), Firearms.sound(firearm, "fire"), SoundSource.PLAYERS, volume,
				firearm.shot().pitch() * (0.95f + level.getRandom().nextFloat() * 0.1f));
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return USE_DURATION;
	}

	/** Sem animação, o Spell Engine tomaria o botão direito para a primeira magia da Forja. */
	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.CROSSBOW;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
		Firearm.Magazine magazine = firearm.magazine();
		lines.accept(Component.translatable("servidorsurvival.firearm.loaded", rounds(stack), magazine.rounds()).withStyle(ChatFormatting.GRAY));
		lines.accept(Component.translatable("servidorsurvival.firearm.reload", magazine.bullets(), ammo().getHoverName(),
				String.format(Locale.forLanguageTag("pt-BR"), "%.1f", magazine.reloadTicks() / 20.0)).withStyle(ChatFormatting.GRAY));
	}
}
