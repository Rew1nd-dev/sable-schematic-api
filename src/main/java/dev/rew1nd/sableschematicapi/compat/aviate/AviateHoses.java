package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.content.HoseConnectorBlock;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

final class AviateHoses {
    private AviateHoses() {}

    static @Nullable BlueprintPlacedBlock host(BlueprintPlaceSession session,
            Map<BlueprintBlockRef, BlueprintPlacedBlock> placed, CompoundTag node, BlueprintBlockRef cell,
            @Nullable BlueprintPlacedBlock recorded) {
        var config = node.getCompound("Data");
        if (config.getBoolean("EngineOwnedPort") || config.getBoolean("OnRadiator") || config.getBoolean("OnWireHook")) {
            return recorded;
        }

        // Old blueprints referenced the cover. Derive the support from the connector cell in either format.
        var state = NbtUtils.readBlockState(session.level().registryAccess().lookupOrThrow(Registries.BLOCK),
                node.getCompound("State"));
        if (!(state.getBlock() instanceof HoseConnectorBlock)) return null;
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

    private static @Nullable BlueprintPlacedBlock skip(BlueprintPlaceSession session, BlueprintBlockRef cell, String reason) {
        session.diagnostics().warn(BlueprintDiagnosticStage.AFTER_BLOCK_ENTITIES, BlueprintDiagnosticCategory.EVENT_FAILED,
                cell.subLevelId(), cell.localPos(), session.mapBlock(cell), "aviate/network",
                "Skipped an Aviate hose: " + reason, "Skipped a virtual hose connector: " + reason, null);
        return null;
    }
}
