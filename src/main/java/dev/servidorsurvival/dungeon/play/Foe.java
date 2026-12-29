package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.dungeon.gen.Catalog;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Um mob da masmorra. O corpo e o jeito de lutar são os do jogo; daqui vêm a força, os traços e as regras da sala. */
public final class Foe {
	private static final Identifier PACE = ServidorSurvival.id("dungeon_pace");
	/** Bichos que no jogo não atacam ninguém: na masmorra eles perseguem e batem. */
	private static final Set<String> TAME = Set.of("fox", "panda", "mooshroom", "copper_golem", "pufferfish", "goat", "zombie_nautilus", "camel_husk", "bee");
	private static final Set<String> FLYING = Set.of("bee", "vex", "blaze", "ghast", "phantom", "wither");
	/** Os que não são do jogo base: primeiro o do mod, depois o que entra no lugar quando o mod não está instalado. */
	private static final Map<String, List<String>> OTHERS = Map.of(
			"wroughtnaut", List.of("mowziesmobs:ferrous_wroughtnaut", "iron_golem"),
			"frostmaw", List.of("mowziesmobs:frostmaw", "polar_bear"),
			"fire_dragon", List.of("iceandfire:fire_dragon", "ravager"),
			"mimic", List.of("husk"));
	private static final int RISE_TICKS = 14;

	public Mob body;
	public final String id;
	public final Catalog.Mob base;
	public final Place home;
	public final Vec3 born;
	public final List<String> traits = new ArrayList<>();
	private final Run run;
	double damage;
	public int shield;
	public boolean elite;
	public boolean boss;
	boolean mini;
	public boolean minion;
	public boolean illusion;
	boolean silent;
	boolean split;
	boolean mimic;
	public boolean ghost;
	public boolean immune;
	public boolean leader;
	public boolean hunter;
	public boolean risenOnce;
	boolean sentinel;
	int ringing;
	boolean counted;
	boolean led;
	public int frozenUntil;
	private boolean held;
	int expires = -1;
	public double vulnerable = 1;
	public int slowUntil;
	int ready;
	int strikeWait;
	int strayed;
	boolean settled;
	private int auraColor;
	private double currentPace = 1;
	@Nullable BossFight fight;

	Foe(Run run, Mob body, String id, Catalog.Mob base, Place home, double damage) {
		this.run = run;
		this.body = body;
		this.id = id;
		this.base = base;
		this.home = home;
		this.damage = damage;
		born = body.position();
		ready = run.tick + RISE_TICKS;
	}

	public boolean dead() {
		return body.isDeadOrDying() || body.isRemoved() && !away();
	}

	/** O pedaço do mapa dele foi guardado. Volta à partida quando o pedaço carregar de novo. */
	boolean away() {
		return body.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK;
	}

	public double x() {
		return body.getX();
	}

	public double y() {
		return body.getY();
	}

	public double z() {
		return body.getZ();
	}

	public Vec3 at() {
		return body.position();
	}

	public double hp() {
		return body.getHealth();
	}

	public double maxHp() {
		return body.getMaxHealth();
	}

	public double share() {
		return hp() / maxHp();
	}

	public boolean flying() {
		return FLYING.contains(id) || body.isNoGravity();
	}

	public boolean rising() {
		return run.tick < ready;
	}

	void rise(int ticks) {
		ready = run.tick + ticks;
		settled = false;
		body.setNoAi(true);
	}

	Component name() {
		return body.getDisplayName();
	}

	/** O mob sem jeito de lutar perde os afazeres dele; daqui em diante só persegue. */
	void calm() {
		if (TAME.contains(id)) {
			body.removeAllGoals(goal -> true);
			body.getBrain().removeAllBehaviors();
		}
	}

	void strengthen(double factor) {
		damage *= factor;
		base(body, Attributes.ATTACK_DAMAGE, damage);
	}

	/** Um companheiro caiu perto: bate mais forte e aguenta mais. */
	void embolden() {
		strengthen(1.08);
		double more = maxHp() * 0.05;
		base(body, Attributes.MAX_HEALTH, body.getAttributeBaseValue(Attributes.MAX_HEALTH) * 1.05);
		heal(more);
	}

	void scaleHealth(double factor) {
		AttributeInstance health = body.getAttribute(Attributes.MAX_HEALTH);
		health.setBaseValue(health.getBaseValue() * factor);
		body.setHealth(body.getMaxHealth());
	}

	public void heal(double amount) {
		body.setHealth((float) Math.min(maxHp(), hp() + amount));
	}

	public void slow(int ticks) {
		slowUntil = Math.max(slowUntil, run.tick + ticks);
		give(MobEffects.SLOWNESS, ticks, 1);
	}

	private void give(Holder<MobEffect> effect, int ticks, int strength) {
		body.addEffect(new MobEffectInstance(effect, ticks, strength, false, false));
	}

	/** Empurra na horizontal, em blocos por segundo. */
	public void push(double angle, double force) {
		if (!boss) {
			body.push(Math.sin(angle) * force / 20, 0, Math.cos(angle) * force / 20);
		}
	}

	public void launch(double upward) {
		if (!boss) {
			Vec3 motion = body.getDeltaMovement();
			body.setDeltaMovement(motion.x, Math.max(motion.y, upward / 20), motion.z);
			body.needsSync = true;
		}
	}

