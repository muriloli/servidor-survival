package dev.servidorsurvival.client.aura;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.servidorsurvival.client.mixin.GuiGraphicsExtractorAccessor;
import dev.servidorsurvival.forge.AuraLook;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A arma em 3D no centro da Forja, com o mesmo modelo que o jogador segura. */
public record ForgeStage(int x0, int y0, int x1, int y1, @Nullable ScreenRectangle scissorArea, ItemStackRenderState item, float turnX, float turnY,
		float zoom, float heat, @Nullable AuraLook look, WeaponAura aura) implements PictureInPictureRenderState {
	private static final float FILL = 0.58f;

	public static void register() {
		PictureInPictureRendererRegistry.register(context -> new Renderer());
	}

	/** Fora de qualquer mão, o jogo usa o modelo de segurar sem aplicar a pose dela. */
	public static ItemStackRenderState modelOf(ItemStack stack, ItemDisplayContext context) {
		Minecraft client = Minecraft.getInstance();
		ItemStackRenderState state = new ItemStackRenderState();
		client.getItemModelResolver().updateForTopItem(state, stack, context, client.level, client.player, 0);
		return state;
	}

	public static void draw(GuiGraphicsExtractor graphics, int x, int y, int size, ItemStack stack, float turnX, float turnY, float zoom, float heat,
			@Nullable AuraLook look, WeaponAura aura) {
		((GuiGraphicsExtractorAccessor) graphics).servidorsurvival$guiRenderState().addPicturesInPictureState(new ForgeStage(x, y, x + size, y + size, null,
				modelOf(stack, ItemDisplayContext.NONE), turnX, turnY, zoom, heat, look, aura));
	}

	@Override
	public float scale() {
		AABB box = item.getModelBoundingBox();
		double diagonal = Math.sqrt(box.getXsize() * box.getXsize() + box.getYsize() * box.getYsize() + box.getZsize() * box.getZsize());
		return (float) ((x1 - x0) * FILL * zoom / Math.max(0.1, diagonal));
	}

	@Override
	public @Nullable ScreenRectangle bounds() {
		return PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea);
	}

	private static final class Renderer extends PictureInPictureRenderer<ForgeStage> {
		@Override
		public Class<ForgeStage> getRenderStateClass() {
			return ForgeStage.class;
		}

		@Override
		protected void renderToTexture(ForgeStage stage, PoseStack poseStack, SubmitNodeCollector collector) {
			Vec3 center = stage.item.getModelBoundingBox().getCenter();
			poseStack.scale(1, -1, -1);
			poseStack.mulPose(Axis.XP.rotation(stage.turnX));
			poseStack.mulPose(Axis.YP.rotation(stage.turnY));
			poseStack.translate(-center.x, -center.y, -center.z);
			Minecraft.getInstance().gameRenderer.lighting().setupFor(stage.item.usesBlockLight() ? Lighting.Entry.ITEMS_3D : Lighting.Entry.ITEMS_FLAT);
			stage.item.submit(poseStack, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
			ItemShape shape = ItemShape.capture(stage.item, poseStack);

			if (stage.look != null) {
				stage.aura.submit(shape, stage.look, WeaponAura.View.FLAT, null, 0, collector);
			}

			if (stage.heat > 0) {
				WeaponAura.submit(shape, SurfaceLight.embers(stage.heat, WeaponAura.seconds()), collector);
			}
		}

		@Override
		protected float getTranslateY(int height, int guiScale) {
			return height / 2f;
		}

		@Override
		protected String getTextureLabel() {
			return "forge";
		}
	}
}
