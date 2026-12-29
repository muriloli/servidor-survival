package com.khaojee05.kjgrass;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Little things in the air over the grass, drawn by the game's own particle system (so a shader pack lights and fogs them like any particle):
 * <ul>
 * <li><b>bits of grass</b>, anywhere over grass (more when a gust blows over it): tiny pixel squares and shreds in the colour of the grass below, torn off the tips and carried
 * along with the same wind as the grass;</li>
 * <li><b>flower pollen</b>, only over the flower patches (by day): tiny cream / white / pale yellow pixels that drift slowly with the wind and bob;</li>
 * <li><b>fireflies</b>, only at night, over grass near water: a tiny bright yellow-green spark that blinks and wanders slowly.</li>
 * </ul>
 * Nothing here is a slider; the Particles button (or `ambient` in the config file, /kjgrass ambient false) switches it off, and the game's own
 * Particles option is respected (Decreased: half as many, Minimal: none). The particles are counted and capped, and they die when they get far
 * from the player or run into a block.
 */
final class AmbientField {
    private static final Identifier BIT_ID = Identifier.fromNamespaceAndPath("kjgrass", "particle/bit");
    private static final Identifier SHRED_ID = Identifier.fromNamespaceAndPath("kjgrass", "particle/shred");
    private static final Identifier[] LEAF_IDS = {
            Identifier.fromNamespaceAndPath("kjgrass", "particle/blade"), Identifier.fromNamespaceAndPath("kjgrass", "particle/blade"), Identifier.fromNamespaceAndPath("kjgrass", "particle/leaf"), Identifier.fromNamespaceAndPath("kjgrass", "particle/tuft")};
    private static final Identifier GLOW_ID = Identifier.fromNamespaceAndPath("kjgrass", "particle/glow");

    /** at most this many of each kind alive at once */
    private static final int MAX_BITS = 150;
    private static final int MAX_POLLEN = 34;
    private static final int MAX_FIREFLY = 22;

    private final List<Mote> live = new ArrayList<>();
    private final Random rnd = new Random();
    private ClientLevel lastWorld;

    /** night for the fireflies: from just after dusk to just before dawn (ticks 13500..22500 of the day) */
    static boolean isNight(ClientLevel world) {
        long t = world.getDefaultClockTime() % 24000L;
        return t >= 13500L && t <= 22500L;
    }

    void tick(Minecraft mc, GrassConfig cfg) {
        ClientLevel world = mc.level;
        if (world != lastWorld) {
            live.clear();   // (the game drops its particles when the world changes)
            lastWorld = world;
        }
        live.removeIf(m -> !m.isAlive());
        int mode = 0;
        try {
            mode = mc.options.particles().get().ordinal();   // 0 = All, 1 = Decreased, 2 = Minimal
        } catch (Throwable t) {
            mode = 0;
        }
        if (world == null || mc.player == null || !cfg.enabled || !cfg.ambient || mode >= 2) {
            for (Mote m : live) {
                m.remove();
            }
            live.clear();
            return;
        }
        if (mc.isPaused() || !world.dimensionType().hasSkyLight()) {
            return;
        }
        float rain = world.getRainLevel(1.0f);
        boolean night = isNight(world);
        long dayT = world.getDefaultClockTime() % 24000L;
        boolean day = dayT < 12000L || dayT >= 23500L;
        double px = mc.player.getX();
        double pz = mc.player.getZ();
        double scale = mode == 1 ? 0.5 : 1.0;

        int bits = 0;
        int pollen = 0;
        int flies = 0;
        for (Mote m : live) {
            if (m.kind == Mote.FIREFLY) {
                flies++;
            } else if (m.kind == Mote.POLLEN) {
                pollen++;
            } else if (!m.burst) {
                bits++;   // (the blades of a cut are counted by burstBit)
            }
        }
        boolean wantBits = rain < 0.5f && bits < Math.round(MAX_BITS * scale);
        boolean wantPollen = rain < 0.3f && day && pollen < Math.round(MAX_POLLEN * scale);
        boolean wantFlies = rain < 0.3f && night && flies < Math.round(MAX_FIREFLY * scale);
        if (!wantBits && !wantPollen && !wantFlies) {
            return;
        }
        for (int k = 0; k < 12; k++) {
            if (rnd.nextDouble() > scale) {
                continue;
            }
            double a = rnd.nextDouble() * Math.PI * 2.0;
            double r = 3.0 + 28.0 * Math.sqrt(rnd.nextDouble());
            int bx = (int) Math.floor(px + Math.cos(a) * r);
            int bz = (int) Math.floor(pz + Math.sin(a) * r);
            if (!world.hasChunk(bx >> 4, bz >> 4)) {
                continue;
            }
            int top = world.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            BlockPos groundPos = new BlockPos(bx, top - 1, bz);
            BlockState ground = world.getBlockState(groundPos);
            if (!GrassBlocks.is(ground)) {
                continue;
            }
            double x = bx + rnd.nextDouble();
            double z = bz + rnd.nextDouble();
            int pick = rnd.nextInt(6);   // (0: firefly, 1: pollen, 2..5: bits of grass: most of what flies is grass)
            if (pick == 0 && wantFlies) {
                if (rnd.nextFloat() < 0.35f && waterNear(world, bx, bz)) {
                    spawnFirefly(mc, world, x, top + 0.3 + rnd.nextDouble() * 1.8, z);
                }
            } else if (pick == 1 && wantPollen) {
                float w = GrassMeshBuilder.flowerPatch(bx, bz);
                if (w > 0.25f && rnd.nextFloat() < 0.05f + 0.40f * w) {
                    spawnPollen(mc, world, x, top + 0.25 + rnd.nextDouble() * 1.1, z);
                }
            } else if (wantBits) {
                // bits of grass tear off more where a gust blows
                double[] wd = KJGrassClient.manager.windAt(x, z);
                double blow = Math.max(0.0, Math.min(1.3, wd[2] * Math.max(0.0, Math.min(1.8, wd[3] / GrassConfig.WIND_BASE))));
                if (rnd.nextDouble() < 0.10 + 0.60 * blow * blow) {
                    spawnBit(mc, world, groundPos, cfg, x, top + 0.15 + rnd.nextDouble() * 0.9, z);
                }
            }
        }
    }

