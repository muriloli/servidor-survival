package dev.servidorsurvival.client.firearm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.servidorsurvival.firearm.Firearm;
import dev.servidorsurvival.firearm.FirearmItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;

/**
 * Como o personagem segura cada arma, vista de fora. A pistola vai com o braço esticado, as longas no ombro e a gatling no quadril,
 * essas com o corpo de lado. A pose do berrante só marca quem está com a arma pronta, porque o jogo não aceita poses novas.
 */
public final class FirearmHold {
	public static final HumanoidModel.ArmPose READY = HumanoidModel.ArmPose.TOOT_HORN;

	private static final float SHOULDER_TURN = 35;
	private static final float HIP_TURN = 45;
	private static final float RELOAD_TILT = 18;
	private static final float CARRY_TILT = 50;

	private FirearmHold() {
	}

	private static Firearm ready(ArmedEntityRenderState state, HumanoidArm arm) {
		HumanoidModel.ArmPose pose = arm == HumanoidArm.RIGHT ? state.rightArmPose : state.leftArmPose;
		return arm == state.mainArm && pose == READY && stack(state, arm).getItem() instanceof FirearmItem gun ? gun.firearm() : null;
	}

	private static ItemStack stack(ArmedEntityRenderState state, HumanoidArm arm) {
		return arm == HumanoidArm.RIGHT ? state.rightHandItemStack : state.leftHandItemStack;
	}

	private static boolean isReloading(HumanoidRenderState state) {
		return state instanceof AvatarRenderState avatar && FirearmControls.isReloading(avatar.id);
	}

	/** Passa a recarga para a animação da besta, que mede o tempo pelo uso do item. */
	public static void timeReload(Avatar avatar, AvatarRenderState state) {
		if (FirearmControls.isReloading(avatar)) {
			state.maxCrossbowChargeDuration = 1;
			state.ticksUsingItem = FirearmControls.reloadProgress(avatar);
		}
	}

	/** Vira o corpo e mantém a cabeça olhando para o mesmo lugar. */
	public static void turnBody(AvatarRenderState state) {
		Firearm firearm = ready(state, state.mainArm);

		if (firearm == null || !firearm.twoHanded() || state.isPassenger || state.isFallFlying || state.swimAmount > 0) {
			return;
		}

		float turn = (firearm.automatic() ? HIP_TURN : SHOULDER_TURN) * side(state);
		state.bodyRot += state.yRot + turn;
		state.yRot = -turn;
	}

	public static void poseArms(HumanoidRenderState state, HumanoidModel<?> model) {
		Firearm firearm = ready(state, state.mainArm);

		if (firearm == null || state.isFallFlying || state.swimAmount > 0) {
			return;
		}

		boolean rightHanded = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = rightHanded ? model.rightArm : model.leftArm;
		ModelPart other = rightHanded ? model.leftArm : model.rightArm;
		float side = side(state);
		float pitch = model.head.xRot * Mth.RAD_TO_DEG;
		float yaw = model.head.yRot * Mth.RAD_TO_DEG;

		if (firearm.automatic()) {
			float up = Math.max(0, -pitch) / 90;
			float down = Math.max(0, pitch) / 90;
			float crank = isReloading(state) ? 14 * Mth.sin(state.ageInTicks * 0.5f) : 0;
			rotate(main, -15 - 85 * up + 15 * down, yaw, 0);
			rotate(other, -45 - 105 * up + 20 * down + crank, yaw + side * (75 + 10 * up), side * (15 * down - 10 * up));
		} else if (firearm.twoHanded()) {
			rotate(main, pitch - 85, yaw - side * 30, 0);
			rotate(other, pitch - 90, yaw + side * 20, 0);
		} else {
			rotate(main, pitch - 90, yaw, 0);
		}
	}

	/** Deixa o cano na direção do olhar, qualquer que seja o ângulo do braço. Devolve se há uma arma pronta nesta mão. */
	public static boolean aim(ArmedEntityRenderState state, HumanoidModel<?> model, HumanoidArm arm, PoseStack pose) {
		if (ready(state, arm) == null) {
			return false;
		}

		ModelPart part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
		Quaternionf hand = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot).rotateX(-Mth.HALF_PI).rotateY(Mth.PI);
		Quaternionf look = new Quaternionf().rotationZYX(0, model.head.yRot, model.head.xRot).rotateX(-Mth.PI).rotateY(Mth.PI);

		if (state instanceof HumanoidRenderState humanoid && isReloading(humanoid)) {
			look.rotateX(-RELOAD_TILT * Mth.DEG_TO_RAD);
		}

		pose.mulPose(hand.invert().mul(look));
		return true;
	}

	/** Com o braço solto, o cano de uma arma longa vazia entraria no chão. */
	public static void carry(ArmedEntityRenderState state, HumanoidArm arm, PoseStack pose) {
		boolean reloading = state instanceof HumanoidRenderState humanoid && isReloading(humanoid);

		if (!reloading && stack(state, arm).getItem() instanceof FirearmItem gun && gun.firearm().twoHanded()) {
			pose.mulPose(Axis.XP.rotationDegrees(CARRY_TILT));
		}
	}

	private static float side(ArmedEntityRenderState state) {
		return state.mainArm == HumanoidArm.RIGHT ? 1 : -1;
	}

	private static void rotate(ModelPart part, float x, float y, float z) {
		part.setRotation(x * Mth.DEG_TO_RAD, y * Mth.DEG_TO_RAD, z * Mth.DEG_TO_RAD);
	}
}
