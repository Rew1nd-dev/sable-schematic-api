package dev.rew1nd.sableschematicapi.blueprint.diagnostics;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicLong;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class ExportTraceTest {
    private static final long S = 1_000_000_000L;
    private final AtomicLong time = new AtomicLong();
    private final ExportTrace trace = new ExportTrace("dimension=test selected=[body-a,body-b]", time::get);
    private ExportTrace.Location location(String body) {
        return new ExportTrace.Location(body, "0,0,0 -> 32,32,32", -17, 10, 48, "resident=false");
    }
    @Test void blockedReadKeepsBodyStoragePositionAndState() {
        trace.begin("READ_BLOCK_STATE", location("body-a"));
        time.set(10 * S);
        assertTrue(trace.claimSample(time.get()));
        String report = trace.render(time.get());
        assertTrue(report.contains("body-a"));
        assertTrue(report.contains("x=-17"));
        assertTrue(report.contains("resident=false"));
        assertTrue(report.contains("stageMs=10000"));
        assertEquals("READ_BLOCK_STATE", trace.snapshot().stage());
    }
    @Test void completedReadStopsBeingReportedAsBlocked() {
        trace.begin("READ_BLOCK_STATE", location("a"));
        time.set(9 * S);
        trace.completeRead();
        assertEquals("PROCESS_BLOCK", trace.snapshot().stage());
        assertEquals(9 * S, trace.snapshot().lastReadNanos());
        assertTrue(trace.claimSample(10 * S));
        trace.finish("completed");
        assertFalse(trace.claimSample(50 * S));
    }
    @Test void changesBodyAndSeparatesEntityCallbacksAndEncoding() {
        trace.begin("READ_BLOCK_STATE", location("a"));
        trace.completeRead();
        trace.begin("READ_BLOCK_ENTITY", location("b"));
        assertEquals("b", trace.snapshot().location().body());
        trace.completeRead();
        trace.begin("SAVE_BLOCK_CALLBACKS", location("b"));
        assertEquals("SAVE_BLOCK_CALLBACKS", trace.snapshot().stage());
        trace.begin("ENCODE_BLUEPRINT", null);
        assertNull(trace.snapshot().location());
    }
    @Test void failuresRetainLastOperationAndNoMoreStallSamples() {
        trace.begin("READ_BLOCK_ENTITY", location("a"));
        time.set(S);
        trace.finish("failed: test");
        assertEquals("READ_BLOCK_ENTITY", trace.snapshot().stage());
        assertTrue(trace.render(S).contains("failed: test"));
        assertFalse(trace.claimSample(100 * S));
    }
    @Test void samplesAreSpacedAndBounded() {
        assertFalse(trace.claimSample(9 * S));
        assertTrue(trace.claimSample(10 * S));
        assertFalse(trace.claimSample(14 * S));
        assertTrue(trace.claimSample(15 * S));
        assertTrue(trace.claimSample(20 * S));
        assertFalse(trace.claimSample(999 * S));
        assertEquals(3, trace.samples());
    }
    @Test void historyIsBoundedAndSnapshotsDoNotChangeAfterPublication() {
        trace.begin("READ_BLOCK_STATE", location("a"));
        var original = trace.snapshot();
        for (int i = 0; i < 100; i++) trace.note("transition=" + i);
        trace.begin("READ_BLOCK_ENTITY", location("b"));
        assertEquals("a", original.location().body());
        String report = trace.render(S);
        assertFalse(report.contains("transition=67\n"));
        assertTrue(report.contains("transition=68\n"));
        assertTrue(report.contains("transition=99"));
    }
    @Test void reportIsPersistedAndDoesNotOverwritePreviousEvidence(@org.junit.jupiter.api.io.TempDir Path root) throws Exception {
        trace.begin("READ_BLOCK_STATE", location("a"));
        trace.write(root, "-sample-1.txt", 12 * S);
        String written = Files.readString(root.resolve(trace.id + "-sample-1.txt"));
        assertTrue(written.contains("chunkX=-2 chunkZ=3"));
        assertThrows(java.nio.file.FileAlreadyExistsException.class,
                () -> trace.write(root, "-sample-1.txt", 13 * S));
        trace.finish("completed");
        trace.write(root, "-finished.txt", 13 * S);
        assertTrue(Files.readString(root.resolve(trace.id + "-finished.txt")).contains("outcome=completed"));
    }
    @Test void shortReadsStillTriggerOnTotalSessionTime() {
        for (int i = 0; i < 5; i++) {
            trace.chunkEntered();
            trace.begin("READ_BLOCK_STATE", location("a"));
            time.addAndGet(2 * S);
            trace.completeRead();
        }
        assertTrue(trace.claimSample(time.get()));
        String report = trace.render(time.get());
        assertTrue(report.contains("sessionMs=10000"));
        assertTrue(report.contains("stageMs=0"));
        assertTrue(report.contains("completedBlockReads=5"));
        assertTrue(report.contains("chunkTransitions=5"));
        trace.begin("READ_BLOCK_ENTITY", location("a"));
        trace.completeRead();
        assertEquals(1, trace.snapshot().blockEntityReads());
        assertEquals(5, trace.snapshot().blockReads());
    }
    @Test void finishedElapsedTimeDoesNotGrowWhileWaitingForDisk() {
        time.set(3 * S);
        trace.finish("completed");
        assertTrue(trace.render(99 * S).contains("sessionMs=3000"));
    }
    @Test void startupStatusExistsWithoutAnyCapture(@org.junit.jupiter.api.io.TempDir Path root) throws Exception {
        ExportTrace.writeStartup(root);
        String status = Files.readString(root.resolve("status.txt"));
        assertTrue(status.contains("diagnosticsRevision=2"));
        assertTrue(status.contains(root.toAbsolutePath().normalize().toString()));
        assertTrue(status.contains("pid="));
        ExportTrace.writeStartup(root);
        assertTrue(Files.readString(root.resolve("status.txt")).contains("startedAt="));
    }
    @Test void readCallSitesRemainSingleAndProbeDoesNotUseWorldChunkLoading() throws Exception {
        String exporter = Files.readString(Path.of("src/main/java/dev/rew1nd/sableschematicapi/blueprint/SableBlueprintExporter.java"));
        assertEquals(1, exporter.split("accelerator.getBlockState\\(mutablePos\\)", -1).length - 1);
        assertEquals(1, exporter.split("session.level\\(\\).getBlockEntity\\(storagePos\\)", -1).length - 1);
        String bridge = Files.readString(Path.of("src/main/java/dev/rew1nd/sableschematicapi/blueprint/diagnostics/CameraExportDiagnostics.java"));
        assertFalse(bridge.contains("level.getChunk("));
        assertFalse(bridge.contains("getChunkSource("));
        assertFalse(bridge.contains(".join()"));
        String worker = bridge.substring(bridge.indexOf("private static final class Monitor"));
        assertFalse(worker.contains("SubLevelContainer"));
        assertFalse(worker.contains("ServerLevel"));
    }
}
