package com.khaojee05.kjgrass;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * DRAW STYLE (DEMO, round 55): the panel where the player paints his own grass. Opened by the settings screen as soon as the Draw style is chosen (and again when Draw is clicked while it is on).
 * Left mouse draws, right mouse erases. Draw a tuft of blades standing on the bottom edge (the light and shade are added by the code, the drawing is the shape).
 * Draw the shape of the grass (a plain mask; the light and the colour are made by the code) and press Apply: the drawing is the grass (all the heights).
 * Look: Stylized (soft leaf edges) or Pixel (hard blocks); the Look and Dense buttons change the grass at once when a drawing is in the game.
 * (one file per game version: the screen and mouse API differ)
 */
public final class DrawScreen extends Screen {
    private static final int PANEL_W = 128;
    private final Screen parent;
    private int brushIdx = 2;
    private boolean dense;
    private boolean pixelLook;
    private int ox, oy, cell;
    private boolean drawing, erasing;
    private boolean loggedStroke;
    private float lx, ly;
    private Button brushBtn, denseBtn, lookBtn;

    public DrawScreen(Screen parent) {
        super(Component.literal("Draw your grass (demo)"));
        this.parent = parent;
        DrawArt.loadOnce();
        this.dense = KJGrassClient.config.drawDense;
        this.pixelLook = KJGrassClient.config.drawPixel;
    }

    private void refresh() {
        brushBtn.setMessage(Component.literal("Brush: " + DrawArt.BRUSHES[brushIdx]));
        denseBtn.setMessage(Component.literal("Dense: " + (dense ? "ON" : "OFF")));
        lookBtn.setMessage(Component.literal("Look: " + (pixelLook ? "Pixel" : "Stylized")));
    }

