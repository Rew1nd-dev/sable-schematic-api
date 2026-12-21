package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.content.VirtualCableSpools;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class AviateReferences implements SableBlueprintBlockMapper {
    private static final String PREFIX = "sable_schematic_api:aviate/";
    private static final String LINKS = "create_aviate_links";
    private static final String LINK = "create_aviate_link";
    private static final String SOURCES = "create_aviate_sources";

    @Override
    public CompoundTag save(BlueprintBlockSaveContext context, CompoundTag tag) {
        if (tag == null) return null;
        var copy = tag.copy();
        capture(context.session(), copy);
        return copy;
    }

    @Override
    public void beforeLoadBlockEntity(BlueprintBlockPlaceContext context, CompoundTag tag) {
        restore(context.session(), context.storagePos(), tag);
    }

    static void capture(BlueprintSaveSession session, CompoundTag tag) {
        single(session, tag, "Controller");
        for (String key : List.of("AirframeProxyCells", "SpacerConnections", "CoveredSpacers")) {
            array(session, tag, key);
        }
        for (Tag cover : tag.getList("CopycatSpacerCovers", Tag.TAG_COMPOUND)) {
            single(session, (CompoundTag) cover, "Pos");
        }
        for (Tag value : tag.getList("modules", Tag.TAG_COMPOUND)) {
            var module = (CompoundTag) value;
            if (!module.contains(LINKS) && module.contains(LINK, Tag.TAG_LONG)) {
                module.putLongArray(LINKS, new long[]{module.getLong(LINK)});
            }
            array(session, module, LINKS);
            array(session, module, SOURCES);
            single(session, module, "seat_anchor");
            module.remove(LINK);
            module.remove("create_aviate_link_from");
            module.remove("create_aviate_sources_from");
            if (module.contains(PREFIX + "seat_anchor")) module.remove("origin_panel");
        }
    }

    private static Optional<BlueprintBlockRef> reference(BlueprintSaveSession session, long value) {
        var pos = BlockPos.of(value);
        var ref = session.blockRef(pos);
        if (ref.isPresent()) return ref;
        for (var endpoint : VirtualCableSpools.atCell(session.level(), pos)) {
            var owner = session.blueprintId(endpoint.virtualSpace());
            if (owner == null) continue;
            for (var frame : session.frames()) {
                if (frame.blueprintId() == owner && frame.contains(endpoint.hostBlock())) {
                    return Optional.of(new BlueprintBlockRef(owner, frame.toLocal(pos)));
                }
            }
        }
        return Optional.empty();
    }

    private static void single(BlueprintSaveSession session, CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_LONG)) return;
        reference(session, tag.getLong(key)).ifPresent(ref -> tag.put(PREFIX + key, BlueprintRefTags.write(ref)));
        tag.remove(key);
    }

    private static void array(BlueprintSaveSession session, CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_LONG_ARRAY)) return;
        var refs = new ListTag();
        var values = tag.getLongArray(key);
        var colors = tag.getIntArray("SpacerCoverColors");
        for (int i = 0; i < values.length; i++) {
            var ref = reference(session, values[i]);
            if (ref.isEmpty()) continue;
            var entry = new CompoundTag();
            entry.put("ref", BlueprintRefTags.write(ref.get()));
            if (key.equals("CoveredSpacers")) entry.putInt("color", i < colors.length ? colors[i] : -1);
            refs.add(entry);
        }
        tag.remove(key);
        if (key.equals("CoveredSpacers")) tag.remove("SpacerCoverColors");
        tag.put(PREFIX + key, refs);
    }

    static void restore(BlueprintPlaceSession session, BlockPos pos, CompoundTag tag) {
        resolve(session, tag, "Controller");
        for (String key : List.of("AirframeProxyCells", "SpacerConnections", "CoveredSpacers")) {
            resolveArray(session, tag, key);
        }
        tag.getList("CopycatSpacerCovers", Tag.TAG_COMPOUND).removeIf(value -> {
            var cover = (CompoundTag) value;
            resolve(session, cover, "Pos");
            return !cover.contains("Pos", Tag.TAG_LONG);
        });
        for (Tag value : tag.getList("modules", Tag.TAG_COMPOUND)) {
            var module = (CompoundTag) value;
            if (resolveArray(session, module, LINKS)) {
                module.putLong(LINK, module.getLongArray(LINKS)[0]);
                module.putLong("create_aviate_link_from", pos.asLong());
            }
            if (resolveArray(session, module, SOURCES)) module.putLong("create_aviate_sources_from", pos.asLong());
            if (resolve(session, module, "seat_anchor")) module.putLong("origin_panel", pos.asLong());
        }
    }

    private static boolean resolve(BlueprintPlaceSession session, CompoundTag tag, String key) {
        var pos = BlueprintRefTags.read(tag, PREFIX + key).map(session::mapBlock).orElse(null);
        tag.remove(PREFIX + key);
        if (pos == null) return false;
        tag.putLong(key, pos.asLong());
        return true;
    }

    private static boolean resolveArray(BlueprintPlaceSession session, CompoundTag tag, String key) {
        if (!tag.contains(PREFIX + key)) return false;
        var positions = new ArrayList<Long>();
        var colors = new ArrayList<Integer>();
        for (Tag raw : tag.getList(PREFIX + key, Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            var mapped = BlueprintRefTags.read(entry, "ref").map(session::mapBlock).orElse(null);
            if (mapped == null) continue;
            positions.add(mapped.asLong());
            if (entry.contains("color")) colors.add(entry.getInt("color"));
        }
        tag.remove(PREFIX + key);
        if (positions.isEmpty()) return false;
        tag.putLongArray(key, positions);
        if (!colors.isEmpty()) tag.putIntArray("SpacerCoverColors", colors);
        return true;
    }
}
