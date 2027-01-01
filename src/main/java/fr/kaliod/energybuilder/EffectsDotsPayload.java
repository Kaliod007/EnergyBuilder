package fr.kaliod.energybuilder;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record EffectsDotsPayload(String data) implements CustomPacketPayload {
    public static final Type<EffectsDotsPayload> TYPE = new Type<>(
        Identifier.fromNamespaceAndPath("energybuilder", "effect_dots"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EffectsDotsPayload> CODEC =
        StreamCodec.composite(ByteBufCodecs.stringUtf8(900_000), EffectsDotsPayload::data, EffectsDotsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
