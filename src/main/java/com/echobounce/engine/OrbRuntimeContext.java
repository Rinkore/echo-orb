package com.echobounce.engine;

/** Immutable bounce context; incoming speed is measured before impact response changes velocity. */
public record OrbRuntimeContext(int bounceCount, double incomingSpeed, double currentY, boolean hitFluid,
                                float durabilityRatio, int lastSampledSignal) {}
