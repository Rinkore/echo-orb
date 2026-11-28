package com.echobounce.network;

import com.echobounce.EchoBounceOrbMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {

    private static final String PROTOCOL_VERSION = "5";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(EchoBounceOrbMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private ModNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(EchoRadarPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(EchoRadarPacket::encode)
                .decoder(EchoRadarPacket::decode)
                .consumerMainThread(EchoRadarPacket::handle)
                .add();
    }
}
