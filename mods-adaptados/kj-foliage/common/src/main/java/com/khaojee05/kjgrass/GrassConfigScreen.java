package com.khaojee05.kjgrass;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * In-game settings (/kjgrass gui): ONE page, no pages inside pages (round 11; round 10 had a menu with four sub-pages).
 * Everything is on the screen at once, in blocks with a bold heading and a thin line under it, and a gap between the blocks:
 * Style and colour / Shape / Wind / Resource pack / Effects. The blocks are put in 2 .. 4 columns (as few as fit the height of the window, at least two where the window is wide),
 * the columns are balanced (round 11c: every way of putting the blocks into the columns is tried, so the columns have nearly the same height). The control the mouse is over is explained in a small box next to the mouse (round 58; before, a grey line under the columns was drawn over the lowest controls in a low window). Under the columns: Grass ON / OFF, Reset to defaults, Done.
 * The world stays visible so the changes can be judged live.
 */
public final class GrassConfigScreen extends Screen {
    private static final int TOP = 22;
    private static final int HEAD_H = 14;       // heading text + the line under it
    private static final int SEC_GAP = 6;       // between two blocks of one column
    private static final int COL_GAP = 12;
    private static final int MARGIN = 10;
    private static final int MIN_W = 130;
    private static final int MAX_W = 160;
    private static final int HEAD_COLOR = 0xFFE9C46A;
    private static final int LINE_COLOR = 0x66FFFFFF;
    private static final int HINT_BG = 0xF0100010;       // the colours of the tooltips of the game
    private static final int HINT_BORDER = 0xFF4B2A8C;
    private static final int HINT_TEXT = 0xFFE6E6E6;
    /** the height of a control in this layout: the step of the rows minus 2, so there is a gap of 2 between two controls (round 58; the rows touched before) */
    private static int rowH = 20;

    private static final Map<String, String> SLIDER_HINTS = Map.ofEntries(
            Map.entry("grasssize", "How wide every tuft of grass is."),
            Map.entry("density", "How many tufts there are per block. More looks fuller and costs more frames."),
            Map.entry("height", "How tall the grass grows."),
            Map.entry("groundmoss", "How much little moss covers the ground under the grass, tall grass too, so the ground is not seen between the tufts. 0 = none (the grass as it was), 1 = the default, more = thicker (a little more work for the graphics card)."),
            Map.entry("heightvar", "How much the height changes from tuft to tuft (0: all the same)."),
            Map.entry("lean", "How much the grass leans and how differently from tuft to tuft: some stand up, some tilt, some fall over, any way (0: upright, all combed the way of the wind)."),
            Map.entry("walltaper", "How much the grass is narrowed and lowered where it stands next to a wall or a drop of a block. 1 = as before (the grass stays inside its block), 0 = full width and height right up to the block face."),
            Map.entry("curl", "How much every blade of grass twists like a screw as it goes up. 0 = flat cards, 1 = a light twist (the default), more = twisted harder (look at the grass from above or at an angle). Helps the grass look less like cut cards."),
            Map.entry("recover", "How many seconds the grass you walked through takes to stand up again. Low = it gets up quickly, high = your path stays in the grass for longer (the Trail switch above must be on)."),
            Map.entry("colorvar", "How much the colour changes between tufts and patches (0: all the same)."),
            Map.entry("brightness", "Brightness of the grass and of the clover."),
            Map.entry("wind", "How hard the wind bends the grass (0: no wind)."),
            Map.entry("windspeed", "How fast the gusts and waves travel over the field."),
            Map.entry("renderdist", "How far the grass is drawn, in chunks. Far grass is drawn simpler."),
            Map.entry("neardetail", "How far from you the grass is drawn in full detail (the heaviest level). Lower = more frames per second on a weak graphics card; the grass beyond it is drawn a little simpler. 1 = the default."));

    private interface Maker {
        AbstractWidget make(int x, int y, int w);
    }

    /** one control with the line that explains it */
    private record Item(Maker maker, String hint) {
    }

    private record Section(String title, List<Item> items) {
        int height(int step) {
            return HEAD_H + items.size() * step;
        }
    }

