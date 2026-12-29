package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.network.DungeonPayloads;
import dev.servidorsurvival.network.Requests;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Um jogador dentro da masmorra. Moedas, frascos, bênçãos e prêmios são de cada um; chaves e selos são do grupo. */
public final class Hunter {
	private static final Identifier HEALTH = ServidorSurvival.id("dungeon_health");
	private static final Identifier SPEED = ServidorSurvival.id("dungeon_speed");
	private static final Identifier PACE = ServidorSurvival.id("dungeon_pace");
	private static final Identifier GRAVITY = ServidorSurvival.id("dungeon_gravity");
	static final int FLASKS = 3;

	public final UUID id;
	private ServerPlayer player;
	int coins;
	int flasks = FLASKS;
	public int souls;
	int revives;
	double melee = 1;
	double ranged = 1;
	double armor = 1;
	double crit;
	double dodge;
	double thorns;
	double leech;
	double coinBonus = 1;
	int chain;
	boolean chill;
	int pity;
	final List<String> blessings = new ArrayList<>();
	final List<ItemStack> loot = new ArrayList<>();
	Vec3 checkpoint = Vec3.ZERO;
	Vec3 safe = Vec3.ZERO;
	int lost;
	int kills;
	int falls;
	@Nullable Choice choice;
	Place place;
	/** Caiu enquanto o grupo ainda lutava: volta para a sala neste tick. */
	int returnsAt = -1;
	int guardedUntil;
	int flaskWait;
	int hurtAt = -1000;
	int struckAt;
	/** Reserva de quem saiu do servidor no meio da partida. */
	int offlineSince = -1;
	Vec3 lastStep = Vec3.ZERO;
	/** Para onde andou no último tick. */
	Vec3 heading = Vec3.ZERO;
	private Vec3 drift = Vec3.ZERO;
	/** Blocos por segundo no chão, medidos de um tick para o outro. */
	public double pace;
	public double air = 100;
	public int focus;
	public double cold;
	public double noise;
	public int spirits;
	public int combo;
	private double currentPace = 1;
	private double currentGravity = 1;

	Hunter(ServerPlayer player) {
		id = player.getUUID();
		this.player = player;
	}

	public ServerPlayer player() {
		return player;
	}

	void rejoin(ServerPlayer current) {
		player = current;
		offlineSince = -1;
	}

	/** Conectado, vivo e dentro da masmorra. */
	boolean present() {
		return offlineSince < 0 && !player.hasDisconnected() && !player.isRemoved();
	}

	/** Em condição de lutar agora. */
	public boolean up() {
		return present() && returnsAt < 0 && !player.isSpectator() && player.isAlive();
	}

	public double x() {
		return player.getX();
	}

	public double y() {
		return player.getY();
	}

	public double z() {
		return player.getZ();
	}

	public Vec3 at() {
		return player.position();
	}

	/** Direção do olhar na mesma medida da planta: 0 é sul e cresce para o leste. */
	public double yaw() {
		return -Math.toRadians(player.getYRot());
	}

	public Place place() {
		return place;
	}

	public boolean falling() {
		return !player.onGround() && player.getDeltaMovement().y < -0.05;
	}

