package dev.rew1nd.sableschematicapi.blueprint.diagnostics;

import dev.rew1nd.sableschematicapi.api.blueprint.SubLevelSaveFrame;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ArrayBlockingQueue;

/** Camera-scoped diagnostics. No Minecraft reads or synchronous logging on the worker. */
public final class CameraExportDiagnostics {
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();
    private static volatile Monitor monitor;
    private CameraExportDiagnostics() {}

    public static void started(ServerStartedEvent event) {
        stop();
        monitor = new Monitor(FMLPaths.GAMEDIR.get().resolve("logs/photomancy-export"));
    }
    public static void stopping(ServerStoppingEvent event) { stop(); }
    private static void stop() {
        Monitor old = monitor;
        monitor = null;
        if (old != null) { old.stopped = true; old.worker.interrupt(); }
    }
    public static Scope open(ServerLevel level, Collection<UUID> bodies) {
        String version = ModList.get().getModContainerById("sable_schematic_api").orElseThrow()
                .getModInfo().getVersion().toString();
        return new Scope(new ExportTrace("version=" + version + " dimension=" + level.dimension().location()
                + " thread=" + Thread.currentThread().getName() + " selected=" + bodies, System::nanoTime), monitor);
    }
    public static void failed(Throwable failure) {
        Scope scope = CURRENT.get();
        if (scope != null) scope.failed(failure);
    }
    public static void stage(String stage) {
        Scope scope = CURRENT.get();
        if (scope != null) {
            scope.endChunk();
            scope.trace.note("stage=" + stage);
            scope.trace.begin(stage, null);
        }
    }
    public static void frame(SubLevelSaveFrame frame) {
        Scope scope = CURRENT.get();
        if (scope != null) {
            scope.endChunk();
            scope.body = frame.sourceUuid().toString();
            var b = frame.storageBounds();
            scope.bounds = b.minX() + "," + b.minY() + "," + b.minZ() + " -> " + b.maxX() + "," + b.maxY() + "," + b.maxZ();
            scope.chunk = Long.MIN_VALUE;
            scope.trace.note("body=" + scope.body + " storageBounds=" + scope.bounds);
        }
    }
    public static void beforeBlock(ServerLevel level, BlockPos pos) {
        Scope scope = CURRENT.get();
        if (scope == null) return;
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        long key = ChunkPos.asLong(cx, cz);
        if (scope.chunk != key) {
            scope.endChunk();
            scope.chunk = key;
            scope.trace.chunkEntered();
            scope.chunkStarted = System.nanoTime();
            scope.state = "not probed";
            scope.trace.begin("PROBE_CHUNK", scope.location(pos));
            try {
                var container = SubLevelContainer.getContainer(level);
                boolean inside = container != null && container.inBounds(cx, cz);
                var chunk = inside ? container.getChunk(new ChunkPos(cx, cz)) : null;
                scope.state = "chunk=" + cx + "," + cz + " container=" + (container != null)
                        + " inPlotGrid=" + inside + " resident=" + (chunk != null)
                        + " type=" + (chunk == null ? "none" : chunk.getClass().getName());
            } catch (RuntimeException failure) {
                scope.state = "probeFailed=" + failure;
            }
            scope.trace.note(scope.state);
        }
        scope.trace.begin("READ_BLOCK_STATE", scope.location(pos));
    }
    public static void beforeBlockEntity(BlockPos pos) {
        Scope scope = CURRENT.get();
        if (scope != null) scope.trace.begin("READ_BLOCK_ENTITY", scope.location(pos));
    }
    public static void completeRead() {
        Scope scope = CURRENT.get();
        if (scope != null) scope.trace.completeRead();
    }
    public static void saveCallbacks() {
        Scope scope = CURRENT.get();
        if (scope != null) scope.trace.begin("SAVE_BLOCK_CALLBACKS", scope.trace.snapshot().location());
    }
    public static final class Scope implements AutoCloseable {
        private final ExportTrace trace;
        private final Monitor owner;
        private final Scope previous;
        private String body = "none", bounds = "none", state = "unknown";
        private long chunk = Long.MIN_VALUE;
        private long chunkStarted;
        private String outcome = "completed";
        private Scope(ExportTrace trace, Monitor owner) {
            this.trace = trace;
            this.owner = owner;
            previous = CURRENT.get();
            CURRENT.set(this);
            if (owner != null) owner.active.put(trace.id, trace);
        }
        private void endChunk() {
            if (chunk != Long.MIN_VALUE) {
                trace.note("chunk segment ended durationMs=" + (System.nanoTime() - chunkStarted) / 1_000_000
                        + " body=" + body + " " + state);
                chunk = Long.MIN_VALUE;
            }
        }
        private ExportTrace.Location location(BlockPos pos) {
            return new ExportTrace.Location(body, bounds, pos.getX(), pos.getY(), pos.getZ(), state);
        }
        public void failed(Throwable failure) { outcome = "failed: " + failure; }
        @Override public void close() {
            endChunk();
            trace.finish(outcome);
            if (owner != null) {
                owner.finished.offer(trace);
                owner.active.remove(trace.id);
            }
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }
    private static final class Monitor {
        final ConcurrentHashMap<String, ExportTrace> active = new ConcurrentHashMap<>();
        final ArrayBlockingQueue<ExportTrace> finished = new ArrayBlockingQueue<>(32);
        final Path root;
        final Thread worker;
        volatile boolean stopped;
        Monitor(Path root) {
            this.root = root;
            worker = new Thread(this::run, "Photomancy export diagnostics");
            worker.setDaemon(true);
            worker.start();
        }
        private void write(ExportTrace trace, String suffix) throws java.io.IOException {
            trace.write(root, suffix, System.nanoTime());
        }
        private void run() {
            boolean startupWritten = false;
            while (!stopped) {
                try {
                    if (!startupWritten) {
                        ExportTrace.writeStartup(root);
                        startupWritten = true;
                    }
                    for (ExportTrace trace : active.values())
                        if (!stopped && trace.claimSample(System.nanoTime())) write(trace, "-sample-" + trace.samples() + ".txt");
                    ExportTrace trace;
                    while ((trace = finished.poll()) != null)
                        if (trace.samples() > 0 || trace.snapshot().outcome().startsWith("failed")) write(trace, "-finished.txt");
                } catch (Exception failure) {
                    try {
                        Files.createDirectories(root);
                        Files.writeString(root.resolve("last-error.txt"), java.time.Instant.now() + " " + failure);
                    } catch (Exception unavailableDisk) { /* Never depend on a potentially blocked logger. */ }
                }
                try { Thread.sleep(1000); }
                catch (InterruptedException stopped) { return; }
            }
        }
    }
}
