package dev.servidorsurvival.client.bag;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import traben.entity_model_features.EMFAnimationApi;

/** Pacotes como o Fresh Animations refazem os braços depois do jogo; aqui a mochila volta a erguê-los. */
final class ResourcePackPose {
	private ResourcePackPose() {
	}

	static void register() {
		if (FabricLoader.getInstance().isModLoaded("entity_model_features")) {
			ClientLifecycleEvents.CLIENT_STARTED.register(client -> Hook.register());
		}
	}

	private static final class Hook extends EMFAnimationApi.EMFAnimationHook {
		static void register() {
			try {
				EMFAnimationApi.registerAnimationHook(new Hook());
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}

		@Override
		public void onAnimationEnd(AnimationContext context, boolean cancelled) {
			EntityRenderState state = context.activeState() == null ? null : context.activeState().vanillaState();
			var parts = context.animatingModelRoot().getAllVanillaPartsByNameEMF();
			ModelPart right = parts.get("right_arm");
			ModelPart left = parts.get("left_arm");

			if (state != null && right != null && left != null) {
				Hero.raiseArms(right, left, state);
			}
		}
	}
}
