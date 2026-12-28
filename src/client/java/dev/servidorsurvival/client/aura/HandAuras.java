package dev.servidorsurvival.client.aura;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.servidorsurvival.forge.AuraLook;
import dev.servidorsurvival.forge.AuraTrail;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Auras das armas nas mãos, a do próprio jogador e as de quem está por perto. */
public final class HandAuras {
	private static final int MOST_AT_ONCE = 24;
	private static final double FARTHEST = 40;
	private static final long IDLE_TICKS = 40;
	/** Aviva a aura na corrida sem acender o rastro do golpe. */
	private static final float RUNNING_EFFORT = 0.35f;
	/** O rastro some perto da câmera, que na corrida fica bem no caminho dele. */
	private static final float TRAIL_NEAREST = 1.2f;
	private static final float TRAIL_CLEAR = 3;
	private static final Map<Hand, Held> AURAS = new HashMap<>();

	private record Hand(int entity, boolean left) {
	}

	private static final class Held {
		private final WeaponAura aura = new WeaponAura();
		private final AuraTrail trail = new AuraTrail();
		private @Nullable AuraLook look;
		private long lastSeen;
		private boolean drawing;
	}

	private HandAuras() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(HandAuras::clear));
	}

	public static boolean isHand(ItemDisplayContext context) {
		return switch (context) {
			case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> true;
			default -> false;
		};
	}

	/** Chamado logo depois de o jogo desenhar o item, com a mesma pose. */
	public static void submit(ItemStackRenderState state, ItemDisplayContext context, AuraLook look, LivingEntity holder, PoseStack poseStack,
			SubmitNodeCollector collector) {
		if (ItemShape.isCapturing()) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		Camera camera = client.gameRenderer.mainCamera();

		// Bonecos desenhados dentro de telas não usam a câmera do mundo.
		if (RenderSystem.outputColorTextureOverride != null || holder.isInvisible() || camera.position().distanceTo(holder.position()) > FARTHEST) {
			return;
		}

		Hand hand = new Hand(holder.getId(), context.leftHand());
		Held held = AURAS.get(hand);

		if (held == null) {
			if (AURAS.size() >= MOST_AT_ONCE) {
				return;
			}

			held = new Held();
			AURAS.put(hand, held);
		}

		if (!look.equals(held.look)) {
			held.look = look;
			held.aura.reset();
			held.trail.clear();
		}

		held.lastSeen = client.level.getGameTime();
		boolean ownEyes = holder == camera.entity() && !camera.isDetached();
		Vec3 position = camera.position();
		float attack = holder.getAttackAnim(client.getDeltaTracker().getGameTimeDeltaPartialTick(true));
		ItemShape shape = ItemShape.capture(state, poseStack);
		float effort = attack > 0 && mainArmIsLeft(holder) == hand.left ? 1 : held.aura.swing(place(shape, holder, camera, ownEyes), 2 * shape.radius());
		boolean attacking = effort > 0;
		boolean running = holder.isSprinting() && look.moves();
		held.aura.push(running ? Math.max(effort, RUNNING_EFFORT) : effort);
		// O resto da divisão evita perder precisão longe do centro do mundo.
		Vector3f origin = ownEyes ? null : new Vector3f((float) (position.x % 1024), (float) (position.y % 1024), (float) (position.z % 1024));
		held.aura.submit(shape, look, view(client, camera), origin, attacking ? 0.8f : ownEyes ? 0 : 0.3f, collector);

		if (ownEyes) {
			held.trail.clear();
		} else {
			submitTrail(held.trail, look, shape, running, camera, collector);
		}
	}

	private static void submitTrail(AuraTrail trail, AuraLook look, ItemShape shape, boolean running, Camera camera, SubmitNodeCollector collector) {
		Vec3 eye = camera.position();
		double now = System.nanoTime() / 1.0e9;

		if (running) {
			Vector3f[] ends = shape.ends();
			trail.follow(eye.add(ends[0].x, ends[0].y, ends[0].z), eye.add(ends[1].x, ends[1].y, ends[1].z), now);
		} else {
			trail.rest();
		}

		if (trail.isEmpty()) {
			return;
		}

		Vector3f right = camera.rotation().transform(new Vector3f(0.5f, 0, 0));
		Vector3f up = camera.rotation().transform(new Vector3f(0, 0.5f, 0));
		collector.order(1).submitCustomGeometry(new PoseStack(), RenderTypes.eyes(SurfaceLight.TEXTURE), (pose, buffer) ->
				trail.draw(now, look, (x, y, z, size, color) -> {
					Vector3f point = new Vector3f((float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z));
					float clear = (point.length() - TRAIL_NEAREST) / (TRAIL_CLEAR - TRAIL_NEAREST);

					if (clear > 0) {
						square(buffer, point, right, up, (float) size, clear < 1 ? ARGB.color((int) (ARGB.alpha(color) * clear), color) : color);
					}
				}));
	}

	private static void square(VertexConsumer buffer, Vector3f center, Vector3f right, Vector3f up, float size, int color) {
		SurfaceLight.vertex(buffer, new Vector3f(center).fma(-size, right).fma(size, up), color);
		SurfaceLight.vertex(buffer, new Vector3f(center).fma(-size, right).fma(-size, up), color);
		SurfaceLight.vertex(buffer, new Vector3f(center).fma(size, right).fma(-size, up), color);
		SurfaceLight.vertex(buffer, new Vector3f(center).fma(size, right).fma(size, up), color);
	}

	/** Posição da arma em relação ao corpo ou, em primeira pessoa, à câmera, para andar e olhar em volta não contarem. */
	private static Vector3f place(ItemShape shape, LivingEntity holder, Camera camera, boolean ownEyes) {
		if (ownEyes) {
			return camera.rotation().transformInverse(shape.center(), new Vector3f());
		}

		Vec3 body = holder.getPosition(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true)).subtract(camera.position());
		return new Vector3f(shape.center()).sub((float) body.x, (float) body.y, (float) body.z);
	}

	private static WeaponAura.View view(Minecraft client, Camera camera) {
		float focal = client.getWindow().getHeight() / 2f / (float) Math.tan(Math.toRadians(client.options.fov().get()) / 2);
		return new WeaponAura.View(new Quaternionf(camera.rotation()), true, focal);
	}

	private static boolean mainArmIsLeft(LivingEntity holder) {
		return holder.getMainArm() == HumanoidArm.LEFT;
	}

	public static void hit(@Nullable Entity attacker) {
		if (attacker instanceof LivingEntity living) {
			Held held = AURAS.get(new Hand(living.getId(), mainArmIsLeft(living)));

			if (held != null && held.look != null && held.look.grand()) {
				held.aura.burst();
			}
		}
	}

	private static void tick() {
		Minecraft client = Minecraft.getInstance();

		if (client.level == null) {
			return;
		}

		AURAS.entrySet().removeIf(entry -> {
			boolean idle = client.level.getGameTime() - entry.getValue().lastSeen > IDLE_TICKS;

			if (idle) {
				entry.getValue().aura.close();
			}

			return idle;
		});
		AURAS.forEach((hand, held) -> followBow(client, hand, held));
	}

	/** O ataque do arco é puxar e soltar: a aura cresce enquanto a corda estica e estoura no disparo. */
	private static void followBow(Minecraft client, Hand hand, Held held) {
		boolean drawing = client.level.getEntity(hand.entity) instanceof LivingEntity holder && holder.isUsingItem() && AuraLooks.of(holder.getUseItem()).isPresent();

		if (drawing) {
			LivingEntity holder = (LivingEntity) client.level.getEntity(hand.entity);
			held.aura.push(Math.min(1, holder.getTicksUsingItem() / 20f) * 0.8f);
		} else if (held.drawing && held.look != null && held.look.grand()) {
			held.aura.burst();
			held.aura.push(1);
		}

		held.drawing = drawing;
	}

	private static void clear() {
		AURAS.values().forEach(held -> held.aura.close());
		AURAS.clear();
	}
}
