package dev.rew1nd.sableschematicapi.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PremadeFilmPayloadTest {
    @Test
    void actionsRoundTripWithMenuAndRequestIdentity() {
        for (final var action : PremadeFilmActionPayload.Action.values()) {
            final var payload = new PremadeFilmActionPayload(17, UUID.randomUUID(), action, 42,
                    action == PremadeFilmActionPayload.Action.SET_TARGET ? ResourceLocation.parse("example:ships/test") : null);
            final var buffer = buffer();
            try {
                PremadeFilmActionPayload.STREAM_CODEC.encode(buffer, payload);
                assertEquals(payload, PremadeFilmActionPayload.STREAM_CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    void catalogAndAcknowledgementsRoundTrip() {
        final var id = ResourceLocation.parse("example:ships/test");
        for (final var payload : List.of(
                new PremadeFilmCatalogPayload(7, UUID.randomUUID(), 2, false, "", id, List.of(id)),
                new PremadeFilmCatalogPayload(7, UUID.randomUUID(), 2, true, "", null, List.of()),
                new PremadeFilmCatalogPayload(7, UUID.randomUUID(), 3, false, "reloaded", id, List.of()))) {
            final var buffer = buffer();
            try {
                PremadeFilmCatalogPayload.STREAM_CODEC.encode(buffer, payload);
                assertEquals(payload, PremadeFilmCatalogPayload.STREAM_CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    void catalogHasBothCountAndByteBudgets() {
        final var id = ResourceLocation.parse("example:test");
        assertTrue(PremadeFilmCatalogPayload.fits(Collections.nCopies(PremadeFilmCatalogPayload.MAX_ENTRIES, id)));
        assertFalse(PremadeFilmCatalogPayload.fits(Collections.nCopies(PremadeFilmCatalogPayload.MAX_ENTRIES + 1, id)));
        final var longId = ResourceLocation.parse("example:" + "a".repeat(1024));
        assertFalse(PremadeFilmCatalogPayload.fits(Collections.nCopies(200, longId)));
    }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }
}
