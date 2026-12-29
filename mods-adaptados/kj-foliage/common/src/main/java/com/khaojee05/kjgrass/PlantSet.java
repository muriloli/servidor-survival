package com.khaojee05.kjgrass;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.resources.Identifier;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which plants KJ Grass moves with its own wind (small plants only - no leaves, no trees), and how stiff each one is.
 * <p>
 * The wind is scaled per plant ("amp"): ferns move fully (when the grass does not draw them itself), flowers about two thirds, crops about half, saplings a quarter, mushrooms hardly at all, so the
 * small and woody things never look torn by a wind that was made for grass. A plant is moved as one piece (every vertex of it uses the same seed and
 * its displacement depends only on the height above the ground), so the crossed planes of a flower always stay together.
 * <p>
 * Flagged states are made invisible to the vanilla mesher by AbstractBlockStateMixin; PlantManager draws them instead.
 */
public final class PlantSet {
    /** Set on the mesh worker while it captures a model: the flagged state must answer MODEL there, not INVISIBLE. */
    public static final ThreadLocal<Boolean> BYPASS = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** amp = how much of the grass wind the plant gets (0..1); tall = two blocks high (the upper half carries DOUBLE_BLOCK_HALF = UPPER) */
    record Info(float amp, boolean tall, boolean replaced, boolean grassy) {
        Info(float amp, boolean tall) {
            this(amp, tall, false, false);
        }

        Info(float amp, boolean tall, boolean replaced) {
            this(amp, tall, replaced, false);
        }
    }

    private static volatile Map<BlockState, Info> infos = Map.of();
    /** states whose model could not be captured: they go back to the vanilla mesher */
    private static final Set<BlockState> FAILED = ConcurrentHashMap.newKeySet();
    private static volatile boolean needReload = false;
    private static boolean applied = false;
    static volatile int count = 0;
    /** true: the game's ferns are not drawn by the plant system but by the grass (the fern of the author's model, see GrassMeshBuilder.addReplacedFerns) */
    private static volatile boolean replaceFerns = false;
    /**
     * true: the game's short grass and tall grass (and whatever model the active resource pack gives them) are made invisible to the chunk mesher by the mixin, like the plants above: the tufts
     * of the grass draw the grass. Round 9: this used to be done with empty models in this mod's own assets (assets/minecraft/models/block/short_grass.json ...), which a resource pack that
     * ships its own model for the grass replaced, so the pack's grass plants stood through the tufts. The mixin does not care which model the grass has. Off = the setting "Resource pack grass"
     * (GrassConfig.packGrass): the grass plants of the game / the pack are drawn as the pack made them.
     */
    private static volatile boolean hideGrass = false;
    private static volatile boolean grassFlagged = false;
    /**
     * Round 10, the setting "Wind" (GrassConfig.windOn, called "Wind on plants" before 1.0.0): true = the plants (flowers, crops, ... and the grass plants of the game / the pack when they are shown) are drawn by the
     * mod with the wind of the grass, in place of whatever wind the shader pack has; false = the game (and the shader pack) draws them as it always does. The ferns that the grass draws
     * itself and the hidden grass plants do not depend on it.
     */
    private static volatile boolean movePlants = true;
    private static boolean plantsMoved = true;
    /**
     * Round 21: "Wind" off + "Resource pack grass" on + NO shader pack: the grass plants of the game / the pack are drawn by the plant system WITHOUT wind (amp 0), only so that they get
     * the levels of detail of the plant system (the game's own mesher draws every plant up to the render distance and cannot thin them out by distance). Without a shader pack the game's plants
     * do not move anyway, so nothing is lost; with a shader pack the pack's own wind on them is wanted, so there the game keeps drawing them (no levels of detail).
     */
    private static volatile boolean staticWish = false;
    private static boolean staticApplied = false;
    /** the setting "Wind on other mods' plants" (GrassConfig.modPlantWind): false = only the blocks of Minecraft are taken over, the plants of other mods stay with the game */
    private static volatile boolean modPlants = true;
    private static boolean modPlantsApplied = true;

    private PlantSet() {
    }

