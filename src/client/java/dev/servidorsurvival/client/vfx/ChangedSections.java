package dev.servidorsurvival.client.vfx;

import com.shinyflvres.immersivevfx.client.VfxShadows;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Pedaços do mundo que mudaram desde o último quadro. As threads que montam o terreno também escrevem aqui. */
public final class ChangedSections {
	private static final ConcurrentLinkedQueue<Long> SECTIONS = new ConcurrentLinkedQueue<>();

	private ChangedSections() {
	}

	public static void add(long section) {
		SECTIONS.add(section);
	}

	public static void sendTo(VfxShadows shadows) {
		for (Long section = SECTIONS.poll(); section != null; section = SECTIONS.poll()) {
			shadows.sectionChanged(section);
		}
	}
}
