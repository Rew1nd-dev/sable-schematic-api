package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.content.HoseConnectorBlock;
import com.cappe.aviate.content.VirtualHoseConnectors;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

final class AviateHoses {
    private AviateHoses() {}

    static @Nullable BlueprintPlacedBlock host(BlueprintPlaceSession session,
            Map<BlueprintBlockRef, BlueprintPlacedBlock> placed, CompoundTag node, BlueprintBlockRef cell,
            @Nullable BlueprintPlacedBlock recorded) {
        var state = NbtUtils.readBlockState(session.level().registryAccess().lookupOrThrow(Registries.BLOCK),
                node.getCompound("State"));
        if (!(state.getBlock() instanceof HoseConnectorBlock)) return null;
        var config = node.getCompound("Data");
        if (config.getBoolean("EngineOwnedPort") || config.getBoolean("OnRadiator") || config.getBoolean("OnWireHook")) {
            if (recorded == null || !config.getBoolean("OnWireHook") && !recorded.ref().equals(cell)) {
                return skip(session, cell, "missing or misplaced special host");
            }
            return recorded;
        }

        // Old blueprints referenced the cover. Derive the support from the connector cell in either format.
        var support = placed.get(new BlueprintBlockRef(cell.subLevelId(),
                cell.localPos().relative(state.getValue(HoseConnectorBlock.SUPPORT))));
        if (support == null || session.level().getBlockState(support.storagePos()).isAir()) {
            return skip(session, cell, "missing support");
        }
        var pos = session.mapBlock(cell);
        if (pos == null) return null;
        var cover = placed.get(cell);
        if (cover != null && !cover.state().isAir() && session.level().getBlockState(pos).is(cover.state().getBlock())) {
            return support;
        }
        // Aviate materializes uncovered connectors. Never do this for intentionally omitted build cells.
        if (cover == null && session.level().isEmptyBlock(pos) && session.diagnosticReport().diagnostics().stream()
                .anyMatch(d -> d.stage() == BlueprintDiagnosticStage.PLACE_BLOCK_STATES
                        && d.category() == BlueprintDiagnosticCategory.SKIPPED_BLOCK
                        && Integer.valueOf(cell.subLevelId()).equals(d.subLevelId()) && cell.localPos().equals(d.localPos()))) {
            return support;
        }
        return skip(session, cell, "missing or unexpected cover");
    }

    static boolean prepareCell(BlueprintPlaceSession session, BlueprintBlockRef cell, BlockPos pos, BlueprintPlacedBlock host) {
        var level = session.level();
        var container = SubLevelContainer.getContainer(level);
        // UNLOADED retains its plot. Only a newly owned plot proves that a previous occupant is obsolete.
        if (container == null || !container.inBounds(pos)
                || container.getPlot(new ChunkPos(pos)) != host.placedSubLevel().getPlot()) {
            skip(session, cell, "outside the placed plot");
            return false;
        }
        var indexed = VirtualHoseConnectors.find(level, pos);
        while (indexed != null) {
            var old = indexed.virtualSpace();
            if (!indexed.isVirtualAttachment() || old == null
                    || VirtualHoseConnectors.find(level, old, pos) != indexed) {
                skip(session, cell, "occupied by an unverified or physical port");
                return false;
            }
            if (host.placedSubLevelUuid().equals(old)) return true;
            if (container.getSubLevel(old) != null) {
                skip(session, cell, "occupied by another live plot");
                return false;
            }
            // abandon removes only the current byPos entry. Older saves can contain multiple retired UUIDs.
            VirtualHoseConnectors.abandon(level, pos);
            var next = VirtualHoseConnectors.find(level, pos);
            if (next == indexed) {
                skip(session, cell, "stale port still indexed");
                return false;
            }
            indexed = next;
        }
        return true;
    }

    private static @Nullable BlueprintPlacedBlock skip(BlueprintPlaceSession session, BlueprintBlockRef cell, String reason) {
        session.diagnostics().warn(BlueprintDiagnosticStage.AFTER_BLOCK_ENTITIES, BlueprintDiagnosticCategory.EVENT_FAILED,
                cell.subLevelId(), cell.localPos(), session.mapBlock(cell), "aviate/network",
                "Skipped an Aviate hose: " + reason, "Skipped a virtual hose connector: " + reason, null);
        return null;
    }
}