    /** a bit of the grass a sword has just cut off: a puff of lift, then floating on the wind and sinking slowly (TrailField.swordCut); the same colour as the bits that tear off in a gust */
    void burstBit(Minecraft mc, GrassConfig cfg, double x, double y, double z, double vx, double vz) {
        ClientLevel world = mc.level;
        if (world == null || !cfg.enabled || !cfg.ambient) {
            return;
        }
        int mode = 0;
        try {
            mode = mc.options.particles().get().ordinal();
        } catch (Throwable t) {
            mode = 0;
        }
        if (mode >= 2 || (mode == 1 && rnd.nextBoolean())) {
            return;
        }
        int flying = 0;
        for (Mote m : live) {
            if (m.burst) {
                flying++;
            }
        }
        if (flying >= 110) {
            return;
        }
        BlockPos gp = BlockPos.containing(x, y - 0.5, z);
        if (!GrassBlocks.is(world.getBlockState(gp))) {
            gp = gp.below();
            if (!GrassBlocks.is(world.getBlockState(gp))) {
                return;
            }
        }
        // 1.1.0: what flies out of a cut is not a square bit but a BLADE of grass: a curved blade, a short leaf or a little tuft of three (particle/blade, leaf, tuft), bigger than the bits that
        // tear off in a gust, tumbling end over end while it floats and sways on the wind (Mote.LEAF)
        TextureAtlasSprite sp = sprite(mc, LEAF_IDS[rnd.nextInt(LEAF_IDS.length)]);
        if (sp == null) {
            return;
        }
        int rgb = 0x6A9A45;
        try {
            rgb = PackTint.apply(GrassBlocks.color(world, gp), true);
        } catch (Throwable t) {
            // keep the plain green
        }
        float k = 0.66f * cfg.brightness * (0.90f + 0.35f * rnd.nextFloat());
        float lt = rnd.nextFloat() < 0.30f ? 1.0f : 0.0f;   // some of the cut blades are lighter and yellower (the pale part of a blade)
        Mote m = new Mote(world, x, y, z, Mote.LEAF, rnd.nextFloat() * 6.283f, sp);
        m.setColor(Math.min(1.0f, ((rgb >> 16) & 255) / 255.0f * k * (1.0f + 0.22f * lt)), Math.min(1.0f, ((rgb >> 8) & 255) / 255.0f * k * (1.0f + 0.10f * lt)), Math.min(1.0f, (rgb & 255) / 255.0f * k * (1.0f - 0.25f * lt)));
        m.setLifetime(60 + rnd.nextInt(50));   // (3 .. 5.5 s: they float)
        m.setSize(0.060f + 0.034f * rnd.nextFloat());
        m.baseAlpha = 1.0f;
        m.spin = (rnd.nextBoolean() ? 1.0f : -1.0f) * (0.07f + 0.16f * rnd.nextFloat());
        m.kick(vx, vz, 0.06f + 0.07f * rnd.nextFloat());
        add(mc, m);
    }

