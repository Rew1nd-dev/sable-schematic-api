package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.content.CableEndpointBlockEntity;
import com.cappe.aviate.content.HoseConnectorBlockEntity;
import com.cappe.aviate.content.VirtualCableSpools;
import com.cappe.aviate.content.VirtualHoseConnectors;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintSaveSession;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.*;

final class AviateLinks {
    record Target(BlockPos pos, UUID space, CompoundTag node) {
        BlockEntity resolve(ServerLevel level) {
            if (!node.contains("State")) return level.getBlockEntity(pos);
            return node.getBoolean("hose") ? VirtualHoseConnectors.find(level, space, pos)
                    : VirtualCableSpools.find(level, space, pos, node.getInt("Layer"));
        }
    }

    static void capture(BlueprintSaveSession session, Map<BlockEntity, CompoundTag> nodes, CompoundTag data) {
        var ids = new IdentityHashMap<BlockEntity, Integer>();
        for (var be : nodes.keySet()) ids.put(be, ids.size());
        var edges = new ListTag();
        var registries = session.level().registryAccess();
        for (var be : nodes.keySet()) {
            int a = ids.get(be);
            if (be instanceof CableEndpointBlockEntity cable) {
                for (var link : cable.links()) {
                    var other = cable.remote(link);
                    var b = ids.get(other);
                    if (b == null || a >= b || other.links().stream().noneMatch(back -> other.remote(back) == cable)) continue;
                    var edge = edge(a, b, cable.spoolLayer(), link.seat());
                    edge.put("item", link.cable().saveOptional(registries));
                    edge.putDouble("strung", link.strungAt());
                    edge.putDouble("slack", link.slack());
                    edges.add(edge);
                }
            } else if (be instanceof HoseConnectorBlockEntity hose) {
                for (int port = 0; port < 8; port++) {
                    var link = hose.link(port);
                    if (link == null || !link.origin()) continue;
                    var remote = VirtualHoseConnectors.findLinked(hose, link);
                    var b = ids.get(remote);
                    if (b == null || remote.link(link.port()) == null || remote.link(link.port()).port() != port) continue;
                    var edge = edge(a, b, port, link.port());
                    edge.putBoolean("hose", true);
                    edge.put("item", link.hoseItem().saveOptional(registries));
                    edges.add(edge);
                }
            }
        }
        if (!edges.isEmpty()) data.put("edges", edges);
    }

    private static CompoundTag edge(int a, int b, int from, int to) {
        var edge = new CompoundTag();
        edge.putInt("a", a);
        edge.putInt("b", b);
        edge.putInt("from", from);
        edge.putInt("to", to);
        return edge;
    }

    static void restore(BlueprintPlaceSession session, Map<Integer, Target> targets, CompoundTag data) {
        var level = session.level();
        var endpoints = new HashMap<Integer, BlockEntity>();
        targets.forEach((id, target) -> endpoints.put(id, target.resolve(level)));
        var adjacency = new HashMap<BlockEntity, CompoundTag>();
        for (Tag value : data.getList("edges", Tag.TAG_COMPOUND)) {
            var edge = (CompoundTag) value;
            int a = edge.getInt("a"), b = edge.getInt("b");
            var first = endpoints.get(a);
            var second = endpoints.get(b);
            if (first == null || second == null || first == second) continue;
            boolean hose = edge.getBoolean("hose");
            if (hose ? !(first instanceof HoseConnectorBlockEntity && second instanceof HoseConnectorBlockEntity)
                    : !(first instanceof CableEndpointBlockEntity && second instanceof CableEndpointBlockEntity)) continue;
            append(adjacency.computeIfAbsent(first, k -> new CompoundTag()), targets.get(b), edge, true, level);
            append(adjacency.computeIfAbsent(second, k -> new CompoundTag()), targets.get(a), edge, false, level);
        }
        // Both native restore methods replace all links. Submit one complete list per endpoint.
        adjacency.forEach((be, links) -> {
            if (be instanceof CableEndpointBlockEntity cable) cable.restoreSchematicLinks(links, level.registryAccess());
            if (be instanceof HoseConnectorBlockEntity hose) hose.restoreSchematicLinks(links, level.registryAccess());
        });
    }

    private static void append(CompoundTag links, Target remote, CompoundTag edge, boolean origin, ServerLevel level) {
        int localPort = edge.getInt(origin ? "from" : "to");
        int remotePort = edge.getInt(origin ? "to" : "from");
        if (edge.getBoolean("hose")) {
            links.putBoolean("HasHose" + localPort, true);
            links.putLong("HosePos" + localPort, remote.pos.asLong());
            links.putUUID("HoseSpace" + localPort, remote.space);
            links.putInt("HosePort" + localPort, remotePort);
            links.putBoolean("HoseOrigin" + localPort, origin);
            links.putLong("HoseConnectedAt" + localPort, Math.max(0, level.getGameTime() - 80));
            links.put("HoseItem" + localPort, edge.getCompound("item").copy());
        } else {
            var wire = new CompoundTag();
            wire.putLong("Pos", remote.pos.asLong());
            wire.putUUID("Space", remote.space);
            wire.putInt("Seat", remotePort);
            wire.putDouble("Slack", edge.getDouble("slack"));
            wire.putDouble("Strung", edge.getDouble("strung"));
            wire.put("Item", edge.getCompound("item").copy());
            var list = links.getList("CableLinks", Tag.TAG_COMPOUND);
            list.add(wire);
            links.put("CableLinks", list);
        }
    }
}
