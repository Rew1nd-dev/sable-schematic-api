package dev.rew1nd.sableschematicapi.survival.premade;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintDecodeResult;
import dev.rew1nd.sableschematicapi.survival.SableServerConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.io.IOException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PremadeFilmCatalog {
    private static final String FOLDER = "sable_schematics/";
    private static final String EXTENSION = ".nbt";
    private static volatile Snapshot snapshot = new Snapshot(0, Map.of());

    private PremadeFilmCatalog() {
    }

    public static void onAddReloadListeners(final AddReloadListenerEvent event) {
        event.addListener(new ReloadListener());
    }

    public static void onServerStopped(final ServerStoppedEvent event) {
        snapshot = new Snapshot(snapshot.generation() + 1, Map.of());
    }

    public static long generation() {
        return snapshot.generation();
    }

    public static List<ResourceLocation> list() {
        return snapshot.resources().keySet().stream()
                .sorted(Comparator.comparing(ResourceLocation::toString)).toList();
    }

    public static boolean contains(final ResourceLocation id) {
        return snapshot.resources().containsKey(id);
    }

    public static SableBlueprintDecodeResult read(final ResourceLocation id) throws PremadeFilmException {
        final Resource resource = snapshot.resources().get(id);
        if (resource == null) {
            throw new PremadeFilmException(PremadeFilmException.Reason.MISSING);
        }
        try (final var stream = resource.open()) {
            return PremadeFilmBlueprintIO.decode(PremadeFilmBlueprintIO.readTag(stream,
                    SableServerConfig.PREMADE_FILM_MAX_BYTES.get(),
                    SableServerConfig.PREMADE_FILM_MAX_NBT_BYTES.get()));
        } catch (final PremadeFilmException exception) {
            throw exception;
        } catch (final IOException exception) {
            throw new PremadeFilmException(PremadeFilmException.Reason.READ_FAILED, exception);
        }
    }

    static ResourceLocation idFromPath(final ResourceLocation path) {
        final String value = path.getPath();
        if (!value.startsWith(FOLDER) || !value.endsWith(EXTENSION)
                || value.length() <= FOLDER.length() + EXTENSION.length()) {
            return null;
        }
        return path.withPath(value.substring(FOLDER.length(), value.length() - EXTENSION.length()));
    }

    private record Snapshot(long generation, Map<ResourceLocation, Resource> resources) {
    }

    static final class ReloadListener extends SimplePreparableReloadListener<Map<ResourceLocation, Resource>> {
        @Override
        protected Map<ResourceLocation, Resource> prepare(final ResourceManager manager,
                                                          final ProfilerFiller profiler) {
            final Map<ResourceLocation, Resource> entries = new LinkedHashMap<>();
            manager.listResources("sable_schematics", id -> id.getPath().endsWith(EXTENSION))
                    .forEach((path, resource) -> {
                        final ResourceLocation id = idFromPath(path);
                        if (id != null) {
                            entries.put(id, resource);
                        }
                    });
            return entries;
        }

        @Override
        protected void apply(final Map<ResourceLocation, Resource> entries,
                             final ResourceManager manager, final ProfilerFiller profiler) {
            snapshot = new Snapshot(snapshot.generation() + 1, Map.copyOf(entries));
        }
    }
}
