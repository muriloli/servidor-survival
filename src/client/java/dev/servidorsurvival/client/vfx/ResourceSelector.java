package dev.servidorsurvival.client.vfx;

import net.minecraft.resources.Identifier;

public interface ResourceSelector {
	boolean isIncluded(Identifier id);
}
