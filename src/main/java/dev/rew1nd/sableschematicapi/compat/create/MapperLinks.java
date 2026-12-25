// Adapted from Sable SafeNBT 0.1.9 (MIT). Copyright (c) 2026 Sable SafeNBT contributors.
package dev.rew1nd.sableschematicapi.compat.create;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintBlockMapper;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.SubLevelData;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Photomancy 1.0.x has no field introspection. Only pass canonical local references to its mappers. */
final class MapperLinks {
    private static final String NS = "sable_schematic_api:";
    private static final String SPRING = NS + "spring_goal_ref", JOINT = NS + "universal_joint_link_ref";
    private static final String HAS_BODY = NS + "spring_goal_has_sub_level", DISCONNECT = NS + "swivel_bearing_disconnect";
    private static final String COMPAT = "dev.rew1nd.sableschematicapi.compat.";
    private record Link(String key, BlueprintBlockRef target) {}
    private final Map<BlueprintBlockRef, Link> links = new HashMap<>();
    private final List<SubLevelData> bodies;
    private final BlueprintBuildProgress progress;
    private GaugeLinks gauges;
    MapperLinks(List<SubLevelData> bodies, BlueprintBuildProgress progress) {
        this.bodies = bodies;
        this.progress = progress;
    }

    GaugeLinks gauges() {
        if (gauges == null) gauges = new GaugeLinks(bodies, progress);
        return gauges;
    }

    static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid survival blueprint mapper data.");
    }

    void merge(SableBlueprintBlockMapper mapper, BlueprintBlockRef source, CompoundTag raw, CompoundTag safe) {
        if (mapper == null) return;
        mergeKnown(mapper.getClass().getName(), source, raw, safe);
    }

    void mergeKnown(String implementation, BlueprintBlockRef source, CompoundTag raw, CompoundTag safe) {
        switch (implementation) {
            case COMPAT + "simulated.SpringBlueprintMapper" -> {
                safe.remove("Goal");
                safe.remove("GoalSubLevel");
                if (link(SPRING, source, raw, safe)) copyFlag(raw, safe, HAS_BODY);
            }
            case COMPAT + "universalJoint.UniversalJointBlueprintMapper" -> {
                safe.remove("LinkedPos");
                safe.remove("LinkedSubLevel");
                link(JOINT, source, raw, safe);
            }
            case COMPAT + "simulated.SwivelBearingBlueprintMapper" -> {
                safe.remove("SubLevelID");
                safe.remove("SwivelPlate");
                safe.remove("ParentPos");
                safe.remove("parent");
                safe.remove("ParentSubLevelId");
                copyFlag(raw, safe, DISCONNECT);
            }
            case COMPAT + "simulated.RopeStrandBlueprintMapper" -> {
                safe.remove("OwnStrand");
                safe.remove("HasRopeAttached");
                safe.remove("Strand");
            }
            // Rope and wire topology is restored through upstream sidecar events.
            case COMPAT + "drivebywire.DriveByWireBackupBlockMapper", COMPAT + "aviate.EndpointMapper" -> { }
            default -> { } // Unknown mappers still receive callbacks, not a blanket raw NBT exemption.
        }
    }

    private static void copyFlag(CompoundTag raw, CompoundTag safe, String key) {
        if (raw.contains(key, Tag.TAG_BYTE)) safe.putBoolean(key, raw.getBoolean(key));
    }

    private boolean link(String key, BlueprintBlockRef source, CompoundTag raw, CompoundTag safe) {
        if (!raw.contains(key)) return false;
        var target = BlueprintRefTags.read(raw, key).orElseThrow(MapperLinks::invalid);
        if (source.equals(target) || !BlueprintRefTags.write(target).equals(raw.get(key))) throw invalid();
        if (key.equals(SPRING) && source.subLevelId() != target.subLevelId() && !raw.getBoolean(HAS_BODY)) throw invalid();
        var link = new Link(key, target);
        var previous = links.putIfAbsent(source, link);
        if (previous != null) throw invalid();
        safe.put(key, BlueprintRefTags.write(target));
        return true;
    }

    void verify() {
        links.forEach((from, link) -> {
            var back = links.get(link.target());
            if (back == null || !back.key().equals(link.key()) || !back.target().equals(from)) throw invalid();
        });
    }
}
