package dev.rew1nd.sableschematicapi.network;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public record PremadeFilmActionPayload(int menuId, UUID requestId, Action action,
                                      long generation, @Nullable ResourceLocation target)
        implements CustomPacketPayload {
    public enum Action { REQUEST_CATALOG, SET_TARGET, CLEAR_TARGET }

    public static final Type<PremadeFilmActionPayload> TYPE = new Type<>(SableSchematicApi.id("premade_film_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PremadeFilmActionPayload> STREAM_CODEC =
            StreamCodec.ofMember(PremadeFilmActionPayload::write, PremadeFilmActionPayload::read);

    private static PremadeFilmActionPayload read(final RegistryFriendlyByteBuf buffer) {
        return new PremadeFilmActionPayload(buffer.readVarInt(), buffer.readUUID(), buffer.readEnum(Action.class),
                buffer.readLong(), buffer.readBoolean() ? buffer.readResourceLocation() : null);
    }

    private void write(final RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(this.menuId);
        buffer.writeUUID(this.requestId);
        buffer.writeEnum(this.action);
        buffer.writeLong(this.generation);
        buffer.writeBoolean(this.target != null);
        if (this.target != null) {
            buffer.writeResourceLocation(this.target);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
