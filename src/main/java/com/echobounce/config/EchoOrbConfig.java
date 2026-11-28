package com.echobounce.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Common limits and per-world server permissions for Echo Orb.
 */
public final class EchoOrbConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec SERVER_SPEC;
    public static final ForgeConfigSpec.IntValue MAX_ACTIVE_ORBS_PER_PLAYER;
    public static final ForgeConfigSpec.BooleanValue ALLOW_DISPENSER_WORLD_MODIFICATION;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.push("limits");
        MAX_ACTIVE_ORBS_PER_PLAYER = builder
                .comment("Maximum number of active Echo Orbs allowed per player simultaneously.")
                .defineInRange("maxActiveOrbsPerPlayer", 10000, 1, 100000);
        builder.pop();

        SPEC = builder.build();

        ForgeConfigSpec.Builder server = new ForgeConfigSpec.Builder();
        server.push("world");
        ALLOW_DISPENSER_WORLD_MODIFICATION = server
                .comment("Allow dispenser-fired Echo Orbs to modify blocks using a dedicated Forge FakePlayer.")
                .define("allowDispenserWorldModification", true);
        server.pop();
        SERVER_SPEC = server.build();
    }

    private EchoOrbConfig() {}

    public static boolean allowDispenserWorldModification() {
        return !SERVER_SPEC.isLoaded() || ALLOW_DISPENSER_WORLD_MODIFICATION.get();
    }

    public static int getMaxActiveOrbsPerPlayer() {
        try {
            return MAX_ACTIVE_ORBS_PER_PLAYER.get();
        } catch (IllegalStateException e) {
            return 10000;
        }
    }
}
