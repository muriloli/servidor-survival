package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Vast;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A criatura gigante das masmorras épicas ou maiores. As regras mexem aqui e o cliente só desenha. */
public final class Titan {
	/** Tentáculo que cai no chão e fica preso. */
	public static final class Arm {
		public double angle, x, y, z, raise = 1.2;
		public int at, hits;
	}

	public final String portal;
	public final Vec3 home;
	final double homeYaw;
	public double x, y, z, yaw, tilt, awake, fire, beat;
	public double scale = 1;
	public boolean hunt;
	public boolean fly;
	public boolean landed;
	public @Nullable Arm arm;

	Titan(Vast.Giant giant, int shift) {
		portal = giant.portal();
		home = new Vec3(giant.x() + shift, giant.y(), giant.z());
		homeYaw = giant.yaw();
		x = home.x;
		y = home.y;
		z = home.z;
		yaw = homeYaw;
	}

	public Vec3 at() {
		return new Vec3(x, y, z);
	}

	static double ease(double from, double to, double share) {
		return from + (to - from) * Math.clamp(share, 0, 1);
	}
}
