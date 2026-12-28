package com.khaojee05.kjgrass;

/** The GLSL of the shock waves (ImpactField), the same text in kj_grass.vsh (between the IMPACT markers) and in the two animators (grass, plants). */
final class ImpactCode {
    static final String GLSL = """
                // ---------------- shock waves (hard landings, explosions): a ring runs out from the point, every blade it reaches is a damped spring (see ImpactField) ----------------
                uniform vec4 Impact0;   // x, z relative to the camera, age in seconds (< 0 = no event), kind + strength
                uniform vec4 Impact1;
                uniform vec4 Impact2;
                uniform vec4 Impact3;
                uniform vec4 Impact4;
                uniform vec4 Impact5;

                // the physics drawn in advance, one row per kind: x = how far the wave reaches (blocks), y = how fast the front runs (blocks / s), z = how much of the push stays (the grass lies pressed and rises slowly)
                vec3 kjImpactShape(float kind) {
                    // (round 22b: the fronts run about 40 % slower again, the reach is about a third shorter and less of the push stays: "the force spreads out too fast, too much ripple, too strong")
                    if (kind < 0.5) {
                        return vec3(4.0, 3.2, 0.20);     // 0 soft landing
                    }
                    if (kind < 1.5) {
                        return vec3(8.0, 4.5, 0.25);     // 1 hard landing
                    }
                    if (kind < 2.5) {
                        return vec3(12.0, 6.0, 0.35);    // 2 slam (a very long fall, a heavy mob lands)
                    }
                    if (kind < 3.5) {
                        return vec3(12.0, 8.0, 0.15);    // 3 small blast (wind charge, small fireball)  (round 24c: reach 6 -> 12, "the wind charge ring is too small")
                    }
                    if (kind < 4.5) {
                        return vec3(28.0, 10.0, 0.25);   // 4 medium blast (creeper, TNT)  (round 24c: reach 13 -> 28, "an explosion reaches too near next to a landing from a height")
                    }
                    if (kind < 5.5) {
                        return vec3(42.0, 12.0, 0.35);   // 5 large blast (charged creeper, end crystal, bed)  (round 24c: reach 20 -> 42)
                    }
                    if (kind < 6.5) {
                        return vec3(60.0, 14.0, 0.45);   // 6 huge blast  (round 24c: reach 28 -> 60)
                    }
                    return vec3(3.0, 2.4, 0.15);         // 7 stomp of a very heavy mob
                }

                // the push one event gives a blade at rel (a vector pointing away from the event, its length = how far the blade is pressed over; it may point back for a moment: the rebound).
                // The front reaches the blade after r / speed seconds; from then on the blade is a damped spring that was hit: a quick whip (exp * sin, every tuft with a rate of its own),
                // plus the part that stays (it fades slowly), all eased in over 0.12 s so nothing snaps, and fading out with the distance and at the end of the event's life.
                // Round 22: (1) a ring, but not a perfect one: on open flat ground a wave from a point does run out as a circle, so the radius the front runs with is bent only a little (about +-8 %) by a few
                // slow lobes of the angle and a slow pattern on the ground, and the strength differs a few % with the direction; the phases come from the strength of the event (it stays the same while
                // the camera moves) and d is relative to the event, so nothing swims when the camera moves. (2) NOT A TRAIN OF RINGS: the whip is a single push with a small rebound (the second lobe is about 16 % of the first).
                // Round 22b: (3) it starts AT ONCE: the blades within r0 of the point (a seventh of the reach) move the moment the event starts (the push is eased in over 0.04 s only, the whip peaks after about 0.12 s),
                // and the front then runs out slowly. (4) weaker and shorter: the push falls off from the middle (fr x (0.4 + 0.6 fr)), less of it stays, and it is gone sooner.
                vec2 kjImpactPush(vec4 ev, vec2 rel, float seed) {
                    if (ev.z < 0.0) {
                        return vec2(0.0);
                    }
                    float kind = floor(ev.w);
                    float amp = ev.w - kind;
                    vec3 shp = kjImpactShape(kind);
                    vec2 d = rel - ev.xy;
                    float r = length(d);
                    float ang = r > 0.05 ? atan(d.y, d.x) : 0.0;
                    float p1 = 6.2832 * fract(amp * 91.7 + kind * 0.37);
                    float p2 = 6.2832 * fract(amp * 53.3 + kind * 0.61);
                    float p3 = 6.2832 * fract(amp * 17.9 + kind * 0.13);
                    float lobes = 0.05 * sin(2.0 * ang + p1) + 0.03 * sin(3.0 * ang + p2) + 0.02 * sin(5.0 * ang + p3);
                    float rWob = 0.03 * sin(d.x * 0.45 + p2) * sin(d.y * 0.38 + p3);
                    float rr = r * (1.0 + lobes + rWob);
                    if (rr >= shp.x) {
                        return vec2(0.0);
                    }
                    float tau = ev.z - max(rr - 0.14 * shp.x, 0.0) / shp.y;
                    if (tau <= 0.0) {
                        return vec2(0.0);
                    }
                    float easeIn = smoothstep(0.0, 0.04, tau);
                    float rate = 7.0 + 3.0 * fract(seed * 17.3);
                    float whip = exp(-5.0 * tau) * sin(rate * tau) * 2.2;
                    float stay = shp.z * exp(-0.9 * tau);
                    float fr = 1.0 - smoothstep(0.0, shp.x, rr);
                    float nearK = fr * (0.4 + 0.6 * fr);
                    float endA = max(2.6, shp.x / shp.y + 0.8);          // (round 24c: the event fades out later when the front needs long to reach its edge, so the far blades of a wide blast are still pushed when it arrives)
                    float endK = 1.0 - smoothstep(endA, endA + 1.6, ev.z);
                    float dirK = 1.0 + 0.08 * sin(3.0 * ang + p3 + 0.9);
                    float push = amp * 1.5 * dirK * nearK * easeIn * endK * (0.8 * whip + stay);
                    vec2 away = r > 0.05 ? d / r : vec2(1.0, 0.0);
                    return away * push;
                }
""";

    /** the part that goes into the trample block of each shader (after the trail has been read; rel, seed, lie and pushDir exist there) */
    static final String USE = """
                    // shock waves (hard landings, explosions): see ImpactField and kjImpactPush
                    vec2 imp = kjImpactPush(Impact0, rel, seed) + kjImpactPush(Impact1, rel, seed) + kjImpactPush(Impact2, rel, seed)
                             + kjImpactPush(Impact3, rel, seed) + kjImpactPush(Impact4, rel, seed) + kjImpactPush(Impact5, rel, seed);
                    float impL = length(imp);
                    if (impL > 0.001) {
                        float impLie = 1.0 - exp(-1.5 * impL);
                        vec2 sumP = pushDir * lie + (imp / impL) * impLie;
                        float sumL = length(sumP);
                        pushDir = sumL > 0.001 ? sumP / sumL : pushDir;
                        lie = 1.0 - (1.0 - lie) * (1.0 - impLie);
                    }
""";

    private ImpactCode() {
    }
}
