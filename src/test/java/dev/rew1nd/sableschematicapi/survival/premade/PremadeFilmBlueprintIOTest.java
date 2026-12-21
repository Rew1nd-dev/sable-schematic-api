package dev.rew1nd.sableschematicapi.survival.premade;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnostic;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnosticCategory;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnosticSeverity;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnosticStage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import static dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmException.Reason;
import static org.junit.jupiter.api.Assertions.*;

class PremadeFilmBlueprintIOTest {
    @Test
    void compressedNbtRoundTripsAtExactFileLimit() throws IOException {
        final var tag = new CompoundTag();
        tag.putString("name", "example:ships/frigate");
        final byte[] bytes = compressed(tag);
        assertEquals(tag, PremadeFilmBlueprintIO.readTag(new ByteArrayInputStream(bytes), bytes.length, 4096));
    }

    @Test
    void fileOneByteOverLimitIsRejected() throws IOException {
        final byte[] bytes = compressed(new CompoundTag());
        assertReason(Reason.TOO_LARGE, () -> PremadeFilmBlueprintIO.readTag(
                new ByteArrayInputStream(bytes), bytes.length - 1, 4096));
    }

    @Test
    void compressedLimitAlsoCountsTrailingBytes() throws IOException {
        final byte[] bytes = compressed(new CompoundTag());
        assertReason(Reason.TOO_LARGE, () -> PremadeFilmBlueprintIO.readTag(
                new ByteArrayInputStream(Arrays.copyOf(bytes, bytes.length + 20)), bytes.length, 4096));
    }

    @Test
    void tinyCompressedFileCannotBypassNbtMemoryLimit() throws IOException {
        final var tag = new CompoundTag();
        tag.putByteArray("data", new byte[1024 * 1024]);
        final byte[] bytes = compressed(tag);
        assertTrue(bytes.length < 4096);
        assertReason(Reason.TOO_LARGE, () -> PremadeFilmBlueprintIO.readTag(
                new ByteArrayInputStream(bytes), 4096, 4096));
    }

    @Test
    void invalidCompressedDataIsDistinguishedFromOversizeData() {
        assertReason(Reason.INVALID, () -> PremadeFilmBlueprintIO.readTag(
                new ByteArrayInputStream(new byte[]{1, 2, 3}), 4096, 4096));
    }

    @Test
    void truncatedTagIsRejected() throws IOException {
        final var tag = new CompoundTag();
        tag.putString("name", "test");
        final byte[] bytes = compressed(tag);
        assertReason(Reason.INVALID, () -> PremadeFilmBlueprintIO.readTag(
                new ByteArrayInputStream(Arrays.copyOf(bytes, bytes.length / 2)), 4096, 4096));
    }

    @Test
    void missingAndUnsupportedVersionsHaveDifferentErrors() {
        assertReason(Reason.INVALID, () -> PremadeFilmBlueprintIO.decode(new CompoundTag()));
        final var future = new CompoundTag();
        future.putInt("version", 999);
        assertReason(Reason.VERSION, () -> PremadeFilmBlueprintIO.decode(future));
    }

    @Test
    void malformedRootAndBodyListAreRejectedBeforeLenientDecoding() {
        final var tag = new CompoundTag();
        tag.putInt("version", 1);
        assertReason(Reason.INVALID, () -> PremadeFilmBlueprintIO.decode(tag));
        tag.put("origin", new CompoundTag());
        tag.put("canonical_bound", new CompoundTag());
        final var list = new ListTag();
        list.add(StringTag.valueOf("not a body"));
        tag.put("sub_levels", list);
        assertReason(Reason.INVALID, () -> PremadeFilmBlueprintIO.decode(tag));
    }

    @Test
    void bodiesWithoutBlockListsCannotSilentlyDisappear() {
        final var tag = new CompoundTag();
        tag.putInt("version", 1);
        tag.put("origin", new CompoundTag());
        tag.put("root_bounds", new CompoundTag());
        final var list = new ListTag();
        list.add(new CompoundTag());
        tag.put("sub_levels", list);
        assertReason(Reason.INVALID, () -> PremadeFilmBlueprintIO.decode(tag));
    }

    @Test
    void bothBoundsFormatsReachEmptyBlueprintValidationWithoutVersionChanges() {
        for (final String key : new String[]{"root_bounds", "canonical_bound"}) {
            final var tag = new CompoundTag();
            tag.putInt("version", 1);
            tag.put("origin", new CompoundTag());
            tag.put(key, new CompoundTag());
            tag.put("sub_levels", new ListTag());
            assertReason(Reason.EMPTY, () -> PremadeFilmBlueprintIO.decode(tag));
        }
    }

    @Test
    void failureMessagesUseNetworkSerializableArguments() {
        final var message = new PremadeFilmException(Reason.MISSING).message(ResourceLocation.parse("example:ship"));
        final var contents = assertInstanceOf(TranslatableContents.class, message.getContents());
        assertArrayEquals(new Object[]{"example:ship"}, contents.getArgs());
    }

    @Test
    void warningSeverityDoesNotPermitLostBlockData() {
        for (final var category : new BlueprintDiagnosticCategory[]{
                BlueprintDiagnosticCategory.MISSING_BLOCK_STATE,
                BlueprintDiagnosticCategory.INVALID_PALETTE_REFERENCE,
                BlueprintDiagnosticCategory.INVALID_BLOCK_DATA,
                BlueprintDiagnosticCategory.INVALID_BLOCK_ENTITY_REFERENCE,
                BlueprintDiagnosticCategory.SKIPPED_BLOCK}) {
            assertTrue(PremadeFilmBlueprintIO.preventsPlacement(diagnostic(
                    BlueprintDiagnosticSeverity.WARNING, category, "sub-level #0")), category.name());
        }
    }

    @Test
    void cosmeticPreviewWarningAndRecoverableEntityWarningAreAllowed() {
        assertFalse(PremadeFilmBlueprintIO.preventsPlacement(diagnostic(BlueprintDiagnosticSeverity.WARNING,
                BlueprintDiagnosticCategory.INVALID_BLOCK_DATA, "preview")));
        assertFalse(PremadeFilmBlueprintIO.preventsPlacement(diagnostic(BlueprintDiagnosticSeverity.WARNING,
                BlueprintDiagnosticCategory.ENTITY_SKIPPED, "entity #0")));
    }

    @Test
    void errorSeverityAlwaysBlocksPlacement() {
        assertTrue(PremadeFilmBlueprintIO.preventsPlacement(diagnostic(BlueprintDiagnosticSeverity.ERROR,
                BlueprintDiagnosticCategory.INVALID_BLOCK_DATA, "preview")));
    }

    private static BlueprintDiagnostic diagnostic(final BlueprintDiagnosticSeverity severity,
                                                  final BlueprintDiagnosticCategory category, final String subject) {
        return new BlueprintDiagnostic(severity, BlueprintDiagnosticStage.DECODE, category,
                null, null, null, subject, "test", "test", null);
    }

    private static byte[] compressed(final CompoundTag tag) throws IOException {
        final var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        return out.toByteArray();
    }

    private static void assertReason(final Reason reason, final org.junit.jupiter.api.function.Executable call) {
        assertEquals(reason, assertThrows(PremadeFilmException.class, call).reason());
    }
}