	void bless(String blessing) {
		blessings.add(blessing);
		switch (blessing) {
			case "lamina" -> melee *= 1.25;
			case "arco" -> ranged *= 1.35;
			case "vida" -> {
				change(Attributes.MAX_HEALTH, HEALTH, 6 * blessings.stream().filter("vida"::equals).count(), AttributeModifier.Operation.ADD_VALUE);
				heal(player.getMaxHealth());
			}
			case "passos" -> change(Attributes.MOVEMENT_SPEED, SPEED, 0.15 * blessings.stream().filter("passos"::equals).count(), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			case "sanguessuga" -> leech += 1;
			case "esquiva" -> dodge = 1 - (1 - dodge) * 0.85;
			case "espinhos" -> thorns += 0.6;
			case "critico" -> crit += 0.2;
			case "escudo" -> armor *= 0.82;
			case "pocao" -> flasks += 2;
			case "corrente" -> chain++;
			case "gelo" -> chill = true;
			case "segunda" -> revives++;
			case "moeda" -> coinBonus += 0.5;
			default -> ServidorSurvival.LOGGER.warn("Bênção desconhecida: {}", blessing);
		}
	}

	/** Refaz nos atributos o que as bênçãos dão, depois de o jogador reconectar. */
	void restoreBody() {
		long health = blessings.stream().filter("vida"::equals).count(), speed = blessings.stream().filter("passos"::equals).count();
		if (health > 0) {
			change(Attributes.MAX_HEALTH, HEALTH, 6 * health, AttributeModifier.Operation.ADD_VALUE);
		}
		if (speed > 0) {
			change(Attributes.MOVEMENT_SPEED, SPEED, 0.15 * speed, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		}
	}

	/** No andar seguinte continuam as bênçãos e os prêmios, mas não o que era daquela planta. */
	void nextFloor() {
		souls = 0;
		choice = null;
		returnsAt = -1;
		flaskWait = 0;
		hurtAt = -1000;
		struckAt = 0;
		air = 100;
		focus = 0;
		cold = 0;
		noise = 0;
		spirits = 0;
		drift(Vec3.ZERO);
		remove(Attributes.MOVEMENT_SPEED, PACE);
		remove(Attributes.GRAVITY, GRAVITY);
		currentPace = 1;
		currentGravity = 1;
	}

	/** Tira tudo o que só vale dentro da masmorra. */
	void restoreAll() {
		remove(Attributes.MAX_HEALTH, HEALTH);
		remove(Attributes.MOVEMENT_SPEED, SPEED);
		remove(Attributes.MOVEMENT_SPEED, PACE);
		remove(Attributes.GRAVITY, GRAVITY);
		player.removeEffect(MobEffects.LEVITATION);
		player.removeEffect(MobEffects.WITHER);
		player.removeEffect(MobEffects.POISON);
		player.clearFire();
		player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
	}

	/** Velocidade e gravidade da regra da masmorra, só quando mudam. */
	void setPace(double value, double gravity) {
		if (value != currentPace) {
			currentPace = value;
			change(Attributes.MOVEMENT_SPEED, PACE, value - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
		if (gravity != currentGravity) {
			currentGravity = gravity;
			change(Attributes.GRAVITY, GRAVITY, gravity - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
	}

	private void change(Holder<Attribute> attribute, Identifier key, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance != null) {
			instance.removeModifier(key);
			if (amount != 0) {
				instance.addTransientModifier(new AttributeModifier(key, amount, operation));
			}
		}
	}

	private void remove(Holder<Attribute> attribute, Identifier key) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance != null) {
			instance.removeModifier(key);
		}
	}

	public void heal(double amount) {
		if (player.getHealth() < player.getMaxHealth()) {
			player.heal((float) amount);
			player.level().sendParticles(ParticleTypes.HEART, x(), y() + 1.6, z(), 3, 0.35, 0.3, 0.35, 0);
		}
	}

	public void afflict(@Nullable String effect) {
		if (effect == null) {
			return;
		}
		switch (effect) {
			case "slow" -> give(MobEffects.SLOWNESS, 40, 2);
			case "poison" -> give(MobEffects.POISON, 80, 0);
			case "wither" -> give(MobEffects.WITHER, 80, 0);
			case "weak" -> give(MobEffects.WEAKNESS, 60, 0);
			case "levitate" -> give(MobEffects.LEVITATION, 45, 1);
			case "dark" -> give(MobEffects.DARKNESS, 60, 0);
			default -> ServidorSurvival.LOGGER.warn("Efeito desconhecido: {}", effect);
		}
	}

	public void give(Holder<MobEffect> effect, int ticks, int strength) {
		player.addEffect(new MobEffectInstance(effect, ticks, strength, false, false, true));
	}

	/** Empurra na horizontal, em blocos por segundo. */
	public void push(double angle, double force) {
		Requests.send(player, new DungeonPayloads.Push(Math.sin(angle) * force / 20, 0, Math.cos(angle) * force / 20, false));
	}

	public void launch(double upward) {
		player.resetFallDistance();
		Requests.send(player, new DungeonPayloads.Push(0, upward / 20, 0, false));
	}

	/** Força constante, como vento ou correnteza. Vale até mudar. */
	void drift(Vec3 perTick) {
		if (perTick.distanceToSqr(drift) > 1.0e-6) {
			drift = perTick;
			Requests.send(player, new DungeonPayloads.Push(perTick.x, perTick.y, perTick.z, true));
		}
	}
}
