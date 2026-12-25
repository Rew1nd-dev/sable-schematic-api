// Adapted from Sable SafeNBT 0.1.9 (MIT). Copyright (c) 2026 Sable SafeNBT contributors.
package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlock.PanelSlot;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelConnection;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelPosition;
import com.simibubi.create.content.redstone.displayLink.ClickToLinkBlockItem.ClickToLinkData;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintBlockMapper;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.BlockData;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.SubLevelData;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtPolicyTags;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import net.createmod.catnip.codecs.CatnipCodecUtils;
import net.createmod.catnip.components.ComponentProcessors;
import net.createmod.catnip.nbt.NBTHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;

/** Only bridge data omitted by Create's safe writer. Photomancy owns all placement transforms. */
final class GaugeLinks {
    static final String REF = "sable_schematic_api:link_target";
    private static final String CLICK = "create:click_to_link_data";
    private static final PanelSlot[] SLOTS = PanelSlot.values();
    private static final List<String> INPUTS = List.of("TargetedBy", "TargetedByLinks", "TargetedByExtra");
    private static final Comparator<BlockPos> XYZ = Comparator.<BlockPos>comparingInt(BlockPos::getX)
            .thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);
    private final Map<Integer, SubLevelData> bodies = new HashMap<>();
    private final Map<Integer, List<BlockData>> checkedOrder = new HashMap<>();
    private final BlueprintBuildProgress progress;

    GaugeLinks(List<SubLevelData> source, BlueprintBuildProgress progress) {
        for (var body : source) {
            if (bodies.putIfAbsent(body.id(), body) != null) throw MapperLinks.invalid();
        }
        this.progress = progress;
    }

    static boolean handles(SableBlueprintBlockMapper mapper, String typeId) {
        if (!(mapper instanceof CreateLinkMapper)) return false;
        return switch (typeId) {
            case "create:factory_panel", "create:display_link", "create:redstone_link",
                 "extra_gauges:integer_selector", "extra_gauges:display_collector", "extra_gauges:linked_control",
                 "extra_gauges:linked_lever", "extra_gauges:redstone_port", "extra_gauges:rose_quartz_port" -> true;
            default -> false;
        };
    }

    void project(String id, CompoundTag raw, CompoundTag safe, BlockEntity entity, HolderLookup.Provider registries) {
        safe.remove(REF);
        safe.remove("TargetOffset");
        safe.remove("TargetDimension");
        if (safe.get("components") instanceof CompoundTag data) {
            data.remove(CLICK);
            if (data.isEmpty()) safe.remove("components");
        }
        if ((id.equals("create:display_link") || id.equals("extra_gauges:display_collector")) && bind(raw, safe)) {
            if (raw.contains("TargetDimension")) safe.putString("TargetDimension", "");
            if (raw.get("components") instanceof CompoundTag data && data.contains(CLICK, Tag.TAG_COMPOUND)) {
                // A valid inert value is needed when the upstream quote loads a detached BE before mapping.
                var components = safe.getCompound("components");
                components.put(CLICK, CatnipCodecUtils.encode(ClickToLinkData.CODEC,
                        new ClickToLinkData(BlockPos.ZERO, Level.OVERWORLD.location())).orElseThrow(MapperLinks::invalid));
                safe.put("components", components);
            }
        }
        connections(raw, safe, "LinkedGauges", false);
        if (!id.equals("create:factory_panel") || !(entity instanceof FactoryPanelBlockEntity panel)) return;
        safe.putBoolean("Restocker", panel.restocker);
        for (var slot : SLOTS) {
            String name = slot.getSerializedName();
            if (!safe.contains(name, Tag.TAG_COMPOUND)) continue; // Never activate a slot omitted by Create.
            var out = safe.getCompound(name);
            var in = raw.getCompound(name);
            var behaviour = panel.panels.get(slot);
            if (behaviour == null || !behaviour.isActive()) {
                safe.remove(name);
                continue;
            }
            // Create constructs a random network on missing Freq. Do not freeze it as a new user setting.
            if (!in.hasUUID("Freq")) out.remove("Freq");
            out.remove("Craft");
            out.remove("extra_gauges$CraftWidth");
            if (!behaviour.activeCraftingArrangement.isEmpty()) {
                var recipe = behaviour.activeCraftingArrangement.stream()
                        .map(ComponentProcessors::withUnsafeComponentsDiscarded).toList();
                out.put("Craft", NBTHelper.writeItemList(recipe, registries));
                int width = in.getInt("extra_gauges$CraftWidth");
                if (width > 0 && width <= recipe.size()) out.putInt("extra_gauges$CraftWidth", width);
            }
            if (in.contains("RecipeOutput", Tag.TAG_INT) && behaviour.recipeOutput > 0)
                out.putInt("RecipeOutput", behaviour.recipeOutput);
            if (in.contains("PromiseClearingInterval", Tag.TAG_INT))
                out.putInt("PromiseClearingInterval", behaviour.promiseClearingInterval);
            connections(in, out, "Targeting", false);
            for (String key : INPUTS) connections(in, out, key, true);
            out.remove("PairPos"); out.remove("PairSlot"); out.remove(REF);
            int pair = in.getInt("PairSlot");
            if (in.contains("PairPos") && in.contains("PairSlot", Tag.TAG_INT) && pair >= 0 && pair < SLOTS.length && bind(in, out)) {
                out.put("PairPos", NbtUtils.writeBlockPos(BlockPos.ZERO));
                out.putInt("PairSlot", pair);
            }
        }
    }

    private void connections(CompoundTag raw, CompoundTag safe, String key, boolean nested) {
        safe.remove(key);
        if (!(raw.get(key) instanceof ListTag entries) || entries.isEmpty()) return;
        var result = new ListTag();
        for (var entry : entries) {
            if (!(entry instanceof CompoundTag item)) continue;
            var source = nested ? item.getCompound("position") : item;
            if (!source.contains(REF)) continue;
            // Create's own codecs validate slot, amount and bend and discard unrelated fields.
            var normalized = nested ? normalize(FactoryPanelConnection.CODEC, item) : normalize(FactoryPanelPosition.CODEC, item);
            if (normalized == null) continue;
            var pos = nested ? normalized.getCompound("position") : normalized;
            if (!bind(source, pos)) continue;
            pos.put("pos", NbtUtils.writeBlockPos(BlockPos.ZERO));
            result.add(normalized);
        }
        if (!result.isEmpty()) safe.put(key, result);
    }

    private static <T> CompoundTag normalize(com.mojang.serialization.Codec<T> codec, CompoundTag input) {
        return (CompoundTag) CatnipCodecUtils.decode(codec, input).flatMap(v -> CatnipCodecUtils.encode(codec, v)).orElse(null);
    }

    private boolean bind(CompoundTag source, CompoundTag out) {
        if (!source.contains(REF)) return false;
        var target = BlueprintRefTags.read(source, REF).orElse(null);
        if (target == null) return false;
        var canonical = BlueprintRefTags.write(target);
        if (!canonical.equals(source.get(REF))) return false;
        var body = bodies.get(target.subLevelId());
        if (body == null) return false;
        var at = target.localPos();
        var b = body.localBounds();
        if (at.getX() < b.minX() || at.getX() > b.maxX() || at.getY() < b.minY() || at.getY() > b.maxY()
                || at.getZ() < b.minZ() || at.getZ() > b.maxZ()) return false;
        // Photomancy exports in x/y/z order. Only check for nonstandard ordering on a search miss.
        List<BlockData> checked = checkedOrder.get(body.id());
        var block = find(checked == null ? body.blocks() : checked, at);
        if (block == null && checked == null) {
            var ordered = ordered(body.blocks());
            checkedOrder.put(body.id(), ordered);
            if (ordered != body.blocks()) block = find(ordered, at);
        }
        if (block == null || !body.isPaletteAvailable(block.paletteId())) return false;
        var state = body.blockPalette().get(block.paletteId());
        if (state.isAir() || state.is(BlueprintNbtPolicyTags.BUILD_DENIED)
                || (progress != null && progress.isBlockSkipped(body.id(), at))) return false;
        out.put(REF, canonical);
        return true;
    }

    private static List<BlockData> ordered(List<BlockData> blocks) {
        for (int i = 1; i < blocks.size(); i++) {
            if (XYZ.compare(blocks.get(i - 1).localPos(), blocks.get(i).localPos()) <= 0) continue;
            var copy = new ArrayList<>(blocks);
            copy.sort(Comparator.comparing(BlockData::localPos, XYZ));
            return copy;
        }
        return blocks;
    }

    private static BlockData find(List<BlockData> blocks, BlockPos at) {
        int lo = 0, hi = blocks.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            var block = blocks.get(mid);
            int cmp = XYZ.compare(block.localPos(), at);
            if (cmp < 0) lo = mid + 1;
            else if (cmp > 0) hi = mid - 1;
            else return block;
        }
        return null;
    }
}
