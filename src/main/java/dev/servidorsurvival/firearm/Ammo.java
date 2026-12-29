package dev.servidorsurvival.firearm;

/** As únicas balas do servidor. Cada arma aceita um tipo. */
public enum Ammo {
	LIGHT("light_bullet"), MEDIUM("medium_bullet"), SHOTGUN("shotgun_bullet");

	private final String key;

	Ammo(String key) {
		this.key = key;
	}

	public String key() {
		return key;
	}
}
