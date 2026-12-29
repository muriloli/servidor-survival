package com.khaojee05.kjgrass;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.LivingEntity;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * A wrapping ground map (256x256 cells of half a block = 128x128 blocks) that remembers where entities
 * have walked. R = the STAGE of the footprint (1 = just stepped on, falls at a constant rate to 0 in "Trail recover" seconds; round 24: the shader turns the number into a pose drawn in
 * advance - pressed flat, kept flat, lifted from the root - so nothing is simulated per blade), G/B = direction the blades were pushed. The vertex shader samples it with the blade position.
 */
public final class TrailField {
    public static final int N = 256;   // (1.1.0 round 15e: 128 before; 256 cells of half a block = a map of 128 x 128 blocks, so the cut can be read far out)
    public static final double CELL = 0.5;
    /** Only entities this close to the camera are stamped (the shader only reads the map inside ~28 blocks). */
    private static final double STAMP_RANGE = 26.0;
    /** how much a cell can go down in one tick (1 = it takes 3 to 4 ticks to go from standing to flat); round 24: 0.18, the press takes about 5 to 6 ticks and the shader eases it (the map is only read 20 times a second) */
    private static final float RISE = 0.18f;

    private final float[] amount = new float[N * N];
    private final float[] dirX = new float[N * N];
    private final float[] dirZ = new float[N * N];
    private final byte[] quick = new byte[N * N];   // 1 = the wake of a projectile: it recovers about 6 times faster than a footprint
    private boolean anyLive = true;
    // ---- the sword cuts the grass: the height (blocks) the blades of a cell are cut off at (CUT_NONE = never cut, above every blade); the map's alpha holds it / CUT_NONE
    private static final float CUT_NONE = 2.0f;
    private static final float CUT_LOW = 0.18f;        // the lowest a swing cuts to (a little different from cell to cell)
    private static final float CUT_REGROW_S = 100.0f;  // the cut grows back by a share each tick (x e in this many seconds): a short tuft is back in about a minute, a tall one in three, the whole cut in four
    private static final double CUT_REACH = 2.9;       // blocks from the player the swing reaches
    private static final double CUT_FEET = 0.70;       // the slice is at least this wide (half width, blocks) close to the player: the swing cuts right up to the feet
    private static final double CUT_SPAN = Math.toRadians(48.0);   // one swing cuts a fan: this angle to each side of where the player looks (and the wedge below on top)
    private static final double CUT_WEDGE = Math.toRadians(20.0);  // the soft border of the fan
    private final float[] cut = new float[N * N];
    {
        java.util.Arrays.fill(cut, CUT_NONE);
    }
    private java.util.HashMap<Integer, Float> airVy = new java.util.HashMap<>();
    // ---- a swing = ONE cut (round 15e). Holding the attack button swings again and again; the cut follows the game's own rhythm: a new swing is told by the swing animation starting over,
    // and a cut is made only if the attack cooldown of the weapon (the attack speed, Better Combat's included) has run for 90 % since the last one
    private final java.util.HashMap<Integer, Float> swingPrev = new java.util.HashMap<>();   // player -> swing animation of the last tick
    private final java.util.HashMap<Integer, Integer> swingLast = new java.util.HashMap<>(); // player -> tick of the last accepted swing
    private final java.util.HashMap<Integer, Integer> swingDue = new java.util.HashMap<>();  // player -> tick at which the cut of the accepted swing is made (3 ticks in: the sword is in front)
    // ---- the cut stays where it was made, however far away (round 15e): the map is a window of 128 x 128 blocks that follows the player; a cell that leaves the window goes into this store
    // (cell -> {height, tick}) and comes back, grown a little, when the window reaches it again. Before, the map was 64 blocks wide, the shader read only 28 of them, and the cut was gone at once beyond
    private final java.util.HashMap<Long, double[]> store = new java.util.HashMap<>();
    private int originX;
    private int originZ;
    private boolean originSet = false;
    private long tickNo = 0L;

