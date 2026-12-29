package dev.servidorsurvival.client.firearm;

import com.mojang.serialization.MapCodec;
import dev.servidorsurvival.firearm.FirearmItem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Fração da volta dos canos da gatling. Eles aceleram antes do primeiro tiro e depois passam um cano por tiro. */
public record FirearmSpin() implements RangeSelectItemModelProperty {
	public static final MapCodec<FirearmSpin> CODEC = MapCodec.unit(new FirearmSpin());

	private static final float TICKS_PER_TURN = 12;

	@Override
	public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
		LivingEntity shooter = owner == null ? null : owner.asLivingEntity();

		if (shooter == null || FirearmItem.rounds(stack) == 0 || !FirearmControls.isSpinning(shooter, stack)) {
			return 0;
		}

		float ticks = FirearmControls.ticksRunning(shooter);
		float speedingUp = Math.min(ticks, FirearmItem.SPIN_UP_TICKS);
		float turns = speedingUp * speedingUp / (2 * FirearmItem.SPIN_UP_TICKS * TICKS_PER_TURN) + (ticks - speedingUp) / TICKS_PER_TURN;
		return turns % 1;
	}

	@Override
	public MapCodec<FirearmSpin> type() {
		return CODEC;
	}
}
