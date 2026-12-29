package com.khaojee05.kjgrass;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * DRAW STYLE (DEMO): puts a finished tuft sprite (TuftData.W x H, ARGB) into the block atlas where the tuft sprite sits, every mip level, without a resource reload.
 * One file per game version (the texture API differs). The call is the one TrailField makes for its own texture: writeToTexture(texture, RGBA bytes, mip level, 0, x, y, width, height).
 * NOT verified in the game.
 */
final class DrawUpload {
    private DrawUpload() {
    }

    private static TextureAtlasSprite sprite(Minecraft mc) {
        try {
            Identifier id = Identifier.fromNamespaceAndPath("kjgrass", "tuft_atlas");
            TextureAtlasSprite s = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(id);
            if (s != null && id.equals(s.contents().name()) && s.contents().width() == TuftData.W && s.contents().height() == TuftData.H) {
                return s;
            }
        } catch (Throwable t) {
            // not there
        }
        return null;
    }

    /** 0 = the tuft sprite is not in the atlas; otherwise a number that changes when the atlas is made again (a resource reload) */
    static int token() {
        TextureAtlasSprite s = sprite(Minecraft.getInstance());
        return s == null ? 0 : (System.identityHashCode(s) | 1);
    }

    /** one mip level down: a box filter that weighs the colour by the alpha */
    static int[] halve(int[] p, int w, int h) {
        int nw = Math.max(1, w >> 1), nh = Math.max(1, h >> 1);
        int[] o = new int[nw * nh];
        for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) {
                long a = 0, r = 0, g = 0, b = 0;
                for (int k = 0; k < 4; k++) {
                    int q = p[Math.min(h - 1, y * 2 + (k >> 1)) * w + Math.min(w - 1, x * 2 + (k & 1))];
                    int qa = (q >>> 24) & 255;
                    a += qa;
                    r += ((q >> 16) & 255) * qa;
                    g += ((q >> 8) & 255) * qa;
                    b += (q & 255) * qa;
                }
                int oa = (int) ((a + 2) / 4);
                int or = a > 0 ? (int) (r / a) : 128, og = a > 0 ? (int) (g / a) : 128, ob = a > 0 ? (int) (b / a) : 128;
                o[y * nw + x] = (oa << 24) | (or << 16) | (og << 8) | ob;
            }
        }
        return o;
    }

    /** ROUND 71: the game rebuilds its block atlas (and everything else) itself: what F3+T does (on the game's own thread). */
    static void reloadResources() {
        final Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            try {
                mc.reloadResourcePacks();
            } catch (Throwable t) {
                KJGrassClient.LOGGER.warn("Draw: the resource reload failed", t);
            }
        });
    }

    static boolean upload(int[] argb, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        TextureAtlasSprite sprite = sprite(mc);
        if (sprite == null) {
            KJGrassClient.LOGGER.warn("Draw: the tuft sprite is not in the block atlas, nothing uploaded");
            return false;
        }
        TextureAtlas atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        GpuTexture tex = atlas.getTexture();
        int aw = tex.getWidth(0), ah = tex.getHeight(0);
        // 26.3: every sprite of the atlas has a PADDING border (x / y are the corner of the padded rectangle). The picture of the sprite itself starts at u0 / v0
        // (= (x + padding) / atlas size). Writing at getX() / getY() put the picture `padding` pixels up and left and over the neighbours (round 56 fix)
        int ox = Math.round(sprite.getU0() * aw);
        int oy = Math.round(sprite.getV0() * ah);
        int levels = Math.max(1, Math.min(9, tex.getMipLevels()));
        int usable = levels;
        while (usable > 1 && (((ox | oy) & ((1 << (usable - 1)) - 1)) != 0)) {
            usable--;   // a mip level only where the corner of the picture falls on a whole texel of it
        }
        KJGrassClient.LOGGER.info("Draw: upload {}x{} into the block atlas {}x{}: picture corner ({}, {}), sprite corner ({}, {}), {} of {} mip levels", w, h, aw, ah, ox, oy, sprite.getX(), sprite.getY(), usable, levels);
        int[] cur = argb;
        int cw = w, ch = h;
        for (int level = 0; level < usable; level++) {
            if (level > 0) {
                cur = halve(cur, cw, ch);
                cw = Math.max(1, cw >> 1);
                ch = Math.max(1, ch >> 1);
            }
            ByteBuffer buf = ByteBuffer.allocateDirect(cw * ch * 4).order(ByteOrder.nativeOrder());
            for (int i = 0; i < cw * ch; i++) {
                int p = cur[i];
                buf.put(i * 4, (byte) (p >> 16)).put(i * 4 + 1, (byte) (p >> 8)).put(i * 4 + 2, (byte) p).put(i * 4 + 3, (byte) (p >>> 24));   // RGBA bytes
            }
            buf.position(0);
            buf.limit(cw * ch * 4);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(tex, buf, level, 0, ox >> level, oy >> level, cw, ch);
        }
        return true;
    }
}
