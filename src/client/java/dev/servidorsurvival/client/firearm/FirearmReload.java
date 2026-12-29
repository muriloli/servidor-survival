package dev.servidorsurvival.client.firearm;

import com.mojang.serialization.MapCodec;
import dev.servidorsurvival.firearm.FirearmItem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Escolhe o quadro da arma: 0 carregada, 1 vazia e de 2 a 3 a recarga. */
public record FirearmReload() implements RangeSelectItemModelProperty {
	public static final MapCodec<FirearmReload> CODEC = MapCodec.unit(new FirearmReload());

	private static final float LOADED = 0;
	private static final float EMPTY = 1;
	private static final float RELOADING = 2;

	@Override
	public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
		if (FirearmItem.rounds(stack) > 0) {
			return LOADED;
		}

		LivingEntity shooter = owner == null ? null : owner.asLivingEntity();
		return shooter != null && FirearmControls.isReloading(shooter, stack) ? RELOADING + Math.min(0.999f, FirearmControls.reloadProgress(shooter)) : EMPTY;
	}

	@Override
	public MapCodec<FirearmReload> type() {
		return CODEC;
	}
}
