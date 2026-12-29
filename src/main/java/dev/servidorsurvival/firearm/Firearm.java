package dev.servidorsurvival.firearm;

import java.util.List;

/**
 * Números de cada arma. {@code damage} é o tiro inteiro, dividido entre as {@code pellets}; na gatling, cada tiro leva uma parte.
 * {@code usingSpeed} é a fração da velocidade ao recarregar, mirar ou girar os canos.
 */
public enum Firearm {
	HAND_CANNON("hand_cannon", new Shot(8, 1, 1, 5, 1.5f, 1.2f), new Magazine(Ammo.LIGHT, 1, 1, 26), new Aim(1.25f, 0.4f), 700, 0.8f, false,
			List.of(new Cue(0.05f, "reload", 1.25f))),
	LONG_FLINTLOCK("long_flintlock", new Shot(14, 1, 1, 8, 0.2f, 1), new Magazine(Ammo.MEDIUM, 1, 1, 38), new Aim(2.2f, 0), 700, 0.4f, true,
			List.of(new Cue(0.3f, "reload", 1), new Cue(0.84f, "ready", 1))),
	BRASS_SHOTGUN("brass_shotgun", new Shot(18, 6, 6, 4.5f, 7, 1), new Magazine(Ammo.SHOTGUN, 1, 2, 42), new Aim(1.2f, 0.7f), 700, 0.5f, true,
			List.of(new Cue(0.04f, "open", 1), new Cue(0.52f, "reload", 1), new Cue(0.84f, "ready", 1))),
	IRON_GATLING("iron_gatling", new Shot(12, 6, 1, 5, 3, 1), new Magazine(Ammo.LIGHT, 80, 80, 80), new Aim(1.2f, 0.5f), 2400, 0.35f, true,
			List.of(new Cue(0.15f, "open", 1), new Cue(0.45f, "ready", 1)));

	/** {@code share} é em quantas partes o dano se divide, e {@code pellets}, quantas saem de uma vez. */
	public record Shot(double damage, int share, int pellets, float speed, float spread, float pitch) {
	}

	/** Cabem {@code rounds} tiros, que custam {@code bullets} balas do inventário. */
	public record Magazine(Ammo ammo, int rounds, int bullets, int reloadTicks) {
	}

	/** Ao mirar, a visão aproxima {@code zoom} vezes e os tiros se espalham só {@code spread} do normal. */
	public record Aim(float zoom, float spread) {
	}

	/** Som em uma fração da recarga. */
	public record Cue(float progress, String sound, float pitch) {
	}

	private final String key;
	private final Shot shot;
	private final Magazine magazine;
	private final Aim aim;
	private final int durability;
	private final float usingSpeed;
	private final boolean twoHanded;
	private final List<Cue> cues;

	Firearm(String key, Shot shot, Magazine magazine, Aim aim, int durability, float usingSpeed, boolean twoHanded, List<Cue> cues) {
		this.key = key;
		this.shot = shot;
		this.magazine = magazine;
		this.aim = aim;
		this.durability = durability;
		this.usingSpeed = usingSpeed;
		this.twoHanded = twoHanded;
		this.cues = cues;
	}

	public String key() {
		return key;
	}

	public Shot shot() {
		return shot;
	}

	public Magazine magazine() {
		return magazine;
	}

	public Aim aim() {
		return aim;
	}

	public int durability() {
		return durability;
	}

	public float usingSpeed() {
		return usingSpeed;
	}

	public boolean twoHanded() {
		return twoHanded;
	}

	public List<Cue> cues() {
		return cues;
	}

	/** Atira enquanto o botão está apertado, depois de os canos pegarem velocidade. */
	public boolean automatic() {
		return this == IRON_GATLING;
	}

	/** Várias balas no mesmo instante, ou quase: cada uma conta, em vez de o alvo ignorar as que chegam juntas. */
	public boolean hitsTogether() {
		return shot.share() > 1;
	}
}
