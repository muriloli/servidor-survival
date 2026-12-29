package dev.servidorsurvival.client.firearm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.mixin.RangeSelectItemModelPropertiesAccessor;
import dev.servidorsurvival.firearm.Firearm;
import dev.servidorsurvival.firearm.FirearmItem;
import dev.servidorsurvival.firearm.Firearms;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Coice, mira e recarga da arma em primeira pessoa. As peças que se soltam são quadros do modelo; aqui se move a arma inteira. */
public final class FirearmMotion {
	private static final float RAISE = 0.14f;
	private static final float LOWER = 0.88f;
	private static final float RECOIL_TICKS = 9;
	private static final float CUE_FADE = 0.07f;
	private static final float AIMED_KICK = 0.55f;

	/** Posição da arma durante a recarga, em blocos e graus. */
	private record Hold(float x, float y, float z, float pitch, float yaw, float roll) {
	}

	private static final Map<Firearm, Hold> HOLDS = Map.of(
			Firearm.HAND_CANNON, new Hold(-0.12f, 0.02f, 0.1f, 48, 22, 0),
			Firearm.LONG_FLINTLOCK, new Hold(-0.1f, 0.02f, 0.08f, 17, 14, 20),
			Firearm.BRASS_SHOTGUN, new Hold(-0.1f, 0.06f, 0.06f, 24, 16, -8),
			Firearm.IRON_GATLING, new Hold(-0.06f, 0.05f, 0.1f, 10, 8, 12));
	private static final Map<Firearm, Float> KICKS = Map.of(
			Firearm.HAND_CANNON, 1.2f, Firearm.LONG_FLINTLOCK, 1f, Firearm.BRASS_SHOTGUN, 1.4f, Firearm.IRON_GATLING, 0.2f);

	/** Quanto a arma anda, em blocos, para o cano ficar logo abaixo do centro da tela. A gatling só se aproxima, porque a alça taparia a visão. */
	private record Sight(float x, float y, float z) {
	}

	private static final Map<Firearm, Sight> SIGHTS = Map.of(
			Firearm.HAND_CANNON, new Sight(-0.466f, 0.2f, -0.1f),
			Firearm.LONG_FLINTLOCK, new Sight(-0.56f, 0.297f, 0),
			Firearm.BRASS_SHOTGUN, new Sight(-0.529f, 0.19f, 0),
			Firearm.IRON_GATLING, new Sight(-0.22f, 0.02f, -0.12f));

	private static int shotTick = Integer.MIN_VALUE / 2;

	private FirearmMotion() {
	}

	public static void register() {
		RangeSelectItemModelPropertiesAccessor.servidorsurvival$mapper().put(ServidorSurvival.id("firearm_reload"), FirearmReload.CODEC);
		RangeSelectItemModelPropertiesAccessor.servidorsurvival$mapper().put(ServidorSurvival.id("firearm_spin"), FirearmSpin.CODEC);
		EntityRenderers.register(Firearms.bullet(), BulletRenderer::new);
		FirearmArmorRenderer.register();
		FirearmMuzzle.register();
		FirearmControls.register();
	}

	static void kick(LivingEntity shooter) {
		if (shooter == Minecraft.getInstance().player) {
			shotTick = shooter.tickCount;
		}
	}

	public static void apply(PoseStack pose, LivingEntity shooter, ItemStack stack, boolean rightHand) {
		if (!(stack.getItem() instanceof FirearmItem gun)) {
			return;
		}

		int side = rightHand ? 1 : -1;

		if (FirearmItem.rounds(stack) == 0 && FirearmControls.isReloading(shooter, stack)) {
			reload(pose, gun.firearm(), FirearmControls.reloadProgress(shooter), side);
		}

		float aim = FirearmControls.aim();
		Sight sight = SIGHTS.get(gun.firearm());
		pose.translate(side * sight.x * aim, sight.y * aim, sight.z * aim);
		float sinceShot = shooter.tickCount - shotTick + FirearmControls.partialTick();

		if (sinceShot >= 0 && sinceShot < RECOIL_TICKS) {
			float left = 1 - sinceShot / RECOIL_TICKS;
			float kick = KICKS.get(gun.firearm()) * left * left * Math.min(1, sinceShot + 0.4f) * (1 - AIMED_KICK * aim);
			pose.translate(0, 0.02f * kick, 0.16f * kick);
			pose.mulPose(Axis.XP.rotationDegrees(11 * kick));
		}
	}

	private static void reload(PoseStack pose, Firearm firearm, float progress, int side) {
		Hold hold = HOLDS.get(firearm);
		float weight = (float) (Mth.smoothstep(Math.clamp(progress / RAISE, 0, 1)) * (1 - Mth.smoothstep(Math.clamp((progress - LOWER) / (1 - LOWER), 0, 1))));
		float jolt = 0;

		// A arma afunda um pouco em cada som da recarga, como se a outra mão batesse nela.
		for (Firearm.Cue cue : firearm.cues()) {
			float after = progress - cue.progress();

			if (after >= 0 && after < CUE_FADE) {
				jolt += 1 - after / CUE_FADE;
			}
		}

		pose.translate(side * hold.x * weight, hold.y * weight - 0.025f * jolt, hold.z * weight);
		pose.mulPose(Axis.YP.rotationDegrees(side * hold.yaw * weight));
		pose.mulPose(Axis.XP.rotationDegrees(hold.pitch * weight));
		pose.mulPose(Axis.ZP.rotationDegrees(side * hold.roll * weight));
	}
}
