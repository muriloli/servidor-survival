package dev.servidorsurvival.dungeon.world;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.dungeon.gen.Dungeon;
import dev.servidorsurvival.dungeon.gen.Grid;
import dev.servidorsurvival.dungeon.gen.Palette;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * O lugar de uma masmorra no mundo. Cada partida usa uma faixa nova da dimensão, então duas nunca se encontram.
 * Fora da geração, só a linha principal do servidor mexe aqui.
 */
public final class Site {
	public static final int SPACING = 1024;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ON_PLACE;
	private static final TicketType FIGHT = Registry.register(BuiltInRegistries.TICKET_TYPE, ServidorSurvival.id("luta"), new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION));
	private static final Map<Integer, Site> SITES = new ConcurrentHashMap<>();
	private static final AtomicInteger NEXT = new AtomicInteger();

	private static boolean editing;

	public final Dungeon dungeon;
	public final int originX;
	private final int slot;
	private final Blueprint blueprint;
	private final BitSet walkable;
	/** Mudanças feitas durante a partida, por pedaço do mapa, para valerem também onde ninguém está perto. */
	private final Map<Long, Map<BlockPos, BlockState>> changes = new HashMap<>();

	private Site(Dungeon dungeon, int slot) {
		this.dungeon = dungeon;
		this.slot = slot;
		originX = slot * SPACING;
		blueprint = new Blueprint(dungeon.grid());
		walkable = dungeon.walkable();
		dungeon.moveBy(originX);
	}

	/** Demora nas masmorras grandes: chamar fora da linha principal. */
	public static Site prepare(Dungeon dungeon) {
		Site site = new Site(dungeon, NEXT.incrementAndGet());
		SITES.put(site.slot, site);
		return site;
	}

	static Site at(int x) {
		return SITES.get(Math.floorDiv(x, SPACING));
	}

	/** Só chama a classe cedo: os registros do jogo fecham ao fim da abertura. */
	static void register() {
	}

	static void clear() {
		SITES.clear();
		NEXT.set(0);
	}

	/** Mudanças de bloco na dimensão só passam vindas daqui. */
	public static boolean isEditing() {
		return editing;
	}

	public void release() {
		SITES.remove(slot);
	}

	boolean covers(ChunkPos pos) {
		Grid grid = dungeon.grid();
		return pos.getMinBlockX() < originX + grid.nx && pos.getMaxBlockX() >= originX && pos.getMinBlockZ() < grid.nz && pos.getMaxBlockZ() >= 0;
	}

	BlockState planned(int x, int y, int z) {
		return dungeon.grid().has(x - originX, y, z) ? blueprint.state(x - originX, y, z) : Blocks.AIR.defaultBlockState();
	}

	public BlockState state(int x, int y, int z) {
		return state(new BlockPos(x, y, z));
	}

	public BlockState state(BlockPos pos) {
		Map<BlockPos, BlockState> chunk = changes.get(ChunkPos.pack(pos));
		BlockState changed = chunk == null ? null : chunk.get(pos);
		return changed != null ? changed : planned(pos.getX(), pos.getY(), pos.getZ());
	}

	/** Bloco da planta naquele ponto, sem as mudanças da partida. */
	public int plan(int x, int y, int z) {
		return dungeon.grid().get(x - originX, y, z);
	}

	public int areaAt(int x, int y, int z) {
		return dungeon.grid().areaAt(x - originX, y, z);
	}

	public int index(int x, int y, int z) {
		return dungeon.grid().at(x - originX, y, z);
	}

	public boolean has(int x, int y, int z) {
		return dungeon.grid().has(x - originX, y, z);
	}

	public boolean walkable(int x, int y, int z) {
		return has(x, y, z) && walkable.get(index(x, y, z));
	}

	public boolean solid(int x, int y, int z) {
		BlockState state = state(x, y, z);
		return state.blocksMotion() || state.is(Blocks.BARRIER);
	}

	/** Dá para ficar de pé aqui? Dois blocos livres sobre um piso firme. */
	public boolean canStand(int x, int y, int z) {
		return has(x, y, z) && y > 0 && plan(x, y, z) != Palette.VOID && solid(x, y - 1, z) && !solid(x, y, z) && !solid(x, y + 1, z);
	}

	public void set(ServerLevel level, BlockPos pos, BlockState state) {
		changes.computeIfAbsent(ChunkPos.pack(pos), key -> new HashMap<>()).put(pos.immutable(), state);
		if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null) {
			place(level, pos, state);
		}
	}

	/** Mantém carregado o mapa em volta de uma sala, mesmo sem ninguém perto. {@code reach} é em pedaços de 16 blocos. */
	public void hold(ServerLevel level, BlockPos center, int reach, boolean on) {
		ChunkPos pos = ChunkPos.containing(center);
		if (on) {
			level.getChunkSource().addTicketWithRadius(FIGHT, pos, reach);
		} else {
			level.getChunkSource().removeTicketWithRadius(FIGHT, pos, reach);
		}
	}

	/** Volta o bloco para o que a planta manda. */
	public void restore(ServerLevel level, BlockPos pos) {
		set(level, pos, planned(pos.getX(), pos.getY(), pos.getZ()));
	}

	/** Um pedaço do mapa acabou de carregar: põe nele o que mudou enquanto estava longe. */
	static void loaded(LevelChunk chunk) {
		Site site = at(chunk.getPos().getMinBlockX());
		Map<BlockPos, BlockState> changed = site == null ? null : site.changes.get(chunk.getPos().pack());
		if (changed != null) {
			// Pelo mundo ele esperaria este mesmo pedaço terminar de carregar, para sempre.
			changed.forEach((pos, state) -> chunk.setBlockState(pos, state, FLAGS));
		}
	}

	private static void place(ServerLevel level, BlockPos pos, BlockState state) {
		editing = true;
		try {
			level.setBlock(pos, state, FLAGS);
		} finally {
			editing = false;
		}
	}
}
