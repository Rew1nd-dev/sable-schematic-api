package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.api.blueprint.*;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

// No Aviate class references: called by Create's existing entity mapper.
public final class ContraptionBearingTarget {
    private static final String TARGET = "sable_schematic_api:aviate_target";

    private ContraptionBearingTarget() {}

    public static void capture(BlueprintSaveSession session, int owner, CompoundTag contraption) {
        if (!contraption.contains("AviateBearingPos", Tag.TAG_LONG)) return;
        var pos = BlockPos.of(contraption.getLong("AviateBearingPos"));
        Integer id = contraption.hasUUID("AviateBearingSpace")
                ? session.blueprintId(contraption.getUUID("AviateBearingSpace")) : Integer.valueOf(owner);
        contraption.remove("AviateBearingPos");
        contraption.remove("AviateBearingSpace");
        if (id == null) return;
        for (var frame : session.frames()) {
            if (frame.blueprintId() == id) {
                contraption.put(TARGET, BlueprintRefTags.write(new BlueprintBlockRef(id, frame.toLocal(pos))));
                break;
            }
        }
    }

    public static void restore(BlueprintPlaceSession session, CompoundTag contraption) {
        var ref = BlueprintRefTags.read(contraption, TARGET).orElse(null);
        contraption.remove(TARGET);
        if (ref == null) return;
        var body = session.placedSubLevel(ref.subLevelId());
        var pos = session.mapBlock(ref);
        if (body != null && pos != null) {
            contraption.putLong("AviateBearingPos", pos.asLong());
            contraption.putUUID("AviateBearingSpace", body.getUniqueId());
        }
    }
}