	static void base(Mob body, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = body.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	/** Traços de elite aparecem no nome, com a cor do primeiro. */
	void crown(List<Catalog.Trait> chosen) {
		elite = true;
		MutableComponent name = Component.empty().append(body.getType().getDescription());
		for (int i = 0; i < chosen.size(); i++) {
			traits.add(chosen.get(i).id());
			name.append(i == 0 ? " " : ", ").append(Say.lower(chosen.get(i).name()));
		}
		auraColor = Integer.parseInt(chosen.getFirst().color().substring(1), 16);
		body.setCustomName(name.withColor(auraColor));
		body.setCustomNameVisible(true);
	}

	void tick() {
		ServerLevel level = run.level;
		if (rising()) {
			return;
		}
		if (!settled) {
			settled = true;
			body.setNoAi(false);
		}
		boolean hold = !boss && run.tick < frozenUntil;
		if (hold != held) {
			held = hold;
			body.setNoAi(hold);
		}
		if (hold) {
			return;
		}
		if (expires >= 0 && run.tick > expires) {
			level.sendParticles(ParticleTypes.SCULK_SOUL, x(), y() + 1, z(), 12, 0.5, 0.8, 0.5, 0.02);
			body.discard();
			return;
		}
		if (fight == null) {
			chase();
		}
		if (elite) {
			showTraits();
		}
		if ((run.tick + body.getId()) % 10 == 0) {
			setPace();
			stayHome();
		}
	}

	private void setPace() {
		double pace = run.foeSpeed(this);
		if (Math.abs(pace - currentPace) < 0.01) {
			return;
		}
		currentPace = pace;
		for (Holder<Attribute> attribute : List.of(Attributes.MOVEMENT_SPEED, Attributes.FLYING_SPEED)) {
			AttributeInstance speed = body.getAttribute(attribute);
			if (speed != null) {
				speed.removeModifier(PACE);
				speed.addTransientModifier(new AttributeModifier(PACE, pace - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
	}

	/** Quem saiu da sala, por teleporte ou por atravessar parede, volta para onde nasceu. */
	private void stayHome() {
		if (home.room.wild || home.holds(x(), z()) && Math.abs(y() - home.room.y) < home.room.h + 3) {
			strayed = 0;
		} else if (++strayed > 8) {
			strayed = 0;
			body.teleportTo(born.x, born.y, born.z);
		}
	}

	private void chase() {
		Hunter prey = run.nearest(at(), home.room.wild ? 26 : 64);
		ServerPlayer target = prey == null ? null : prey.player();
		if (target == null || sentinel) {
			return;
		}
		if ((run.tick + body.getId()) % 10 == 0 && (body.getTarget() == null || !body.getTarget().isAlive())) {
			provoke(target);
		}
		if (!TAME.contains(id)) {
			return;
		}
		if ((run.tick + body.getId()) % 8 == 0) {
			body.getNavigation().moveTo(target, 1.25);
		}
		if (--strikeWait <= 0 && body.distanceTo(target) < body.getBbWidth() / 2 + 1.5 && Math.abs(target.getY() - y()) < 2) {
			strikeWait = 22;
			body.getLookControl().setLookAt(target);
			target.hurtServer(run.level, run.level.damageSources().mobAttack(body), (float) damage);
		}
	}

	private void provoke(ServerPlayer target) {
		body.setTarget(target);
		if (body instanceof NeutralMob neutral) {
			neutral.setPersistentAngerTarget(EntityReference.of(target));
			neutral.startPersistentAngerTimer();
		}
		if (body instanceof Warden warden) {
			warden.increaseAngerAt(target, 150, false);
		} else if (body.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			body.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, target);
		}
	}

	private void showTraits() {
		if ((run.tick + body.getId()) % 6 == 0) {
			run.level.sendParticles(new DustParticleOptions(auraColor, 0.9f),
					x(), y() + body.getBbHeight() * 0.5, z(), 2, body.getBbWidth() * 0.4, body.getBbHeight() * 0.3, body.getBbWidth() * 0.4, 0);
		}
		if (traits.contains("ardente") && run.tick % 14 == 0 && body.getDeltaMovement().horizontalDistanceSqr() > 0.002) {
			run.add(Zone.circle(at(), 0.8).warn(6).life(50).every(12).damage(1.4).tone(Zone.Tone.FIRE).silent());
		}
		if (traits.contains("pastor") && (run.tick + body.getId()) % 40 == 0) {
			run.foesNear(at(), 8).filter(other -> other != this && !other.led).forEach(other -> {
				other.led = true;
				other.strengthen(1.25);
			});
		}
		if (traits.contains("magnetico") && (run.tick + body.getId()) % 120 == 0) {
			for (Hunter hunter : run.near(at(), 10)) {
				hunter.push(Math.atan2(x() - hunter.x(), z() - hunter.z()), 14);
				run.streak(hunter.at().add(0, 1, 0), at().add(0, 1, 0), 0x7be0c3);
			}
		}
	}

	/** Tiros dos ataques de chefe têm a própria força; os outros batem como o mob. */
	double shotRate(@Nullable Entity shot) {
		return shot != null && shot.entityTags().contains(BossFight.ORB) ? BossFight.ORB_SHARE : 1;
	}

	static @Nullable EntityType<?> kind(String id) {
		List<String> names = OTHERS.getOrDefault(id, List.of(id));
		return names.stream().map(name -> BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(name)).orElse(null)).filter(Objects::nonNull).findFirst().orElse(null);
	}
}
