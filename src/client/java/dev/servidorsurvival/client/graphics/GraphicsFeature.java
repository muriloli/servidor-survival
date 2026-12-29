package dev.servidorsurvival.client.graphics;

import com.macatmovie.livingwind.config.ClientWindConfig;
import com.pockyl.rustling_leaves.Config;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Efeitos de outros mods, ligados e desligados com o jogo aberto. As classes de cada mod só são tocadas se ele estiver instalado. */
public enum GraphicsFeature {
	GRASS("grassiergrass") {
		@Override
		boolean read() {
			return Grass.enabled();
		}

		@Override
		void write(boolean enabled) {
			Grass.setEnabled(enabled);
		}
	},
	WIND("livingwind_client") {
		@Override
		boolean read() {
			return ClientWindConfig.WIND_STREAKS_ENABLED.get();
		}

		@Override
		void write(boolean enabled) {
			ClientWindConfig.WIND_STREAKS_ENABLED.set(enabled);
			ClientWindConfig.AMBIENT_PARTICLES.set(enabled);
			ClientWindConfig.LEAF_PARTICLES_ENABLED.set(enabled);
		}
	},
	LEAVES("rustling_leaves") {
		@Override
		boolean read() {
			return maxLeaves().get() > 0;
		}

		@Override
		void write(boolean enabled) {
			maxLeaves().set(enabled ? maxLeaves().getDefault() : 0);
			maxLeaves().save();
		}

		private ModConfigSpec.ConfigValue<Integer> maxLeaves() {
			return Config.SPEC.getValues().get("leaves.maxLeaves");
		}
	},
	FOLIAGE("polytone") {
		@Override
		public boolean available() {
			return super.available() && pack().isPresent();
		}

		@Override
		boolean read() {
			return packs().getSelectedIds().contains(pack().orElseThrow());
		}

		@Override
		void write(boolean enabled) {
			String pack = pack().orElseThrow();
			boolean changed = enabled ? packs().addPack(pack) : packs().removePack(pack);

			if (changed) {
				Minecraft.getInstance().options.updateResourcePacks(packs());
			}
		}

		private Optional<String> pack() {
			return packs().getAvailableIds().stream().filter(id -> id.contains("rainbows-foliage")).findFirst();
		}

		private PackRepository packs() {
			return Minecraft.getInstance().getResourcePackRepository();
		}
	},
	DISTANT_TERRAIN("distanthorizons") {
		@Override
		boolean read() {
			return DistantTerrain.enabled();
		}

		@Override
		void write(boolean enabled) {
			DistantTerrain.setEnabled(enabled);
		}
	};

	private final String modId;

	GraphicsFeature(String modId) {
		this.modId = modId;
	}

	abstract boolean read();

	abstract void write(boolean enabled);

	public boolean available() {
		return FabricLoader.getInstance().isModLoaded(modId);
	}

	public boolean enabled() {
		return available() && read();
	}

	public void set(boolean enabled) {
		if (available() && read() != enabled) {
			write(enabled);
		}
	}
}
