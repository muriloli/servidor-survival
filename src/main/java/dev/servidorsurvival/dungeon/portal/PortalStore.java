package dev.servidorsurvival.dungeon.portal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.servidorsurvival.ServidorSurvival;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Portais abertos, guardados com o mundo. */
final class PortalStore extends SavedData {
	private static final Codec<PortalStore> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.fieldOf("next").forGetter(store -> store.next),
			Codec.LONG.fieldOf("spawn_at").forGetter(store -> store.spawnAt),
			Portal.CODEC.listOf().fieldOf("portals").forGetter(store -> store.portals)).apply(instance, PortalStore::new));
	private static final SavedDataType<PortalStore> TYPE = new SavedDataType<>(ServidorSurvival.id("portais"), () -> new PortalStore(1, 0, List.of()), CODEC, null);

	int next;
	/** Segundos do relógio em que o próximo portal nasce. */
	long spawnAt;
	final List<Portal> portals;

	private PortalStore(int next, long spawnAt, List<Portal> portals) {
		this.next = next;
		this.spawnAt = spawnAt;
		this.portals = new ArrayList<>(portals);
	}

	static PortalStore of(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}
}
