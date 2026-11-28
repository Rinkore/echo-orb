package com.echobounce.network;

import com.echobounce.client.EchoRadarOverlay;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** A bounded snapshot of a single radar pulse, sent only from server to client. */
public record EchoRadarPacket(ResourceKey<Level> dimension, List<BlockPos> positions, int durationTicks) {
    public static final int MAX_POSITIONS = 64;
    public static final int MAX_DURATION = 750;

    public EchoRadarPacket {
        positions = List.copyOf(positions);
        if (positions.size() > MAX_POSITIONS || durationTicks < 1 || durationTicks > MAX_DURATION) {
            throw new IllegalArgumentException("Invalid echo radar pulse");
        }
    }

    static void encode(EchoRadarPacket packet, FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(packet.dimension.location());
        buffer.writeVarInt(packet.durationTicks);
        buffer.writeVarInt(packet.positions.size());
        for (BlockPos pos : packet.positions) buffer.writeBlockPos(pos);
    }

    static EchoRadarPacket decode(FriendlyByteBuf buffer) {
        var dimension = ResourceKey.create(Registries.DIMENSION, buffer.readResourceLocation());
        int duration = buffer.readVarInt();
        int size = buffer.readVarInt();
        if (size < 0 || size > MAX_POSITIONS) throw new IllegalArgumentException("Invalid echo radar position count");
        List<BlockPos> positions = new ArrayList<>(size);
        for (int i = 0; i < size; i++) positions.add(buffer.readBlockPos());
        return new EchoRadarPacket(dimension, positions, duration);
    }

    static void handle(EchoRadarPacket packet, Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> EchoRadarOverlay.show(packet.dimension, packet.positions, packet.durationTicks));
        context.get().setPacketHandled(true);
    }
}
