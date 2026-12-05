package com.clion.echoesofoblivion.network.packets;

import com.clion.echoesofoblivion.EchoesOfOblivionMod;
import com.clion.echoesofoblivion.client.ClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.DistExecutor;

/**
 * S2C：已读残片的位掩码（v3.2.0）。
 *
 * <p>用**一个 int 位掩码**而不是字符串列表：残片是固定的一小组（当前 13 段），
 * 位掩码既是最小载荷，也天然是完整状态——重复、乱序、并发都无害。
 *
 * <p>位序由 {@code ModItems.fragments()} 的迭代顺序决定，两端一致。
 */
public record FragmentSyncPacket(int mask) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<FragmentSyncPacket> TYPE =
        new CustomPacketPayload.Type<>(EchoesOfOblivionMod.id("fragment_sync"));

    public static final StreamCodec<FriendlyByteBuf, FragmentSyncPacket> STREAM_CODEC =
        StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FragmentSyncPacket::mask,
            FragmentSyncPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FragmentSyncPacket packet, CustomPayloadEvent.Context context) {
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
            () -> () -> ClientPacketHandler.applyFragmentSync(packet.mask())));
        context.setPacketHandled(true);
    }
}