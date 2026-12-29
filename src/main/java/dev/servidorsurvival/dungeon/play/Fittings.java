package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Prop;
import dev.servidorsurvival.dungeon.gen.PropKind;
import dev.servidorsurvival.dungeon.world.Blueprint;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.TrialSpawnerBlock;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawnerState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import org.jspecify.annotations.Nullable;

/** Os objetos da masmorra: que blocos eles ocupam, o que dizem a quem olha e o que fazem ao serem usados ou quebrados. */
final class Fittings {
	private static final int POTION_PRICE = 18, BLESSING_PRICE = 45, CHEST_PRICE = 60;
	private static final int TORCH_TICKS = 20 * 13;

	private final Run run;
	private final Map<BlockPos, Fixture> blocks = new HashMap<>();

	Fittings(Run run) {
		this.run = run;
		for (Prop prop : run.dungeon.grid().props) {
			Fixture fixture = new Fixture(prop);
			run.fixtures.add(fixture);
			place(fixture);
		}
	}

	Fixture at(BlockPos pos) {
		return blocks.get(pos);
	}

	List<Fixture> of(Place place, String type) {
		return run.fixtures.stream().filter(fixture -> fixture.room == place.id && fixture.is(type) && !fixture.gone).toList();
	}

	void place(Fixture fixture) {
		BlockPos pos = fixture.pos;
		switch (fixture.type) {
			case "portal" -> arch(fixture, Blocks.STAINED_GLASS_PANE.pick(DyeColor.PURPLE).defaultBlockState());
			case "descida" -> arch(fixture, Blocks.STAINED_GLASS_PANE.pick(DyeColor.ORANGE).defaultBlockState());
			case "passagem" -> arch(fixture, Blocks.STAINED_GLASS_PANE.pick(DyeColor.CYAN).defaultBlockState());
			case "lanterna" -> {
				put(fixture, pos, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
				put(fixture, pos.above(), Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
			}
			case "cristal" -> {
				put(fixture, pos, Blocks.AMETHYST_BLOCK.defaultBlockState());
				put(fixture, pos.above(), Blocks.AMETHYST_CLUSTER.defaultBlockState());
			}
			case "premio" -> put(fixture, pos, Blocks.LODESTONE.defaultBlockState());
			case "escudo" -> put(fixture, pos, Blocks.CRYING_OBSIDIAN.defaultBlockState());
			case "fenda" -> {
			}
			default -> put(fixture, PropKind.of(fixture.type).floor() && !fixture.is("trilho") ? pos.below() : pos, state(fixture));
		}
	}

	private BlockState state(Fixture fixture) {
		return switch (fixture.type) {
			case "bau" -> Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, toward(fixture));
			case "alavanca", "comporta", "nivel", "relogio" -> Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR).setValue(LeverBlock.POWERED, fixture.used);
			case "braseiro" -> Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, fixture.lit > 0);
			case "fonte" -> Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3);
			case "selo" -> Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(RespawnAnchorBlock.CHARGE, fixture.lit > 0 ? 4 : 0);
			case "totem" -> Blocks.TRIAL_SPAWNER.defaultBlockState().setValue(TrialSpawnerBlock.STATE, TrialSpawnerState.ACTIVE);
			default -> Blueprint.block(PropKind.of(fixture.type).block()).defaultBlockState();
		};
	}

	/** O baú olha para o meio da sala. */
	private Direction toward(Fixture fixture) {
		Place place = run.places.get(fixture.room);
		double dx = place.x() - fixture.x(), dz = place.z() - fixture.z();
		return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz >= 0 ? Direction.SOUTH : Direction.NORTH;
	}

	private void arch(Fixture fixture, BlockState pane) {
		BlockState middle = pane.setValue(CrossCollisionBlock.NORTH, true).setValue(CrossCollisionBlock.SOUTH, true);
		for (int h = 0; h < 3; h++) {
			put(fixture, fixture.pos.above(h), middle);
			for (Direction side : List.of(Direction.NORTH, Direction.SOUTH)) {
				putIfFree(fixture, fixture.pos.above(h).relative(side), Blocks.CRYING_OBSIDIAN.defaultBlockState());
			}
		}
		putIfFree(fixture, fixture.pos.above(3), Blocks.CRYING_OBSIDIAN.defaultBlockState());
	}

	private void putIfFree(Fixture fixture, BlockPos pos, BlockState state) {
		if (run.site.state(pos).isAir()) {
			put(fixture, pos, state);
		}
	}

	private void put(Fixture fixture, BlockPos pos, BlockState state) {
		blocks.put(pos, fixture);
		run.site.set(run.level, pos, state);
	}

	void refresh(Fixture fixture) {
		if (!fixture.gone) {
			place(fixture);
		}
	}

	void remove(Fixture fixture) {
		fixture.gone = true;
		blocks.entrySet().removeIf(entry -> {
			if (entry.getValue() != fixture) {
				return false;
			}
			run.site.restore(run.level, entry.getKey());
			return true;
		});
	}

	void revive(Fixture fixture) {
		fixture.gone = false;
		fixture.hp = fixture.maxHp;
		place(fixture);
	}

	private void move(Fixture fixture, BlockPos to) {
		blocks.remove(fixture.pos);
		run.site.restore(run.level, fixture.pos);
		fixture.pos = to;
		place(fixture);
	}

	/** Coloca um objeto novo no ponto livre mais perto do centro da sala. */
	Fixture add(Place place, String type, double hp) {
		BlockPos best = null;
		double bestScore = 0;
		for (int dz = -place.room.rz; dz <= place.room.rz; dz++) {
			for (int dx = -place.room.rx; dx <= place.room.rx; dx++) {
				if (!place.room.contains(dx, dz)) {
					continue;
				}
				int x = place.room.x + dx, z = place.room.z + dz, y = run.floorAt(x, place.room.y, z, 1);
				double score = Math.hypot(dx, dz);
				if (y < 0 || best != null && score >= bestScore || run.hunters().stream().anyMatch(hunter -> Math.hypot(hunter.x() - x - 0.5, hunter.z() - z - 0.5) < 1.3)
						|| run.fixtures.stream().anyMatch(other -> !other.gone && Math.abs(other.pos.getX() - x) < 2 && Math.abs(other.pos.getZ() - z) < 2)) {
					continue;
				}
				best = new BlockPos(x, y, z);
				bestScore = score;
			}
		}
		Fixture fixture = new Fixture(null, type, place.id, best != null ? best : new BlockPos(place.room.x, place.room.y, place.room.z), hp);
		run.fixtures.add(fixture);
		place(fixture);
		return fixture;
	}

	/** Os que cada jogador usa por conta própria continuam de pé para os outros. */
	private static boolean spent(Fixture fixture, Hunter hunter) {
		return fixture.gone || fixture.used || fixture.taken.contains(hunter.id);
	}

	/** O texto do botão de usar, ou nulo quando não há nada a fazer agora. */
	@Nullable Component label(Fixture fixture, Hunter hunter) {
		if (spent(fixture, hunter)) {
			return null;
		}
		Place place = run.places.get(fixture.room);
		return switch (fixture.type) {
			case "selo" -> place.state == Place.State.DONE ? Say.of("use.selo") : null;
			case "bau" -> place.state == Place.State.DONE ? Say.of("use.bau") : null;
			case "calice" -> place.active() && hunter.souls > 0 ? Say.of("use.calice", hunter.souls) : null;
			case "sino" -> place.active() && Rooms.listening(place) ? Say.of("use.sino") : null;
			case "braseiro" -> place.active() && fixture.lit <= 0 ? Say.of("use.braseiro") : null;
			case "bloco" -> place.active() ? Say.of("use.bloco") : null;
			case "alavanca" -> !place.active() ? null : Say.of(fixture.prop.reset ? "use.reset" : "use.alavanca");
			case "premio" -> fixture.reward.equals("blessing") ? Say.of("use.blessing") : fixture.reward.equals("bossKey") ? Say.of("use.boss_key") : Say.of("use.key", Gates.keyName(fixture.key));
			case "banca" -> Say.of("use.banca", Say.of("ware." + fixture.prop.slot), price(fixture.prop.slot));
			case "portal", "descida", "passagem", "altar", "fonte" -> Say.of("use." + fixture.type);
			default -> run.mechanic.label(fixture, place);
		};
	}

	private static int price(int slot) {
		return slot == 0 ? POTION_PRICE : slot == 1 ? BLESSING_PRICE : CHEST_PRICE;
	}

	void use(Fixture fixture, Hunter hunter) {
		if (label(fixture, hunter) == null) {
			return;
		}
		Place place = run.places.get(fixture.room);
		switch (fixture.type) {
			case "portal" -> run.ask(hunter, Say.of("leave.title"), Say.of("leave.note"), List.of(
					Choice.Option.of(Say.of("leave.stay"), () -> {
					}),
					Choice.Option.of(Say.of("leave.go"), () -> run.leave(hunter, false))));
			case "descida" -> run.ask(hunter, Say.of("deeper.title"), Say.of("deeper.note", run.floor), List.of(
					Choice.Option.of(Say.of("deeper.leave"), Say.of("deeper.leave_text", hunter.loot.size(), hunter.coins), "chest", () -> run.leave(hunter, true)),
					Choice.Option.of(Say.of("deeper.go"), Say.of("deeper.go_text"), "soul_lantern", () -> Runs.deeper(run))));
			case "bau" -> openChest(fixture, place, hunter);
			case "premio" -> takePrize(fixture, hunter);
			case "selo" -> {
				fixture.used = true;
				fixture.lit = 1;
				refresh(fixture);
				run.seals++;
				sound(fixture, "seal");
				int total = run.sealsNeeded();
				run.message(Say.of("seal.title", run.seals, total), run.seals >= total ? Say.of("seal.ready") : Component.empty());
			}
			case "fonte" -> {
				fixture.taken.add(hunter.id);
				hunter.heal(hunter.player().getMaxHealth());
				hunter.flasks = Math.max(hunter.flasks, Hunter.FLASKS);
				hunter.player().removeAllEffects();
				hunter.checkpoint = hunter.at();
				sound(fixture, "drink");
				run.tell(hunter, Say.of("fountain.title"), Say.of("fountain.text"));
			}
			case "banca" -> buy(fixture, hunter);
			case "altar" -> {
				fixture.used = true;
				Prizes.offerPact(run, hunter);
			}
			case "calice" -> {
				place.given += hunter.souls;
				hunter.souls = 0;
				sound(fixture, "seal");
			}
			case "sino" -> Rooms.answer(run, place, fixture);
			case "braseiro" -> {
				fixture.lit = TORCH_TICKS;
				refresh(fixture);
				sound(fixture, "fire");
			}
			case "bloco" -> shove(fixture, hunter);
			case "alavanca" -> pull(fixture, place);
			case "passagem" -> {
				Fixture target = run.fixtures.get(fixture.prop.pair);
				run.moveTo(hunter, run.beside(target.pos));
				sound(target, "portal");
				run.mechanic.onPassage(hunter);
			}
			default -> {
				sound(fixture, "lever");
				run.mechanic.use(hunter, fixture, place);
				refresh(fixture);
			}
		}
	}

	private void openChest(Fixture fixture, Place place, Hunter opener) {
		fixture.used = true;
		if (fixture.prop != null && fixture.prop.mimic) {
			remove(fixture);
			Prizes.mimic(run, place, fixture);
			return;
		}
		sound(fixture, "chest");
		run.level.blockEvent(fixture.pos, Blocks.CHEST, 1, 1);
		String table = fixture.prop == null || fixture.prop.loot == null ? fixture.reward : fixture.prop.loot;
		boolean last = table.equals("final");
		for (Hunter hunter : run.members()) {
			Prizes.give(run, hunter, last ? 2 : 1, last ? 0.6 : table.equals("segredo") ? 0.4 : 0.1);
		}
		for (int k = 0; k < 4; k++) {
			run.drop(Drop.Kind.COIN, fixture.center(), 3);
		}
	}

	private void takePrize(Fixture fixture, Hunter hunter) {
		sound(fixture, "key");
		if (fixture.reward.equals("blessing")) {
			fixture.taken.add(hunter.id);
			if (run.members().stream().allMatch(member -> fixture.taken.contains(member.id))) {
				remove(fixture);
			}
			Prizes.offerBlessing(run, hunter);
			return;
		}
		fixture.used = true;
		remove(fixture);
		if (fixture.reward.equals("bossKey")) {
			run.bossKey = true;
			run.message(Say.of("boss_key"), Component.empty());
		} else {
			run.gates.addKey(fixture.key);
			run.message(Say.of("got_key." + fixture.key), Component.empty());
		}
	}

	private void buy(Fixture fixture, Hunter hunter) {
		int slot = fixture.prop.slot, price = price(slot);
		if (hunter.coins < price) {
			run.tell(hunter, Say.of("poor"), Component.empty());
			return;
		}
		hunter.coins -= price;
		fixture.taken.add(hunter.id);
		sound(fixture, "coin");
		switch (slot) {
			case 0 -> hunter.flasks++;
			case 1 -> Prizes.offerBlessing(run, hunter);
			default -> Prizes.give(run, hunter, 1, 0.4);
		}
	}

	private void shove(Fixture fixture, Hunter hunter) {
		double dx = fixture.x() - hunter.x(), dz = fixture.z() - hunter.z();
		Direction direction = Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
		BlockPos to = fixture.pos.relative(direction);
		Fixture there = at(to);
		if (!run.site.canStand(to.getX(), to.getY(), to.getZ()) && (there == null || !there.is("placa"))) {
			sound(fixture, "blocked");
			return;
		}
		move(fixture, to);
		sound(fixture, "push");
	}

	private void pull(Fixture fixture, Place place) {
		sound(fixture, "lever");
		if (!fixture.prop.reset) {
			place.pulled = true;
			fixture.used = true;
			refresh(fixture);
			return;
		}
		List<Fixture> stones = new ArrayList<>(of(place, "bloco"));
		for (Fixture stone : stones) {
			blocks.remove(stone.pos);
			run.site.restore(run.level, stone.pos);
		}
		for (Fixture stone : stones) {
			stone.pos = new BlockPos(stone.prop.home[0], stone.pos.getY(), stone.prop.home[1]);
			place(stone);
		}
		of(place, "placa").forEach(this::refresh);
	}

	private void sound(Fixture fixture, String id) {
		run.sound(id, fixture.x(), fixture.pos.getY() + 0.5, fixture.z());
	}

	/** Golpe ou flecha em um objeto que quebra. */
	void hurt(Fixture fixture, double damage) {
		Place place = run.places.get(fixture.room);
		if (fixture.gone || fixture.maxHp <= 0 || fixture.is("nucleo") || fixture.is("totem") && !place.active()) {
			return;
		}
		fixture.hp -= damage;
		run.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, run.site.state(fixture.pos)), fixture.x(), fixture.pos.getY() + 0.6, fixture.z(), 10, 0.35, 0.35, 0.35, 0.05);
		if (fixture.hp > 0) {
			sound(fixture, "hit");
			return;
		}
		remove(fixture);
		sound(fixture, "break");
		run.mechanic.onBroken(fixture, place);
		if (place.boss != null && place.boss.fight != null) {
			place.boss.fight.onBroken(fixture);
		}
	}
}