    private record Tip(AbstractWidget widget, String hint) {
    }

    private record Head(String title, int x, int y, int w) {
    }

    private final Screen parent;
    private final List<Tip> tips = new ArrayList<>();
    private final List<Head> heads = new ArrayList<>();

    public GrassConfigScreen(Screen parent) {
        super(Component.literal("KJ Foliage 2.0.0 settings"));
        this.parent = parent;
    }

    private static Item slider(String key) {
        return new Item((x, y, w) -> new ConfigUi.OptSlider(x, y, w, rowH, ConfigUi.opt(key)), SLIDER_HINTS.get(key));
    }

    private static Item toggle(String name, String hint, java.util.function.Supplier<Boolean> get, java.util.function.Consumer<Boolean> set) {
        return new Item((x, y, w) -> ConfigUi.toggle(x, y, w, rowH, name, get, set), hint);
    }

    // Round 56: the style is chosen with three buttons (Pixel, Stylized, Draw (demo)). Choosing Draw opens the drawing panel at once, there is no separate button for it;
    // a click on Draw while it is on opens the panel again. The chosen one is shown in [brackets].
    private Button stylePixel;
    private Button styleStylized;
    private Button styleDraw;

    private void refreshStyleButtons() {
        GrassConfig cfg = KJGrassClient.config;
        boolean draw = !cfg.pixelStyle && cfg.drawStyle;
        boolean pix = cfg.pixelStyle;
        if (stylePixel != null) {
            stylePixel.setMessage(Component.literal(pix ? "[Pixel]" : "Pixel"));
        }
        if (styleStylized != null) {
            styleStylized.setMessage(Component.literal(!pix && !draw ? "[Stylized]" : "Stylized"));
        }
        if (styleDraw != null) {
            styleDraw.setMessage(Component.literal(draw ? "[Draw (demo)]" : "Draw (demo)..."));
        }
    }

    /** 0 = Pixel, 1 = Stylized, 2 = Draw (demo) */
    private void chooseStyle(int mode) {
        GrassConfig cfg = KJGrassClient.config;
        cfg.pixelStyle = mode == 0;
        cfg.drawStyle = mode == 2;
        cfg.save();
        KJGrassClient.LOGGER.info("Draw: style chosen: {}", mode == 0 ? "Pixel" : (mode == 1 ? "Stylized" : "Draw"));
        DrawArt.tick();
        KJGrassClient.manager.markAllDirty();
        refreshStyleButtons();
        if (mode == 2) {
            Minecraft.getInstance().gui.setScreen(new DrawScreen(this));
        }
    }

