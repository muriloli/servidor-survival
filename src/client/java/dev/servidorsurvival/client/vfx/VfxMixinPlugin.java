package dev.servidorsurvival.client.vfx;

import dev.servidorsurvival.vfx.VfxAdapter;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Sem o ImmersiveVFX, ou com uma versão que a ponte não conhece, nenhum destes mixins entra no jogo. */
public final class VfxMixinPlugin implements IMixinConfigPlugin {
	@Override
	public boolean shouldApplyMixin(String target, String mixin) {
		return VfxAdapter.active() && (!target.startsWith("net.caffeinemc.") || FabricLoader.getInstance().isModLoaded("sodium"));
	}

	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(Set<String> mine, Set<String> others) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {
	}

	@Override
	public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
	}
}
