package dev.servidorsurvival.dungeon.play;

import dev.servidorsurvival.dungeon.gen.Link;
import dev.servidorsurvival.dungeon.gen.Room;
import dev.servidorsurvival.dungeon.world.Blueprint;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.state.BlockState;

/** As portas: trancadas por chave, por selo, pelo outro lado, escondidas na parede ou fechadas durante a luta. */
final class Gates {
	record Key(String id, String block) {
	}

	/** Estado de uma porta para quem olha: o texto e se dá para abrir agora. */
	record Lock(Component text, boolean opens) {
	}

	private static final Map<String, Key> KEYS = Map.of(
			"cobre", new Key("cobre", "waxed_copper_block"),
			"ferro", new Key("ferro", "iron_block"),
			"ouro", new Key("ouro", "gold_block"),
			"esmeralda", new Key("esmeralda", "emerald_block"));

	private final Run run;
	private final Map<BlockPos, Door> doors = new HashMap<>();
	private Set<String> keys = new HashSet<>();

	Gates(Run run) {
		this.run = run;
		for (Door door : run.doors) {
			for (Link.Gate gate : door.link.gates) {
				for (int[] cell : gate.cells()) {
					doors.put(pos(cell), door);
				}
			}
			refresh(door);
		}
	}

	private static BlockPos pos(int[] cell) {
		return new BlockPos(cell[0], cell[1], cell[2]);
	}

	Door at(BlockPos pos) {
		return doors.get(pos);
	}

	void addKey(String key) {
		keys.add(key);
	}

	List<String> keys() {
		return keys.stream().sorted().toList();
	}

	static Component keyName(String key) {
		return Say.of("key." + key);
	}

	private void refresh(Door door) {
		for (int side = 0; side < door.link.gates.size(); side++) {
			Link.Gate gate = door.link.gates.get(side);
			boolean locked = !door.open && side == lockSide(door.link);
			boolean barred = door.barred && !(door.link.secret && !door.open) && run.places.get(gate.room()).active();
			boolean closed = locked || barred;
			if (closed == door.closed[side]) {
				continue;
			}
			door.closed[side] = closed;
			for (int[] cell : gate.cells()) {
				BlockPos pos = pos(cell);
				if (closed) {
					run.site.set(run.level, pos, block(door.link, !locked, gate.dir()));
				} else {
					run.site.restore(run.level, pos);
				}
			}
		}
	}

	private static BlockState block(Link link, boolean barred, int dir) {
		if (!barred) {
			if ("key".equals(link.lock)) {
				return Blueprint.block(KEYS.get(link.key).block()).defaultBlockState();
			}
			if ("boss".equals(link.lock)) {
				return Blocks.CHISELED_DEEPSLATE.defaultBlockState();
			}
			if ("secret".equals(link.lock)) {
				return Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
			}
		}
		boolean alongZ = (dir & 1) == 0;
		return Blocks.IRON_BARS.defaultBlockState().setValue(CrossCollisionBlock.NORTH, alongZ).setValue(CrossCollisionBlock.SOUTH, alongZ)
				.setValue(CrossCollisionBlock.EAST, !alongZ).setValue(CrossCollisionBlock.WEST, !alongZ);
	}

	private int lockSide(Link link) {
		if (link.secret) {
			return 0;
		}
		if ("shortcut".equals(link.lock)) {
			return link.openFrom == link.a ? 0 : 1;
		}
		return run.places.get(link.a).room.depth <= run.places.get(link.b).room.depth ? 0 : 1;
	}

	void bar(Place place, boolean barred) {
		for (int index : place.room.links) {
			Door door = run.doors.get(index);
			door.barred = barred;
			refresh(door);
		}
		if (barred) {
			run.sound("gate", place.x(), place.room.y + 1, place.z());
		}
	}

	private void open(Door door) {
		door.open = true;
		refresh(door);
		int[] cell = door.link.gates.getFirst().cells()[4];
		run.sound("unlock", cell[0], cell[1], cell[2]);
	}

	/** Todas as portas da sala estão longe o bastante para fechar sem prender ninguém no vão? */
	boolean clearOf(Place place, Hunter hunter) {
		for (int index : place.room.links) {
			for (Link.Gate gate : run.doors.get(index).link.gates) {
				int[] cell = gate.cells()[4];
				if (gate.room() == place.id && Math.hypot(cell[0] + 0.5 - hunter.x(), cell[2] + 0.5 - hunter.z()) <= 2.9) {
					return false;
				}
			}
		}
		return true;
	}

	/** Nulo quando a porta não tem nada a dizer, como uma parede falsa. */
	Lock read(Door door, Hunter hunter) {
		Link link = door.link;
		if (link.secret && !door.open) {
			return null;
		}
		if (door.open) {
			return door.barred ? new Lock(Say.of("door.join"), true) : null;
		}
		if ("key".equals(link.lock)) {
			boolean has = keys.contains(link.key);
			return new Lock(Say.of(has ? "door.open_with" : "door.needs", keyName(link.key)), has);
		}
		if ("boss".equals(link.lock)) {
			if (link.seals > 0) {
				boolean ready = run.seals >= link.seals;
				return new Lock(ready ? Say.of("door.final_open") : Say.of("door.final_seals", run.seals, link.seals), ready);
			}
			return new Lock(Say.of(run.bossKey ? "door.final_open" : "door.final_key"), run.bossKey);
		}
		Room near = run.places.get(link.openFrom).room, other = run.places.get(link.other(link.openFrom)).room;
		boolean inside = hunter.place.id == link.openFrom
				|| Math.hypot(near.x - hunter.x(), near.z - hunter.z()) - near.rx < Math.hypot(other.x - hunter.x(), other.z - hunter.z()) - other.rx;
		return new Lock(Say.of(inside ? "door.shortcut" : "door.other_side"), inside);
	}

	void use(Door door, Hunter hunter) {
		Lock lock = read(door, hunter);
		if (lock == null || !lock.opens()) {
			return;
		}
		if (door.open) {
			run.joinFight(hunter);
		} else {
			open(door);
		}
	}

	/** Um golpe na parede rachada revela a sala secreta. */
	void hit(Door door) {
		if (!door.link.secret || door.open) {
			return;
		}
		int[] cell = door.link.gates.getFirst().cells()[4];
		run.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CRACKED_STONE_BRICKS.defaultBlockState()), cell[0] + 0.5, cell[1] + 0.5, cell[2] + 0.5, 60, 0.8, 0.9, 0.8, 0.1);
		run.sound("break", cell[0], cell[1], cell[2]);
		open(door);
		run.message(Say.of("secret_found"), Component.empty());
	}
}
