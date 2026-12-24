package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.content.CableEndpointBlockEntity;
import com.cappe.aviate.content.HoseConnectorBlock;
import com.cappe.aviate.content.HoseConnectorBlockEntity;
import com.cappe.aviate.content.VirtualCableSpools;
import com.cappe.aviate.content.VirtualHoseConnectors;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.*;

final class AviateNetworkEvent implements SableBlueprintEvent {
    @Override
    public ResourceLocation id() {
        return SableSchematicApi.id("aviate/network");
    }

    @Override
    public void onSaveAfterBlocks(BlueprintSaveSession session, CompoundTag data) {
        var level = session.level();
        var nodes = new LinkedHashMap<BlockEntity, CompoundTag>();
        var hosts = new HashMap<BlockPos, BlueprintSavedBlock>();
        for (var block : session.savedBlocks().blocks()) {
            hosts.put(block.storagePos(), block);
            var be = block.blockEntity();
            if (be instanceof CableEndpointBlockEntity || be instanceof HoseConnectorBlockEntity) {
                var node = new CompoundTag();
                node.put("host", BlueprintRefTags.write(block.ref()));
                node.putBoolean("hose", be instanceof HoseConnectorBlockEntity);
                nodes.put(be, node);
            }
        }
        for (var cable : VirtualCableSpools.modules(level)) {
            if (!cable.isVirtualModule()) continue;
            var host = hosts.get(cable.hostBlock());
            if (host == null || !host.sourceSubLevelUuid().equals(cable.virtualSpace())) continue;
            addModule(nodes, cable, host, cable.spoolLayer(), cable.exportVirtual(level.registryAccess()));
        }
        for (var hose : VirtualHoseConnectors.connectors(level)) {
            if (!hose.isVirtualAttachment()) continue;
            var pos = hose.getBlockPos();
            var host = hosts.get(pos);
            if (hose.isWireHosted()) {
                var hook = VirtualCableSpools.find(level, hose.virtualSpace(), pos);
                if (hook != null) host = hosts.get(hook.hostBlock());
            } else if (!hose.isEngineOwned() && !hose.isRadiatorHosted()) {
                host = hosts.get(pos.relative(hose.getBlockState().getValue(HoseConnectorBlock.SUPPORT)));
            }
            if (host == null || !host.sourceSubLevelUuid().equals(hose.virtualSpace())) continue;
            addModule(nodes, hose, host, 0, hose.exportVirtual(level.registryAccess()));
        }
        if (nodes.isEmpty()) return;
        nodes.forEach((be, node) -> {
            if (be instanceof CableEndpointBlockEntity cable) AviateBearings.capture(session, cable, node);
        });
        var list = new ListTag();
        list.addAll(nodes.values());
        data.put("nodes", list);
        AviateLinks.capture(session, nodes, data);
    }

    private static void addModule(Map<BlockEntity, CompoundTag> nodes, BlockEntity be, BlueprintSavedBlock host,
                                  int layer, CompoundTag config) {
        var node = new CompoundTag();
        node.put("host", BlueprintRefTags.write(host.ref()));
        node.putLong("offset", be.getBlockPos().subtract(host.storagePos()).asLong());
        node.putInt("Layer", layer);
        node.putBoolean("hose", be instanceof HoseConnectorBlockEntity);
        node.put("State", NbtUtils.writeBlockState(be.getBlockState()));
        stripRuntime(config);
        node.put("Data", config);
        nodes.put(be, node);
    }

    static void stripRuntime(CompoundTag config) {
        for (String key : List.copyOf(config.getAllKeys())) {
            if (key.startsWith("Hose") && !key.equals("HosePaint") || key.startsWith("HasHose")
                    || key.startsWith("CableSub") || key.startsWith("CableHeld")) config.remove(key);
        }
        for (String key : List.of("CableLinks", "HasCable", "CableSpace", "CablePos", "CableItem",
                "CableHasSpace", "CableMoveEpoch", "CableSwivelPlate", "CableSimulatedRested", "CableDriveSpeed",
                "CableOverspeed", "CableOverstressed", "CableCapacityRoot", "CableBudget", "CableSourceLoad",
                "CableTorsionHeading", "Speed", "Source", "Stress", "Capacity", "Network", "AviateSplits")) {
            config.remove(key);
        }
    }

    @Override
    public void onPlaceAfterBlockEntities(BlueprintPlaceSession session, CompoundTag data) {
        var nodes = data.getList("nodes", Tag.TAG_COMPOUND);
        if (nodes.isEmpty()) return;
        var placed = new HashMap<BlueprintBlockRef, BlueprintPlacedBlock>();
        for (var block : session.placedBlocks().blocks()) placed.put(block.ref(), block);
        var modules = new ListTag();
        var connectors = new ListTag();
        var uncovered = new HashMap<BlockPos, UUID>();
        var targets = new HashMap<Integer, AviateLinks.Target>();
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.getCompound(i);
            var ref = BlueprintRefTags.read(node, "host").orElse(null);
            if (ref == null) continue;
            var cell = new BlueprintBlockRef(ref.subLevelId(), ref.localPos().offset(BlockPos.of(node.getLong("offset"))));
            boolean virtualHose = node.getBoolean("hose") && node.contains("State");
            var host = virtualHose
                    ? AviateHoses.host(session, placed, node, cell, placed.get(ref)) : placed.get(ref);
            if (host == null) continue;
            var pos = session.mapBlock(cell);
            if (pos == null || virtualHose && !AviateHoses.prepareCell(session, cell, pos, host)) continue;
            if (virtualHose && !placed.containsKey(cell) && !node.getCompound("Data").getBoolean("OnWireHook")) {
                uncovered.put(pos, host.placedSubLevelUuid());
            }
            targets.put(i, new AviateLinks.Target(pos, host.placedSubLevelUuid(), node));
            if (!node.contains("State")) continue;
            var entry = new CompoundTag();
            entry.putLong("Pos", pos.asLong());
            entry.putUUID("Space", host.placedSubLevelUuid());
            entry.put("State", node.getCompound("State").copy());
            entry.put("Data", node.getCompound("Data").copy());
            entry.putInt("Layer", node.getInt("Layer"));
            (node.getBoolean("hose") ? connectors : modules).add(entry);
        }
        var root = new CompoundTag();
        if (!modules.isEmpty()) {
            root.put("Modules", modules);
            VirtualCableSpools.pasteSchematic(session.level(), root);
        }
        if (!connectors.isEmpty()) {
            root.put("Connectors", connectors);
            VirtualHoseConnectors.pasteSchematic(session.level(), root);
        }
        AviateLinks.restore(session, targets, data);
        // Aviate's deferred uncover check may skip cells on the negative side of the plot center.
        uncovered.forEach((pos, space) -> {
            var port = VirtualHoseConnectors.find(session.level(), space, pos);
            if (port != null && session.level().isEmptyBlock(pos) && VirtualHoseConnectors.find(session.level(), pos) == port) {
                VirtualHoseConnectors.restoreAt(session.level(), pos);
            }
        });
        var populated = new HashSet<Integer>();
        for (var ref : placed.keySet()) populated.add(ref.subLevelId());
        for (var target : targets.values()) {
            if (target.resolve(session.level()) instanceof CableEndpointBlockEntity cable) {
                AviateBearings.restore(session, cable, target.node(), populated);
            }
        }
    }
}
