package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelConnection;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelPosition;
import com.simibubi.create.content.redstone.displayLink.ClickToLinkBlockItem.ClickToLinkData;
import net.createmod.catnip.codecs.CatnipCodecUtils;
import net.minecraft.world.level.Level;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockPlaceContext;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockSaveContext;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintBlockMapper;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** Display links can also be gauge endpoints, so both kinds of references share one mapper. */
final class CreateLinkMapper implements SableBlueprintBlockMapper {
    private static final String REF = "sable_schematic_api:link_target";
    private static final String CLICK = "create:click_to_link_data";
    private static final List<String> PANELS = List.of("top_left", "top_right", "bottom_left", "bottom_right");
    private static final List<String> INPUTS = List.of("TargetedBy", "TargetedByLinks", "TargetedByExtra");

    @Override
    public @Nullable CompoundTag save(BlueprintBlockSaveContext context, @Nullable CompoundTag tag) {
        if (tag == null) return null;
        capture(tag, context.storagePos(), context::blockRef);
        return tag;
    }

    @Override
    public void beforeLoadBlockEntity(BlueprintBlockPlaceContext context, CompoundTag tag) {
        restore(tag, context.storagePos(), context.level().dimension().location().toString(), context::mapBlock);
    }

    static void capture(CompoundTag tag, BlockPos source, Function<BlockPos, Optional<BlueprintBlockRef>> lookup) {
        // Create uses the offset at runtime. The item component can still contain an older selection.
        NbtUtils.readBlockPos(tag, "TargetOffset").ifPresent(offset -> {
            var target = lookup.apply(source.offset(offset));
            if (target.isPresent()) {
                tag.put(REF, BlueprintRefTags.write(target.get()));
            } else {
                disconnectDisplay(tag);
            }
        });
        visitGauges(tag, (position, key) -> {
            var target = NbtUtils.readBlockPos(position, key).flatMap(lookup);
            target.ifPresent(ref -> position.put(REF, BlueprintRefTags.write(ref)));
            return target.isPresent();
        });
    }

    static void restore(CompoundTag tag, BlockPos source, String dimension, Function<BlueprintBlockRef, BlockPos> map) {
        if (tag.contains(REF)) {
            var target = resolve(tag, map);
            if (target == null) {
                disconnectDisplay(tag);
            } else {
                tag.put("TargetOffset", NbtUtils.writeBlockPos(target.subtract(source)));
                if (tag.contains("TargetDimension")) tag.putString("TargetDimension", dimension);
                var components = tag.getCompound("components");
                if (components.contains(CLICK, Tag.TAG_COMPOUND)) {
                    var click = components.getCompound(CLICK);
                    click.put("selected_pos", NbtUtils.writeBlockPos(target));
                    click.putString("selected_dim", dimension);
                }
            }
        }
        visitGauges(tag, (position, key) -> {
            if (!position.contains(REF)) return true; // Legacy blueprint
            var target = resolve(position, map);
            if (target == null) return false;
            position.put(key, NbtUtils.writeBlockPos(target));
            return true;
        });
    }

    /** Keep the mapper's local references, not the old absolute positions or the whole source tag. */
    static void preserveForSurvival(CompoundTag source, CompoundTag safe) {
        if (source.contains("TargetOffset") || safe.contains("TargetOffset") || source.contains(REF)) {
            disconnectDisplay(safe);
        }
        safe.remove(REF);
        if (copyReference(source, safe)) {
            if (source.contains("TargetDimension")) safe.putString("TargetDimension", "");
            if (source.getCompound("components").contains(CLICK, Tag.TAG_COMPOUND)) {
                var components = safe.getCompound("components");
                components.put(CLICK, CatnipCodecUtils.encode(ClickToLinkData.CODEC,
                        new ClickToLinkData(BlockPos.ZERO, Level.OVERWORLD.location())).orElseThrow());
                safe.put("components", components);
            }
        }
        copyList(source, safe, "LinkedGauges", false);
        for (String slot : PANELS) {
            if (!safe.contains(slot, Tag.TAG_COMPOUND)) continue;
            var from = source.getCompound(slot);
            var to = safe.getCompound(slot);
            copyList(from, to, "Targeting", false);
            for (String key : INPUTS) copyList(from, to, key, true);
            to.remove(REF);
            to.remove("PairPos");
            to.remove("PairSlot");
            if (from.contains("PairPos") && from.contains("PairSlot", Tag.TAG_INT)
                    && from.getInt("PairSlot") >= 0 && from.getInt("PairSlot") < PANELS.size() && copyReference(from, to)) {
                to.put("PairPos", NbtUtils.writeBlockPos(BlockPos.ZERO));
                to.putInt("PairSlot", from.getInt("PairSlot"));
            }
        }
    }

