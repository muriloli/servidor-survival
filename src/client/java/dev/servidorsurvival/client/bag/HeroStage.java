package dev.servidorsurvival.client.bag;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.servidorsurvival.client.mixin.GuiGraphicsExtractorAccessor;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/** O personagem em pé, com os itens da fabricação à frente das mãos. */
record HeroStage(int x0, int y0, int x1, int y1, float scale, AvatarRenderState hero, float tilt, List<Carried> carried) implements PictureInPictureRenderState {
	private static final float HALF_HEIGHT = 0.95f;

	/** Posição a partir do meio dos pés, em blocos: {@code right} é a direita de quem olha a tela. */
	record Carried(ItemStackRenderState item, float right, float up, float front, float size, float yaw, float pitch) {
	}

	static void register() {
		PictureInPictureRendererRegistry.register(context -> new Renderer());
	}

	void addTo(GuiGraphicsExtractor graphics) {
		((GuiGraphicsExtractorAccessor) graphics).servidorsurvival$guiRenderState().addPicturesInPictureState(this);
	}

	@Override
	public @Nullable ScreenRectangle scissorArea() {
		return null;
	}

	@Override
	public ScreenRectangle bounds() {
		return new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
	}

	private static final class Renderer extends PictureInPictureRenderer<HeroStage> {
		@Override
		public Class<HeroStage> getRenderStateClass() {
			return HeroStage.class;
		}

		@Override
		protected void renderToTexture(HeroStage stage, PoseStack poseStack, SubmitNodeCollector collector) {
			Minecraft client = Minecraft.getInstance();
			client.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
			Quaternionf tilt = new Quaternionf().rotateX(stage.tilt);
			poseStack.translate(0, HALF_HEIGHT, 0);
			poseStack.mulPose(new Quaternionf().rotateZ((float) Math.PI).mul(tilt));
			CameraRenderState camera = new CameraRenderState();
			camera.orientation = tilt.conjugate(new Quaternionf()).rotateY((float) Math.PI);
			client.getEntityRenderDispatcher().submit(stage.hero, camera, 0, 0, 0, poseStack, collector);
			poseStack.mulPose(Axis.YP.rotationDegrees(180 - stage.hero.bodyRot));

			for (Carried carried : stage.carried) {
				Vec3 center = carried.item.getModelBoundingBox().getCenter();
				poseStack.pushPose();
				poseStack.translate(-carried.right, carried.up, -carried.front);
				poseStack.scale(carried.size, carried.size, carried.size);
				poseStack.mulPose(Axis.XP.rotation(carried.pitch));
				poseStack.mulPose(Axis.YP.rotation((float) Math.PI + carried.yaw));
				poseStack.translate(-center.x, -center.y, -center.z);
				carried.item.submit(poseStack, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
				poseStack.popPose();
			}
		}

		@Override
		protected float getTranslateY(int height, int guiScale) {
			return height / 2f;
		}

		@Override
		protected String getTextureLabel() {
			return "bag hero";
		}
	}
}
