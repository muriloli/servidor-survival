package dev.servidorsurvival.player;

import com.mojang.math.Transformation;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.clan.ClanDirectory;
import dev.servidorsurvival.mixin.BlockDisplayAccessor;
import dev.servidorsurvival.mixin.DisplayAccessor;
import dev.servidorsurvival.mixin.ItemDisplayAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.casting.SpellCaster;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * As quatro habilidades do Livro de Heiter. O Spell Engine cuida da tecla, do tempo de conjuração e da recarga;
 * o que elas fazem e o que aparece na tela fica aqui, no servidor.
 */
public final class HolyAbilities {
	private static final String EFFECT_TAG = "servidorsurvival_fx";
	/** A espada recua um pouco antes de cair. */
	private static final int WINDUP_TICKS = 4;
	private static final int SWING_TICKS = 10;
	private static final double SLAM_LENGTH = 9;
	private static final double SLAM_WIDTH = 1.8;
	private static final Identifier ROOTED = id("holy_rooted");
	private static final Quaternionf POINT_DOWN = new Quaternionf().rotateZ((float) Math.toRadians(135));
	/** Brilho dourado. A poeira colorida escurece à noite, e este não. */
	private static final SimpleParticleType GOLD = ParticleTypes.WAX_ON;

	/** Efeitos em andamento. Cada um devolve falso quando acaba. Só a thread do servidor usa. */
	private static final List<BooleanSupplier> TASKS = new ArrayList<>();
	/** Efeitos criados durante a volta de {@link #TASKS}, que não pode mudar enquanto é percorrida. */
	private static final List<BooleanSupplier> TASKS_TO_ADD = new ArrayList<>();
	private static final Set<UUID> LIVE = new HashSet<>();
	private static final Map<UUID, Stance> STANCES = new HashMap<>();
	private static final Map<UUID, HeldSword> RAISED_SWORDS = new HashMap<>();
	/** Quem está no meio do golpe do Julgamento. */
	private static final Set<UUID> SWINGING = new HashSet<>();

	/** Quem está conjurando o Julgamento ou o Santuário, com as asas abertas. */
	private record Stance(String spell, Wings wings, int[] age) {
	}

	private HolyAbilities() {
	}