    static boolean flagged(BlockState s) {
        return s instanceof KjPlantState k && k.kj$flagged();
    }

    // ---- Windfall: a fern baked into the model of a layer block (property "cover" = "fern") ----
    /** layer states flagged by the last apply */
    private static volatile int coverStates = 0;
    /** how many times the model lookup really gave the layer without its cover (0 while a flagged state is drawn = the mixin is not active) */
    private static final java.util.concurrent.atomic.AtomicInteger COVER_HITS = new java.util.concurrent.atomic.AtomicInteger();
    private static final ConcurrentHashMap<BlockState, BlockState> NO_COVER = new ConcurrentHashMap<>();

    /** true for a layer block that carries a baked fern while this mod draws the ferns (the grass builder puts its own fern on it) */
    static boolean coverFern(BlockState s) {
        return s instanceof KjPlantState k && k.kj$coverFern();
    }

    static int coverStates() {
        return coverStates;
    }

    static int coverHits() {
        return COVER_HITS.get();
    }

    private static <T extends Comparable<T>> boolean coverIs(BlockState s, Property<T> p, String name) {
        return name.equals(p.getName(s.getValue(p)));
    }

    private static <T extends Comparable<T>> BlockState noCover(BlockState s, Property<T> p) {
        for (T v : p.getPossibleValues()) {
            if ("none".equals(p.getName(v))) {
                return s.setValue(p, v);
            }
        }
        return s;
    }

    /** Called by the mixin on the model lookup: the flagged layer state (cover = fern) answers as the same layer with cover = none; every other state comes back as it is. */
    public static BlockState stripCover(BlockState s) {
        if (!(s instanceof KjPlantState k) || !k.kj$coverFern()) {
            return s;
        }
        BlockState r = NO_COVER.get(s);
        if (r == null) {
            Property<?> p = s.getBlock().getStateDefinition().getProperty("cover");
            r = p == null ? s : noCover(s, p);
            NO_COVER.put(s, r);
        }
        if (r != s) {
            COVER_HITS.incrementAndGet();
        }
        return r;
    }

    static Info info(BlockState s) {
        return infos.get(s);
    }

    static boolean applied() {
        return applied;
    }

    /** the game's ferns are hidden and drawn by the grass meshes (the grass builder asks this before it puts a fern on a fern block, so nothing is drawn twice or not at all) */
    static boolean fernsReplaced() {
        return applied && replaceFerns;
    }

    static boolean replacingFerns() {
        return replaceFerns;
    }

    /** the wishes: hide the grass plants of the game / the resource pack; move the plants with the wind of the grass (take effect with the next apply) */
    static void setWishes(boolean hide, boolean move) {
        hideGrass = hide;
        movePlants = move;
    }

    /** the wish for the static pack grass above (takes effect with the next apply) */
    static void setStaticGrassWish(boolean on) {
        staticWish = on;
    }

    /** true when the last apply took the grass plants over without wind (see staticWish) */
    static boolean staticGrass() {
        return applied && staticApplied && !plantsMoved;
    }

    /** the wish of the setting "Wind on other mods' plants" (takes effect with the next apply) */
    static void setModPlantsWish(boolean on) {
        modPlants = on;
    }

    /** true when the last apply used the current wishes */
    static boolean wishesApplied() {
        return grassFlagged == hideGrass && plantsMoved == movePlants && modPlantsApplied == modPlants && staticApplied == staticWish;
    }

    /** true while the plant system has plants to draw with the wind (the mod is on and the setting "Wind on plants" is on) */
    static boolean moving() {
        return applied && plantsMoved;
    }

    /** true while the plant system has plants to draw: with the wind of the grass, or (staticGrass) the pack's grass without wind */
    static boolean drawing() {
        return applied && (plantsMoved || staticApplied);
    }

    /** true when the last apply flagged the grass plants as hidden */
    static boolean grassHidden() {
        return grassFlagged;
    }

