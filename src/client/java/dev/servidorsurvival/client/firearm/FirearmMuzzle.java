package dev.servidorsurvival.client.firearm;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.servidorsurvival.firearm.Bullet;
import dev.servidorsurvival.firearm.FirearmItem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Ponta do cano de cada arma na tela. No servidor a bala parte dos olhos, para acertar onde a mira aponta; aqui ela é desenhada
 * saindo do cano e encosta no caminho verdadeiro alguns blocos à frente.
 */
public final class FirearmMuzzle {
	private static final double JOIN_DISTANCE = 12;
	private static final double UNSEEN_DISTANCE = 1.3;
	private static final double MAX_REACH = 4;
	private static final int FRESH_TICKS = 3;
	private static final float TIP_DEPTH = 0.03f;

	private record Tip(Vec3 position, long time) {
	}

	/** {@code aside} é o quanto o cano está fora da linha da mira, e {@code ahead}, o quanto está à frente dos olhos. */
	private record Launch(Vec3 start, Vec3 aside, double ahead) {
	}

	private static final Map<Integer, Tip> TIPS = new HashMap<>();
	private static final Map<Bullet, Launch> LAUNCHES = new WeakHashMap<>();

	private FirearmMuzzle() {
	}

	static void register() {
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Bullet bullet && bullet.tickCount == 0) {
				launch(bullet);
			}
		});
	}

	public static void captureHeld(int shooter, ItemStackRenderState item, PoseStack pose) {
		capture(shooter, tip(item, pose));
	}

	/** A mão é desenhada com um campo de visão próprio, então o ponto muda de lugar para coincidir com o cano na tela. */
	public static void captureFirstPerson(int shooter, ItemStackRenderState item, PoseStack pose) {
		Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
		float widen = (float) (Math.tan(camera.getFov() * Mth.DEG_TO_RAD / 2) / Math.tan(Camera.BASE_HUD_FOV * Mth.DEG_TO_RAD / 2));
		Vector3f tip = tip(item, pose).rotate(new Quaternionf(camera.rotation()).conjugate()).mul(widen, widen, 1).rotate(camera.rotation());
		capture(shooter, tip);
	}

	private static void capture(int shooter, Vector3f fromCamera) {
		Minecraft client = Minecraft.getInstance();

		if (client.level != null) {
			TIPS.put(shooter, new Tip(client.gameRenderer.mainCamera().position().add(new Vec3(fromCamera)), client.level.getGameTime()));
		}
	}

	/** Centro das peças mais à frente do modelo. */
	private static Vector3f tip(ItemStackRenderState item, PoseStack pose) {
		List<Vector3f> points = new ArrayList<>();
		item.visitExtents(point -> points.add(new Vector3f(point)));
		float front = (float) points.stream().mapToDouble(Vector3f::z).min().orElse(0);
		points.removeIf(point -> point.z > front + TIP_DEPTH);
		Vector3f low = new Vector3f(Float.MAX_VALUE);
		Vector3f high = new Vector3f(-Float.MAX_VALUE);
		points.forEach(point -> {
			low.min(point);
			high.max(point);
		});
		Vector3f center = points.isEmpty() ? new Vector3f() : low.add(high).mul(0.5f);
		return center.mulPosition(pose.last().pose());
	}

	private static Vec3 freshTip(LivingEntity shooter, Vec3 eyes) {
		long now = shooter.level().getGameTime();
		TIPS.values().removeIf(tip -> Math.abs(now - tip.time()) > FRESH_TICKS);
		Tip tip = TIPS.get(shooter.getId());
		return tip != null && tip.position().closerThan(eyes, MAX_REACH) ? tip.position() : null;
	}

	private static void launch(Bullet bullet) {
		Vec3 start = bullet.position();
		Vec3 muzzle = bullet.getOwner() instanceof LivingEntity shooter ? freshTip(shooter, start) : null;

		if (muzzle != null) {
			Vec3 direction = bullet.getDeltaMovement().normalize();
			double ahead = muzzle.subtract(start).dot(direction);
			LAUNCHES.put(bullet, new Launch(start, muzzle.subtract(start).subtract(direction.scale(ahead)), ahead));
		}
	}

	static void flash(LivingEntity shooter) {
		if (shooter.getMainHandItem().getItem() instanceof FirearmItem gun) {
			boolean automatic = gun.firearm().automatic();
			Vec3 tip = freshTip(shooter, shooter.getEyePosition());
			Vec3 muzzle = tip == null ? shooter.getEyePosition().add(shooter.getLookAngle().scale(UNSEEN_DISTANCE)) : tip;
			puff(shooter.level(), ParticleTypes.SMOKE, muzzle, automatic ? 2 : 10, 0.03);
			puff(shooter.level(), ParticleTypes.SMALL_FLAME, muzzle, automatic ? 1 : 4, 0.02);
		}
	}

	private static void puff(Level level, ParticleOptions particle, Vec3 at, int count, double speed) {
		RandomSource random = level.getRandom();

		for (int i = 0; i < count; i++) {
			level.addParticle(particle, at.x + random.nextGaussian() * 0.03, at.y + random.nextGaussian() * 0.03, at.z + random.nextGaussian() * 0.03,
					random.nextGaussian() * speed, random.nextGaussian() * speed, random.nextGaussian() * speed);
		}
	}

	/** Distância entre a bala desenhada e a verdadeira, ou nulo enquanto ela ainda está dentro do cano. */
	static Vec3 offset(Bullet bullet, float partialTick) {
		Launch launch = LAUNCHES.get(bullet);

		if (launch == null) {
			return Vec3.ZERO;
		}

		double travelled = bullet.getPosition(partialTick).distanceTo(launch.start());

		if (travelled < launch.ahead()) {
			return null;
		}

		return launch.aside().scale(Math.max(0, 1 - (travelled - launch.ahead()) / JOIN_DISTANCE));
	}
}