	public static void register() {
		SpellHandlers.registerCustomDelivery(id("smite"), (level, spell, caster, targets, context, location) -> run(caster, HolyAbilities::smite));
		SpellHandlers.registerCustomDelivery(id("pulso_sagrado"), (level, spell, caster, targets, context, location) -> run(caster, HolyAbilities::pulse));
		SpellHandlers.registerCustomDelivery(id("julgamento"), (level, spell, caster, targets, context, location) -> run(caster, HolyAbilities::judgement));
		// O Santuário age enquanto é segurado, a cada tick.
		SpellHandlers.registerCustomDelivery(id("santuario"), (level, spell, caster, targets, context, location) -> true);

		ServerLifecycleEvents.SERVER_STARTING.register(server -> clear());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STANCES.values().forEach(stance -> stance.wings().remove());
			RAISED_SWORDS.values().forEach(HeldSword::remove);
			clear();
		});
		// Uma imagem que sobrou de um desligamento no meio do efeito some ao ser carregada.
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(EFFECT_TAG) && !LIVE.contains(entity.getUUID())) {
				TASKS_TO_ADD.add(() -> {
					entity.discard();
					return false;
				});
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> LIVE.remove(entity.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(HolyAbilities::tick);
	}

	private static void clear() {
		TASKS.clear();
		TASKS_TO_ADD.clear();
		LIVE.clear();
		STANCES.clear();
		RAISED_SWORDS.clear();
		SWINGING.clear();
	}

	private interface Ability {
		void use(ServerPlayer player);
	}

	private static boolean run(LivingEntity caster, Ability ability) {
		if (caster instanceof ServerPlayer player) {
			ability.use(player);
		}

		return true;
	}

	// ---- Smite ----

	private static void smite(ServerPlayer player) {
		Vec3 target = aim(player, 24);
		fallingSword(player, target, 4.2f, 12, 4, () -> strike(player, target, 4, 1.3, 0.5));
	}

	// ---- Pulso sagrado ----

	private static void pulse(ServerPlayer player) {
		Vec3 center = player.position();
		double radius = 5;

		for (LivingEntity target : around(player.level(), center, radius)) {
			if (ally(player, target)) {
				heal(target, (float) (2 + power(player) * 0.4));
			} else if (harmable(player, target)) {
				// 1 junto do jogador, quase 0 na borda.
				double closeness = Math.max(0.15, 1 - target.position().distanceTo(center) / radius);
				hurt(player, target, power(player) * 1.4 * closeness);
				Vec3 away = target.position().subtract(center).multiply(1, 0, 1);
				away = away.lengthSqr() < 0.01 ? player.getLookAngle().multiply(1, 0, 1).normalize() : away.normalize();
				target.setDeltaMovement(away.x * 2.2 * closeness, 0.25 + 0.55 * closeness, away.z * 2.2 * closeness);
				target.hurtMarked = true;
			}
		}

		sound(player, SoundEvents.BEACON_POWER_SELECT, 1.5f, 1.4f);
		ring(player.level(), center.add(0, 0.2, 0), radius, 8);
		ring(player.level(), center.add(0, 0.9, 0), radius * 0.7, 10);
		sigil(player.level(), center.add(0, 0.06, 0), radius, 24);
		beam(player.level(), center, 1.2f, 3, 14);
		Wings wings = new Wings(player, 1, 0.5f, 1.35);
		int[] age = {0};
		TASKS_TO_ADD.add(() -> {
			if (++age[0] > 44 || !player.isAlive() || player.hasDisconnected()) {
				wings.remove();
				return false;
			}

			wings.follow(age[0], false);
			return true;
		});
	}

	// ---- Julgamento ----

	/** A espada erguida nas mãos desce até deitar no chão e atinge tudo o que estiver na linha da lâmina. */
	private static void judgement(ServerPlayer player) {
		UUID id = player.getUUID();
		HeldSword held = RAISED_SWORDS.remove(id);
		HeldSword sword = held != null ? held : new HeldSword(player);
		Stance stance = STANCES.remove(id);
		SWINGING.add(id);
		int[] age = {0};
		// O balanço do braço também vira o corpo para onde o jogador olha.
		player.swing(InteractionHand.MAIN_HAND, true);
		sound(player, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4f, 0.5f);
		TASKS_TO_ADD.add(() -> {
			int tick = ++age[0];
			boolean over = tick > SWING_TICKS + 20 || !player.isAlive() || player.hasDisconnected();

			if (stance != null) {
				stance.wings().follow(41 + tick, false);
			}

			if (tick <= SWING_TICKS) {
				sword.follow(player.getYRot());
			}

			// Um movimento inteiro de cada vez: mandar a posição a cada tick deixava a queda tremida.
			if (tick == 1) {
				sword.swing(HeldSword.BACK, WINDUP_TICKS);
			} else if (tick == WINDUP_TICKS) {
				sword.swing(HeldSword.DOWN, SWING_TICKS - WINDUP_TICKS);
			}

			if (tick == SWING_TICKS && !over) {
				slam(player);
			}

			if (over) {
				sword.remove();

				if (stance != null) {
					stance.wings().remove();
				}

				SWINGING.remove(id);
				root(player, false);
			}

			return !over;
		});
	}

	private static void slam(ServerPlayer player) {
		ServerLevel level = player.level();
		double yaw = Math.toRadians(player.getYRot());
		Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 side = new Vec3(forward.z, 0, -forward.x);
		Vec3 start = player.position();

		for (LivingEntity target : around(level, start.add(forward.scale(SLAM_LENGTH / 2)), SLAM_LENGTH / 2 + 3)) {
			Vec3 offset = target.position().subtract(start);
			double along = offset.dot(forward);
			double across = Math.abs(offset.dot(side));

			if (along > -0.5 && along < SLAM_LENGTH + 0.5 && across < SLAM_WIDTH && Math.abs(offset.y) < 3 && harmable(player, target)) {
				hurt(player, target, power(player) * 3);
				target.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1), player);
				Vec3 push = side.scale(Math.signum(offset.dot(side)) * 0.5);
				target.setDeltaMovement(push.x, 0.45, push.z);
				target.hurtMarked = true;
			}
		}

		// O estrago corre pela linha da lâmina. É só imagem: nenhum bloco do mundo muda.
		for (int step = 1; step <= SLAM_LENGTH; step++) {
			Vec3 point = start.add(forward.scale(step));

			for (int way = -1; way <= 1; way += 2) {
				double distance = 0.7 + 0.35 * (step % 3);
				debris(level, point.add(side.scale(way * distance)), side.scale(way), 0.45f + 0.12f * (step % 3), 1 + step / 3);
			}

			groundParticles(level, point, 14, 0.6);
			level.sendParticles(ParticleTypes.CLOUD, point.x, point.y + 0.2, point.z, 3, 0.5, 0.1, 0.5, 0.04);
		}

		Vec3 tip = start.add(forward.scale(SLAM_LENGTH - 1));
		ring(level, tip.add(0, 0.15, 0), 3, 7);
		streaks(level, tip.add(0, 0.4, 0), 12, 4.5);
		streaks(level, start.add(forward.scale(3)).add(0, 0.4, 0), 8, 3);
		level.sendParticles(ParticleTypes.EXPLOSION, tip.x, tip.y + 0.5, tip.z, 2, 0.6, 0.2, 0.6, 0);
		sound(level, tip, SoundEvents.GENERIC_EXPLODE.value(), 1, 0.8f);
		sound(level, tip, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.6f, 1.4f);
	}

	// ---- O que acontece enquanto o botão está apertado ----

	private static void tick(MinecraftServer server) {
		TASKS.addAll(TASKS_TO_ADD);
		TASKS_TO_ADD.clear();
		TASKS.removeIf(task -> !task.getAsBoolean());

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			String spell = casting(player);
			Stance stance = STANCES.get(player.getUUID());

			if (stance != null && !stance.spell().equals(spell)) {
				end(player, stance);
				stance = null;
			}

			if (spell == null || SWINGING.contains(player.getUUID())) {
				continue;
			}

			if (stance == null) {
				stance = new Stance(spell, spell.equals("julgamento") ? new Wings(player, 2, 0.68f, 1.35) : new Wings(player, 1, 0.55f, 0.95), new int[1]);
				STANCES.put(player.getUUID(), stance);
				root(player, true);
			}

			int age = stance.age()[0]++;
			stance.wings().follow(age, spell.equals("santuario"));

			if (spell.equals("julgamento")) {
				RAISED_SWORDS.computeIfAbsent(player.getUUID(), id -> new HeldSword(player)).follow(player.yBodyRot);

				// Anéis de luz se abrem aos pés durante a carga, um acima do outro.
				if (age % 10 == 4) {
					ring(player.level(), player.position().add(0, 0.15 + age % 20 * 0.03, 0), 1.6 + age * 0.03, 10);
				}

				if (age % 4 == 0) {
					player.level().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 0.2, player.getZ(), 3, 1, 0.1, 1, 0.08);
				}
			} else {
				pray(player, age);
			}
		}

		// Quem saiu do servidor no meio da conjuração.
		STANCES.keySet().removeIf(id -> {
			if (server.getPlayerList().getPlayer(id) != null) {
				return false;
			}

			STANCES.get(id).wings().remove();
			HeldSword sword = RAISED_SWORDS.remove(id);

			if (sword != null) {
				sword.remove();
			}

			return true;
		});
	}

	/** O nome da habilidade de postura que o jogador está conjurando, ou nulo. */
	private static String casting(ServerPlayer player) {
		if (!player.isAlive() || !((Object) player instanceof SpellCaster.Entity caster)) {
			return null;
		}

		SpellCast.Process process = caster.getSpellCastProcess();

		if (process == null || !process.id().getNamespace().equals(ServidorSurvival.MOD_ID)) {
			return null;
		}

		String path = process.id().getPath();
		return path.equals("julgamento") || path.equals("santuario") ? path : null;
	}

	private static void end(ServerPlayer player, Stance stance) {
		stance.wings().remove();
		STANCES.remove(player.getUUID());
		HeldSword sword = RAISED_SWORDS.remove(player.getUUID());

		if (sword != null) {
			sword.remove();
		}

		root(player, false);
	}

	/** Sem pulo enquanto conjura: o andar já é travado pela própria magia. */
	private static void root(ServerPlayer player, boolean rooted) {
		AttributeInstance jump = player.getAttribute(Attributes.JUMP_STRENGTH);

		if (jump == null) {
			return;
		}

		jump.removeModifier(ROOTED);

		if (rooted) {
			jump.addTransientModifier(new AttributeModifier(ROOTED, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	private static void pray(ServerPlayer player, int age) {
		if (age % 10 != 0) {
			return;
		}

		for (LivingEntity target : around(player.level(), player.position(), 10)) {
			if (!ally(player, target)) {
				continue;
			}

			// Dois corações por segundo.
			heal(target, 2);
			target.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 800, 0), player);
			target.addEffect(new MobEffectInstance(MobEffects.SATURATION, 800, 0), player);
		}

		ring(player.level(), player.position().add(0, 0.2, 0), 10, 9);

		if (age % 50 == 0) {
			sigil(player.level(), player.position().add(0, 0.06, 0), 10, 50);
			beam(player.level(), player.position(), 1, 4, 30);
		}

		sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.4f, 0.8f);
		player.level().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.5, player.getZ(), 8, 0.3, 1, 0.3, 0.03);
	}

	// ---- Alvos e dano ----

	private static double power(ServerPlayer player) {
		return BuiltInRegistries.ATTRIBUTE.get(Identifier.parse("spell_power:healing"))
				.map(attribute -> Math.max(4, player.getAttributeValue(attribute))).orElse(4.0);
	}

	private static List<LivingEntity> around(ServerLevel level, Vec3 center, double radius) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
				entity -> entity.isAlive() && !entity.isSpectator() && entity.position().distanceToSqr(center) <= radius * radius);
	}

	private static boolean ally(ServerPlayer caster, LivingEntity target) {
		if (target == caster || caster.isAlliedTo(target)) {
			return true;
		}

		if (target instanceof TamableAnimal pet && pet.getOwnerReference() != null) {
			UUID owner = pet.getOwnerReference().getUUID();
			return owner.equals(caster.getUUID()) || sameClan(caster, owner);
		}

		return target instanceof ServerPlayer && sameClan(caster, target.getUUID());
	}

	private static boolean sameClan(ServerPlayer caster, UUID other) {
		return ClanDirectory.of(caster.getUUID()).map(clan -> clan.member(other).isPresent()).orElse(false);
	}

	private static boolean harmable(ServerPlayer caster, LivingEntity target) {
		if (ally(caster, target) || target instanceof ArmorStand || target instanceof AbstractVillager) {
			return false;
		}

		return !(target instanceof ServerPlayer other) || caster.canHarmPlayer(other);
	}

	private static void heal(LivingEntity target, float amount) {
		if (target.getHealth() < target.getMaxHealth()) {
			target.heal(amount);
			((ServerLevel) target.level()).sendParticles(ParticleTypes.HEART, target.getX(), target.getY() + 2, target.getZ(), 2, 0.3, 0.2, 0.3, 0);
		}
	}

	private static void hurt(ServerPlayer player, LivingEntity target, double amount) {
		target.invulnerableTime = 0;
		target.hurtServer(player.level(), player.damageSources().indirectMagic(player, player), (float) amount);
	}

	private static List<LivingEntity> strike(ServerPlayer player, Vec3 center, double radius, double coefficient, double knockback) {
		List<LivingEntity> hit = new ArrayList<>();

		for (LivingEntity target : around(player.level(), center, radius)) {
			if (harmable(player, target)) {
				hurt(player, target, power(player) * coefficient);
				target.knockback(knockback, center.x - target.getX(), center.z - target.getZ(), player.damageSources().magic(), 0);
				target.hurtMarked = true;
				hit.add(target);
			}
		}

		return hit;
	}

	/** O ponto para onde o jogador olha: um ser vivo, um bloco, ou o fim do alcance. */
	private static Vec3 aim(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition();
		HitResult block = player.pick(range, 1, false);
		Vec3 end = block.getType() == HitResult.Type.MISS ? eye.add(player.getLookAngle().scale(range)) : block.getLocation();
		var entity = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
				target -> target instanceof LivingEntity && !target.isSpectator(), eye.distanceToSqr(end));
		return entity != null ? entity.getEntity().position() : end;
	}

	// ---- Visual ----

	/** A espada desce girando um pouco, crava no chão e levanta o círculo, o anel, a coluna de luz e os cristais. */
	private static void fallingSword(ServerPlayer player, Vec3 target, float size, int height, double radius, Runnable impact) {
		ServerLevel level = player.level();
		float yaw = player.getYRot();
		// Do centro à ponta há 0,66 vezes o tamanho; a ponta entra um pouco no chão.
		double rest = size * 0.55;
		Display.ItemDisplay sword = sword(level, target.add(0, rest + height, 0), size, yaw);
		int fall = 8;
		int[] age = {0};
		sigil(level, target.add(0, 0.06, 0), radius, fall + 24);
		sound(level, target, SoundEvents.BEACON_ACTIVATE, 1, 1.8f);
		TASKS_TO_ADD.add(() -> {
			int tick = ++age[0];

			if (tick <= fall) {
				double progress = (double) tick / fall;
				double y = rest + height * (1 - progress * progress);
				sword.setPos(target.x, target.y + y, target.z);
				level.sendParticles(ParticleTypes.END_ROD, target.x, target.y + y, target.z, 8, size * 0.05, size * 0.4, size * 0.05, 0.01);
			}

			if (tick == fall) {
				impact.run();
				explode(level, target, radius, size);
				sound(level, target, SoundEvents.ANVIL_LAND, 0.7f, 0.6f);
				sound(level, target, SoundEvents.TRIDENT_THUNDER.value(), 0.6f, 1.5f);
			}

			if (tick > fall + 28) {
				dissolve(level, target, target.add(0, rest + size * 0.65, 0), 16);
				sword.discard();
				return false;
			}

			return true;
		});
	}

	private static Display.ItemDisplay sword(ServerLevel level, Vec3 position, float size, float yaw) {
		Display.ItemDisplay display = display(level, position, "holy_sword");
		display.setYRot(yaw);
		transform(display, new Transformation(new Vector3f(0, size * 0.398f, 0), POINT_DOWN, new Vector3f(size, size, size * 0.6f), new Quaternionf()), 0);
		level.addFreshEntity(display);
		return display;
	}

	/** A espada presa nas mãos: gira junto com os braços, em volta dos ombros. */
	private static final class HeldSword {
		/** Um pouco além de deitada, para a lâmina chegar ao chão. */
		private static final float DOWN = 97;
		private static final float BACK = -14;
		private static final float SIZE = 6.8f;
		private static final Quaternionf BLADE_UP = new Quaternionf().rotateY((float) Math.toRadians(65)).rotateZ((float) Math.toRadians(-45));

		private final ServerPlayer player;
		private final Display.ItemDisplay display;
		private int age;
		private float angle;

		HeldSword(ServerPlayer player) {
			this.player = player;
			display = display(player.level(), player.position(), "holy_sword");
			display.setYRot(player.yBodyRot);
			pose(0, 0.05f, 0);
			player.level().addFreshEntity(display);
			sound(player, SoundEvents.BEACON_ACTIVATE, 1, 1.6f);
		}

		void follow(float yaw) {
			Vec3 position = player.position();
			display.setPos(position.x, position.y, position.z);
			display.setYRot(yaw);

			// Cresce no começo da carga.
			if (++age == 2) {
				pose(0, 1, 14);
			}
		}

		/** {@code angle} vai de {@link #BACK} até {@link #DOWN}, e 0 é em pé. O cliente faz o caminho entre um e outro. */
		void swing(float angle, int ticks) {
			pose(angle, 1, ticks);
		}

		private void pose(float angle, float grown, int ticks) {
			float radians = (float) Math.toRadians(angle);
			float size = SIZE * grown;
			Quaternionf rotation = new Quaternionf().rotateX(radians).mul(BLADE_UP);
			this.angle = angle;
			// O cabo é o centro do modelo.
			transform(display, new Transformation(hands(radians), rotation, new Vector3f(size, size, size * 0.6f), new Quaternionf()), ticks);
		}

		/** As mãos ficam a um braço de distância dos ombros. */
		private static Vector3f hands(float radians) {
			return new Vector3f(0, 1.35f + 0.65f * (float) Math.cos(radians), 0.1f + 0.65f * (float) Math.sin(radians));
		}

		void remove() {
			float radians = (float) Math.toRadians(angle);
			Vector3f blade = new Vector3f(0, (float) Math.cos(radians), (float) Math.sin(radians)).mul(SIZE * 1.1f);
			Vector3f hands = hands(radians);
			dissolve(player.level(), inWorld(display, hands), inWorld(display, blade.add(hands)), 24);
			display.discard();
		}
	}

	/** Círculo, anel de choque, coluna de luz, cristais e pedaços do chão. */
	private static void explode(ServerLevel level, Vec3 center, double radius, float size) {
		ring(level, center.add(0, 0.15, 0), radius * 1.25, 8);
		ring(level, center.add(0, 0.5, 0), radius * 0.8, 12);
		beam(level, center, size * 0.3f, size * 1.2f, 12);
		int shards = (int) (radius * 3);

		for (int i = 0; i < shards; i++) {
			double angle = Math.PI * 2 * i / shards;
			double distance = radius * (i % 2 == 0 ? 0.85 : 0.55);
			shard(level, center.add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), (float) angle, 0.5f + size * (i % 2 == 0 ? 0.1f : 0.05f));
		}

		for (int i = 0; i < 10; i++) {
			double angle = Math.PI * 2 * i / 10 + 0.3;
			Vec3 out = new Vec3(Math.cos(angle), 0, Math.sin(angle));
			debris(level, center.add(out.scale(radius * 0.35)), out, 0.4f + 0.1f * (i % 3), 1);
		}

		groundParticles(level, center, (int) (radius * 50), radius * 0.4);
		streaks(level, center.add(0, 0.4, 0), 10, radius);
		level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y + 0.5, center.z, 4, radius / 3, 0.2, radius / 3, 0);
		level.sendParticles(GOLD, center.x, center.y + 0.5, center.z, (int) (radius * 12), radius / 2, 0.8, radius / 2, 0);
		level.sendParticles(ParticleTypes.END_ROD, center.x, center.y + 0.5, center.z, (int) (radius * 10), 0.2, 0.2, 0.2, radius / 18);
	}

	/** Um círculo sagrado que abre no chão, gira e se desfaz depois de {@code life} ticks. */
	private static Display.ItemDisplay sigil(ServerLevel level, Vec3 center, double radius, int life) {
		Display.ItemDisplay circle = display(level, center, "holy_sigil");
		float size = (float) (radius * 2 / 3);
		animate(circle, new Vector3f(), 0, 0.05f, 1, 0.05f, 0);
		level.addFreshEntity(circle);
		int[] age = {0};
		TASKS_TO_ADD.add(() -> {
			int tick = ++age[0];

			if (tick == 2) {
				animate(circle, new Vector3f(), 1.2f, size, 1, size, 6);
			} else if (tick == 9) {
				animate(circle, new Vector3f(), 3.0f, size, 1, size, Math.max(1, life - 9));
			}

			if (tick > life) {
				dissolveCircle(level, center, radius, 24);
				dissolveCircle(level, center, radius * 0.6, 12);
				circle.discard();
			}

			return tick <= life;
		});
		return circle;
	}

	private static void ring(ServerLevel level, Vec3 center, double radius, int ticks) {
		Display.ItemDisplay ring = display(level, center, "holy_ring");
		float size = (float) (radius / 1.4);
		animate(ring, new Vector3f(), 0, 0.1f, 1.5f, 0.1f, 0);
		level.addFreshEntity(ring);
		int[] age = {0};
		TASKS_TO_ADD.add(() -> {
			int tick = ++age[0];

			if (tick == 2) {
				animate(ring, new Vector3f(), 0.6f, size, 1.5f, size, ticks);
			}

			if (tick > ticks + 3) {
				dissolveCircle(level, center, radius, 12);
				ring.discard();
				return false;
			}

			return true;
		});
	}

	private static void beam(ServerLevel level, Vec3 center, float width, float height, int life) {
		Display.ItemDisplay beam = display(level, center.add(0, height * 1.5, 0), "holy_beam");
		animate(beam, new Vector3f(), 0, width * 0.2f, height, width * 0.2f, 0);
		level.addFreshEntity(beam);
		int[] age = {0};
		TASKS_TO_ADD.add(() -> {
			int tick = ++age[0];

			if (tick == 2) {
				animate(beam, new Vector3f(), 1.5f, width, height, width, 4);
			}

			if (tick > life) {
				dissolve(level, center, center.add(0, height * 3, 0), 12);
				beam.discard();
			}

			return tick <= life;
		});
	}

	private static void shard(ServerLevel level, Vec3 position, float angle, float size) {
		Display.ItemDisplay shard = display(level, position, "holy_shard");
		// Inclina para fora do centro do impacto.
		Quaternionf lean = new Quaternionf().rotateAxis(0.45f, (float) Math.sin(angle), 0, (float) -Math.cos(angle));
		Vector3f wide = new Vector3f(size * 1.5f, size, size * 1.5f);
		Vector3f flat = new Vector3f(size * 0.2f, 0.05f, size * 0.2f);
		transform(shard, new Transformation(new Vector3f(0, -size, 0), lean, flat, new Quaternionf()), 0);
		level.addFreshEntity(shard);
		int[] age = {0};
		TASKS_TO_ADD.add(() -> {
			int tick = ++age[0];

			if (tick == 2) {
				transform(shard, new Transformation(new Vector3f(0, size * 0.05f, 0), lean, wide, new Quaternionf()), 3);
			}

			if (tick > 22) {
				dissolve(level, position, position.add(0, size, 0), 2);
				shard.discard();
				return false;
			}

			return true;
		});
	}

	/** Um pedaço do bloco do chão que salta inclinado para fora e depois se esfarela. O mundo não muda. */
	private static void debris(ServerLevel level, Vec3 position, Vec3 out, float size, int delay) {
		BlockPos ground = BlockPos.containing(position.x, position.y - 0.5, position.z);
		BlockState state = level.getBlockState(ground);

		if (!state.isSolidRender()) {
			return;
		}

		Display.BlockDisplay piece = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		((BlockDisplayAccessor) piece).servidorsurvival$setBlockState(state);
		piece.setPos(position.x, ground.getY() + 1, position.z);
		piece.addTag(EFFECT_TAG);
		LIVE.add(piece.getUUID());
		Quaternionf lean = new Quaternionf().rotateAxis(0.6f, (float) out.z, 0, (float) -out.x);
		Vector3f scale = new Vector3f(size);
		// O bloco é desenhado a partir do canto; isto o deixa centrado no ponto.
		Vector3f corner = lean.transform(new Vector3f(-size / 2, -size / 2, -size / 2));
		Transformation buried = new Transformation(new Vector3f(corner).add(0, -size, 0), lean, scale, new Quaternionf());
		transform(piece, buried, 0);
		level.addFreshEntity(piece);
		int[] age = {0};
		TASKS_TO_ADD.add(() -> {
			int tick = ++age[0] - delay;

			if (tick == 1) {
				transform(piece, new Transformation(new Vector3f(corner).add(0, size * 0.3f, 0), lean, scale, new Quaternionf()), 3);
			}

			if (tick > 28) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), position.x, position.y + 0.2, position.z, 8, size * 0.3, 0.1, size * 0.3, 0.05);
				piece.discard();
			}

			return tick <= 28;
		});
	}

	private static void groundParticles(ServerLevel level, Vec3 center, int count, double spread) {
		BlockState ground = level.getBlockState(BlockPos.containing(center.x, center.y - 0.5, center.z));

		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), center.x, center.y + 0.2, center.z, count, spread, 0.3, spread, 0.3);
		}
	}

	/** Riscos de luz que saem do impacto e somem. */
	private static void streaks(ServerLevel level, Vec3 center, int count, double reach) {
		for (int i = 0; i < count; i++) {
			float turn = (float) (Math.PI * 2 * i / count + level.getRandom().nextFloat() * 0.4);
			float rise = -0.15f - level.getRandom().nextFloat() * 0.7f;
			float far = (float) (reach * (0.6 + level.getRandom().nextFloat() * 0.5));
			Quaternionf rotation = new Quaternionf().rotateY(turn).rotateX(rise);
			Display.ItemDisplay streak = display(level, center, "holy_streak");
			transform(streak, new Transformation(new Vector3f(), rotation, new Vector3f(1, 1, 0.2f), new Quaternionf()), 0);
			level.addFreshEntity(streak);
			int[] age = {0};
			TASKS_TO_ADD.add(() -> {
				int tick = ++age[0];

				if (tick == 2) {
					transform(streak, new Transformation(rotation.transform(new Vector3f(0, 0, far * 0.7f)), rotation, new Vector3f(1, 1, 1.1f), new Quaternionf()), 3);
				}

				if (tick > 5) {
					Vector3f tip = rotation.transform(new Vector3f(0, 0, far));
					Vec3 end = center.add(tip.x, tip.y, tip.z);
					dissolve(level, end, end, 1);
					streak.discard();
				}

				return tick <= 5;
			});
		}
	}

	/** O que some não encolhe: desaparece de uma vez e deixa faíscas douradas e luzes subindo ao longo da linha. */
	private static void dissolve(ServerLevel level, Vec3 from, Vec3 to, int points) {
		for (int i = 0; i < points; i++) {
			Vec3 point = from.lerp(to, (i + 0.5) / points);
			level.sendParticles(GOLD, point.x, point.y, point.z, 2, 0.15, 0.15, 0.15, 0);
			level.sendParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 1, 0.12, 0.12, 0.12, 0.02);
		}
	}

	private static void dissolveCircle(ServerLevel level, Vec3 center, double radius, int points) {
		for (int i = 0; i < points; i++) {
			double angle = Math.PI * 2 * i / points;
			Vec3 point = center.add(Math.cos(angle) * radius, 0.05, Math.sin(angle) * radius);
			dissolve(level, point, point, 1);
		}
	}

	/** Um ponto da imagem, que gira com a entidade, no mundo. */
	private static Vec3 inWorld(Display display, Vector3f offset) {
		double yaw = Math.toRadians(display.getYRot());
		return display.position().add(offset.x * Math.cos(yaw) - offset.z * Math.sin(yaw), offset.y, offset.x * Math.sin(yaw) + offset.z * Math.cos(yaw));
	}

	/** Muda a imagem aos poucos: deslocamento, giro em volta do eixo vertical (radianos) e tamanho. */
	private static void animate(Display display, Vector3f offset, float turn, float x, float y, float z, int ticks) {
		transform(display, new Transformation(offset, new Quaternionf().rotateY(turn), new Vector3f(x, y, z), new Quaternionf()), ticks);
	}

	private static void transform(Display display, Transformation transformation, int ticks) {
		DisplayAccessor accessor = (DisplayAccessor) display;
		accessor.servidorsurvival$setTransformationInterpolationDelay(0);
		accessor.servidorsurvival$setTransformationInterpolationDuration(ticks);
		accessor.servidorsurvival$setTransformation(transformation);
	}

	private static Display.ItemDisplay display(ServerLevel level, Vec3 position, String model) {
		Display.ItemDisplay display = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DataComponents.ITEM_MODEL, id(model));
		((ItemDisplayAccessor) display).servidorsurvival$setItemStack(stack);
		DisplayAccessor accessor = (DisplayAccessor) display;
		accessor.servidorsurvival$setBrightnessOverride(new Brightness(9, 15));
		accessor.servidorsurvival$setPosRotInterpolationDuration(2);
		display.setPos(position.x, position.y, position.z);
		display.addTag(EFFECT_TAG);
		LIVE.add(display.getUUID());
		return display;
	}

	/** Pares de asas nas costas, como as do dragão: braço e mão, que dobra no punho enquanto bate. */
	private static final class Wings {
		private static final String[] PARTS = {"arm", "hand"};
		private static final float[] LIFT = {4, -30};
		private static final float[] SCALE = {1.35f, 1.08f};
		/** Comprimento de cada parte, em blocos, com tamanho 1. */
		private static final float LENGTH = 22 / 16f;
		private static final int STEP = 3;

		private final double height;
		private final ServerPlayer player;
		private final float size;
		private final List<Display.ItemDisplay> pieces = new ArrayList<>();
		/** Onde cada parte começa, e depois onde cada uma termina. */
		private final List<Vector3f> joints = new ArrayList<>();

		Wings(ServerPlayer player, int pairs, float size, double height) {
			this.player = player;
			this.size = size;
			this.height = height;

			for (int i = 0; i < pairs * 2 * PARTS.length; i++) {
				Display.ItemDisplay piece = display(player.level(), behind(), "holy_wing_" + PARTS[i % PARTS.length] + (i / PARTS.length % 2 == 0 ? "_left" : "_right"));
				piece.setYRot(player.yBodyRot);
				pieces.add(piece);
			}

			pose(0, 0, 0);
			pieces.forEach(player.level()::addFreshEntity);
			sound(player, SoundEvents.ALLAY_AMBIENT_WITH_ITEM, 1, 0.6f);
			sound(player, SoundEvents.ENDER_DRAGON_FLAP, 0.5f, 1.3f);
		}

		private Vec3 behind() {
			double yaw = Math.toRadians(player.yBodyRot);
			return player.position().add(Math.sin(yaw) * 0.17, height, -Math.cos(yaw) * 0.17);
		}

		void follow(int age, boolean strong) {
			Vec3 position = behind();
			int beat = strong ? 20 : 24;

			for (Display.ItemDisplay piece : pieces) {
				piece.setPos(position.x, position.y, position.z);
				piece.setYRot(player.yBodyRot);
			}

			// Cada passo dura um tick a mais que o intervalo, para o movimento não parar entre um e outro.
			if (age % STEP == 0) {
				pose(Math.min(1, (age + STEP) / 9f), (float) (Math.PI * 2 * age / beat), STEP + 1);
			}

			if (age % beat == beat / 4) {
				sound(player, SoundEvents.ENDER_DRAGON_FLAP, 0.35f, 1.4f);
			}

			if (age % 3 == 0) {
				player.level().sendParticles(GOLD, position.x, position.y + 0.4, position.z, 1, size * 2.2, size * 0.9, size * 2.2, 0);
				player.level().sendParticles(ParticleTypes.END_ROD, position.x, position.y + 0.4, position.z, 1, size, size * 0.5, size, 0.01);
			}
		}

		/** {@code open} vai de 0, fechada, a 1. {@code beat} é o ponto da batida; a mão chega atrasada. */
		private void pose(float open, float beat, int ticks) {
			joints.clear();
			List<Vector3f> ends = new ArrayList<>();

			for (int first = 0; first < pieces.size(); first += PARTS.length) {
				int pair = first / (PARTS.length * 2);
				// +1 é a asa do lado esquerdo do jogador, que fica no X positivo da imagem.
				float side = first / PARTS.length % 2 == 0 ? 1 : -1;
				float length = size * SCALE[pair];
				float phase = beat - pair * 0.7f;
				Quaternionf rotation = new Quaternionf();
				Vector3f joint = new Vector3f(side * 0.08f, -0.2f * pair, -0.05f * pair);

				for (int part = 0; part < PARTS.length; part++) {
					float wave = (float) Math.sin(phase - part * 0.7f);
					// Para trás é positivo. Elas abrem para os lados e fecham para a frente, em volta do corpo, subindo só um pouco.
					float fold = part == 0 ? -7 + 19 * wave : -32 + 42 * wave;
					float lift = part == 0 ? LIFT[pair] + 5 * wave : 0;
					rotation.rotateY((float) Math.toRadians(side * (fold - (1 - open) * 25)))
							.rotateZ((float) Math.toRadians(side * lift));
					transform(pieces.get(first + part), new Transformation(new Vector3f(joint), new Quaternionf(rotation), new Vector3f(length, length, length), new Quaternionf()), ticks);
					joints.add(new Vector3f(joint));
					joint.add(rotation.transform(new Vector3f(side * LENGTH * length, 0, 0)));
					ends.add(new Vector3f(joint));
				}
			}

			joints.addAll(ends);
		}

		void remove() {
			for (int i = 0; i < pieces.size(); i++) {
				Display.ItemDisplay piece = pieces.get(i);
				dissolve(player.level(), inWorld(piece, joints.get(i)), inWorld(piece, joints.get(i + pieces.size())), 5);
				piece.discard();
			}
		}
	}

	private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		sound(player.level(), player.position(), sound, volume, pitch);
	}

	private static void sound(ServerLevel level, Vec3 position, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, position.x, position.y, position.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(ServidorSurvival.MOD_ID, path);
	}
}
