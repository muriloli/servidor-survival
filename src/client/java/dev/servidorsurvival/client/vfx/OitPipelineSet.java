package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.function.Consumer;
import net.minecraft.client.renderer.RenderPipelines;

/** A 26.2 não tem esta forma de transparência. O ImmersiveVFX cria o conjunto, mas nada chega a desenhar com ele. */
public record OitPipelineSet(RenderPipeline depthBoundsPipeline, RenderPipeline transmittancePipeline, RenderPipeline accumulatePipeline) {
	public static Builder builder(String name, RenderPipeline.Builder pipeline) {
		return new Builder();
	}

	public RenderPipeline getPipeline(OitStage stage) {
		return depthBoundsPipeline;
	}

	public static final class Builder {
		public Builder withDepthBoundsModifier(Consumer<RenderPipeline.Builder> modifier) {
			return this;
		}

		public Builder withTransmittanceModifier(Consumer<RenderPipeline.Builder> modifier) {
			return this;
		}

		public Builder withAccumulateModifier(Consumer<RenderPipeline.Builder> modifier) {
			return this;
		}

		public Builder withoutDepthTest() {
			return this;
		}

		public OitPipelineSet build() {
			return new OitPipelineSet(RenderPipelines.GUI, RenderPipelines.GUI, RenderPipelines.GUI);
		}
	}
}
