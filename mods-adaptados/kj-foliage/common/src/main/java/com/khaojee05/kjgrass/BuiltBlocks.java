package com.khaojee05.kjgrass;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.concurrent.ConcurrentHashMap;

/**
 * What the player built. The grass around a house, a fence, a path or a railway is the short, fluffy grass of a lawn (see GrassMeshBuilder, curBuilt), not the tall clumps of the wild field,
 * and a rail, a pressure plate or a wire that lies on a grass block gets no tufts over it. A block counts as built by the words of its name (the registry path split at "_": a
 * plank, a stair, a slab, a wall, a fence, a door, a brick, a lantern, a rail ...), so the blocks of other mods are found too; found once per block and remembered. No setting.
 */
final class BuiltBlocks {
    static final byte NONE = 0;
    /** something a player builds with / places: a block, a fence, a door, a lantern ... */
    static final byte MADE = 1;
    /** something that lies flat on the ground: a rail, a pressure plate, a redstone wire, a tripwire, a carpet (the grass must not grow over it) */
    static final byte FLAT = 2;

    private static final ConcurrentHashMap<Block, Byte> KIND = new ConcurrentHashMap<>();

    private BuiltBlocks() {
    }

    static byte kind(BlockState s) {
        Block b = s.getBlock();
        Byte k = KIND.get(b);
        if (k == null) {
            k = detect(b);
            KIND.put(b, k);
        }
        return k;
    }

    private static byte detect(Block b) {
        try {
            var id = BuiltInRegistries.BLOCK.getKey(b);
            if (id == null) {
                return NONE;
            }
            if (GrassBlocks.isTerrainSlab(b)) {
                return NONE;   // (the grass and dirt slabs of a terrain-slab mod are the land itself: no lawn around them)
            }
            String path = id.getPath();
            if (path.equals("moss_carpet") || path.equals("pale_moss_carpet")) {
                return NONE;   // (grows by itself in the wild)
            }
            boolean made = false;
            boolean flat = false;
            for (String w : path.split("_")) {
                switch (w) {
                    case "rail", "rails", "plate", "wire", "tripwire", "carpet" -> flat = true;
                    case "plank", "planks", "stairs", "stair", "slab", "wall", "fence", "gate", "door", "doors", "trapdoor", "brick", "bricks", "concrete",
                         "terracotta", "lantern", "torch", "chest", "barrel", "table", "furnace", "bed", "sign", "glass", "pane", "lamp", "candle", "candles",
                         "button", "lever", "campfire", "anvil", "bookshelf", "bale", "hay", "thatch", "roof", "tile", "tiles", "path", "scaffolding", "ladder",
                         "chain", "hopper", "banner", "pot", "potted", "lectern", "loom", "smoker", "grindstone", "cauldron", "composter", "bell", "polished",
                         "chiseled", "stripped", "wool" -> made = true;
                    default -> {
                    }
                }
            }
            return flat ? FLAT : (made ? MADE : NONE);
        } catch (Throwable t) {
            return NONE;
        }
    }
}