    /** the game's short grass / tall grass ("grass" is the name before 1.20.3): the plants of the grass itself */
    private static boolean isGrassPlant(BlockState s) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        String path = key.getPath();
        if (!"minecraft".equals(key.getNamespace())) {
            return isModGrassPlant(s, path);
        }
        return path.equals("short_grass") || path.equals("grass") || path.equals("tall_grass");
    }

    /** names that are not a grass plant even though they have "grass" in them (seagrass, the grass block itself, hay, thatch, seeds ...) */
    private static final String[] MOD_GRASS_NOT = {"seagrass", "block", "seed", "path", "bale", "hay", "thatch", "roof", "carpet", "slab", "stair", "wall", "layer", "pampas",
            "fence", "door", "pane", "torch", "sign"};

    /**
     * 1.1.0: the grass plants of OTHER mods, found by name: a block of another mod with the word "grass" in its name ("short_grass", "tall_grass", "lush_grass", "grass_tuft" ...) that you can walk
     * through (no collision: a plant, not a grass block, a path or a thatch roof) and is not one of the names above. It is hidden like the game's own grass plants (the setting "Resource pack grass"
     * decides), so the tufts of this mod draw the grass: one light and shadow look runs through the field, not two.
     */
    private static boolean isModGrassPlant(BlockState s, String path) {
        if (!path.contains("grass")) {
            return false;
        }
        for (String no : MOD_GRASS_NOT) {
            if (path.contains(no)) {
                return false;
            }
        }
        try {
            return s.getFluidState().isEmpty() && !s.hasBlockEntity() && s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    /** True when the mixin really hides the grass plants (checked on the short grass after flagging). */
    static boolean grassHideWorks() {
        BlockState g = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("minecraft", "short_grass")).defaultBlockState();      // (by name: this block was called "grass" before 1.20.3)
        return flagged(g) && g.getRenderShape() == RenderShape.INVISIBLE;
    }

    /**
     * True when the mixin really hides what the last apply flagged: the poppy when the plants are moved by the mod, else the short grass when only the grass plants are
     * hidden (with "Wind on plants" off the poppy is not flagged at all, and that must not be taken for a mixin that does not work); nothing flagged = nothing to check.
     */
    static boolean takeoverWorks() {
        if (plantsMoved) {
            return hideWorks();
        }
        if (grassFlagged || staticApplied) {
            return grassHideWorks();
        }
        return true;
    }

    /** True when the mixin really hides a flagged plant (checked on the poppy after flagging). */
    static boolean hideWorks() {
        BlockState poppy = Blocks.POPPY.defaultBlockState();
        return flagged(poppy) && poppy.getRenderShape() == RenderShape.INVISIBLE;
    }

    /** A plant whose model gave nothing: show it with the vanilla mesher again (the chunks are rebuilt by the manager). */
    private static volatile String lastFailure = "";

    static String lastFailure() {
        return lastFailure;
    }

    static void fail(BlockState s, String why) {
        if (FAILED.add(s)) {
            lastFailure = s + " (" + why + ")";
            if (s instanceof KjPlantState k) {
                k.kj$setFlagged(false);
            }
            needReload = true;
            KJGrassClient.LOGGER.warn("KJ Grass: no model captured for {} ({}), drawn by the game again", s, why);
        }
    }

    static boolean takeReload() {
        boolean r = needReload;
        needReload = false;
        return r;
    }

    /** Flags (on = true) or un-flags every plant state. Call on the client thread. Returns the number of flagged states. */
    static int apply(boolean on, boolean replace) {
        replaceFerns = on && replace;
        grassFlagged = hideGrass;
        plantsMoved = movePlants;
        modPlantsApplied = modPlants;
        staticApplied = staticWish;
        Map<BlockState, Info> map = new IdentityHashMap<>();
        NO_COVER.clear();
        int covers = 0;
        for (Block b : BuiltInRegistries.BLOCK) {
            // Windfall's layer blocks carry the small plants in their model (property "cover"): found by name, so there is no dependency on Windfall
            Property<?> coverProp = replaceFerns && "windfall".equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace()) ? b.getStateDefinition().getProperty("cover") : null;
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                Info i;
                if (hideGrass && isGrassPlant(s)) {
                    i = new Info(0.0f, s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF), true);      // hidden, no model captured: the tufts are the grass
                } else {
                    i = on && !FAILED.contains(s) ? classify(s) : null;
                }
                if (s instanceof KjPlantState k) {
                    k.kj$setFlagged(i != null);
                    boolean cf = coverProp != null && coverIs(s, coverProp, "fern");
                    k.kj$setCoverFern(cf);
                    if (cf) {
                        covers++;
                    }
                }
                if (i != null) {
                    map.put(s, i);
                }
            }
        }
        infos = map;
        applied = on;
        count = map.size();
        coverStates = covers;
        return count;
    }

    /** null = not handled (the vanilla mesher keeps it) */
    private static Info classify(BlockState s) {
        Block b = s.getBlock();
        if (!(b instanceof VegetationBlock)) {
            return null;
        }
        if (!s.getFluidState().isEmpty() || s.hasBlockEntity()) {
            return null;
        }
        Identifier key = BuiltInRegistries.BLOCK.getKey(b);
        String path = key.getPath();
        if (!modPlants && !"minecraft".equals(key.getNamespace())) {
            return null;     // "Wind on other mods' plants" is off: the plants of other mods stay with the game
        }
        boolean tall = s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
        // the game's short grass and tall grass: hidden by apply() (the setting "Resource pack grass" decides) and never get here then. When the setting shows them (round 10),
        // the plant system draws them with the wind of the grass (the shader pack's wind is not on them), unless "Wind on plants" is off: then the game draws them as the pack made them
        if (path.equals("short_grass") || path.equals("grass") || path.equals("tall_grass")) {
            if (!"minecraft".equals(key.getNamespace())) {
                return null;
            }
            if (movePlants) {
                return new Info(tall ? 0.85f : 0.95f, tall, false, true);
            }
            return staticApplied ? new Info(0.0f, tall, false, true) : null;      // (Wind off: static, only for the levels of detail, see staticWish)
        }
        // not these: they live in water, are shrubs with a trunk, or hang
        if (path.contains("seagrass") || path.contains("kelp") || path.contains("lily_pad") || path.contains("azalea")
                || path.contains("dripleaf") || path.contains("vine") || path.contains("propagule")) {   // (a hanging propagule would come loose from its leaves)
            return null;
        }
        // the ferns that the grass draws itself: hidden whatever the wind setting says
        if (replaceFerns && (path.equals("fern") || path.equals("large_fern"))) {
            return new Info(0.0f, path.equals("large_fern"), true);      // hidden, no model captured: the grass draws the fern of the author's model on this block
        }
        if (!movePlants) {
            return null;     // "Wind on plants" is off: the game keeps drawing the plants
        }
        float amp;
        if (path.contains("mushroom")) {
            amp = 0.06f;
        } else if (path.contains("fungus")) {
            amp = 0.08f;
        } else if (b instanceof SaplingBlock || path.contains("sapling")) {
            amp = 0.22f;
        } else if (path.contains("roots") || path.contains("sprouts")) {
            amp = 0.35f;
        } else if (path.equals("dead_bush")) {
            amp = 0.45f;
        } else if (path.contains("stem")) {
            amp = 0.35f;
        } else if (path.equals("sweet_berry_bush")) {
            amp = 0.30f;
        } else if (path.equals("pink_petals")) {
            amp = 0.15f;
        } else if (path.equals("pitcher_crop")) {
            amp = 0.40f;
        } else if (b instanceof CropBlock) {
            amp = 0.50f;
        } else if (path.equals("fern")) {
            amp = 1.0f;
        } else if (path.equals("large_fern")) {
            amp = 0.80f;
        } else if (b instanceof FlowerBlock) {
            amp = 0.65f;     // (0.5 before 0.2.50: the flowers move a little more)
        } else if (tall) {
            amp = 0.52f;     // the other two-block-high flowers (sunflower, lilac, rose bush, peony, pitcher plant)
        } else {
            return null;     // unknown plant: the game keeps drawing it
        }
        return new Info(amp, tall, false, path.equals("fern") || path.equals("large_fern"));      // (grassy: the dense ground plants, they get the strong levels of detail, see PlantMeshBuilder.keepShare)
    }
}