    private List<Section> sections() {
        GrassConfig cfg = KJGrassClient.config;
        List<Section> s = new ArrayList<>();
        s.add(new Section("Style and colour", List.of(
                new Item((x, y, w) -> {
                    int wl = (w - 2) / 2;
                    stylePixel = Button.builder(Component.literal("Pixel"), b -> chooseStyle(0)).bounds(x, y, wl, rowH).build();
                    styleStylized = Button.builder(Component.literal("Stylized"), b -> chooseStyle(1)).bounds(x + wl + 2, y, w - wl - 2, rowH).build();
                    addRenderableWidget(styleStylized);
                    tips.add(new Tip(styleStylized, "Stylized: the same tufts with soft, smooth leaves."));
                    refreshStyleButtons();
                    return stylePixel;
                }, "Pixel: pixel-art grass with stepped colours."),
                new Item((x, y, w) -> {
                    styleDraw = Button.builder(Component.literal("Draw (demo)..."), b -> chooseStyle(2)).bounds(x, y, w, rowH).build();
                    refreshStyleButtons();
                    return styleDraw;
                }, "Draw (demo): the grass of the author (Preset 1, the default) or a grass you draw yourself, as smooth leaves or as Pixel blocks (the Look button of the panel; the clover, ferns and flowers follow it). Choosing it opens the drawing panel: Preset 1 / 2 are in it, and Remove drawing clears the grass."),
                slider("colorvar"),
                slider("brightness"))));
        s.add(new Section("Shape", List.of(
                slider("grasssize"),
                slider("density"),
                slider("groundmoss"),
                slider("height"),
                slider("heightvar"),
                slider("lean"),
                slider("curl"),
                slider("walltaper"))));
        List<Item> wind = new ArrayList<>();
        wind.add(toggle("Wind", "ON: the wind of this mod moves the grass, flowers and crops (instead of the shader pack's wind) and the leaves of Windfall. OFF: no wind from this mod: the grass stands still and the game / shader pack draws the plants.",
                () -> cfg.windOn, v -> cfg.windOn = v));
        wind.add(slider("wind"));
        wind.add(slider("windspeed"));
        wind.add(toggle("Weather wind", "ON: stronger wind in rain and storms, calmer on sunny mornings.", () -> cfg.weatherWind, v -> cfg.weatherWind = v));
        if (LivingWindBridge.installed()) {
            wind.add(toggle("Follow Living Wind", "ON: the grass wind blows the way the wind of the Living Wind mod blows (its direction, turning slowly and smoothly when it changes). The strength and the gusts stay the grass's own. OFF: one fixed direction.", () -> cfg.livingWindSync, v -> cfg.livingWindSync = v));
        }
        s.add(new Section("Wind", wind));
        s.add(new Section("Resource pack", List.of(
                toggle("Resource pack grass", "ON: the grass plants of the game / your resource pack are drawn on top of the tufts. OFF: only the tufts of this mod. "
                        + "The colour of the pack is taken either way.", () -> cfg.packGrass, v -> cfg.packGrass = v),
                toggle("Wind on mod plants", "ON: the wind of this mod also moves the plants and flowers that other mods add. OFF: only the plants of Minecraft get it; the plants of other mods stay as they are.",
                        () -> cfg.modPlantWind, v -> cfg.modPlantWind = v))));
        s.add(new Section("Effects", List.of(
                toggle("Trail", "Grass lies down where you, mobs and items move through it.", () -> cfg.trample, v -> cfg.trample = v),
                slider("recover"),
                toggle("Particles", "Grass bits, pollen and fireflies drifting in the wind.", () -> cfg.ambient, v -> cfg.ambient = v),
                toggle("Biome plants", "Purslane and dwarf yucca in the deserts, badlands and savanna, wild ginger and alocasia in the swamps and by the water (a few in the oak and birch forests, all kinds under dark oaks and jungle trees, none under spruces, no alocasia in birch forests), jungle leaf (two kinds) in the jungle and under dark oaks, reeds along the water and in the swamps. Needs textured tufts.",
                        () -> cfg.biomePlants, v -> cfg.biomePlants = v),
                slider("renderdist"),
                slider("neardetail"))));
        return s;
    }

    /** height of the sections whose column is `col` (assign[i] = column of section i), blocks one under the other with a gap */
    private static int columnHeight(List<Section> secs, int[] assign, int col, int step) {
        int h = 0;
        int k = 0;
        for (int i = 0; i < secs.size(); i++) {
            if (assign[i] == col) {
                h += secs.get(i).height(step);
                k++;
            }
        }
        return k > 0 ? h + (k - 1) * SEC_GAP : 0;
    }

    /**
     * Round 11c: which block goes in which column. The author: the columns were of very different heights and left a big empty space in the middle. So every way of putting the blocks
     * into `cols` columns is tried (they need not be consecutive) and the one with the lowest tallest column wins; then the one whose columns are the most alike in height; then the one
     * that keeps the blocks in their order the most (fewest pairs that are the other way round). assign[i] = the column of block i; the columns are numbered by their first block.
     * Returns the height of the tallest column.
     */
    private static int partition(List<Section> secs, int cols, int step, int[] assign) {
        int n = secs.size();
        int[] cur = new int[n];
        int[] best = new int[n];
        long[] bestCost = {Long.MAX_VALUE};
        int[] bestMax = {Integer.MAX_VALUE};
        search(secs, cols, step, 0, cur, best, bestCost, bestMax);
        System.arraycopy(best, 0, assign, 0, n);
        return bestMax[0];
    }

