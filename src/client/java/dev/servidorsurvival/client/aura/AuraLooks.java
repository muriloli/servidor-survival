package dev.servidorsurvival.client.aura;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.config.ForgeRules;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.forge.AuraLook;
import dev.servidorsurvival.forge.AuraMotion;
import dev.servidorsurvival.forge.ForgeData;
import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;

public final class AuraLooks {
	private AuraLooks() {
	}

	public static Optional<AuraLook> of(ItemStack stack) {
		ForgeData data = ForgeItems.data(stack);
		GameConfig config = ClientState.config();

		if (data.level() == 0 || config == null) {
			return Optional.empty();
		}

		String power = data.powers().get(Math.min(data.motion(), data.level() - 1));
		AuraMotion motion = config.forge().power(power).map(ForgeRules.Power::motion).orElse(AuraMotion.WEIGHT);
		return Optional.of(new AuraLook(ForgeTier.ofLevel(data.level()), motion));
	}
}
