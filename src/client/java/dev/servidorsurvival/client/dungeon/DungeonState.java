package dev.servidorsurvival.client.dungeon;

import dev.servidorsurvival.dungeon.portal.PortalKind;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.network.DungeonPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Última cópia do que o servidor contou da masmorra e dos portais, só para desenhar. */
public final class DungeonState {
	/** Área de perigo com a contagem do aviso e da duração feita aqui. */
	static final class Danger {
		final DungeonPayloads.Zone zone;
		double x, z, lastX, lastZ;
		float angle, lastAngle;
		int age;

		private Danger(DungeonPayloads.Zone zone) {
			this.zone = zone;
			x = lastX = zone.x();
			z = lastZ = zone.z();
			angle = lastAngle = zone.angle();
		}

		boolean live() {
			return age >= zone.warn();
		}

		/** Quanto do aviso já passou, de 0 a 1. */
		float warned(float partial) {
			return zone.warn() == 0 ? 1 : Mth.clamp((age + partial) / zone.warn(), 0, 1);
		}

		float radius(float partial) {
			return zone.r() + (live() ? (age + partial - zone.warn()) * zone.speed() / 20 : 0);
		}

		double x(float partial) {
			return Mth.lerp(partial, lastX, x);
		}

		double z(float partial) {
			return Mth.lerp(partial, lastZ, z);
		}

		float angle(float partial) {
			return Mth.lerp(partial, lastAngle, angle);
		}
	}

	static final class Gate {
		final DungeonPayloads.PortalView view;
		final PortalKind kind;
		float awake, lastAwake;

		private Gate(DungeonPayloads.PortalView view) {
			this.view = view;
			kind = PortalKind.of(view.kind());
		}
	}

	private static final float WAKE_SPEED = 0.03F;
	private static final int TITAN_STEP = 2;

	private static DungeonPayloads.@Nullable Enter entered;
	private static DungeonPayloads.@Nullable Status status;
	private static DungeonPayloads.@Nullable MapView map;
	private static DungeonPayloads.@Nullable Titan titan;
	private static DungeonPayloads.@Nullable Titan titanBefore;
	private static int titanAge;
	private static @Nullable Vec3 drift;
	private static DungeonPayloads.@Nullable Mood mood;
	private static int moodAge;
	private static final Map<Integer, Danger> DANGERS = new TreeMap<>();
	private static final List<Gate> GATES = new ArrayList<>();
	private static int ticks;

	private DungeonState() {
	}

