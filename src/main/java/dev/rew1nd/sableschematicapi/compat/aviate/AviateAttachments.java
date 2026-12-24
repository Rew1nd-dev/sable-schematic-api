package dev.rew1nd.sableschematicapi.compat.aviate;

import com.cappe.aviate.compat.rfe.AircraftGuns;
import com.cappe.aviate.compat.rfe.GunMounts;
import com.cappe.aviate.content.CopycatWeight;
import com.cappe.aviate.content.paint.PaintData;
import com.cappe.aviate.content.paint.Painting;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintSaveSession;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEvent;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import java.util.HashMap;
import java.util.HashSet;

final class AviateAttachments implements SableBlueprintEvent {
    @Override
    public ResourceLocation id() {
        return SableSchematicApi.id("aviate/attachments");
    }

    @Override
    public void onSaveAfterBlocks(BlueprintSaveSession session, CompoundTag data) {
        var mounts = new HashMap<BlockPos, ListTag>();
        if (AircraftGuns.installed()) {
            for (var frame : session.frames()) {
                var box = frame.storageBounds();
                var min = new BlockPos(box.minX(), box.minY(), box.minZ());
                var max = new BlockPos(box.maxX(), box.maxY(), box.maxZ());
                var entries = GunMounts.collectIn(session.level(), min, max);
                for (int i = 0; i < entries.size(); i++) {
                    var entry = entries.getCompound(i);
                    mounts.put(min.offset(BlockPos.of(entry.getLong("Rel"))), unloadedMounts(entry));
                }
            }
        }
        var list = new ListTag();
        for (var block : session.savedBlocks().blocks()) {
            var paint = Painting.paintAt(session.level(), block.storagePos());
            var guns = mounts.get(block.storagePos());
            if ((paint == null || paint.isEmpty()) && guns == null) continue;
            var entry = new CompoundTag();
            entry.put("host", BlueprintRefTags.write(block.ref()));
            if (paint != null && !paint.isEmpty()) entry.put("paint", paint.save());
            if (guns != null) entry.put("Mounts", guns);
            list.add(entry);
        }
        if (!list.isEmpty()) data.put("entries", list);
    }

    static ListTag unloadedMounts(CompoundTag entry) {
        var mounts = entry.getList("Mounts", Tag.TAG_COMPOUND).copy();
        for (int i = 0; i < mounts.size(); i++) mounts.getCompound(i).remove("ammo");
        return mounts;
    }

    @Override
    public void onPlaceAfterBlocks(BlueprintPlaceSession session, CompoundTag data) {
        // Block placement counted the default mass before the BE supplied its Aviate multiplier.
        var weighted = new HashSet<ServerSubLevel>();
        for (var block : session.placedBlocks().blocks()) {
            var be = block.blockEntity();
            if (be != null && !be.isRemoved() && be.getPersistentData().contains(CopycatWeight.KEY, Tag.TAG_ANY_NUMERIC)) {
                weighted.add(block.placedSubLevel());
            }
        }
        for (var body : weighted) {
            body.getPlot().updateBoundingBox();
            body.buildMassTracker();
            // Both placers merge contraption mass and notify physics during FINALIZE.
        }
    }

    @Override
    public void onPlaceAfterBlockEntities(BlueprintPlaceSession session, CompoundTag data) {
        var list = data.getList("entries", Tag.TAG_COMPOUND);
        if (list.isEmpty()) return;
        var entries = new HashMap<BlueprintBlockRef, CompoundTag>();
        for (int i = 0; i < list.size(); i++) {
            var entry = list.getCompound(i);
            BlueprintRefTags.read(entry, "host").ifPresent(ref -> entries.put(ref, entry));
        }
        var mounts = new ListTag();
        for (var block : session.placedBlocks().blocks()) {
            var entry = entries.get(block.ref());
            if (entry == null) continue;
            if (entry.contains("paint", Tag.TAG_COMPOUND)) {
                Painting.put(session.level(), block.storagePos(), PaintData.BlockPaint.load(entry.getCompound("paint")));
            }
            if (entry.contains("Mounts", Tag.TAG_LIST) && AircraftGuns.installed()) {
                var target = new CompoundTag();
                target.putLong("Rel", block.storagePos().asLong());
                target.put("Mounts", unloadedMounts(entry));
                mounts.add(target);
            }
        }
        // Rotation is already carried by the plot pose; the mount stays in local block axes.
        if (!mounts.isEmpty()) GunMounts.placeFromSchematic(session.level(), mounts, p -> p, Rotation.NONE, Mirror.NONE);
    }
}
