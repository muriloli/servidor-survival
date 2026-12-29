package dev.servidorsurvival.forge;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.ForgeRules;
import dev.servidorsurvival.config.ForgeRules.Trigger;
import dev.servidorsurvival.firearm.FirearmItem;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Poderes que agem no golpe. As magias ficam com o Spell Engine e os atributos com {@link ForgeService}. */
public final class ForgeCombat {
	private static final String ECHO_TAG = "servidorsurvival.echo";
	/** Pouco mais que o tempo em que o alvo ignora um segundo golpe igual. */
	private static final int ECHO_DELAY_TICKS = 11;
	private static final int TICKS_PER_SECOND = 20;

	private static final Map<UUID, Integer> DEFENDED = new HashMap<>();
	private static final Queue<Echo> ECHOES = new ArrayDeque<>();
	private static boolean chaining;

	private record Echo(int tick, ServerPlayer player, AbstractArrow arrow, double speed) {
	}

	/** Um golpe de arma forjada, da conta do dano até o que acontece depois de acertar. */
	public record Strike(ServerPlayer attacker, LivingEntity target, DamageSource source, List<ForgeRules.Power> powers, float damage,
			boolean critical, boolean lightning) {
		public void land(ServerLevel level, float dealt) {
			if (dealt <= 0) {
				return;
			}

			if (critical) {
				burst(level, target, ParticleTypes.CRIT, 12);
			}

			if (lightning) {
				bolt(level, target.position().add(0, 6, 0), target.position());
				level.playSound(null, target.blockPosition(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.35f, 1.4f);
			}

			for (ForgeRules.Power power : powers) {
				if (power.trigger() != null) {
					after(level, power, dealt);
				}
			}
		}

		private void after(ServerLevel level, ForgeRules.Power power, float dealt) {
			switch (power.trigger()) {
				case LIFESTEAL -> attacker.heal((float) Math.min(dealt * power.amount(), power.limit()));
				case BURN -> target.igniteForSeconds((float) power.amount());
				case SLOW -> {
					target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, (int) (power.amount() * TICKS_PER_SECOND), 1), attacker);
					burst(level, target, ParticleTypes.SNOWFLAKE, 8);
				}
				case POISON -> target.addEffect(new MobEffectInstance(MobEffects.POISON, (int) (power.amount() * TICKS_PER_SECOND)), attacker);
				case CHAIN -> chain(level, power, dealt);
				case CRITICAL, EXECUTE, REVENGE, LONG_SHOT, LIGHTNING, DOUBLE_SHOT -> {
				}
			}
		}