    private static void search(List<Section> secs, int cols, int step, int i, int[] cur, int[] best, long[] bestCost, int[] bestMax) {
        int n = secs.size();
        if (i == n) {
            int[] hs = new int[cols];
            int mx = 0;
            int mn = Integer.MAX_VALUE;
            for (int c = 0; c < cols; c++) {
                hs[c] = columnHeight(secs, cur, c, step);
                if (hs[c] == 0) {
                    return;                                   // no empty column
                }
                mx = Math.max(mx, hs[c]);
                mn = Math.min(mn, hs[c]);
            }
            long spread = 0;
            for (int c = 0; c < cols; c++) {
                spread += (long) (hs[c] - mx) * (hs[c] - mx);
            }
            int inv = 0;
            for (int a = 0; a < n; a++) {
                for (int b = a + 1; b < n; b++) {
                    if (cur[a] > cur[b]) {
                        inv++;
                    }
                }
            }
            long cost = (long) mx * 1_000_000_000L + spread * 1000L + inv;
            if (cost < bestCost[0]) {
                bestCost[0] = cost;
                bestMax[0] = mx;
                System.arraycopy(cur, 0, best, 0, n);
            }
            return;
        }
        int usedMax = -1;
        for (int k = 0; k < i; k++) {
            usedMax = Math.max(usedMax, cur[k]);
        }
        for (int c = 0; c <= Math.min(cols - 1, usedMax + 1); c++) {      // columns are numbered by their first block: no mirrored duplicates
            cur[i] = c;
            search(secs, cols, step, i + 1, cur, best, bestCost, bestMax);
        }
    }

