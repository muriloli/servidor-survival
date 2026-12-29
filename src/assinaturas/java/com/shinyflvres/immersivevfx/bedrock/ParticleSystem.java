package com.shinyflvres.immersivevfx.bedrock;

import java.util.function.Predicate;

public final class ParticleSystem {
	public native void discard(Predicate<String> effect);
}