		private void chain(ServerLevel level, ForgeRules.Power power, float dealt) {
			level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(power.limit()),
							other -> other != target && other instanceof Enemy && other.isAlive() && target.hasLineOfSight(other))
					.stream().min(Comparator.comparingDouble(target::distanceToSqr)).ifPresent(next -> {
						bolt(level, center(target), center(next));
						chaining = true;

						try {
							next.hurtServer(level, source, (float) (dealt * power.amount()));
						} finally {
							chaining = false;
						}
					});
		}
	}

	private ForgeCombat() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractArrow arrow && arrow.tickCount == 0 && arrow.getOwner() instanceof ServerPlayer player) {
				repeatLater(level, player, arrow);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(ForgeCombat::shootEchoes);
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> DEFENDED.remove(listener.player.getUUID()));
	}

	/** Nulo quando o golpe não veio de uma arma forjada. */
	public static @Nullable Strike strike(LivingEntity target, DamageSource source, float damage) {
		if (chaining || !(source.getEntity() instanceof ServerPlayer attacker) || attacker == target) {
			return null;
		}

		ItemStack weapon = source.getWeaponItem() == null ? attacker.getMainHandItem() : source.getWeaponItem();
		ForgeData data = ForgeItems.data(weapon);

		if (data.level() == 0) {
			return null;
		}

		List<ForgeRules.Power> powers = ForgeService.powers(ServidorSurvival.config().forge(), data);
		RandomSource random = attacker.getRandom();
		double multiplier = 1;
		double extra = 0;
		boolean critical = false;

		for (ForgeRules.Power power : powers) {
			if (power.trigger() == Trigger.LIGHTNING && power.happens(random.nextDouble())) {
				extra += power.amount();
			} else if (power.trigger() == Trigger.CRITICAL && power.happens(random.nextDouble())) {
				critical = true;
				multiplier += power.amount();
			} else if (strengthens(power, attacker, target)) {
				multiplier += power.amount();
			}
		}

		return new Strike(attacker, target, source, powers, (float) (damage * multiplier + extra), critical, extra > 0);
	}

	private static boolean strengthens(ForgeRules.Power power, ServerPlayer attacker, LivingEntity target) {
		return switch (power.trigger()) {
			case EXECUTE -> target.getHealth() <= target.getMaxHealth() * power.limit();
			case LONG_SHOT -> attacker.distanceTo(target) >= power.limit();
			case REVENGE -> attacker.level().getServer().getTickCount() - DEFENDED.getOrDefault(attacker.getUUID(), -100_000) <= power.limit() * TICKS_PER_SECOND;
			case null, default -> false;
		};
	}

	public static void defended(ServerPlayer player) {
		DEFENDED.put(player.getUUID(), player.level().getServer().getTickCount());
	}

	private static void repeatLater(ServerLevel level, ServerPlayer player, AbstractArrow arrow) {
		ItemStack weapon = arrow.getWeaponItem();

		if (weapon == null || arrow.entityTags().contains(ECHO_TAG)) {
			return;
		}

		boolean repeats = ForgeService.powers(ServidorSurvival.config().forge(), ForgeItems.data(weapon)).stream()
				.anyMatch(power -> power.trigger() == Trigger.DOUBLE_SHOT && power.happens(player.getRandom().nextDouble()));

		if (repeats) {
			copy(level, arrow).ifPresent(echo -> ECHOES.add(new Echo(level.getServer().getTickCount() + ECHO_DELAY_TICKS, player, echo, arrow.getDeltaMovement().length())));
		}
	}

	private static Optional<AbstractArrow> copy(ServerLevel level, AbstractArrow arrow) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		arrow.saveWithoutId(output);
		Entity created = arrow.getType().create(level, EntitySpawnReason.TRIGGERED);

		if (!(created instanceof AbstractArrow echo)) {
			return Optional.empty();
		}

		UUID uuid = echo.getUUID();
		echo.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
		echo.setUUID(uuid);
		echo.addTag(ECHO_TAG);
		echo.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
		return Optional.of(echo);
	}

	/** Sai para onde o jogador olha na hora do segundo tiro. */
	private static void shootEchoes(MinecraftServer server) {
		while (!ECHOES.isEmpty() && ECHOES.peek().tick() <= server.getTickCount()) {
			Echo echo = ECHOES.remove();
			ServerPlayer player = echo.player();

			if (player.isAlive() && !player.hasDisconnected() && player.level() == echo.arrow().level()) {
				Vec3 look = player.getLookAngle();
				echo.arrow().setPos(player.getX(), player.getEyeY() - 0.1, player.getZ());
				echo.arrow().setOwner(player);
				echo.arrow().shoot(look.x, look.y, look.z, (float) echo.speed(), 0);
				player.level().addFreshEntity(echo.arrow());

				if (echo.arrow().getWeaponItem() != null && echo.arrow().getWeaponItem().getItem() instanceof FirearmItem gun) {
					gun.playShot(player.level(), player, 0.6f);
				} else {
					player.level().playSound(null, player.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.8f, 1.3f);
				}
			}
		}
	}

	private static Vec3 center(Entity entity) {
		return entity.getBoundingBox().getCenter();
	}

	private static void burst(ServerLevel level, LivingEntity target, ParticleOptions particle, int count) {
		Vec3 center = center(target);
		level.sendParticles(particle, center.x, center.y, center.z, count, target.getBbWidth() / 2, target.getBbHeight() / 4, target.getBbWidth() / 2, 0.1);
	}

	/** Faíscas em zigue-zague: a posição do raio mostra de onde veio e onde caiu. */
	private static void bolt(ServerLevel level, Vec3 from, Vec3 to) {
		RandomSource random = level.getRandom();
		Vec3 start = from;
		int bends = 5;

		for (int i = 1; i <= bends; i++) {
			double spread = i == bends ? 0 : 0.7;
			Vec3 end = from.lerp(to, i / (double) bends).add((random.nextDouble() - 0.5) * spread, 0, (random.nextDouble() - 0.5) * spread);
			int steps = Math.max(2, (int) (start.distanceTo(end) * 6));

			for (int step = 0; step < steps; step++) {
				Vec3 point = start.lerp(end, step / (double) steps);
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z, 1, 0, 0, 0, 0);
			}

			start = end;
		}
	}
}
