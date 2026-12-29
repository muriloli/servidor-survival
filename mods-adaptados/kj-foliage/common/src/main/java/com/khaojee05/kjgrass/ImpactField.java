package com.khaojee05.kjgrass;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Shock waves in the grass: a hard landing, an explosion. Only a few events are kept (MAX), each one is (where, when, kind, strength); the vertex shader works the rest out for
 * every blade by itself, from a closed formula (see ImpactCode): a ring runs out from the point at the speed of its kind, and a blade that the ring reaches is pushed away from the
 * point like a damped spring (a quick whip, a small rebound, then it rises again). So nothing is stored per blade or per cell, nothing is uploaded except 6 small vectors a frame,
 * and with no event alive the shader leaves out all of it.
 * <p>
 * The kinds are the physics "drawn in advance" (the table sits in ImpactCode.GLSL, kjImpactShape): how far the wave reaches, how fast it runs and how long the grass stays pressed.
 */
public final class ImpactField {
    public static final int MAX = 6;
    /** how long an event lives (s); the shader fades it out a little before (round 24c: 8, the wide blasts need up to about 7 seconds: ImpactCode endA) */
    private static final float LIFE = 8.0f;

    public static final int LAND_SOFT = 0;     // a fall of a few blocks
    public static final int LAND_HARD = 1;     // a long fall
    public static final int LAND_SLAM = 2;     // a very long fall (mace smash, elytra crash), a big mob that lands
    public static final int BLAST_SMALL = 3;   // wind charge, small fireball
    public static final int BLAST_MEDIUM = 4;  // creeper, TNT
    public static final int BLAST_LARGE = 5;   // charged creeper, end crystal, bed, wither skull
    public static final int BLAST_HUGE = 6;    // a very strong explosion
    public static final int STOMP = 7;         // the step of a very heavy mob

    /** what the shaders read: per event (x, z relative to the camera, age in seconds (< 0 = none), kind + strength) */
    static final float[] U = new float[MAX * 4];

    private final double[] ex = new double[MAX];
    private final double[] ez = new double[MAX];
    private final float[] born = new float[MAX];
    private final float[] amp = new float[MAX];
    private final int[] kind = new int[MAX];
    private final boolean[] live = new boolean[MAX];
    private float clock = 0.0f;
    private long lastNs = 0L;

    static {
        for (int i = 0; i < MAX; i++) {
            U[i * 4 + 2] = -1.0f;
        }
    }

    public void clear() {
        for (int i = 0; i < MAX; i++) {
            live[i] = false;
        }
        update(null, null);
    }

    /** a new event; when all slots are taken the oldest one is replaced. amp 0..1 (above about 0.97 it is clamped). */
    public void add(int k, double x, double z, float strength) {
        if (strength < 0.04f) {
            return;
        }
        int slot = -1;
        float oldest = -1.0f;
        for (int i = 0; i < MAX; i++) {
            if (!live[i]) {
                slot = i;
                break;
            }
            float age = clock - born[i];
            if (age > oldest) {
                oldest = age;
                slot = i;
            }
        }
        live[slot] = true;
        ex[slot] = x;
        ez[slot] = z;
        born[slot] = clock;
        kind[slot] = Mth.clamp(k, 0, 7);
        amp[slot] = Math.min(strength, 0.97f);
    }

    /** once a frame before anything is drawn: ages the events and fills U (positions relative to the camera). Does not age while the game is paused. */
    public void update(Minecraft mc, Vec3 cam) {
        final long now = System.nanoTime();
        if (mc != null && lastNs != 0L && !mc.isPaused()) {
            clock += Math.min(0.1f, (now - lastNs) * 1.0e-9f);
        }
        lastNs = now;
        final boolean off = cam != null && !(KJGrassClient.config != null && KJGrassClient.config.trample);   // the Trample setting is off: no waves either
        for (int i = 0; i < MAX; i++) {
            if (live[i] && (off || clock - born[i] > LIFE)) {
                live[i] = false;
            }
            if (live[i] && cam != null) {
                U[i * 4] = (float) (ex[i] - cam.x);
                U[i * 4 + 1] = (float) (ez[i] - cam.z);
                U[i * 4 + 2] = clock - born[i];
                U[i * 4 + 3] = kind[i] + amp[i];
            } else {
                U[i * 4] = 0.0f;
                U[i * 4 + 1] = 0.0f;
                U[i * 4 + 2] = -1.0f;
                U[i * 4 + 3] = 0.0f;
            }
        }
    }

