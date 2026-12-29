package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.PropKind;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A regra própria de uma masmorra. Cada método é um momento da partida em que ela pode agir. */
public abstract class Mechanic {
	/** O que o medidor da tela mostra. Campos negativos não aparecem. */
	public record Meter(Component label, double value, int count, double angle, boolean danger) {
		public static final double NONE = -1000;

		public static Meter bar(Component label, double value) {
			return new Meter(label, value, -1, NONE, false);
		}

		public static Meter threat(Component label, double value) {
			return new Meter(label, value, -1, NONE, true);
		}

		public static Meter count(Component label, int count) {
			return new Meter(label, -1, count, NONE, false);
		}

		public static Meter toward(Component label, double angle) {
			return new Meter(label, -1, -1, angle, false);
		}
	}

	protected Run run;

	void join(Run run) {
		this.run = run;
		setup();
	}

	protected void setup() {
	}

	/** Uma vez por tick para a partida inteira. */
	protected void tick() {
	}

	/** Uma vez por tick para cada sala em luta. */
	protected void tick(Place place) {
	}

	/** Uma vez por tick para cada jogador de pé. */
	protected void tick(Hunter hunter) {
	}

	protected void onRoom(Place place) {
	}

	protected void onWave(Place place) {
	}

	protected void onClear(Place place) {
	}

	protected void onSpawn(Foe foe) {
	}

	/** Devolve verdadeiro para impedir a morte. */
	protected boolean onDeath(Foe foe) {
		return false;
	}

	protected void onKill(Foe foe) {
	}

	protected void onHit(Hunter hunter, Foe foe, boolean melee) {
	}

	/** O jogador golpeou, acertando ou não. */
	protected void onSwing(Hunter hunter, int hits) {
	}

	protected void onHurt(Hunter hunter, double amount) {
	}

	protected void onRespawn(Hunter hunter) {
	}

	protected void onJoin(Hunter hunter) {
	}

	protected void onBroken(Fixture fixture, Place place) {
	}

	protected void onPassage(Hunter hunter) {
	}

	protected void onSpirit(Hunter hunter) {
	}

	protected double hunterSpeed(Hunter hunter) {
		return 1;
	}

	protected double foeSpeed(Foe foe) {
		return 1;
	}

	protected double gravity(Hunter hunter) {
		return 1;
	}

	/** Quanto o golpe do jogador vale a mais ou a menos por causa da regra. */
	protected double damageTo(Hunter hunter, Foe foe, boolean melee) {
		return 1;
	}

	/** Se o chão debaixo dos pés não serve como lugar seguro para voltar de uma queda. */
	protected boolean shaky(Hunter hunter) {
		return false;
	}

	/** Texto do botão de usar, ou nulo quando não há o que fazer agora. */
	protected @Nullable Component label(Fixture fixture, Place place) {
		return PropKind.of(fixture.type).use() ? Say.of("use." + fixture.type) : null;
	}

	protected void use(Hunter hunter, Fixture fixture, Place place) {
	}

	protected @Nullable Meter meter(Hunter hunter) {
		return null;
	}

	protected final void after(int ticks, Runnable action) {
		run.after(ticks, action);
	}
}
