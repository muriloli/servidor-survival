package com.khaojee05.kjgrass;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.client.color.block.BlockTintSource;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Grass of other mods. Two things, both always on (no setting):
 * <ul>
 * <li><b>Which blocks carry grass.</b> The grass block of the game, and the grass blocks that biome mods add: a block of another mod whose name has
 * "grass" (or "lawn" / "turf") in it and that is a full block on top (so slabs, stairs, paths, layers, plants and carpets are not taken). Found once per
 * block and remembered.</li>
 * <li><b>Grass slabs.</b> The slabs of the terrain-slab mods (a slab block of another mod whose name has "grass" in it): the grass grows on their top, at half height on a bottom
 * slab (see GrassMeshBuilder.grassTop). The dirt, podzol ... slabs of such a mod are the land too, so they are not counted as something the player built (BuiltBlocks).</li>
 * <li><b>The colour of the tufts.</b> Taken from the colour the GAME gives that block (BlockColors), not from the biome colour alone: so a mod or a
 * resource pack that changes the colour of grass blocks (a colour provider of a biome mod, Polytone, Colormatic ...) changes the tufts too. For the
 * grass block of the game the answer is the biome colour, as before. When the block has no colour of its own the biome colour is used.</li>
 * </ul>
 */
final class GrassBlocks {
    private static final ConcurrentHashMap<Block, Boolean> MOD_GRASS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Block, Byte> SLAB_KIND = new ConcurrentHashMap<>();
    private static final byte SLAB_NONE = 0;
    /** a slab of the land that carries no grass (dirt, podzol, a path ...) */
    private static final byte SLAB_SOIL = 1;
    private static final byte SLAB_GRASS = 2;

    private GrassBlocks() {
    }

    /** the grass block of the game or a grass block of another mod */
    static boolean is(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || isModGrass(s) || isSlabGrass(s);
    }

    /** a grass slab of a terrain-slab mod (any slab type: the surface height is GrassMeshBuilder's business) */
    static boolean isSlabGrass(BlockState s) {
        return slabKind(s.getBlock()) == SLAB_GRASS;
    }

    /** a slab of the land of a terrain-slab mod (grass, dirt, podzol ...): part of the ground, not something the player built */
    static boolean isTerrainSlab(Block b) {
        return slabKind(b) != SLAB_NONE;
    }

    private static byte slabKind(Block b) {
        Byte k = SLAB_KIND.get(b);
        if (k == null) {
            k = detectSlab(b);
            SLAB_KIND.put(b, k);
        }
        return k;
    }

    /**
     * A slab (a block with the slab type) of another mod, found by the words of its name like the grass blocks above: "grass" / "lawn" / "turf" (or the whole words sod, meadow, pasture)
     * makes it a grass slab; dirt, podzol, mycelium, coarse, rooted, mud, a path or farmland makes it a slab of soil. A roof, a bale, a brick or plank slab is a build, not land.
     */
    private static byte detectSlab(Block b) {
        try {
            if (!b.defaultBlockState().hasProperty(BlockStateProperties.SLAB_TYPE)) {
                return SLAB_NONE;
            }
            var id = BuiltInRegistries.BLOCK.getKey(b);
            if (id == null || "minecraft".equals(id.getNamespace())) {
                return SLAB_NONE;   // (the slabs of the game are what the player builds with)
            }
            String p = id.getPath();
            if (p.contains("stair") || p.contains("wall") || p.contains("fence") || p.contains("bale") || p.contains("hay") || p.contains("thatch") || p.contains("roof")
                    || p.contains("brick") || p.contains("plank") || p.contains("tile")) {
                return SLAB_NONE;
            }
            boolean ground = p.contains("path") || p.contains("farmland");
            boolean grass = p.contains("grass") || p.contains("lawn") || p.contains("turf");
            if (!grass) {
                for (String w : p.split("_")) {
                    if (w.equals("sod") || w.equals("meadow") || w.equals("pasture")) {   // (whole words only: no "sodium")
                        grass = true;
                        break;
                    }
                }
            }
            if (grass && !ground && !p.contains("tall") && !p.contains("plant") && !p.contains("seed") && !p.contains("carpet") && !p.contains("layer")) {
                return SLAB_GRASS;
            }
            if (ground || grass || p.contains("dirt") || p.contains("podzol") || p.contains("mycelium") || p.contains("coarse") || p.contains("rooted") || p.contains("mud")) {
                return SLAB_SOIL;
            }
            return SLAB_NONE;
        } catch (Throwable t) {
            return SLAB_NONE;
        }
    }

    /** a grass block of another mod (not the game's own) */
    static boolean isModGrass(BlockState s) {
        Block b = s.getBlock();
        Boolean known = MOD_GRASS.get(b);
        if (known == null) {
            known = detect(b);
            MOD_GRASS.put(b, known);
        }
        return known;
    }

