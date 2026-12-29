package dev.servidorsurvival.client.mixin.vfx;

import dev.servidorsurvival.client.vfx.ChangedSections;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SectionRenderDispatcher.RenderSection.class)
abstract class RenderSectionMixin {
	@Shadow
	private volatile long sectionNode;

	@Inject(method = "setSectionMesh", at = @At("RETURN"))
	private void servidorsurvival$changed(SectionMesh mesh, CallbackInfoReturnable<SectionMesh> info) {
		ChangedSections.add(sectionNode);
	}
}
