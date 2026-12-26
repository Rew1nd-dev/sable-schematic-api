// Adapted from Sable SafeNBT 0.1.9, MechanicalParts and Costs (MIT).
// Copyright (c) 2026 Sable SafeNBT contributors. See LICENSE.md.
package dev.rew1nd.sableschematicapi.survival;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostLine;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Per-film ownership only. The existing Simulated mappers and events restore the connections. */
final class FilmMechanicalParts {
    static final String BEARINGS = "sable_schematic_api:simulated/swivel_bearing";
    static final String GOAL = "sable_schematic_api:spring_goal_ref";
    private static final String DISCONNECT = "sable_schematic_api:swivel_bearing_disconnect";

    enum Kind {
        BEARING("swivel_bearing", false), PLATE("swivel_bearing_link_block", true),
        SPRING("spring", true), DOCK("docking_connector", false), PAIRED("paired_docking_connector", true);
        final ResourceLocation id;
        final boolean auxiliary;
        Kind(String path, boolean auxiliary) {
            this.id = ResourceLocation.fromNamespaceAndPath("simulated", path);
            this.auxiliary = auxiliary;
        }
    }

    private static final Map<ResourceLocation, Kind> IDS = new HashMap<>();
    static { for (Kind k : Kind.values()) IDS.put(k.id, k); }

    static Kind kind(BlockState state) {
        return IDS.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    private record End(Kind kind, Direction facing, boolean active, UUID body, BlueprintBlockRef partner) {}
    private final Map<BlueprintBlockRef, End> ends = new HashMap<>();

    static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid or incomplete survival film connection.");
    }

    static BlueprintBlockRef reference(CompoundTag root, String key) {
        var target = BlueprintRefTags.read(root, key).orElseThrow(FilmMechanicalParts::invalid);
        if (!BlueprintRefTags.write(target).equals(root.get(key))) throw invalid();
        return target;
    }

    static boolean springController(CompoundTag tag) {
        if (tag == null || !(tag.get("Controller") instanceof ByteTag value)
                || (value.getAsByte() & ~1) != 0) throw invalid();
        return value.getAsByte() == 1;
    }

    void record(Kind kind, BlueprintBuildBlockPayload payload) {
        var state = payload.state();
        var ref = payload.ref();
        var safe = payload.effectiveBlockEntityTag();
        if (safe != null && safe.contains("id") && !kind.id.toString().equals(safe.getString("id"))) throw invalid();
        if (!state.hasProperty(BlockStateProperties.FACING)) throw invalid();
        Direction facing = state.getValue(BlockStateProperties.FACING);
        boolean active = false;
        BlueprintBlockRef partner = null;
        switch (kind) {
            case SPRING -> {
                active = springController(safe);
                if (!safe.contains("DesiredLength", Tag.TAG_ANY_NUMERIC)) throw invalid();
                double length = safe.getDouble("DesiredLength");
                if (!Double.isFinite(length) || length < 1 || length > 9) throw invalid();
                partner = reference(safe, GOAL);
                if (partner.subLevelId() != ref.subLevelId()
                        && !safe.getBoolean("sable_schematic_api:spring_goal_has_sub_level")) throw invalid();
            }
            case BEARING -> {
                var property = state.getBlock().getStateDefinition().getProperty("assembled");
                active = property != null && Boolean.TRUE.equals(state.getValue(property))
                        && (safe == null || !safe.getBoolean(DISCONNECT));
                if (active && safe == null) throw invalid();
            }
            case PLATE -> { if (safe == null) throw invalid(); }
            case DOCK -> active = state.getValue(BlockStateProperties.POWERED);
            case PAIRED -> partner = new BlueprintBlockRef(ref.subLevelId(), ref.localPos().relative(facing));
        }
        add(ref, kind, facing, active, payload.subLevel().sourceUuid(), partner);
    }

    void add(BlueprintBlockRef ref, Kind kind, Direction facing, boolean active, UUID body, BlueprintBlockRef partner) {
        var end = new End(kind, facing, active, body, partner);
        if (ends.putIfAbsent(ref, end) != null) throw invalid();
    }

    void verify(CompoundTag extra) {
        Set<BlueprintBlockRef> plates = new HashSet<>(), parents = new HashSet<>();
        if (extra.contains(BEARINGS)) {
            if (!extra.contains(BEARINGS, Tag.TAG_COMPOUND)) throw invalid();
            for (Tag tag : SurvivalFilmBlocks.entries(extra.getCompound(BEARINGS), "links")) {
                var link = (CompoundTag) tag;
                var parent = reference(link, "bearing_ref");
                var plate = reference(link, "plate_ref");
                End a = ends.get(parent), b = ends.get(plate);
                if (a == null || a.kind != Kind.BEARING || !a.active || b == null || b.kind != Kind.PLATE
                        || parent.subLevelId() == plate.subLevelId() || a.body.equals(b.body)
                        || !link.hasUUID("attached_sub_level_uuid") || !b.body.equals(link.getUUID("attached_sub_level_uuid"))
                        || !parents.add(parent) || !plates.add(plate)) throw invalid();
            }
        }
        ends.forEach((ref, end) -> {
            switch (end.kind) {
                case BEARING -> { if (end.active && !parents.contains(ref)) throw invalid(); }
                case PLATE -> { if (!plates.contains(ref)) throw invalid(); }
                case SPRING -> {
                    End other = ends.get(end.partner);
                    if (other == null || other.kind != Kind.SPRING || !ref.equals(other.partner)
                            || other.active == end.active) throw invalid();
                }
                case PAIRED -> {
                    End owner = ends.get(end.partner);
                    if (owner == null || owner.kind != Kind.DOCK || !owner.active || owner.facing != end.facing.getOpposite()
                            || !end.body.equals(owner.body)) throw invalid();
                }
                default -> { } // Unpaired main blocks retain their normal cost.
            }
        });
    }

    static boolean paysSpring(BlueprintBlockRef here, BlueprintBlockRef there) {
        if (here.equals(there)) throw invalid();
        int order = Integer.compare(here.subLevelId(), there.subLevelId());
        return order != 0 ? order < 0 : here.localPos().compareTo(there.localPos()) < 0;
    }

    static CostQuote cost(Kind kind, BlueprintBuildBlockPayload payload) {
        if (payload.block() == null || payload.subLevel() == null) throw invalid();
        if (kind != Kind.SPRING) return CostQuote.empty(CostTiming.IMMEDIATE_BLOCK);
        var tag = payload.effectiveBlockEntityTag();
        if (tag == null) throw invalid();
        if (!paysSpring(payload.ref(), reference(tag, GOAL))) return CostQuote.empty(CostTiming.COMMIT);
        var item = BuiltInRegistries.ITEM.getOptional(Kind.SPRING.id).orElseThrow(FilmMechanicalParts::invalid);
        if (item == Items.AIR) throw invalid();
        var stack = new ItemStack(item);
        return CostQuote.of(new CostLine(kind.id, stack, stack.getHoverName()), CostTiming.COMMIT);
    }
}
