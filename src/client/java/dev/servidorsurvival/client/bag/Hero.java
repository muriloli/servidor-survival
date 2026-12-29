package dev.servidorsurvival.client.bag;

import dev.servidorsurvival.client.aura.ForgeStage;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** O personagem da mochila: gira com o mouse, segura a arma escolhida e o que está sendo fabricado. */
public final class Hero {
	/** De 0 a 1, quanto os braços estão erguidos para segurar a fabricação. */
	public static final RenderStateDataKey<Float> HOLDING = RenderStateDataKey.create(() -> "servidorsurvival bag hero");

	private static final float PIXEL = 0.9375f / 16;
	private static final float HEIGHT_IN_BLOCKS = 1.9f;
	private static final float SCREEN_SHARE = 0.7f;
	private static final float POP_SECONDS = 0.25f;

	private float turn = 18;
	private float lookX;
	private float lookY;
	private float raised;
	private float clock;
	private long lastFrame = Util.getNanos();
	private float pop = 1;
	private boolean paused;

	public static void raiseArms(ModelPart right, ModelPart left, EntityRenderState state) {
		float holding = state.getDataOrDefault(HOLDING, 0f);

		if (holding > 0.01f) {
			raise(right, holding, -0.2f);
			raise(left, holding, 0.2f);
		}
	}

	private static void raise(ModelPart arm, float holding, float inward) {
		arm.xRot = Mth.lerp(holding, arm.xRot, -0.8f);
		arm.yRot = Mth.lerp(holding, arm.yRot, inward);
		arm.zRot = Mth.lerp(holding, arm.zRot, 0);
	}

	void rotate(float pixels) {
		turn -= pixels * 0.6f;
	}

	void togglePause() {
		paused = !paused;
	}

	void pop() {
		pop = 0;
	}

	void draw(GuiGraphicsExtractor graphics, BagLayout layout, float mouseX, float mouseY, List<ItemStack> grid, ItemStack crafted, ItemStack held) {
		long now = Util.getNanos();
		float seconds = Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		clock += paused ? 0 : seconds;
		pop = Math.min(1, pop + seconds / POP_SECONDS);
		boolean busy = !crafted.isEmpty() || grid.stream().anyMatch(stack -> !stack.isEmpty());
		raised += ((busy ? 1 : 0) - raised) * Math.min(1, seconds * 9);

		float centerY = (layout.bar + layout.height) / 2f;
		float heroHeight = (layout.height - layout.bar) * SCREEN_SHARE;
		float targetX = Mth.clamp((mouseX - layout.heroX) / layout.width * 1.6f, -1, 1);
		float targetY = Mth.clamp((mouseY - centerY + heroHeight * 0.35f) / layout.height * 1.6f, -1, 1);
		lookX += (targetX - lookX) * Math.min(1, seconds * 7);
		lookY += (targetY - lookY) * Math.min(1, seconds * 7);

		LocalPlayer player = Minecraft.getInstance().player;
		AvatarRenderState state = state(player, busy, held);
		float unit = (float) layout.zoom / layout.guiScale;
		int halfWidth = Math.round(Math.min(heroHeight * 0.55f, layout.width - layout.heroX) * unit);
		int x = Math.round(layout.heroX * unit);
		new HeroStage(x - halfWidth, Math.round(layout.bar * unit), x + halfWidth, Math.round(layout.height * unit), heroHeight / HEIGHT_IN_BLOCKS * unit,
				state, 0.06f, carried(grid, crafted)).addTo(graphics);
	}

	private AvatarRenderState state(LocalPlayer player, boolean busy, ItemStack held) {
		Minecraft client = Minecraft.getInstance();
		AvatarRenderState state = (AvatarRenderState) client.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, 1);
		state.shadowPieces.clear();
		state.outlineColor = 0;
		state.lightCoords = 0xF000F0;
		state.nameTag = null;
		state.displayFireAnimation = false;
		state.hasRedOverlay = false;
		state.pose = Pose.STANDING;
		state.isCrouching = false;
		state.isPassenger = false;
		state.isFallFlying = false;
		state.isVisuallySwimming = false;
		state.isUsingItem = false;
		state.isAutoSpinAttack = false;
		state.bedOrientation = null;
		state.swimAmount = 0;
		state.attackTime = 0;
		state.walkAnimationSpeed = 0;
		state.scale = 1;
		state.ageInTicks = clock * 20;
		state.bodyRot = 180 + turn;
		state.yRot = Mth.clamp(-lookX * 45 - Mth.wrapDegrees(turn) * 0.5f, -60, 60);
		state.xRot = lookY * 25;
		state.setData(HOLDING, raised);

		if (busy) {
			hold(client, player, state, HumanoidArm.RIGHT, ItemStack.EMPTY);
			hold(client, player, state, HumanoidArm.LEFT, ItemStack.EMPTY);
		} else if (!held.isEmpty()) {
			hold(client, player, state, player.getMainArm(), held);
		}

		return state;
	}

	private static void hold(Minecraft client, LocalPlayer player, AvatarRenderState state, HumanoidArm arm, ItemStack stack) {
		boolean right = arm == HumanoidArm.RIGHT;
		HumanoidModel.ArmPose pose = stack.isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;

		if (right) {
			state.rightArmPose = pose;
			state.rightHandItemStack = stack;
		} else {
			state.leftArmPose = pose;
			state.leftHandItemStack = stack;
		}

		client.getItemModelResolver().updateForLiving(right ? state.rightHandItemState : state.leftHandItemState, stack,
				right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, player);
	}

	private List<HeroStage.Carried> carried(List<ItemStack> grid, ItemStack crafted) {
		float breath = Mth.sin(clock * 1.7f) * 0.1f;
		float grow = 1 - (1 - pop) * (1 - pop) * 0.7f + Mth.sin(pop * Mth.PI) * 0.16f;

		if (!crafted.isEmpty()) {
			return List.of(carry(crafted, 0, 18 + breath, 9, 0.75f * grow, 0.3f));
		}

		List<Integer> filled = new ArrayList<>();

		for (int i = 0; i < grid.size(); i++) {
			if (!grid.get(i).isEmpty()) {
				filled.add(i);
			}
		}

		double middleX = filled.stream().mapToInt(i -> i % 2).average().orElse(0);
		double middleY = filled.stream().mapToInt(i -> i / 2).average().orElse(0);
		return filled.stream().map(i -> carry(grid.get(i), (float) (i % 2 - middleX) * 6.4f, 17.5f + (float) (middleY - i / 2) * 6 + breath, 9, 0.4f,
				i % 2 == 0 ? 0.3f : -0.3f)).toList();
	}

	private static HeroStage.Carried carry(ItemStack stack, float right, float up, float front, float size, float yaw) {
		var item = ForgeStage.modelOf(stack, ItemDisplayContext.NONE);
		boolean block = item.usesBlockLight() && item.getModelBoundingBox().getZsize() > 0.3;
		return new HeroStage.Carried(item, right * PIXEL, up * PIXEL, front * PIXEL, block ? size * 0.75f : size, block ? 0.7f : yaw, block ? 0.35f : 0.1f);
	}
}