    @Override
    protected void init() {
        tips.clear();
        heads.clear();
        List<Section> secs = sections();
        int n = secs.size();
        int bottomY = this.height - 24;                        // the row of the three buttons
        int limit = bottomY - 6;                               // the columns end a little above it (round 58: the hint is a box by the mouse now, it needs no room under the columns)
        int maxCols = Math.max(1, Math.min(Math.min(4, n), (this.width - 2 * MARGIN + COL_GAP) / (MIN_W + COL_GAP)));
        int minCols = Math.min(maxCols, this.width >= 340 ? 2 : 1);
        int cols = maxCols;
        int step = 20;
        int[] assign = new int[n];
        boolean found = false;
        // the roomiest rows that fit: 22, then 20, then 18 (the controls are step - 2 high: a gap of 2 between them). In a window of 480 x 270 (GUI scale 4 on a 1080p screen) it is 3 columns of 20.
        for (int st : new int[] {22, 20, 18}) {
            for (int c = minCols; c <= maxCols && !found; c++) {
                int[] aa = new int[n];
                int h = partition(secs, c, st, aa);
                if (TOP + h <= limit) {
                    cols = c;
                    step = st;
                    assign = aa;
                    found = true;
                }
            }
            if (found) {
                break;
            }
        }
        if (!found) {
            step = 18;
            assign = new int[n];
            partition(secs, cols, step, assign);       // nothing fits (a very low window): as compact as it gets
        }
        rowH = Math.min(20, step - 2);
        int w = Math.max(100, Math.min(MAX_W, (this.width - 2 * MARGIN - (cols - 1) * COL_GAP) / cols));
        int left = (this.width - (cols * w + (cols - 1) * COL_GAP)) / 2;
        for (int c = 0; c < cols; c++) {
            int x = left + c * (w + COL_GAP);
            int y = TOP;
            for (int i = 0; i < n; i++) {
                if (assign[i] != c) {
                    continue;
                }
                Section sec = secs.get(i);
                heads.add(new Head(sec.title(), x, y, w));
                y += HEAD_H;
                for (Item it : sec.items()) {
                    AbstractWidget wd = it.maker().make(x, y, w);
                    addRenderableWidget(wd);
                    if (it.hint() != null) {
                        tips.add(new Tip(wd, it.hint()));
                    }
                    y += step;
                }
                y += SEC_GAP;
            }
        }
        // the bottom row: grass on / off (everything is dropped from memory while it is off), back to the defaults, done
        GrassConfig cfg = KJGrassClient.config;
        int bw = Math.min(130, (this.width - 2 * MARGIN - 2 * 6) / 3);
        int bx = this.width / 2 - (3 * bw + 12) / 2;
        AbstractWidget grass = ConfigUi.toggle(bx, bottomY, bw, "Grass", () -> cfg.enabled, v -> cfg.enabled = v);
        addRenderableWidget(grass);
        tips.add(new Tip(grass, "Switches all the grass of this mod off and on. While it is off nothing is drawn and the grass is dropped from memory."));
        AbstractWidget reset = Button.builder(Component.literal("Reset to defaults"), b -> resetToDefaults())
                .bounds(bx + bw + 6, bottomY, bw, 20).build();
        addRenderableWidget(reset);
        tips.add(new Tip(reset, "Puts every setting back to its default."));
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(bx + 2 * (bw + 6), bottomY, bw, 20).build());
    }

    private void resetToDefaults() {
        GrassConfig cfg = KJGrassClient.config;
        GrassConfig def = new GrassConfig();
        for (GrassConfig.Opt opt : GrassConfig.OPTIONS) {
            opt.set().accept(cfg, opt.get().apply(def));
        }
        cfg.pixelStyle = def.pixelStyle;
        cfg.drawStyle = def.drawStyle;
        cfg.drawPixel = def.drawPixel;
        cfg.drawDense = def.drawDense;
        cfg.drawPreset = def.drawPreset;
        cfg.packGrass = def.packGrass;
        cfg.windOn = def.windOn;
        cfg.modPlantWind = def.modPlantWind;
        cfg.weatherWind = def.weatherWind;
        cfg.trample = def.trample;
        cfg.enabled = def.enabled;
        cfg.ambient = def.ambient;
        cfg.shaderPackFallback = def.shaderPackFallback;
        cfg.livingWindSync = def.livingWindSync;
        cfg.sanitize();
        cfg.save();
        DrawArt.reloadDrawing();   // his own drawing if he has one, else Preset 1 (the default grass)
        DrawArt.tick();
        KJGrassClient.manager.markAllDirty();
        rebuildWidgets();   // rebuild the widgets so sliders / buttons show the default values
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // keep the world visible (no blur) so the grass can be judged while adjusting
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        context.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
        for (Head h : heads) {
            context.text(this.font, Component.literal(h.title()).withStyle(ChatFormatting.BOLD), h.x(), h.y(), HEAD_COLOR);
            context.fill(h.x(), h.y() + 11, h.x() + h.w(), h.y() + 12, LINE_COLOR);
        }
        for (Tip t : tips) {
            if (t.widget().isMouseOver(mouseX, mouseY)) {
                drawHint(context, t.hint(), mouseX, mouseY);
                break;
            }
        }
    }

    /** the explanation of the control under the mouse: a small dark box with a thin border next to the mouse (on the other side of it when it would leave the screen), above everything else */
    private void drawHint(GuiGraphicsExtractor context, String hint, int mx, int my) {
        List<String> lines = ConfigUi.wrap(this.font, hint, Math.min(220, this.width - 2 * MARGIN) - 8);
        int tw = 0;
        for (String l : lines) {
            tw = Math.max(tw, this.font.width(l));
        }
        int w = tw + 8;
        int h = lines.size() * ConfigUi.LINE + 6;
        int x = mx + 10;
        if (x + w > this.width - 4) {
            x = Math.max(4, mx - 10 - w);
        }
        int y = my + 14;
        if (y + h > this.height - 4) {
            y = Math.max(4, my - 6 - h);
        }
        context.nextStratum();
        context.fill(x - 1, y - 1, x + w + 1, y, HINT_BORDER);
        context.fill(x - 1, y + h, x + w + 1, y + h + 1, HINT_BORDER);
        context.fill(x - 1, y, x, y + h, HINT_BORDER);
        context.fill(x + w, y, x + w + 1, y + h, HINT_BORDER);
        context.fill(x, y, x + w, y + h, HINT_BG);
        for (int i = 0; i < lines.size(); i++) {
            context.text(this.font, lines.get(i), x + 4, y + 3 + i * ConfigUi.LINE, HINT_TEXT);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        KJGrassClient.config.sanitize();
        KJGrassClient.config.save();
        KJGrassClient.manager.markAllDirty();
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }
}