	public static void register() {
		receive(DungeonPayloads.Enter.TYPE, payload -> {
			clear();
			entered = payload;
		});
		receive(DungeonPayloads.Leave.TYPE, payload -> {
			DungeonPayloads.Enter before = entered;
			clear();
			if (before != null && payload.won()) {
				Minecraft.getInstance().gui.setScreen(new SummaryScreen(before, payload));
			}
		});
		receive(DungeonPayloads.Status.TYPE, payload -> status = payload);
		receive(DungeonPayloads.Message.TYPE, DungeonHud::message);
		receive(DungeonPayloads.Question.TYPE, payload -> Minecraft.getInstance().gui.setScreen(new QuestionScreen(payload)));
		receive(DungeonPayloads.Found.TYPE, DungeonHud::found);
		receive(DungeonPayloads.MapView.TYPE, payload -> map = payload);
		receive(DungeonPayloads.Zone.TYPE, payload -> DANGERS.put(payload.id(), new Danger(payload)));
		receive(DungeonPayloads.ZoneMove.TYPE, payload -> {
			Danger danger = DANGERS.get(payload.id());
			if (danger != null) {
				danger.x = payload.x();
				danger.z = payload.z();
				danger.angle = payload.angle();
			}
		});
		receive(DungeonPayloads.ZoneGone.TYPE, payload -> DANGERS.remove(payload.id()));
		receive(DungeonPayloads.Titan.TYPE, payload -> {
			titanBefore = titan == null || !titan.portal().equals(payload.portal()) ? payload : titan;
			titan = payload.portal().isEmpty() ? null : payload;
			titanAge = 0;
		});
		receive(DungeonPayloads.Push.TYPE, DungeonState::push);
		receive(DungeonPayloads.Mood.TYPE, payload -> {
			mood = payload;
			moodAge = 0;
		});
		receive(DungeonPayloads.Portals.TYPE, payload -> {
			List<Gate> before = List.copyOf(GATES);
			GATES.clear();
			for (DungeonPayloads.PortalView view : payload.portals()) {
				GATES.add(before.stream().filter(gate -> gate.view.equals(view)).findFirst().orElseGet(() -> new Gate(view)));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			clear();
			GATES.clear();
		});
		ClientTickEvents.END_CLIENT_TICK.register(DungeonState::tick);
	}

	private static <T extends CustomPacketPayload> void receive(CustomPacketPayload.Type<T> type, Consumer<T> store) {
		ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) -> store.accept(payload));
	}

	private static void clear() {
		entered = null;
		status = null;
		map = null;
		titan = titanBefore = null;
		drift = null;
		mood = null;
		DANGERS.clear();
		DungeonHud.clear();
	}

	private static void push(DungeonPayloads.Push payload) {
		Vec3 force = new Vec3(payload.x(), payload.y(), payload.z());
		if (payload.steady()) {
			drift = force.lengthSqr() < 1.0e-6 ? null : force;
			return;
		}
		if (Minecraft.getInstance().player != null) {
			Minecraft.getInstance().player.addDeltaMovement(force);
		}
	}

	private static void tick(Minecraft client) {
		if (client.level == null || client.player == null || client.isPaused()) {
			return;
		}
		ticks++;
		if (entered != null && !DungeonDimension.is(client.level) && ticks % 100 == 0) {
			clear();
		}
		if (drift != null && !client.player.isSpectator()) {
			client.player.addDeltaMovement(drift);
		}
		titanAge++;
		moodAge++;
		DANGERS.values().removeIf(danger -> {
			danger.lastX = danger.x;
			danger.lastZ = danger.z;
			danger.lastAngle = danger.angle;
			return ++danger.age > danger.zone.warn() + danger.zone.life() + 5;
		});
		DANGERS.values().forEach(danger -> DangerEffects.tick(client.level, danger));
		GATES.forEach(gate -> wake(client, gate));
		DungeonHud.tick();
		PortalWeather.tick(client);
	}

	private static void wake(Minecraft client, Gate gate) {
		Vec3 at = Vec3.atBottomCenterOf(gate.view.at());
		double nearest = client.level.players().stream().filter(player -> !player.isSpectator()).mapToDouble(player -> Math.hypot(player.getX() - at.x, player.getZ() - at.z)).min().orElse(1000);
		float wanted = (float) Math.clamp((gate.kind.wake - nearest) / (gate.kind.wake - gate.kind.open), 0, 1);
		gate.lastAwake = gate.awake;
		gate.awake += Mth.clamp(wanted - gate.awake, -WAKE_SPEED, WAKE_SPEED);
		PortalWeather.sounds(client.level, gate, at);
	}

	public static DungeonPayloads.@Nullable Enter entered() {
		return entered;
	}

	static DungeonPayloads.@Nullable Status status() {
		return status;
	}

	static DungeonPayloads.@Nullable MapView map() {
		return map;
	}

	static Iterable<Danger> dangers() {
		return DANGERS.values();
	}

	static List<Gate> gates() {
		return GATES;
	}

	static DungeonPayloads.@Nullable Titan titan() {
		return titan;
	}

	static DungeonPayloads.@Nullable Titan titanBefore() {
		return titanBefore;
	}

	/** Quanto já andou entre as duas últimas poses recebidas. */
	static float titanStep(float partial) {
		return Mth.clamp((titanAge + partial) / TITAN_STEP, 0, 1);
	}

	static DungeonPayloads.@Nullable Mood mood() {
		return mood == null || moodAge > 60 ? null : mood;
	}

	static int ticks() {
		return ticks;
	}
}