    private static boolean copyReference(CompoundTag source, CompoundTag safe) {
        var ref = BlueprintRefTags.read(source, REF);
        if (ref.isEmpty()) return false;
        var tag = BlueprintRefTags.write(ref.get());
        if (!tag.equals(source.get(REF))) return false;
        safe.put(REF, tag);
        return true;
    }

    private static void copyList(CompoundTag source, CompoundTag safe, String key, boolean nested) {
        safe.remove(key);
        if (!(source.get(key) instanceof net.minecraft.nbt.ListTag list) || list.isEmpty()) return;
        var result = new net.minecraft.nbt.ListTag();
        for (var item : list) {
            if (!(item instanceof CompoundTag entry)) continue;
            var position = nested ? entry.getCompound("position") : entry;
            if (!position.contains(REF)) continue;
            var encoded = nested ? normalize(FactoryPanelConnection.CODEC, entry) : normalize(FactoryPanelPosition.CODEC, entry);
            if (encoded == null) continue;
            var output = nested ? encoded.getCompound("position") : encoded;
            if (!copyReference(position, output)) continue;
            output.put("pos", NbtUtils.writeBlockPos(BlockPos.ZERO));
            result.add(encoded);
        }
        if (!result.isEmpty()) safe.put(key, result);
    }

    private static <T> @Nullable CompoundTag normalize(com.mojang.serialization.Codec<T> codec, CompoundTag entry) {
        return (CompoundTag) CatnipCodecUtils.decode(codec, entry).flatMap(value -> CatnipCodecUtils.encode(codec, value)).orElse(null);
    }

    private static @Nullable BlockPos resolve(CompoundTag tag, Function<BlueprintBlockRef, BlockPos> map) {
        var ref = BlueprintRefTags.read(tag, REF);
        tag.remove(REF);
        return ref.map(map).orElse(null);
    }

    private static void disconnectDisplay(CompoundTag tag) {
        tag.put("TargetOffset", NbtUtils.writeBlockPos(BlockPos.ZERO));
        tag.remove("TargetDimension");
        tag.getCompound("components").remove(CLICK);
    }

    private static void visitGauges(CompoundTag tag, PositionVisitor visitor) {
        visitList(tag, "LinkedGauges", false, visitor);
        for (String slot : PANELS) {
            if (!tag.contains(slot, Tag.TAG_COMPOUND)) continue;
            var panel = tag.getCompound(slot);
            visitList(panel, "Targeting", false, visitor);
            for (String key : INPUTS) visitList(panel, key, true, visitor);
            if (panel.contains("PairPos") && !visitor.keep(panel, "PairPos")) {
                panel.remove("PairPos");
                panel.remove("PairSlot");
            }
        }
    }

    private static void visitList(CompoundTag parent, String key, boolean nested, PositionVisitor visitor) {
        var entries = parent.getList(key, Tag.TAG_COMPOUND);
        for (int i = entries.size() - 1; i >= 0; i--) {
            var entry = entries.getCompound(i);
            var position = nested ? entry.getCompound("position") : entry;
            if (!visitor.keep(position, "pos")) entries.remove(i);
        }
    }

    private interface PositionVisitor {
        boolean keep(CompoundTag position, String key);
    }
}
