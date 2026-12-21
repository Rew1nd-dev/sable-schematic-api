package dev.rew1nd.sableschematicapi.survival.premade;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnostic;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnosticSeverity;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintDecodeResult;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtAccounterException;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.UUID;

import static dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmException.Reason;

/** Bounded, strict admission for consumable films; normal blueprint decoding remains lenient. */
final class PremadeFilmBlueprintIO {
    private PremadeFilmBlueprintIO() {
    }

    static CompoundTag readTag(final InputStream stream, final int compressedLimit,
                               final long nbtLimit) throws IOException {
        final byte[] bytes = stream.readNBytes(Math.addExact(compressedLimit, 1));
        if (bytes.length > compressedLimit) {
            throw new PremadeFilmException(Reason.TOO_LARGE);
        }
        try {
            return NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(nbtLimit));
        } catch (final IOException | RuntimeException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof NbtAccounterException) {
                    throw new PremadeFilmException(Reason.TOO_LARGE, exception);
                }
            }
            throw new PremadeFilmException(Reason.INVALID, exception);
        }
    }

    static SableBlueprintDecodeResult decode(final CompoundTag tag) throws PremadeFilmException {
        if (!tag.contains("version", Tag.TAG_INT)) {
            throw new PremadeFilmException(Reason.INVALID);
        }
        if (tag.getInt("version") != SableBlueprint.VERSION) {
            throw new PremadeFilmException(Reason.VERSION);
        }
        if (!tag.contains("origin", Tag.TAG_COMPOUND)
                || !isCompoundList(tag, "sub_levels")
                || (!tag.contains("canonical_bound", Tag.TAG_COMPOUND)
                && !tag.contains("root_bounds", Tag.TAG_COMPOUND))) {
            throw new PremadeFilmException(Reason.INVALID);
        }
        for (final Tag value : tag.getList("sub_levels", Tag.TAG_COMPOUND)) {
            final CompoundTag body = (CompoundTag) value;
            if (!body.contains("id", Tag.TAG_INT) || !body.hasUUID("source_uuid")
                    || !body.contains("relative_pose", Tag.TAG_COMPOUND)
                    || !body.contains("local_bounds", Tag.TAG_COMPOUND)
                    || !body.contains("blocks_origin", Tag.TAG_COMPOUND)
                    || !isCompoundList(body, "blocks") || !isCompoundList(body, "block_palette")) {
                throw new PremadeFilmException(Reason.INVALID);
            }
        }
        final SableBlueprintDecodeResult decoded;
        try {
            decoded = SableBlueprint.loadWithDiagnostics(tag);
        } catch (final RuntimeException exception) {
            throw new PremadeFilmException(Reason.INVALID, exception);
        }
        validate(decoded);
        return decoded;
    }

    private static boolean isCompoundList(final CompoundTag tag, final String name) {
        return tag.get(name) instanceof final ListTag list
                && (list.isEmpty() || list.getElementType() == Tag.TAG_COMPOUND);
    }

    static boolean preventsPlacement(final BlueprintDiagnostic diagnostic) {
        if (diagnostic.severity() == BlueprintDiagnosticSeverity.ERROR) {
            return true;
        }
        // Preview corruption is cosmetic; the same category on a body/block means data loss.
        return switch (diagnostic.category()) {
            case INVALID_BLOCK_DATA -> !"preview".equals(diagnostic.subject());
            case MISSING_BLOCK_STATE, INVALID_PALETTE_REFERENCE, INVALID_BLOCK_ENTITY_REFERENCE,
                    SKIPPED_BLOCK -> true;
            default -> false;
        };
    }

    private static void validate(final SableBlueprintDecodeResult decoded) throws PremadeFilmException {
        if (decoded.diagnostics().diagnostics().stream().anyMatch(PremadeFilmBlueprintIO::preventsPlacement)) {
            throw new PremadeFilmException(Reason.INVALID);
        }
        final SableBlueprint blueprint = decoded.blueprint();
        if (blueprint.isEmpty() || blueprint.blockCount() <= 0) {
            throw new PremadeFilmException(Reason.EMPTY);
        }
        if (!blueprint.origin().isFinite()) {
            throw new PremadeFilmException(Reason.INVALID);
        }
        final var ids = new HashSet<Integer>();
        final var uuids = new HashSet<UUID>();
        boolean hasSolidBlock = false;
        for (final var body : blueprint.subLevels()) {
            final var pose = body.relativePose();
            if (!ids.add(body.id()) || !uuids.add(body.sourceUuid())
                    || !pose.position().isFinite() || !pose.scale().isFinite()
                    || !pose.rotationPoint().isFinite() || !pose.orientation().isFinite()
                    || pose.orientation().lengthSquared() < 1.0E-12
                    || pose.scale().x() == 0 || pose.scale().y() == 0 || pose.scale().z() == 0) {
                throw new PremadeFilmException(Reason.INVALID);
            }
            for (final var block : body.blocks()) {
                if (!body.isPaletteAvailable(block.paletteId())) {
                    throw new PremadeFilmException(Reason.INVALID);
                }
                hasSolidBlock |= !body.blockPalette().get(block.paletteId()).isAir();
            }
        }
        if (!hasSolidBlock) {
            throw new PremadeFilmException(Reason.EMPTY);
        }
    }
}