    private GpuTexture texture;
    private GpuTextureView view;
    /** RGBA bytes of the map, ready to upload */
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(N * N * 4).order(ByteOrder.nativeOrder());
    /** the pixels changed since the last upload */
    private boolean needsUpload = true;
    private boolean cpuReady = false;

    /** the CPU side: called every client tick (no GPU work here) */
    public void init() {
        if (cpuReady) {
            return;
        }
        cpuReady = true;
        for (int i = 0; i < N * N; i++) {
            pixels.put(i * 4, (byte) 0x00).put(i * 4 + 1, (byte) 0x80).put(i * 4 + 2, (byte) 0x80).put(i * 4 + 3, (byte) 0xFF);
        }
        needsUpload = true;
    }

    /** the GPU side: creates the texture on first use and uploads the map when it changed. Call it outside a render pass. */
    public GpuTextureView prepare() {
        if (texture == null) {
            texture = RenderSystem.getDevice().createTexture("KJ Foliage trail", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                    GpuFormat.RGBA8_UNORM, N, N, 1, 1);
            view = RenderSystem.getDevice().createTextureView(texture);
            needsUpload = true;
        }
        if (needsUpload) {
            needsUpload = false;
            pixels.position(0);
            pixels.limit(N * N * 4);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, pixels, 0, 0, 0, 0, N, N);
            pixels.clear();
        }
        return view;
    }

    /** a copy of the map (RGBA bytes, N x N) for the CPU animator of the shader-pack mode; null while the map is not ready */
    public byte[] copyPixels() {
        if (!cpuReady) {
            return null;
        }
        byte[] out = new byte[N * N * 4];
        ByteBuffer d = pixels.duplicate();
        d.clear();
        d.get(out);
        return out;
    }

    public void clear() {
        java.util.Arrays.fill(amount, 0f);
        java.util.Arrays.fill(cut, CUT_NONE);
        java.util.Arrays.fill(dirX, 0f);
        java.util.Arrays.fill(dirZ, 0f);
        java.util.Arrays.fill(quick, (byte) 0);
        store.clear();
        swingPrev.clear();
        swingLast.clear();
        swingDue.clear();
        originSet = false;
        anyLive = true;   // upload the cleared map once
    }

    public void tick(Minecraft mc, GrassConfig cfg) {
        if (!cpuReady || mc.level == null || mc.player == null) {
            return;
        }
        tickNo++;
        scrollTo((int) Math.floor(mc.player.getX() / CELL), (int) Math.floor(mc.player.getZ() / CELL));
        if ((tickNo & 1023L) == 0L) {
            pruneStore();
        }
        if (cfg.trample) {
            double cx = mc.player.getX();
            double cz = mc.player.getZ();
            java.util.HashMap<Integer, Float> nextAir = new java.util.HashMap<>();
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof Projectile pr) {
                    projectileWake(mc, pr, cx, cz);   // an arrow, a trident, a fireball ... flying low over the grass: the air it pushes aside parts the blades
                    continue;
                }
                boolean living = e instanceof LivingEntity;
                if ((!living && !(e instanceof ItemEntity)) || e.isSpectator()) {
                    continue;
                }
                // 1.2.0: wading through a reed bed (one or two blocks of water over a bank): the reeds part like the grass. (Swimming and floating in deeper water leaves nothing.)
                final boolean wading = e.isInWater() && e.onGround() && wadingInReeds(mc.level, e);
                if (e.isInWater() && !wading) {
                    continue;
                }
                final boolean seated = seated(mc, e);
                if (!seated && notAStepper(e)) {
                    continue;   // a rider, an armour stand, the invisible seat of a sitting mod: nothing here treads on the grass
                }
                double dx = e.getX() - cx;
                double dz = e.getZ() - cz;
                if (dx * dx + dz * dz > (STAMP_RANGE + 4.0) * (STAMP_RANGE + 4.0)) {
                    continue;
                }
                if (!seated && !e.onGround()) {
                    nextAir.put(e.getId(), (float) (e.getY() - e.yo));   // remember how fast it was falling
                    continue;
                }
                if (!wading && !onGrassGround(mc.level, e)) {
                    continue;   // not standing on a grass block / dirt, or standing under a cave roof / a house: no trail (the map has no height)
                }
                if (e instanceof Player pl) {
                    if (seated) {
                        stampBody(pl);   // (round 24b) a body sitting on the ground presses the grass under it and in front of it (the legs), not only a footprint
                        continue;
                    }
                    swordCut(mc, cfg, pl);   // (every player in range, so the others on a server cut the grass for whoever has the mod)
                }
                double mx = e.getX() - e.xo;
                double mz = e.getZ() - e.zo;
                double speed = Math.sqrt(mx * mx + mz * mz);          // blocks per tick (walk 0.2, sprint 0.28, gallop 0.5)
                double mass = Math.max(0.04, e.getBbWidth() * e.getBbHeight());
                double force = Math.sqrt(mass) * (0.5 + 5.0 * speed);
                if (e.isCrouching()) {
                    force *= 0.6;
                }
                // landing: the harder it came down, the bigger the burst
                Float vy = airVy.get(e.getId());
                double impact = vy == null ? 0.0 : Math.max(0.0, -vy - 0.30) * 2.2 * Math.sqrt(mass);
                force += impact;
                if (vy != null) {
                    KJGrassClient.impact.landing(e.getX(), e.getZ(), -vy, mass);   // a hard landing also sends a shock wave out through the grass (ImpactField)
                }
                if (mass > 3.0 && speed > 0.06 && (e.tickCount % 12) == 0) {
                    KJGrassClient.impact.stomp(e.getX(), e.getZ(), mass);          // the step of a very heavy mob (iron golem, ravager)
                }
                double radius = e.getBbWidth() * 0.5 + 0.30 + 0.35 * force + impact * 0.9;
                radius = Math.min(radius, 7.0);
                float peak = (float) Math.min(1.0, 0.45 + 0.30 * force);
                double dirX = speed > 0.01 ? mx / speed : 0.0;
                double dirZ = speed > 0.01 ? mz / speed : 0.0;
                stamp(e.getX(), e.getZ(), radius, peak, dirX, dirZ);
            }
            airVy = nextAir;
        }

        if (!anyLive) {
            return;   // nothing flattened anywhere and the texture is already clear: no work, no upload
        }
        float dec = 1.0f / (cfg.recoverSeconds * 20.0f);
        final float grow = (float) Math.exp(1.0 / (CUT_REGROW_S * 20.0));   // (1.1.0: the cut grows back by a share, not by a length: before, a low tuft was whole again within 12 seconds, as the length it has to grow is small)
        boolean any = false;
        for (int z = 0; z < N; z++) {
            for (int x = 0; x < N; x++) {
                int i = z * N + x;
                float a = amount[i];
                if (a > 0f) {
                    // (round 24) a constant rate again: the SHADER draws the stages from this number (flat while it is high, then lifted from the root, eased at both ends: see the trail read in kj_grass.vsh).
                    // The round 22 curve (quicker while it is high) made the grass get up much sooner than the stage of the footprint says
                    a = Math.max(0f, a - (quick[i] != 0 ? dec * 6.0f : dec));
                    amount[i] = a;
                    any = any || a > 0f;
                    if (a <= 0f) {
                        quick[i] = 0;
                    }
                }
                float c = cut[i];
                if (c < CUT_NONE) {
                    c = Math.min(CUT_NONE, c * grow);
                    cut[i] = c;
                    any = any || c < CUT_NONE;
                }
                int al = (int) (c / CUT_NONE * 255f + 0.5f);
                int r = (int) (Math.min(a, 1f) * 255f);
                int g = (int) ((dirX[i] * 0.5f + 0.5f) * 255f);
                int b = (int) ((dirZ[i] * 0.5f + 0.5f) * 255f);
                int o = i * 4;
                pixels.put(o, (byte) r).put(o + 1, (byte) g).put(o + 2, (byte) b).put(o + 3, (byte) al);
            }
        }
        needsUpload = true;
        anyLive = any;
    }

    /** for /kjgrass trailinfo: the walkers near the player and whether each one leaves a trail (and if not, why) */
    public java.util.List<String> describe(Minecraft mc) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (mc.level == null || mc.player == null) {
            out.add("KJ Grass trail: no world");
            return out;
        }
        final double cx = mc.player.getX();
        final double cz = mc.player.getZ();
        int walkers = 0;
        int stamping = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity) && !(e instanceof ItemEntity)) {
                continue;
            }
            final double dx = e.getX() - cx;
            final double dz = e.getZ() - cz;
            final double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > STAMP_RANGE + 4.0) {
                continue;
            }
            String why;
            if (e.isSpectator()) {
                why = "spectator, no trail";
            } else if (e.isInWater()) {
                why = "in water, no trail";
            } else if (!e.onGround()) {
                why = "in the air, no trail";
            } else if (!onGrassGround(mc.level, e)) {
                why = "no grass under it, no trail";
            } else {
                why = "LEAVES A TRAIL";
                stamping++;
            }
            walkers++;
            if (walkers <= 12) {
                out.add(String.format(java.util.Locale.ROOT, "  %s \"%s\" %.0f blocks away, %+.0f high%s%s: %s", e.getClass().getSimpleName(),
                        e.getName().getString(), dist, e.getY() - mc.player.getY(), e.isInvisible() ? ", INVISIBLE" : "", e == mc.player ? ", that is you" : "", why));
            }
        }
        out.add(0, "KJ Grass trail " + (KJGrassClient.config.trample ? "on" : "OFF") + ": " + walkers + " living things / items within " + (int) (STAMP_RANGE + 4.0)
                + " blocks, " + stamping + " leave a trail now" + (walkers > 12 ? " (12 shown)" : ""));
        return out;
    }

    /**
     * A sword swung on the ground cuts the grass in front of the player: ONE fan (CUT_SPAN to each side of where the player looks, out to CUT_REACH blocks, soft at the border) for each swing,
     * made 3 ticks after the swing began, and not more often than the attack cooldown of the weapon allows (90 % of it), so holding the attack button cuts once per swing, as the weapon
     * strikes, and not every tick (round 15e; before, it cut a slice every tick for as long as the arm swung). The blades are cut off at about 0.2 block (the shader cuts the sheets and shows
     * the lower part of the texture), a few bits of grass fly out, and the cut grows back in CUT_REGROW_S seconds. Client side only: it needs nothing from the server, and every player in
     * range does it, so whoever has the mod sees the others cut too (the others only see a player swing).
     */
    private void swordCut(Minecraft mc, GrassConfig cfg, Player p) {
        final int id = p.getId();
        final int now = p.tickCount;
        final Integer due = swingDue.remove(id);
        if (due != null) {
            if (now < due) {
                swingDue.put(id, due);
            } else if (now - due <= 4) {
                cutSlice(mc, cfg, p);
            }
        }
        if (!(p.swinging && p.swingingArm == InteractionHand.MAIN_HAND && p.getMainHandItem().typeHolder().is(ItemTags.SWORDS))) {
            swingPrev.remove(id);
            return;
        }
        final float anim = p.getAttackAnim(1.0f);
        final Float prev = swingPrev.put(id, anim);
        if (prev != null && anim >= prev) {
            return;   // the same swing, still going on
        }
        final Integer last = swingLast.get(id);
        final int gap = Math.max(10, Math.round(0.9f * p.getCurrentItemAttackStrengthDelay()));
        if (last != null && now >= last && now - last < gap) {
            return;   // too soon after the last one: the weapon has not recovered (holding the button down)
        }
        if (swingLast.size() > 256) {
            swingLast.clear();
            swingDue.clear();
            swingPrev.clear();
        }
        swingLast.put(id, now);
        swingDue.put(id, now + 3);
    }

    /** the fan of one swing: every cell of the map in front of the player within the fan is cut (the border half cut), and a burst of cut grass flies out */
    private void cutSlice(Minecraft mc, GrassConfig cfg, Player p) {
        final double side = p.getMainArm() == HumanoidArm.LEFT ? -1.0 : 1.0;
        final double yaw = Math.toRadians(p.getYRot());
        final double fx = -Math.sin(yaw);
        final double fz = Math.cos(yaw);
        final double rx = -Math.cos(yaw);
        final double rz = -Math.sin(yaw);
        final double px = p.getX();
        final double pz = p.getZ();
        int tx0 = (int) Math.floor((px - CUT_REACH) / CELL);
        int tx1 = (int) Math.floor((px + CUT_REACH) / CELL);
        int tz0 = (int) Math.floor((pz - CUT_REACH) / CELL);
        int tz1 = (int) Math.floor((pz + CUT_REACH) / CELL);
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                double wx = (tx + 0.5) * CELL - px;
                double wz = (tz + 0.5) * CELL - pz;
                double d = Math.sqrt(wx * wx + wz * wz);
                if (d > CUT_REACH) {
                    continue;
                }
                double da = Math.max(0.0, Math.abs(Math.atan2(wx * rx + wz * rz, wx * fx + wz * fz)) - CUT_SPAN);   // (angle outside the fan; 0 inside)
                final double wedge = Math.max(CUT_WEDGE, Math.atan2(CUT_FEET, d));   // (close to the player the slice is a fixed width, not a thin angle: the swing reaches the feet)
                if (da > wedge) {
                    continue;
                }
                float edge = (float) Math.min(1.0, Math.min((CUT_REACH - d) / 0.6, Math.min((d + 0.25) / 0.5, (wedge - da) / (wedge * 0.35))));
                int hh = tx * 73856093 ^ tz * 19349663;
                float base = CUT_LOW + 0.10f * ((hh >>> 8) & 255) / 255.0f;
                float h = base + (1.2f - base) * (1.0f - edge);   // the border of the slice is only half cut (1.2 blocks)
                int i = Math.floorMod(tz, N) * N + Math.floorMod(tx, N);
                if (h < cut[i]) {
                    cut[i] = h;
                    anyLive = true;
                }
            }
        }
        // cut blades of grass fly up out of the slice (a few per tick), a little away from the player and the way the sword goes; then they drift on the wind (AmbientField.burstBit)
        java.util.Random rnd = new java.util.Random(p.tickCount * 31L + p.getId());
        for (int k = 0; k < 14; k++) {
            double a = (rnd.nextDouble() * 2.0 - 1.0) * (CUT_SPAN + 0.5 * CUT_WEDGE);
            double r = 0.5 + 2.2 * rnd.nextDouble();
            double dx = fx * Math.cos(a) + rx * Math.sin(a);
            double dz = fz * Math.cos(a) + rz * Math.sin(a);
            double tx = -dz * -side;   // the way the sword goes across (right to left for a right hander)
            double tz = dx * -side;
            double v = 0.05 + 0.05 * rnd.nextDouble();
            KJGrassClient.ambient.burstBit(mc, cfg, px + dx * r, p.getY() + 0.25 + 0.6 * rnd.nextDouble(), pz + dz * r, dx * v + tx * 0.05, dz * v + tz * 0.05);
        }
    }

    // ---------------------------------------------------------------- the window follows the player; what leaves it is kept
    private static long cellKey(int wx, int wz) {
        return ((long) wx << 32) | (wz & 0xFFFFFFFFL);
    }

    private void evictCell(int wx, int wz) {
        final int i = Math.floorMod(wz, N) * N + Math.floorMod(wx, N);
        if (cut[i] < CUT_NONE) {
            store.put(cellKey(wx, wz), new double[]{cut[i], (double) tickNo});
        }
        if (cut[i] < CUT_NONE || amount[i] > 0f) {
            anyLive = true;   // the cleared cell has to reach the texture
        }
        cut[i] = CUT_NONE;
        amount[i] = 0f;
        dirX[i] = 0f;
        dirZ[i] = 0f;
        quick[i] = 0;
    }

    private void restoreCell(int wx, int wz) {
        final double[] e = store.remove(cellKey(wx, wz));
        if (e == null) {
            return;
        }
        final double h = e[0] * Math.exp((tickNo - (long) e[1]) / (CUT_REGROW_S * 20.0));   // grown while it was away, the same law as in the map
        if (h < CUT_NONE) {
            cut[Math.floorMod(wz, N) * N + Math.floorMod(wx, N)] = (float) h;
            anyLive = true;
        }
    }

    /** the window is [origin - N/2, origin + N/2) cells in x and z; moving it by a cell hands one column / row over: the cells that leave go to the store, the ones that arrive come from it */
    private void scrollTo(int nox, int noz) {
        if (!originSet) {
            originX = nox;
            originZ = noz;
            originSet = true;
            return;
        }
        if (nox == originX && noz == originZ) {
            return;
        }
        final int half = N / 2;
        if (Math.abs(nox - originX) >= N || Math.abs(noz - originZ) >= N) {
            // a jump (teleport, respawn in another place): everything leaves, the new window is filled from the store
            for (int wz = originZ - half; wz < originZ + half; wz++) {
                for (int wx = originX - half; wx < originX + half; wx++) {
                    evictCell(wx, wz);
                }
            }
            originX = nox;
            originZ = noz;
            if (!store.isEmpty()) {
                java.util.ArrayList<Long> keys = new java.util.ArrayList<>(store.keySet());
                for (Long k : keys) {
                    final int wx = (int) (k >> 32);
                    final int wz = (int) (long) k;
                    if (wx >= originX - half && wx < originX + half && wz >= originZ - half && wz < originZ + half) {
                        restoreCell(wx, wz);
                    }
                }
            }
            return;
        }
        while (originX != nox) {
            final int step = nox > originX ? 1 : -1;
            final int leave = step > 0 ? originX - half : originX + half - 1;
            final int arrive = step > 0 ? originX + half : originX - half - 1;
            for (int wz = originZ - half; wz < originZ + half; wz++) {
                evictCell(leave, wz);
                if (!store.isEmpty()) {
                    restoreCell(arrive, wz);
                }
            }
            originX += step;
        }
        while (originZ != noz) {
            final int step = noz > originZ ? 1 : -1;
            final int leave = step > 0 ? originZ - half : originZ + half - 1;
            final int arrive = step > 0 ? originZ + half : originZ - half - 1;
            for (int wx = originX - half; wx < originX + half; wx++) {
                evictCell(wx, leave);
                if (!store.isEmpty()) {
                    restoreCell(wx, arrive);
                }
            }
            originZ += step;
        }
    }

    /** every minute: forget the cells that have grown back whole while they were away (and, in the worst case, everything if the store ever got huge) */
    private void pruneStore() {
        if (store.size() > 100000) {
            store.clear();
            return;
        }
        final double k = 1.0 / (CUT_REGROW_S * 20.0);
        store.values().removeIf(e -> e[0] * Math.exp((tickNo - (long) e[1]) * k) >= CUT_NONE);
    }

    /**
     * The wind of a projectile that flies low over the grass (an arrow, a trident, a snowball, a fireball, a firework ...): the cells along the path it covered this tick are pushed away
     * from the path (and a little the way it flies), the more the lower it flies and the faster it is; this lane recovers in about a second (the "quick" cells), a footprint in recoverSeconds.
     * A projectile that sticks in the ground or flies slowly does nothing. Client side only.
     */
    private void projectileWake(Minecraft mc, Projectile p, double cx, double cz) {
        if (p.isSpectator() || p.isInWater() || p.isRemoved()) {
            return;
        }
        final double dx = p.getX() - cx;
        final double dz = p.getZ() - cz;
        if (dx * dx + dz * dz > STAMP_RANGE * STAMP_RANGE) {
            return;
        }
        final double mx = p.getX() - p.xo;
        final double my = p.getY() - p.yo;
        final double mz = p.getZ() - p.zo;
        final double flat = Math.sqrt(mx * mx + mz * mz);        // blocks per tick over the ground (an arrow from a full bow: about 3)
        final double speed = Math.sqrt(flat * flat + my * my);
        if (speed < 0.35) {
            return;   // stuck in the ground, or too slow to move the air
        }
        final int bx = Mth.floor(p.getX());
        final int bz = Mth.floor(p.getZ());
        final int top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);   // the first free block over the highest solid one: the grass stands here
        final double h = p.getY() - top;                                                // height over the ground
        if (h < -0.6 || h > 3.0) {
            return;
        }
        if (!GrassMeshBuilder.isGrassGround(mc.level.getBlockState(new BlockPos(bx, top - 1, bz)))) {
            return;   // (the trail map has no height: only over ground the grass grows on, and not under a roof or a tree top)
        }
        double low = h <= 0.0 ? 1.0 : Math.max(0.0, 1.0 - h / 3.0);
        low *= low;                                               // 1 on the ground .. 0 three blocks up
        final float peak = (float) Math.min(0.85, (0.20 + 0.18 * speed) * 1.6 * low);
        if (peak < 0.08f) {
            return;
        }
        final double radius = 0.70 + 0.12 * speed;
        if (flat < 0.02) {
            stamp(p.getX(), p.getZ(), radius, peak, 0.0, 0.0, true);   // falling straight down
            return;
        }
        final int n = Math.min(8, Math.max(1, (int) Math.ceil(flat / 0.45)));   // a sample about every half block along the way it came this tick
        for (int k = 1; k <= n; k++) {
            final double u = (double) k / n;
            stamp(p.xo + mx * u, p.zo + mz * u, radius, peak, mx / flat, mz / flat, true);
        }
    }

    /**
     * Round 24b: a player who SITS on the ground: through a sitting mod that plays an animation (SittingPlus: the player entity itself stays where it is, only the model sits; see
     * {@link SittingBridge#playing()}, the local player only), through the sitting pose of the game, or as the passenger of a seat entity (a small entity that is no mount: an armour stand,
     * or a non-living entity under 0.8 x 0.8 blocks; a horse, a boat, a minecart is a mount and the rider is no sitter). Before, a sitting body got nothing but the footprint of a standing
     * player (a rider got none at all), so the grass stood up through the body.
     */
    private static boolean seated(Minecraft mc, Entity e) {
        if (!(e instanceof Player pl)) {
            return false;
        }
        if (pl == mc.player && SittingBridge.playing()) {
            return true;
        }
        if (pl.getPose() == Pose.SITTING) {
            return true;
        }
        final Entity v = pl.getVehicle();
        return v != null && (v instanceof ArmorStand
                || (!(v instanceof LivingEntity) && v.getBbWidth() < 0.8f && v.getBbHeight() < 0.8f));
    }

    /**
     * What a sitting body presses: a round patch under the hips (radius 1.0) and one in front of it where the legs lie (0.5 block ahead, radius 0.75), both pressed all the way (0.97: the
     * stage of a fresh footprint, so the grass lies FLAT inside about 0.4 block and is pushed over out to the rim) and kept pressed for as long as the player sits; it gets up when the player does.
     */
    private void stampBody(Player p) {
        final double yaw = Math.toRadians(p.yBodyRot);
        final double fx = -Math.sin(yaw);
        final double fz = Math.cos(yaw);
        stamp(p.getX(), p.getZ(), 1.0, 0.97f, 0.0, 0.0);
        stamp(p.getX() + fx * 0.5, p.getZ() + fz * 0.5, 0.75, 0.97f, fx, fz);
    }

    /**
     * Round 24: things that stand on the ground but do not tread on it: a rider (the mount treads for it; a player who sits through a sitting mod is a passenger of its seat entity), an armour stand
     * (a prop), and an invisible entity that carries a rider (the seat of a sitting mod). Before, those flattened the grass like a mob that walks.
     */
    private static boolean notAStepper(Entity e) {
        return e.isPassenger() || e instanceof ArmorStand || (e.isInvisible() && !e.getPassengers().isEmpty());
    }

    /** the entity stands on (or right next to) a block the grass grows on, or on the soil under it */
    /** standing on the bed of 1 or 2 blocks of still water in the open (what the reeds grow in, see GrassMeshBuilder.reedBed) */
    private static boolean wadingInReeds(Level level, Entity e) {
        final int x = Mth.floor(e.getX());
        final int z = Mth.floor(e.getZ());
        final int bedY = Mth.floor(e.getY() - 0.05);
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, bedY, z);
        if (!GrassMeshBuilder.isShoreGround(level.getBlockState(p))) {
            return false;
        }
        final int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);   // the first free block over the water
        final int depth = top - 1 - bedY;   // blocks of water over the bed (the surface block is top - 1)
        if (depth < 1 || depth > 2) {
            return false;
        }
        p.set(x, top - 1, z);
        return level.getFluidState(p).isSource() && level.getFluidState(p).is(FluidTags.WATER);
    }

    private static boolean onGrassGround(Level level, Entity e) {
        // (1.1.0: strict. Only the block right under the feet counts, and only when it is a grass block or dirt, as a mob has to STEP on it. And it has to be on the surface:
        // the trail map has no height, so a mob standing on dirt in a cave would have flattened the grass of the hill above it)
        final int x = Mth.floor(e.getX());
        final int z = Mth.floor(e.getZ());
        final int y = Mth.floor(e.getY() - 0.05);
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        p.set(x, y, z);
        if (!GrassMeshBuilder.isGrassGround(level.getBlockState(p))) {
            return false;
        }
        final int head = Mth.ceil(e.getY() + e.getBbHeight() - 0.01);   // first block above the head
        final int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);   // first free block over the highest solid one of the column
        if (top <= head) {
            return true;   // nothing above it: open sky
        }
        // something solid is higher up in this column: leaves and logs of a tree are fine (grass grows under trees), a roof of stone / dirt / planks is not (a cave, a tunnel, a house)
        final int stop = Math.min(top - 1, head + 48);
        for (int yy = head; yy <= stop; yy++) {
            p.set(x, yy, z);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) {
                continue;
            }
            if (!s.getCollisionShape(level, p).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** peak = how flat the middle gets (0..1); the push direction is radial, bent towards where the entity is heading. */
    private void stamp(double x, double z, double radius, float peak, double moveX, double moveZ) {
        stamp(x, z, radius, peak, moveX, moveZ, false);
    }

    private void stamp(double x, double z, double radius, float peak, double moveX, double moveZ, boolean fast) {
        anyLive = true;
        int tx0 = (int) Math.floor((x - radius) / CELL);
        int tx1 = (int) Math.floor((x + radius) / CELL);
        int tz0 = (int) Math.floor((z - radius) / CELL);
        int tz1 = (int) Math.floor((z + radius) / CELL);
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                double wx = (tx + 0.5) * CELL - x;
                double wz = (tz + 0.5) * CELL - z;
                double d = Math.sqrt(wx * wx + wz * wz);
                if (d > radius) {
                    continue;
                }
                double inner = radius * 0.35;
                float s = (d <= inner ? 1.0f : (float) (1.0 - (d - inner) / (radius - inner))) * peak;
                int i = Math.floorMod(tz, N) * N + Math.floorMod(tx, N);
                if (s >= amount[i]) {
                    amount[i] = Math.min(s, amount[i] + RISE);   // (it goes down over about 4 ticks, not in one: the field is only read 20 times a second, a jump showed as a snap)
                    quick[i] = (byte) (fast ? 1 : 0);
                    double rx = d > 1.0e-3 ? wx / d : 1.0;
                    double rz = d > 1.0e-3 ? wz / d : 0.0;
                    double px = rx * 0.7 + moveX * 0.3;
                    double pz = rz * 0.7 + moveZ * 0.3;
                    double pl = Math.sqrt(px * px + pz * pz);
                    dirX[i] = pl > 1.0e-4 ? (float) (px / pl) : 1f;
                    dirZ[i] = pl > 1.0e-4 ? (float) (pz / pl) : 0f;
                }
            }
        }
    }
}