    /** water within about 7 blocks (16 samples on two rings): fireflies like the damp */
    private boolean waterNear(ClientLevel world, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int ring = 0; ring < 2; ring++) {
            int rad = ring == 0 ? 3 : 7;
            for (int i = 0; i < 8; i++) {
                double ang = i * (Math.PI / 4.0);
                int sx = x + (int) Math.round(Math.cos(ang) * rad);
                int sz = z + (int) Math.round(Math.sin(ang) * rad);
                if (!world.hasChunk(sx >> 4, sz >> 4)) {
                    continue;
                }
                int ty = world.getHeight(Heightmap.Types.MOTION_BLOCKING, sx, sz);
                p.set(sx, ty - 1, sz);
                if (!world.getFluidState(p).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private TextureAtlasSprite sprite(Minecraft mc, Identifier id) {
        try {
            TextureAtlas atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
            TextureAtlasSprite sp = atlas.getSprite(id);
            if (sp != null && id.equals(sp.contents().name())) {
                return sp;
            }
            TextureAtlasSprite fallback = atlas.getSprite(Identifier.fromNamespaceAndPath("minecraft", "generic_7"));   // the game's own small dot, if our texture is missing
            if (fallback != null && "generic_7".equals(fallback.contents().name().getPath())) {
                return fallback;
            }
        } catch (Throwable t) {
            // no sprite: no particle
        }
        return null;
    }

    /** a bit of grass: a pixel square or a shred, in the colour of the grass block it came from (biome colour x the resource pack's grass, like the tufts) */
    private void spawnBit(Minecraft mc, ClientLevel world, BlockPos groundPos, GrassConfig cfg, double x, double y, double z) {
        boolean shred = rnd.nextFloat() < 0.40f;
        TextureAtlasSprite sp = sprite(mc, shred ? SHRED_ID : BIT_ID);
        if (sp == null) {
            return;
        }
        int rgb = 0x6A9A45;
        try {
            rgb = PackTint.apply(GrassBlocks.color(world, groundPos), true);
        } catch (Throwable t) {
            // keep the plain green
        }
        float k = 0.62f * cfg.brightness * (0.85f + 0.40f * rnd.nextFloat());
        float r = ((rgb >> 16) & 255) / 255.0f * k;
        float g = ((rgb >> 8) & 255) / 255.0f * k;
        float b = (rgb & 255) / 255.0f * k;
        if (rnd.nextFloat() < 0.20f) {   // a dry, yellowish bit
            r *= 1.25f;
            g *= 1.08f;
            b *= 0.55f;
        }
        Mote m = new Mote(world, x, y, z, shred ? Mote.SHRED : Mote.BIT, rnd.nextFloat() * 6.283f, sp);
        m.setColor(Math.min(1.0f, r), Math.min(1.0f, g), Math.min(1.0f, b));
        m.setLifetime(120 + rnd.nextInt(140));
        m.setSize(shred ? 0.030f + 0.014f * rnd.nextFloat() : 0.021f + 0.010f * rnd.nextFloat());
        m.baseAlpha = 1.0f;
        add(mc, m);
    }

    /** flower pollen: a tiny pale pixel */
    private void spawnPollen(Minecraft mc, ClientLevel world, double x, double y, double z) {
        TextureAtlasSprite sp = sprite(mc, BIT_ID);
        if (sp == null) {
            return;
        }
        Mote m = new Mote(world, x, y, z, Mote.POLLEN, rnd.nextFloat() * 6.283f, sp);
        float c = rnd.nextFloat();
        if (c < 0.50f) {
            m.setColor(1.0f, 0.95f, 0.78f);        // egg / cream
        } else if (c < 0.82f) {
            m.setColor(1.0f, 1.0f, 0.95f);         // white
        } else {
            m.setColor(1.0f, 0.90f, 0.52f);        // pale yellow
        }
        m.setLifetime(150 + rnd.nextInt(130));
        m.setSize(0.012f + 0.007f * rnd.nextFloat());
        m.baseAlpha = 0.9f;
        add(mc, m);
    }

    private void spawnFirefly(Minecraft mc, ClientLevel world, double x, double y, double z) {
        TextureAtlasSprite sp = sprite(mc, GLOW_ID);
        if (sp == null) {
            return;
        }
        Mote m = new Mote(world, x, y, z, Mote.FIREFLY, rnd.nextFloat() * 6.283f, sp);
        m.setColor(1.0f, 1.0f, 0.55f);   // nearly white-yellow: as bright as a particle can be
        m.setLifetime(220 + rnd.nextInt(200));
        m.setSize(0.026f + 0.008f * rnd.nextFloat());
        m.baseAlpha = 1.0f;
        add(mc, m);
    }

    private void add(Minecraft mc, Mote m) {
        mc.particleEngine.add(m);
        live.add(m);
    }

    /** one particle of ours: drifts with the grass wind (bits, pollen) or wanders and blinks (fireflies) */
    static final class Mote extends SingleQuadParticle {
        static final int BIT = 0;
        static final int SHRED = 1;
        static final int POLLEN = 2;
        static final int FIREFLY = 3;
        /** a blade of grass cut off by a sword (burstBit): tumbles and sways while it floats */
        static final int LEAF = 4;

        final int kind;
        private final float phase;
        private double fx;
        private double fz;
        float baseAlpha = 1.0f;
        private final double homeY;
        /** a bit thrown out by a sword (TrailField.swordCut): flies off, slows down and sinks, no wind */
        boolean burst;
        private float kickY;
        /** how fast a LEAF turns (radians per tick, either way) */
        float spin;

        Mote(ClientLevel world, double x, double y, double z, int kind, float phase, TextureAtlasSprite sprite) {
            super(world, x, y, z, 0.0, 0.0, 0.0, sprite);
            this.kind = kind;
            this.phase = phase;
            this.homeY = y;
            this.hasPhysics = false;
            this.gravity = 0.0f;
            this.xd = 0.0;
            this.yd = 0.0;
            this.zd = 0.0;
            this.alpha = 0.0f;
        }

        void setSize(float s) {
            this.quadSize = s;
        }

        void kick(double vx, double vz, float vy) {
            this.xd = vx;
            this.zd = vz;
            this.kickY = vy;
            this.burst = true;
        }

        /** translucent: the particles fade in and out with their alpha */
        @Override
        protected SingleQuadParticle.Layer getLayer() {
            return SingleQuadParticle.Layer.TRANSLUCENT;
        }

        @Override
        public int getLightCoords(float tint) {
            // fireflies glow (full light); the rest takes the light of the place it flies through
            return kind == FIREFLY ? 0xF000F0 : super.getLightCoords(tint);
        }

        @Override
        public void tick() {
            this.xo = this.x;
            this.yo = this.y;
            this.zo = this.z;
            this.oRoll = this.roll;
            if (this.age++ >= this.lifetime) {
                this.remove();
                return;
            }
            if (kind == FIREFLY) {
                tickFirefly();
            } else if (kind == POLLEN) {
                tickPollen();
            } else {
                tickBit();
            }
            this.move(this.xd, this.yd, this.zd);
            if ((this.age & 7) == 0) {
                // far from the player, or inside a block: gone
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    double dx = this.x - mc.player.getX();
                    double dz = this.z - mc.player.getZ();
                    if (dx * dx + dz * dz > 52.0 * 52.0) {
                        this.remove();
                        return;
                    }
                }
                BlockPos bp = BlockPos.containing(this.x, this.y, this.z);
                BlockState st = this.level.getBlockState(bp);
                if (!st.getCollisionShape(this.level, bp).isEmpty()) {
                    this.remove();
                }
            }
        }

        private float fade() {
            return Math.max(0.0f, Math.min(1.0f, Math.min(this.age / 12.0f, (this.lifetime - this.age) / 24.0f)));
        }

        /** a bit of grass: carried by the wind (faster than pollen), lifted a little by a gust, sinking slowly, fluttering */
        private void tickBit() {
            if (burst) {
                // 1.1.0: the bits of a cut FLOAT: a puff of lift from the sword, then they drift on the wind and sink very slowly, turning over, for a few seconds
                double[] bw = KJGrassClient.manager.windAt(this.x, this.z);   // {dirX, dirZ, gust 0..1, strength}
                double brel = Math.max(0.0, Math.min(1.8, bw[3] / GrassConfig.WIND_BASE));
                double bsp = (0.012 + 0.060 * bw[2]) * brel;
                this.xd += (bw[0] * bsp - this.xd) * 0.05;
                this.zd += (bw[1] * bsp - this.zd) * 0.05;
                double bwob = 0.005 * Math.sin(this.age * 0.17 + this.phase * 1.7);
                this.xd += -bw[1] * bwob;
                this.zd += bw[0] * bwob;
                this.kickY *= 0.93f;
                if (kind == LEAF) {
                    // a cut blade flutters like a leaf: it tumbles, sways across the wind and sinks slowly
                    double sw = 0.004 * Math.sin(this.age * 0.21 + this.phase * 2.3);
                    this.xd += -bw[1] * sw;
                    this.zd += bw[0] * sw;
                    this.yd = this.kickY - 0.0040 + 0.0050 * Math.sin(this.age * 0.16 + this.phase * 2.0) + (bw[2] - 0.45) * 0.004 * brel;
                    this.roll += spin * (0.55f + 0.45f * (float) Math.sin(this.age * 0.23 + this.phase * 3.0));
                } else {
                    this.yd = this.kickY - 0.0020 + 0.0040 * Math.sin(this.age * 0.14 + this.phase * 2.0) + (bw[2] - 0.45) * 0.004 * brel;
                    if (kind == SHRED) {
                        this.roll += 0.10f * (float) Math.sin(this.age * 0.09 + this.phase) + 0.05f;
                    }
                }
                this.alpha = baseAlpha * Math.max(0.0f, Math.min(1.0f, Math.min(this.age / 3.0f + 0.3f, (this.lifetime - this.age) / 20.0f)));
                return;
            }
            double[] w = KJGrassClient.manager.windAt(this.x, this.z);   // {dirX, dirZ, gust 0..1, strength}
            double rel = Math.max(0.0, Math.min(1.8, w[3] / GrassConfig.WIND_BASE));
            double sp = (0.024 + 0.115 * w[2]) * rel;                    // blocks per tick: 0.5 .. 2.8 blocks/s at the default wind
            this.xd += (w[0] * sp - this.xd) * 0.12;
            this.zd += (w[1] * sp - this.zd) * 0.12;
            double wob = 0.006 * Math.sin(this.age * 0.21 + this.phase * 1.7);
            this.xd += -w[1] * wob;
            this.zd += w[0] * wob;
            // thrown up when it is torn off, then a gust lifts it a little and it sinks slowly
            this.yd = 0.022 * Math.exp(-this.age * 0.12) + (w[2] - 0.45) * 0.006 * rel - 0.0016 + 0.0035 * Math.sin(this.age * 0.17 + this.phase);
            if (kind == SHRED) {
                this.roll += 0.10f * (float) Math.sin(this.age * 0.09 + this.phase) + 0.04f;   // a shred turns over in the air; the pixel squares stay square
            }
            this.alpha = baseAlpha * fade();
        }

        private void tickPollen() {
            double[] w = KJGrassClient.manager.windAt(this.x, this.z);
            double rel = Math.max(0.0, Math.min(1.8, w[3] / GrassConfig.WIND_BASE));
            double sp = (0.010 + 0.055 * w[2]) * rel;                    // slower than the bits: 0.2 .. 1.3 blocks/s at the default wind
            this.xd += (w[0] * sp - this.xd) * 0.12;
            this.zd += (w[1] * sp - this.zd) * 0.12;
            double wob = 0.004 * Math.sin(this.age * 0.17 + this.phase * 1.7);   // a little across the wind
            this.xd += -w[1] * wob;
            this.zd += w[0] * wob;
            this.yd = 0.0055 * Math.sin(this.age * 0.11 + this.phase) + (this.homeY - this.y) * 0.002;
            this.alpha = baseAlpha * fade();
        }

        private void tickFirefly() {
            // fireflies are only for the night: at dawn (or in rain) they fade out within a second and a half
            if (!isNight(this.level) && this.lifetime - this.age > 30) {
                this.lifetime = this.age + 30;
            }
            // a slow random wander, a little of the wind, and it stays about where it was born in height
            this.fx = this.fx * 0.90 + (Math.sin(this.age * 0.071 + this.phase * 3.1) * 0.5 + (this.random.nextDouble() - 0.5)) * 0.0016;
            this.fz = this.fz * 0.90 + (Math.cos(this.age * 0.063 + this.phase * 2.3) * 0.5 + (this.random.nextDouble() - 0.5)) * 0.0016;
            double[] w = KJGrassClient.manager.windAt(this.x, this.z);
            double rel = Math.max(0.0, Math.min(1.5, w[3] / GrassConfig.WIND_BASE));
            this.xd = this.xd * 0.93 + this.fx * 3.0 + w[0] * 0.0025 * rel * w[2];
            this.zd = this.zd * 0.93 + this.fz * 3.0 + w[1] * 0.0025 * rel * w[2];
            this.yd = 0.0045 * Math.sin(this.age * 0.05 + this.phase) + (this.homeY - this.y) * 0.003;
            // it blinks: a bright flash that stays a moment, then a dim glow (never fully dark, so it is easy to find)
            double pulse = Math.max(0.0, Math.sin(this.age * 0.16 + this.phase * 2.0));
            double flash = Math.min(1.0, pulse * 1.6);
            this.alpha = (0.30f + 0.70f * (float) (flash * flash)) * fade();
        }
    }
}
