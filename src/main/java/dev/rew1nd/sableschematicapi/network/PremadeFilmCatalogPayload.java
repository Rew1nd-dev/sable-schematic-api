package dev.rew1nd.sableschematicapi.network;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record PremadeFilmCatalogPayload(int menuId, UUID requestId, long generation, boolean applied,
                                       String error, @Nullable ResourceLocation current,
                                       List<ResourceLocation> entries) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 4096;
    public static final int MAX_ID_BYTES = 512 * 1024;
    public static final Type<PremadeFilmCatalogPayload> TYPE = new Type<>(SableSchematicApi.id("premade_film_catalog"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PremadeFilmCatalogPayload> STREAM_CODEC =
            StreamCodec.ofMember(PremadeFilmCatalogPayload::write, PremadeFilmCatalogPayload::read);

    public PremadeFilmCatalogPayload {
        entries = List.copyOf(entries);
        if (!fits(entries)) {
            throw new IllegalArgumentException("Premade film catalog exceeds packet budget");
        }
    }

    public static boolean fits(final List<ResourceLocation> entries) {
        return entries.size() <= MAX_ENTRIES
                && entries.stream().mapToLong(id -> id.toString().length() * 3L + 5).sum() <= MAX_ID_BYTES;
    }

    private static PremadeFilmCatalogPayload read(final RegistryFriendlyByteBuf buffer) {
        final int menuId = buffer.readVarInt();
        final UUID request = buffer.readUUID();
        final long generation = buffer.readLong();
        final boolean applied = buffer.readBoolean();
        final String error = buffer.readUtf(64);
        final ResourceLocation current = buffer.readBoolean() ? buffer.readResourceLocation() : null;
        final int count = buffer.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Invalid premade film catalog size");
        }
        final List<ResourceLocation> entries = new ArrayList<>(count);
        long budget = 0;
        for (int index = 0; index < count; index++) {
            final ResourceLocation id = buffer.readResourceLocation();
            budget += id.toString().length() * 3L + 5;
            if (budget > MAX_ID_BYTES) {
                throw new IllegalArgumentException("Premade film catalog exceeds packet budget");
            }
            entries.add(id);
        }
        return new PremadeFilmCatalogPayload(menuId, request, generation, applied, error, current, entries);
    }

    private void write(final RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(this.menuId);
        buffer.writeUUID(this.requestId);
        buffer.writeLong(this.generation);
        buffer.writeBoolean(this.applied);
        buffer.writeUtf(this.error, 64);
        buffer.writeBoolean(this.current != null);
        if (this.current != null) {
            buffer.writeResourceLocation(this.current);
        }
        buffer.writeVarInt(this.entries.size());
        this.entries.forEach(buffer::writeResourceLocation);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
