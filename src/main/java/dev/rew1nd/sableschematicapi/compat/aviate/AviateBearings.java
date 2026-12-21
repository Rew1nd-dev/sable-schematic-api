package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.content.CableEndpointBlockEntity;
import com.cappe.aviate.content.WingSplits;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.Set;

final class AviateBearings {
    static void capture(BlueprintSaveSession session, CableEndpointBlockEntity endpoint, CompoundTag node) {
        var splitData = new ListTag();
        for (var split : endpoint.splits()) {
            session.blockRef(split.pos()).ifPresent(ref -> {
                var saved = WingSplits.save(java.util.List.of(split)).getCompound(0).copy();
                saved.remove("Pos");
                saved.put("ref", BlueprintRefTags.write(ref));
                splitData.add(saved);
            });
        }
        if (!splitData.isEmpty()) node.put("splits", splitData);
        if (endpoint.simulatedSubLevel() == null || endpoint.simulatedPlate() == null
                || endpoint.simulatedAnchor() == null) return;
        for (var frame : session.frames()) {
            if (!frame.sourceUuid().equals(endpoint.simulatedSubLevel())) continue;
            // The virtual plate cell can be empty and outside the child's block AABB.
            node.put("plate", BlueprintRefTags.write(new BlueprintBlockRef(frame.blueprintId(),
                    frame.toLocal(endpoint.simulatedPlate()))));
            node.putLong("anchorDelta", endpoint.simulatedAnchor().subtract(endpoint.getBlockPos()).asLong());
            if (endpoint.simulatedOffset() != null) node.putLong("subOffset", endpoint.simulatedOffset().asLong());
            break;
        }
    }

    static void restore(BlueprintPlaceSession session, CableEndpointBlockEntity endpoint, CompoundTag node,
                        Set<Integer> populated) {
        var splits = new ListTag();
        for (Tag raw : node.getList("splits", Tag.TAG_COMPOUND)) {
            var split = ((CompoundTag) raw).copy();
            var pos = BlueprintRefTags.read(split, "ref").map(session::mapBlock).orElse(null);
            if (pos == null) continue;
            split.putLong("Pos", pos.asLong());
            splits.add(split);
        }
        if (!splits.isEmpty()) endpoint.setSplits(WingSplits.load(splits));
        var ref = BlueprintRefTags.read(node, "plate").orElse(null);
        if (ref == null || !populated.contains(ref.subLevelId())) return;
        var child = session.placedSubLevel(ref.subLevelId());
        var plate = session.mapBlock(ref);
        if (child == null || plate == null) return;
        endpoint.setSimulatedSubLevel(child.getUniqueId(),
                node.contains("subOffset") ? BlockPos.of(node.getLong("subOffset")) : null,
                endpoint.getBlockPos().offset(BlockPos.of(node.getLong("anchorDelta"))), plate);
    }
}
