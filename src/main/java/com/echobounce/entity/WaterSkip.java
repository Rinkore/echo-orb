package com.echobounce.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A glancing skip preserves forward momentum without reflecting like a solid floor. */
final class WaterSkip {
    private WaterSkip() {}

    static boolean canSkip(Vec3 incoming) {
        double horizontal = incoming.horizontalDistance();
        return horizontal >= 0.28 && incoming.y < 0.0 && -incoming.y <= horizontal * 0.48;
    }

    static Vec3 rebound(Vec3 incoming, float elasticity, float gravity) {
        double horizontal = incoming.horizontalDistance();
        double incidence = -incoming.y / horizontal;
        double retention = Mth.clamp(0.78 + 0.16 * elasticity - 0.24 * incidence, 0.62, 0.91);
        double lift = Math.min(horizontal * 0.23, 0.052 + horizontal * 0.07 + -incoming.y * 0.19);
        // Keep high-gravity and slow skips shallow, but give them a visible break from the surface.
        lift = Math.min(lift, Math.sqrt(2.0 * gravity * 0.34));
        return new Vec3(incoming.x * retention, lift + gravity * 0.55, incoming.z * retention);
    }
}
