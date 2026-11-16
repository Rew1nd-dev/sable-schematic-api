package dev.rew1nd.sableschematicapi.blueprint.diagnostics;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.LongSupplier;

/** Immutable publications only; the sampler never receives a world, body or chunk. */
public final class ExportTrace {
    public record Location(String body, String bounds, int x, int y, int z, String chunkState) {}
    public record Snapshot(String stage, Location location, long since, long lastReadNanos, String outcome) {}
    private final LongSupplier clock;
    private final String header;
    public final String id = Instant.now().toString().replace(':', '-') + "-" + UUID.randomUUID();
    private final ConcurrentLinkedDeque<String> history = new ConcurrentLinkedDeque<>();
    private volatile Snapshot snapshot;
    private int samples;
    private long lastSample;

    public ExportTrace(String metadata, LongSupplier clock) {
        this.clock = clock;
        this.header = "session=" + id + " pid=" + ProcessHandle.current().pid() + " " + metadata;
        snapshot = new Snapshot("EXPORT", null, clock.getAsLong(), 0, "running");
    }
    public void note(String text) {
        history.add(Instant.now() + " " + text);
        while (history.size() > 32) history.pollFirst();
    }
    public void begin(String stage, Location location) {
        snapshot = new Snapshot(stage, location, clock.getAsLong(), snapshot.lastReadNanos(), "running");
    }
    public void completeRead() {
        Snapshot old = snapshot;
        long elapsed = clock.getAsLong() - old.since();
        snapshot = new Snapshot("PROCESS_BLOCK", old.location(), clock.getAsLong(), elapsed, "running");
        if (elapsed >= 100_000_000L) note("completed " + old.stage() + " durationMs=" + elapsed / 1_000_000 + " " + old.location());
    }
    public void finish(String outcome) {
        Snapshot old = snapshot;
        note("finished " + outcome + " lastStage=" + old.stage() + " stageMs=" + (clock.getAsLong() - old.since()) / 1_000_000);
        snapshot = new Snapshot(old.stage(), old.location(), old.since(), old.lastReadNanos(), outcome);
    }
    public Snapshot snapshot() { return snapshot; }
    // Only called by the diagnostic worker (or a deterministic test).
    public boolean claimSample(long now) {
        Snapshot current = snapshot;
        if (!current.outcome().equals("running") || now - current.since() < 10_000_000_000L
                || samples >= 3 || (samples > 0 && now - lastSample < 5_000_000_000L)) return false;
        samples++;
        lastSample = now;
        return true;
    }
    public int samples() { return samples; }
    public void write(java.nio.file.Path root, String suffix, long now) throws java.io.IOException {
        java.nio.file.Files.createDirectories(root);
        java.nio.file.Files.writeString(root.resolve(id + suffix), render(now), java.nio.file.StandardOpenOption.CREATE_NEW);
    }
    public String render(long now) {
        Snapshot current = snapshot;
        return header + "\nobservedAt=" + Instant.now() + " stage=" + current.stage()
                + " stageMs=" + (now - current.since()) / 1_000_000 + " outcome=" + current.outcome()
                + " lastReadMs=" + current.lastReadNanos() / 1_000_000 + "\nlocation=" + current.location()
                + (current.location() == null ? "" : " chunkX=" + (current.location().x() >> 4) + " chunkZ=" + (current.location().z() >> 4))
                + "\nRecent transitions (bounded to 32):\n" + String.join("\n", history) + "\n";
    }
}
