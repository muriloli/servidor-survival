package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.forge.SpellBooks;
import java.util.List;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PackRepository.class)
abstract class PackRepositoryMixin {
	@ModifyReturnValue(method = "rebuildSelected", at = @At("RETURN"))
	private List<Pack> servidorsurvival$removeSpellBooksLast(List<Pack> selected) {
		return SpellBooks.packLast(selected);
	}
}
