package dev.servidorsurvival.firearm;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** É uma flecha para o jogo, e assim a Forja e os outros mods a reconhecem, mas o dano não muda com a distância e ela some ao bater. */
public final class Bullet extends AbstractArrow {
	private static final int LIFE_TICKS = 60;
	private static final double PELLET_KNOCKBACK = 0.09;

	private float damage;
	private boolean pellet;

	public Bullet(EntityType<? extends Bullet> type, Level level) {
		super(type, level);
	}

	Bullet(ServerLevel level, LivingEntity shooter, ItemStack weapon, ItemStack ammo, float damage, boolean pellet) {
		super(Firearms.bullet(), shooter, level, ammo, weapon);
		this.damage = damage;
		this.pellet = pellet;
	}

	@Override
	public void tick() {
		super.tick();

		if (!level().isClientSide() && tickCount > LIFE_TICKS) {
			discard();
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (!(level() instanceof ServerLevel level)) {
			return;
		}

		Entity target = hit.getEntity();
		Entity owner = getOwner();
		DamageSource source = level.damageSources().source(pellet ? Firearms.PELLET_DAMAGE : Firearms.BULLET_DAMAGE, this, owner == null ? this : owner);
		ItemStack weapon = getWeaponItem();
		float dealt = weapon == null ? damage : EnchantmentHelper.modifyDamage(level, weapon, target, source, damage);

		if (owner instanceof LivingEntity shooter) {
			shooter.setLastHurtMob(target);
		}

		if (isOnFire()) {
			target.igniteForSeconds(5);
		}

		if (target.hurtServer(level, source, dealt) && target instanceof LivingEntity living) {
			Vec3 movement = getDeltaMovement();

			if (pellet) {
				living.knockback(PELLET_KNOCKBACK, -movement.x, -movement.z, source, dealt);
			}

			doKnockback(living, source);
			EnchantmentHelper.doPostAttackEffectsWithItemSource(level, living, source, weapon);

			if (living instanceof Player && owner instanceof ServerPlayer shooter && living != shooter) {
				shooter.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.PLAY_ARROW_HIT_SOUND, 0));
			}
		}

		discard();
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		BlockState state = level().getBlockState(hit.getBlockPos());
		setSoundEvent(state.getSoundType().getHitSound());
		super.onHitBlock(hit);

		if (level() instanceof ServerLevel level) {
			Vec3 point = hit.getLocation();
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), point.x, point.y, point.z, 6, 0.05, 0.05, 0.05, 0.05);
			discard();
		}
	}

	@Override
	protected double getDefaultGravity() {
		return 0.015;
	}

	@Override
	protected boolean tryPickup(Player player) {
		return false;
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Firearms.ammo(Ammo.LIGHT));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putFloat("bullet_damage", damage);
		output.putBoolean("pellet", pellet);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		damage = input.getFloatOr("bullet_damage", 0);
		pellet = input.getBooleanOr("pellet", false);
	}
}
