package dev.servidorsurvival.client.aura;

import dev.servidorsurvival.forge.AuraLook;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/** O que o desenho do item precisa lembrar entre ler a arma na mão e desenhá-la. */
public interface ForgedItemState {
	void servidorsurvival$setForge(@Nullable AuraLook look, @Nullable LivingEntity holder);
}
