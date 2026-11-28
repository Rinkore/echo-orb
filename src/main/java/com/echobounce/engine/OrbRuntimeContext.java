package com.echobounce.engine;

/** Immutable view of the orb immediately before a bounce draw. */
public record OrbRuntimeContext(int bounceCount, double currentSpeed, double currentY, boolean hitFluid,
                                float durabilityRatio, int lastSampledSignal) {
    public boolean shouldSkipNext() {
        return hitFluid || durabilityRatio < 0.25f || lastSampledSignal > 0;
    }
}
