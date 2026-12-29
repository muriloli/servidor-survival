package dev.servidorsurvival.dungeon.play;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Item da partida caído no chão. Não vai para o inventário: vira moeda, vida, frasco, alma ou prêmio ao ser tocado. */
final class Drop {
	enum Kind {
		COIN(Items.GOLD_NUGGET), HEART(Items.GLISTERING_MELON_SLICE), FLASK(Items.HONEY_BOTTLE), SOUL(Items.GHAST_TEAR), SPIRIT(Items.ECHO_SHARD), PRIZE(Items.CHEST);

		final Item look;

		Kind(Item look) {
			this.look = look;
		}
	}

	private static final int MAX_SOULS = 5;
	private static final int LIFE = 900;

	final Kind kind;
	private final double value;
	private final ItemEntity body;
	private int age;

	Drop(Run run, Kind kind, Vec3 at, double value) {
		this.kind = kind;
		this.value = value;
		body = new ItemEntity(run.level, at.x + run.rng.between(-0.4, 0.4), at.y + 0.6, at.z + run.rng.between(-0.4, 0.4), new ItemStack(kind.look));
		body.setNeverPickUp();
		body.setUnlimitedLifetime();
		body.setGlowingTag(kind == Kind.SOUL || kind == Kind.SPIRIT);
		body.setNoGravity(kind == Kind.SPIRIT);
		run.level.addFreshEntity(body);
	}

	boolean gone() {
		return body.isRemoved();
	}

	Vec3 at() {
		return body.position();
	}

	void remove() {
		body.discard();
	}

	/** Verdadeiro quando saiu do chão. */
	boolean tick(Run run) {
		if (gone() || ++age > LIFE) {
			remove();
			return true;
		}
		if (age < 10) {
			return false;
		}
		Hunter hunter = run.nearest(body.position(), 3.4);
		if (hunter == null || kind == Kind.SOUL && hunter.souls >= MAX_SOULS) {
			return false;
		}
		Vec3 way = hunter.at().add(0, 0.6, 0).subtract(body.position());
		if (way.length() > 1) {
			body.setDeltaMovement(way.normalize().scale(0.35));
			return false;
		}
		collect(run, hunter);
		remove();
		return true;
	}

	private void collect(Run run, Hunter hunter) {
		run.sound(kind == Kind.COIN ? "coin" : "pickup", hunter.x(), hunter.y(), hunter.z());
		switch (kind) {
			case COIN -> run.members().forEach(member -> member.coins += (int) Math.round(value * member.coinBonus));
			case HEART -> hunter.heal(value * hunter.player().getMaxHealth() / 20);
			case FLASK -> hunter.flasks++;
			case SOUL -> hunter.souls++;
			case SPIRIT -> {
				run.level.sendParticles(ParticleTypes.SOUL, hunter.x(), hunter.y() + 1, hunter.z(), 6, 0.3, 0.5, 0.3, 0.02);
				run.mechanic.onSpirit(hunter);
			}
			case PRIZE -> run.members().forEach(member -> Prizes.give(run, member, 1, 0.15));
		}
	}
}
