package dev.servidorsurvival.dungeon.play;

import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.jspecify.annotations.Nullable;

/** Todo dano dentro da masmorra passa por aqui: bênçãos, traços, escudos e a força de cada mob. */
public final class Blows {
	/** Dano que a própria partida está aplicando agora. Não leva bônus nem defesa de novo. */
	private static boolean own;

	private Blows() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((body, source, before, taken, blocked) -> {
			if (!blocked && taken > 0) {
				landed(body, source, taken);
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((body, source, amount) -> allowDeath(body, source));
		ServerLivingEntityEvents.AFTER_DEATH.register((body, source) -> {
			Run run = Runs.of(body);
			Foe foe = run == null ? null : run.foe(body);
			if (foe != null) {
				run.fallen(foe, hunterOf(run, source));
			}
		});
		AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
			Run run = player instanceof ServerPlayer ? Runs.of(player) : null;
			Hunter hunter = run == null ? null : run.hunter(player.getUUID());
			if (hunter != null) {
				hunter.combo = (hunter.combo + 1) % 3;
				run.mechanic.onSwing(hunter, run.foe(target) == null ? 0 : 1);
			}
			return InteractionResult.PASS;
		});
	}

	/** Dano final de um golpe, ou zero quando ele não vale. */
	public static float adjust(LivingEntity body, DamageSource source, float amount) {
		Run run = own ? null : Runs.of(body);
		if (run == null || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		Hunter hunter = run.hunter(body.getUUID());
		if (hunter != null) {
			return (float) received(run, hunter, source, amount);
		}
		Foe foe = run.foe(body);
		return foe == null ? amount : (float) dealt(run, foe, source, amount);
	}

	private static double received(Run run, Hunter hunter, DamageSource source, float amount) {
		if (run.tick < hunter.guardedUntil || !hunter.up()) {
			return 0;
		}
		if (source.is(DamageTypeTags.IS_FALL) && run.overAbyss(hunter.x(), hunter.y(), hunter.z())) {
			return 0;
		}
		Foe foe = run.foe(source.getEntity());
		if (source.getEntity() instanceof ServerPlayer other && run.hunter(other.getUUID()) != null) {
			return 0;
		}
		double damage = amount;
		if (foe != null) {
			if (foe.rising()) {
				return 0;
			}
			boolean blast = source.is(DamageTypeTags.IS_EXPLOSION);
			damage = blast ? foe.damage * Math.clamp(amount / 16.0, 0.2, 1) : source.getDirectEntity() == foe.body || source.getDirectEntity() instanceof Projectile ? foe.damage * foe.shotRate(source.getDirectEntity()) : Math.min(amount, foe.damage);
			if (run.rng.chance(hunter.dodge)) {
				run.level.sendParticles(ParticleTypes.CLOUD, hunter.x(), hunter.y() + 0.8, hunter.z(), 8, 0.3, 0.4, 0.3, 0.02);
				return 0;
			}
		}
		return damage * hunter.armor;
	}

	private static double dealt(Run run, Foe foe, DamageSource source, float amount) {
		Hunter hunter = hunterOf(run, source);
		if (hunter == null || foe.rising()) {
			return 0;
		}
		boolean melee = source.getDirectEntity() == hunter.player();
		if (foe.immune || foe.shield > 0) {
			if (!foe.immune) {
				foe.shield--;
			}
			run.sound("blocked", foe.at());
			run.level.sendParticles(ParticleTypes.ENCHANTED_HIT, foe.x(), foe.y() + foe.body.getBbHeight() * 0.7, foe.z(), 8, 0.4, 0.4, 0.4, 0.1);
			return 0;
		}
		double damage = amount * (melee ? hunter.melee : hunter.ranged) * foe.vulnerable * run.mechanic.damageTo(hunter, foe, melee);
		if (!melee && foe.traits.contains("blindado")) {
			damage *= 0.4;
		}
		if (melee && run.rng.chance(hunter.crit)) {
			damage *= 2;
			run.level.sendParticles(ParticleTypes.CRIT, foe.x(), foe.y() + foe.body.getBbHeight() * 0.7, foe.z(), 12, 0.3, 0.3, 0.3, 0.2);
		}
		return damage;
	}

	private static @Nullable Hunter hunterOf(Run run, DamageSource source) {
		Entity owner = source.getEntity();
		return owner == null ? null : run.hunter(owner.getUUID());
	}

	private static void landed(LivingEntity body, DamageSource source, float taken) {
		Run run = own ? null : Runs.of(body);
		if (run == null) {
			return;
		}
		Hunter victim = run.hunter(body.getUUID());
		if (victim != null) {
			suffered(run, victim, taken);
			Foe foe = run.foe(source.getEntity());
			if (foe != null) {
				bitten(run, victim, foe, taken);
			}
			return;
		}
		Foe foe = run.foe(body);
		Hunter hunter = hunterOf(run, source);
		if (foe != null && hunter != null) {
			struck(run, hunter, foe, source.getDirectEntity() == hunter.player(), taken);
		}
	}

	private static void suffered(Run run, Hunter hunter, double amount) {
		run.stress = Math.min(1, run.stress + amount / hunter.player().getMaxHealth());
		hunter.focus = 0;
		hunter.hurtAt = run.tick;
		run.mechanic.onHurt(hunter, amount);
	}

	private static void bitten(Run run, Hunter hunter, Foe foe, double amount) {
		hunter.afflict(foe.base.onHit());
		if (foe.traits.contains("gelido")) {
			hunter.afflict("slow");
		}
		if (foe.traits.contains("vampiro")) {
			foe.heal(foe.maxHp() * 0.12);
		}
		if (hunter.thorns > 0) {
			strike(run, foe, amount * hunter.thorns);
		}
	}

	private static void struck(Run run, Hunter hunter, Foe foe, boolean melee, double amount) {
		if (melee && hunter.chill) {
			foe.slow(40);
		}
		run.mechanic.onHit(hunter, foe, melee);
		if (!melee || hunter.chain == 0) {
			return;
		}
		List<Foe> others = run.foesNear(foe.at(), 5).filter(other -> other != foe).limit(hunter.chain + 1L).toList();
		for (Foe other : others) {
			run.streak(foe.at().add(0, 1, 0), other.at().add(0, 1, 0), 0x9fd8ff);
			strike(run, other, amount * 0.4);
		}
	}

	private static boolean allowDeath(LivingEntity body, DamageSource source) {
		Run run = Runs.of(body);
		if (run == null) {
			return true;
		}
		Hunter hunter = run.hunter(body.getUUID());
		if (hunter != null) {
			run.die(hunter);
			return false;
		}
		Foe foe = run.foe(body);
		if (foe == null || foe.illusion) {
			return true;
		}
		Hunter killer = hunterOf(run, source);
		if (killer != null) {
			run.mechanic.onHit(killer, foe, source.getDirectEntity() == killer.player());
		}
		if (!run.mechanic.onDeath(foe)) {
			return true;
		}
		foe.body.setHealth((float) (foe.maxHp() * 0.45));
		foe.rise(30);
		return false;
	}

	/** Dano da partida em um mob: não passa por escudo nem armadura, e pode matar. */
	static void strike(Run run, Foe foe, double amount) {
		if (foe.dead() || foe.immune || foe.rising() || amount <= 0) {
			return;
		}
		apply(run, foe.body, amount);
	}

	static void finish(Run run, Foe foe) {
		if (!foe.dead()) {
			apply(run, foe.body, Float.MAX_VALUE);
		}
	}

	/** Dano da partida em um jogador, na quantia exata. */
	static void strike(Run run, Hunter hunter, double amount) {
		apply(run, hunter.player(), amount);
	}

	static boolean hazard(Run run, Hunter hunter, double amount, boolean ignore) {
		if (!hunter.up() || run.tick < hunter.guardedUntil || !ignore && hunter.player().invulnerableTime > 10) {
			return false;
		}
		double damage = amount * hunter.armor;
		float before = hunter.player().getHealth();
		apply(run, hunter.player(), damage);
		if (hunter.player().getHealth() < before) {
			suffered(run, hunter, damage);
		}
		return true;
	}

	private static void apply(Run run, LivingEntity body, double amount) {
		boolean outer = own;
		own = true;
		try {
			body.invulnerableTime = 0;
			body.hurtServer(run.level, amount == Float.MAX_VALUE ? run.level.damageSources().genericKill() : run.level.damageSources().magic(), (float) amount);
		} finally {
			own = outer;
		}
	}
}
