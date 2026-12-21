package dev.rew1nd.sableschematicapi.survival.premade;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PremadeFilmCatalogTest {
    @AfterEach
    void resetCatalog() {
        PremadeFilmCatalog.onServerStopped(null);
    }

    @Test
    void nestedResourcePathPreservesNamespaceAndDirectories() {
        assertEquals(ResourceLocation.parse("example:ships/frigate"), PremadeFilmCatalog.idFromPath(
                ResourceLocation.parse("example:sable_schematics/ships/frigate.nbt")));
    }

    @Test
    void unrelatedAndEmptyPathsAreNotBlueprintIds() {
        assertNull(PremadeFilmCatalog.idFromPath(ResourceLocation.parse("example:structure/test.nbt")));
        assertNull(PremadeFilmCatalog.idFromPath(ResourceLocation.parse("example:sable_schematics/test.json")));
        assertNull(PremadeFilmCatalog.idFromPath(ResourceLocation.parse("example:sable_schematics/.nbt")));
    }

    @Test
    void reloadIsLazyAndGenerationChangesOnlyOnApply() {
        final var listener = new PremadeFilmCatalog.ReloadListener();
        final long generation = PremadeFilmCatalog.generation();
        final var prepared = listener.prepare(ResourceManager.Empty.INSTANCE, InactiveProfiler.INSTANCE);
        assertEquals(generation, PremadeFilmCatalog.generation());
        assertTrue(prepared.isEmpty());
        final var id = ResourceLocation.parse("example:test");
        final var unopenedResource = new Resource(null, () -> {
            fail("Reload must not read blueprint bytes");
            return null;
        });
        listener.apply(Map.of(id, unopenedResource), ResourceManager.Empty.INSTANCE, InactiveProfiler.INSTANCE);
        assertEquals(generation + 1, PremadeFilmCatalog.generation());
        assertEquals(List.of(id), PremadeFilmCatalog.list());
        listener.apply(prepared, ResourceManager.Empty.INSTANCE, InactiveProfiler.INSTANCE);
        assertFalse(PremadeFilmCatalog.contains(id));
        assertEquals(generation + 2, PremadeFilmCatalog.generation());
    }

    @Test
    void missingResourceHasExplicitFailureAndStopClearsIndex() {
        final var id = ResourceLocation.parse("example:missing");
        assertEquals(PremadeFilmException.Reason.MISSING,
                assertThrows(PremadeFilmException.class, () -> PremadeFilmCatalog.read(id)).reason());
        final var resource = new Resource(null, () -> null);
        new PremadeFilmCatalog.ReloadListener().apply(Map.of(id, resource),
                ResourceManager.Empty.INSTANCE, InactiveProfiler.INSTANCE);
        PremadeFilmCatalog.onServerStopped(null);
        assertTrue(PremadeFilmCatalog.list().isEmpty());
    }
}