    private static boolean detect(Block b) {
        try {
            var id = BuiltInRegistries.BLOCK.getKey(b);
            if (id == null || "minecraft".equals(id.getNamespace())) {
                return false;
            }
            String p = id.getPath();
            boolean named = p.contains("grass") || p.contains("lawn") || p.contains("turf");
            if (!named) {
                for (String w : p.split("_")) {
                    if (w.equals("sod") || w.equals("meadow") || w.equals("pasture")) {   // (whole words only: no "sodium")
                        named = true;
                        break;
                    }
                }
            }
            if (!named) {
                return false;
            }
            if (p.contains("slab") || p.contains("stair") || p.contains("wall") || p.contains("fence") || p.contains("path") || p.contains("farmland")
                    || p.contains("carpet") || p.contains("layer") || p.contains("bale") || p.contains("hay") || p.contains("thatch") || p.contains("roof")
                    || p.contains("tall") || p.contains("plant") || p.contains("seed") || p.contains("pane") || p.contains("door")) {
                return false;
            }
            // a full block on top (a grass block, not a plant, a slab or a path)
            return b.defaultBlockState().isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.UP);
        } catch (Throwable t) {
            return false;
        }
    }

    /** the colour (0xRRGGBB) of the grass on the block at pos: what the game's colour provider of that block says, else the biome grass colour */
    static int color(ClientLevel world, BlockPos pos) {
        try {
            BlockState st = world.getBlockState(pos);
            List<BlockTintSource> tints = Minecraft.getInstance().getBlockColors().getTintSources(st);
            if (tints != null && !tints.isEmpty() && tints.get(0) != null) {
                return tints.get(0).colorInWorld(st, world, pos) & 0xFFFFFF;
            }
            // 1.1.0: a grass block of another mod with NO colour provider carries its colour in its texture: the biome colour would make green tufts on it. The colour the block has on a map (the
            // colour its author gave it) is the nearest thing to that texture colour we can read on every version.
            if (!st.is(Blocks.GRASS_BLOCK)) {
                int mc = st.getMapColor(world, pos).col;
                if (mc != 0) {
                    return mc & 0xFFFFFF;
                }
            }
        } catch (Throwable t) {
            // fall back to the biome colour
        }
        return BiomeColors.getAverageGrassColor(world, pos);
    }

    /** the colour of a fern standing at pos (what the game gives a fern there: the grass colour of the biome); used for the fern that Windfall bakes into a layer block, whose own colour is that of the soil */
    static int plantColor(ClientLevel world, BlockPos pos) {
        try {
            BlockState fern = Blocks.FERN.defaultBlockState();
            List<BlockTintSource> tints = Minecraft.getInstance().getBlockColors().getTintSources(fern);
            if (tints != null && !tints.isEmpty() && tints.get(0) != null) {
                return tints.get(0).colorInWorld(fern, world, pos) & 0xFFFFFF;
            }
        } catch (Throwable t) {
            // fall back to the biome colour
        }
        return BiomeColors.getAverageGrassColor(world, pos);
    }

    private static String hex(int c) {
        return String.format(java.util.Locale.ROOT, "%06X", c & 0xFFFFFF);
    }

    /** for /kjgrass colorinfo: where the colour of the grass under the player comes from, so a colour that does not follow a biome mod can be traced */
    static String describe(ClientLevel world, BlockPos feet) {
        StringBuilder sb = new StringBuilder();
        try {
            BlockPos g = feet;   // (a bottom slab is the block the feet are in)
            BlockState st = world.getBlockState(g);
            for (int i = 0; i < 5 && !is(st); i++) {
                g = g.below();
                st = world.getBlockState(g);
            }
            sb.append("ground ").append(BuiltInRegistries.BLOCK.getKey(st.getBlock())).append(is(st) ? " (grass block or grass slab)" : " (NOT a grass block of this mod: stand on grass)");
            sb.append(" | biome ").append(world.getBiome(g).unwrapKey().map(Object::toString).orElse("?"));
            sb.append(" | biome colour #").append(hex(BiomeColors.getAverageGrassColor(world, g)));
            List<BlockTintSource> tints = Minecraft.getInstance().getBlockColors().getTintSources(st);
            sb.append(" | block colour ").append(tints == null || tints.isEmpty() || tints.get(0) == null ? "none" : "#" + hex(tints.get(0).colorInWorld(st, world, g)));
            int used = color(world, g);
            sb.append(" | tufts start from #").append(hex(used)).append(", after the pack texture #").append(hex(PackTint.apply(used, true)));
            try {
                sb.append(" | map colour #").append(hex(st.getMapColor(world, g).col)).append(" (used when the block has no colour of its own)");
            } catch (Throwable t) {
                sb.append(" | map colour ?");
            }
            sb.append(" | PackTint ").append(PackTint.state());
        } catch (Throwable t) {
            sb.append("error ").append(t);
        }
        return sb.toString();
    }
}