    /**
     * A copy of U for the worker threads of the shader pack mode (the CPU bends the grass there, PackWind), every age plus dt (the time until the frame that is being made is shown).
     * null while no event is alive, so the workers skip all of it.
     */
    static float[] snapshot(float dt) {
        return aged(U, dt);
    }

    /** a copy of u with every living age plus dt; null when nothing is alive (or u is null) */
    static float[] aged(float[] u, float dt) {
        if (u == null) {
            return null;
        }
        float[] c = null;
        for (int i = 0; i < MAX; i++) {
            if (u[i * 4 + 2] >= 0.0f) {
                if (c == null) {
                    c = new float[MAX * 4];
                    for (int j = 0; j < MAX; j++) {
                        c[j * 4 + 2] = -1.0f;
                    }
                }
                c[i * 4] = u[i * 4];
                c[i * 4 + 1] = u[i * 4 + 1];
                c[i * 4 + 2] = u[i * 4 + 2] + dt;
                c[i * 4 + 3] = u[i * 4 + 3];
            }
        }
        return c;
    }

    // ---------------------------------------------------------------- what makes an event

    /** an entity landed (TrailField): speed = how fast it was falling (blocks per tick, positive), mass = width x height of its box. */
    public void landing(double x, double z, double speed, double mass) {
        final double s = Math.sqrt(Math.max(0.04, mass)) * (speed - 0.35);   // a player: 0.3 after 3 blocks, 0.5 after 5, 0.8 after 10, 1.2 after 20, 3.7 at the end speed
        if (speed < 0.65 || s < 0.20) {
            return;   // (a fall of 3 blocks or less does nothing; round 22: was 2, "too many ripples")
        }
        final int k = s < 0.5 ? LAND_SOFT : (s < 1.1 ? LAND_HARD : LAND_SLAM);   // soft: 4..5 blocks, hard: up to about 16, slam: more (or a heavier mob)
        add(k, x, z, (float) Mth.clamp(0.14 + 0.27 * s, 0.14, 0.70));   // (round 22: about 35 % weaker than the first trial, "too strong")
    }

    /** the step of a very heavy mob */
    public void stomp(double x, double z, double mass) {
        add(STOMP, x, z, (float) Mth.clamp(0.12 * Math.sqrt(mass), 0.18, 0.55));
    }

    /** an explosion packet arrived (ExplosionMixin): power = its radius in blocks (creeper 3, TNT 4, charged creeper 6, end crystal 6, wind charge 1.2) */
    public void explosion(Level level, double x, double y, double z, float power) {
        if (level == null) {
            return;
        }
        final int bx = Mth.floor(x);
        final int bz = Mth.floor(z);
        final int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);   // the first free block over the highest solid one
        if (y < ground - 6.0) {
            return;   // under the ground: the grass up there hardly feels it
        }
        final double h = Math.max(0.0, y - ground);
        final double reach = 3.0 + power;
        final double lift = 1.0 / (1.0 + (h / reach) * (h / reach));   // a blast high in the air pushes the grass much less
        final int k = power <= 1.6f ? BLAST_SMALL : (power <= 4.5f ? BLAST_MEDIUM : (power <= 8.0f ? BLAST_LARGE : BLAST_HUGE));
        add(k, x, z, (float) (Mth.clamp(0.25 + 0.06 * power, 0.22, 0.75) * lift));   // (round 22: about 30 % weaker)
    }

    /** used by the status command */
    public int liveCount() {
        int n = 0;
        for (int i = 0; i < MAX; i++) {
            if (live[i]) {
                n++;
            }
        }
        return n;
    }
}
