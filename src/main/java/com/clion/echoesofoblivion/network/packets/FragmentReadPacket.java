package com.clion.echoesofoblivion.network.packets;

import com.clion.echoesofoblivion.EchoesOfOblivionMod;
import com.clion.echoesofoblivion.server.ServerPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraftforge.event.network.CustomPayloadEvent;

/**
 * C2S：玩家读了一段残片（v3.2.0）。
 *
 * <p>只传残片的 ID 字符串，服务端校验它确实是已注册的残片之后才记录。
 * **不传索引**：索引依赖注册顺序，而字符串是自解释的，
 * 存档里存字符串也比存索引更耐得住将来增删残片。
 */
public record FragmentReadPacket(String fragmentId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<FragmentReadPacket> TYPE =
        new CustomPacketPayload.Type<>(EchoesOfOblivionMod.id("fragment_read"));

    public static final StreamCodec<FriendlyByteBuf, FragmentReadPacket> STREAM_CODEC =
        StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, FragmentReadPacket::fragmentId,
            FragmentReadPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(FragmentReadPacket packet, CustomPayloadEvent.Context context) {
        context.enqueueWork(() -> {
            var sender = context.getSender();
            if (sender != null) {
                ServerPacketHandler.onFragmentRead(sender, packet.fragmentId());
            }
        });
        context.setPacketHandled(true);
    }
}