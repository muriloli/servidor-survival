package dev.servidorsurvival.client.firearm;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.firearm.Bullet;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

final class BulletRenderer extends ArrowRenderer<Bullet, BulletRenderer.State> {
	private static final Identifier TEXTURE = ServidorSurvival.id("textures/entity/bullet.png");
	private static final double NEAR = 2.5;

	static final class State extends ArrowRenderState {
		private Vec3 offset;
	}

	BulletRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	/** Na saída do cano, a bala encostada na câmera taparia a tela. */
	@Override
	public boolean shouldRender(Bullet bullet, Frustum frustum, double x, double y, double z) {
		return bullet.distanceToSqr(x, y, z) > NEAR * NEAR && super.shouldRender(bullet, frustum, x, y, z);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Bullet bullet, State state, float partialTick) {
		super.extractRenderState(bullet, state, partialTick);
		state.offset = FirearmMuzzle.offset(bullet, partialTick);
	}

	@Override
	public Vec3 getRenderOffset(State state) {
		return state.offset == null ? Vec3.ZERO : state.offset;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.offset != null) {
			super.submit(state, pose, collector, camera);
		}
	}

	@Override
	protected Identifier getTextureLocation(State state) {
		return TEXTURE;
	}
}