    @Override
    protected void init() {
        cell = Math.max(2, Math.min(8, Math.min((this.width - PANEL_W - 50) / DrawArt.CW, (this.height - 70) / DrawArt.CH)));
        ox = 16;
        oy = Math.max(20, (this.height - DrawArt.CH * cell - 52) / 2);     // room under the canvas for the help text (up to 3 lines) and the status
        int px = ox + DrawArt.CW * cell + 14;
        int y = oy;
        final int half = PANEL_W / 2 - 1;
        brushBtn = addRenderableWidget(Button.builder(Component.literal("Brush"), b -> {
            brushIdx = (brushIdx + 1) % DrawArt.BRUSHES.length;
            refresh();
        }).bounds(px, y, half, 20).build());
        denseBtn = addRenderableWidget(Button.builder(Component.literal("Dense"), b -> {
            dense = !dense;
            DrawArt.restyle(dense, pixelLook);
            refresh();
        }).bounds(px + PANEL_W / 2 + 1, y, half, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Undo"), b -> DrawArt.canvas.undo()).bounds(px, y, half, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Clear"), b -> DrawArt.canvas.clear()).bounds(px + PANEL_W / 2 + 1, y, half, 20).build());
        y += 22;
        lookBtn = addRenderableWidget(Button.builder(Component.literal("Look"), b -> {
            pixelLook = !pixelLook;
            DrawArt.restyle(dense, pixelLook);
            refresh();
        }).bounds(px, y, PANEL_W, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Preset 1"), b -> DrawArt.status = DrawArt.presetToCanvas(1)).bounds(px, y, half, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Preset 2"), b -> DrawArt.status = DrawArt.presetToCanvas(2)).bounds(px + PANEL_W / 2 + 1, y, half, 20).build());
        y += 28;
        addRenderableWidget(Button.builder(Component.literal("Apply"), b -> {
            DrawArt.status = DrawArt.assign(dense, pixelLook);
            refresh();
        }).bounds(px, y, PANEL_W, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Remove drawing"), b -> {
            DrawArt.status = DrawArt.remove();
            refresh();
        }).bounds(px, y, PANEL_W, 20).build());
        y += 22;
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(px, y, PANEL_W, 20).build());
        refresh();
    }

    /** the help under the canvas (word-wrapped to the width of the screen when it is drawn) */
    private static String helpText() {
        return "Left click draws, right click erases.";
    }

    private boolean inside(double mx, double my) {
        return mx >= ox && my >= oy && mx < ox + DrawArt.CW * cell && my < oy + DrawArt.CH * cell;
    }

    private float cx(double mx) {
        return (float) ((mx - ox) / cell);
    }

    private float cy(double my) {
        return (float) ((my - oy) / cell);
    }

    private boolean pressAt(double mx, double my, int button) {
        // the game numbers the buttons its own way (26.3: left 1, right 3 like SDL; 1.21.1 and 1.20.1: left 0, right 1 like GLFW)
        final boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        final boolean right = button == InputConstants.MOUSE_BUTTON_RIGHT;
        if ((left || right) && inside(mx, my)) {
            if (!loggedStroke) {
                loggedStroke = true;
                KJGrassClient.LOGGER.info("Draw: panel: first stroke, mouse button {} ({})", button, right ? "erase" : "draw");
            }
            DrawArt.canvas.beginStroke();
            drawing = true;
            erasing = right;
            lx = cx(mx);
            ly = cy(my);
            DrawArt.canvas.dab(lx, ly, DrawArt.BRUSHES[brushIdx], erasing);
            return true;
        }
        return false;
    }

    private boolean dragAt(double mx, double my) {
        if (!drawing) {
            return false;
        }
        float x = cx(mx), y = cy(my);
        DrawArt.canvas.line(lx, ly, x, y, DrawArt.BRUSHES[brushIdx], erasing);
        lx = x;
        ly = y;
        return true;
    }

    private boolean releaseAt() {
        if (!drawing) {
            return false;
        }
        drawing = false;
        DrawArt.canvas.endStroke();
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        return super.mouseClicked(e, doubleClick) || pressAt(e.x(), e.y(), e.button());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        return dragAt(e.x(), e.y()) || super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        return releaseAt() || super.mouseReleased(e);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
        int w = DrawArt.CW * cell, h = DrawArt.CH * cell;
        g.fill(ox - 2, oy - 2, ox + w + 2, oy + h + 2, 0xFF000000);
        g.fill(ox, oy, ox + w, oy + h, 0xFF2B3A55);
        g.fill(ox - 2, oy + h, ox + w + 2, oy + h + 4, 0xFF6B4A2B);   // the ground: the blades stand on this edge
        // the drawing: a plain mask, one flat colour (the light and the colour of the grass are made by the code, the player only draws the shape)
        for (int y = 0; y < DrawArt.CH; y++) {
            for (int x = 0; x < DrawArt.CW; x++) {
                if (!DrawArt.canvas.get(x, y)) {
                    continue;
                }
                int x0 = ox + x * cell, y0 = oy + y * cell;
                g.fill(x0, y0, x0 + cell, y0 + cell, 0xFFEDEDED);
            }
        }
        // round 59: the tufts the game finds on the canvas (apart by TUFT_GAP empty columns): a line over the tip of each, and its name and height in rows
        int labelEnd = -1000;
        for (DrawArt.Tuft t : DrawArt.findTufts(DrawArt.canvas.px)) {
            final int xa = ox + t.x0 * cell;
            final int xb = ox + (t.x1 + 1) * cell;
            final int yt = oy + t.top * cell - 3;
            final int col = t.fraction() >= 0.70f ? 0xFFE9C46A : (t.fraction() >= 0.35f ? 0xFF8FD694 : 0xFF7FB2E5);
            g.fill(xa, yt, xb, yt + 1, col);
            g.fill(xa, yt, xa + 1, yt + 3, col);
            g.fill(xb - 1, yt, xb, yt + 3, col);
            final String lab = t.kind() + " " + t.rows();
            final int lx = xa;
            if (lx > labelEnd + 3) {
                g.text(this.font, lab, lx, yt - 10, col);
                labelEnd = lx + this.font.width(lab);
            }
        }
        if (inside(mouseX, mouseY)) {
            // the brush is a circle: the cells that Canvas.dab paints are the cells whose middle is inside it
            float rp = Math.max(0.5f, DrawArt.BRUSHES[brushIdx] * 0.5f) * cell;
            ring(g, mouseX, mouseY, rp, erasing ? 0xFFFF6666 : 0xFFFFFFFF);
        }
        int ty = oy + h + 10;
        List<String> help = ConfigUi.wrap(this.font, helpText(), this.width - ox - 8);
        for (int i = 0; i < help.size(); i++) {
            g.text(this.font, help.get(i), ox, ty + i * 10, 0xFFA0A0A0);
        }
        if (!DrawArt.status.isEmpty()) {
            List<String> st = ConfigUi.wrap(this.font, DrawArt.status, this.width - ox - 8);
            for (int i = 0; i < Math.min(2, st.size()); i++) {
                g.text(this.font, st.get(i), ox, ty + help.size() * 10 + 2 + i * 10, 0xFFE9C46A);
            }
        }
    }

    /** a circle outline about 1 pixel thick (rows of 1 pixel: the whole width at the top and bottom, the two ends in between) */
    private static void ring(GuiGraphicsExtractor g, int cx, int cy, float r, int color) {
        final float ri = Math.max(0.0f, r - 1.2f);
        final int n = (int) Math.ceil(r);
        for (int dy = -n; dy <= n; dy++) {
            final float v = dy + 0.5f;
            if (v * v > r * r) {
                continue;
            }
            final int xo = Math.round((float) Math.sqrt(r * r - v * v));
            final int y = cy + dy;
            if (v * v >= ri * ri) {
                g.fill(cx - xo, y, cx + xo + 1, y + 1, color);
            } else {
                final int xi = Math.round((float) Math.sqrt(ri * ri - v * v));
                g.fill(cx - xo, y, cx - xi + 1, y + 1, color);
                g.fill(cx + xi, y, cx + xo + 1, y + 1, color);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        DrawArt.saveCanvas();
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }
}
