// Adapted from Sable SafeNBT 0.1.9, Guard and BlockFilter (MIT).
// Copyright (c) 2026 Sable SafeNBT contributors. See LICENSE.md.
package dev.rew1nd.sableschematicapi.survival;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtLoadMode;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtPolicyTags;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.BlockData;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.SubLevelData;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.rew1nd.sableschematicapi.survival.FilmMechanicalParts.invalid;

/** Per-film selection only. Never exempt unvalidated auxiliaries in the global cost registry. */
@ApiStatus.Internal
public final class SurvivalFilmBlocks {
    private static final ResourceLocation SHAFT = ResourceLocation.fromNamespaceAndPath("create", "powered_shaft");

    private SurvivalFilmBlocks() {}

    private static boolean candidate(BlockState state) {
        return !state.isAir() && !state.is(Blocks.WATER) && !state.is(Blocks.LAVA)
                && state.getBlock().asItem() == Items.AIR
                && !SHAFT.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public static List<SubLevelData> filter(SableBlueprint source) {
        var bodies = source.subLevels();
        var parts = new FilmMechanicalParts();
        Set<BlueprintBlockRef> removed = new HashSet<>();
        Set<Integer> ids = new HashSet<>();
        Set<UUID> uuids = new HashSet<>();
        List<SubLevelData> result = null;
        for (int i = 0; i < bodies.size(); i++) {
            var body = bodies.get(i);
            if (!ids.add(body.id()) || !uuids.add(body.sourceUuid())) throw invalid();
            var palette = body.blockPalette();
            var kinds = new FilmMechanicalParts.Kind[palette.size()];
            var candidates = new boolean[palette.size()];
            boolean inspect = false;
            for (int p = 0; p < palette.size(); p++) {
                var state = palette.get(p);
                kinds[p] = FilmMechanicalParts.kind(state);
                candidates[p] = candidate(state);
                inspect |= kinds[p] != null || candidates[p] || state.is(BlueprintNbtPolicyTags.BUILD_DENIED);
            }
            if (!inspect) continue;

            var seen = new LongOpenHashSet(Math.min(4096, body.blocks().size()));
            List<BlockData> retained = null;
            boolean printable = false;
            for (int j = 0; j < body.blocks().size(); j++) {
                var block = body.blocks().get(j);
                int id = block.paletteId();
                if (!body.isPaletteAvailable(id)) throw invalid();
                var state = palette.get(id);
                if (state.is(BlueprintNbtPolicyTags.BUILD_DENIED)) throw invalid();
                var at = block.localPos();
                long pos = at.asLong();
                if (!seen.add(pos) || BlockPos.getX(pos) != at.getX()
                        || BlockPos.getY(pos) != at.getY() || BlockPos.getZ(pos) != at.getZ()) throw invalid();
                var kind = kinds[id];
                if (kind != null || candidates[id]) {
                    if (kind == FilmMechanicalParts.Kind.SPRING) {
                        // Check raw bytes before a reader can coerce missing/non-binary roles.
                        if (!block.hasBlockEntityData() || block.blockEntityDataId() >= body.blockEntities().size()) throw invalid();
                        FilmMechanicalParts.springController(body.blockEntities().get(block.blockEntityDataId()));
                    }
                    var payload = BlueprintBuildPayloads.resolve(source, body, block);
                    if (payload.nbtDecision().mode() == BlueprintNbtLoadMode.DENY) throw invalid();
                    if (kind != null) {
                        parts.record(kind, payload);
                    } else if (!BlueprintBlockCostRules.hasMaterialRule(payload)) {
                        // A missing item alone cannot prove that an unknown machine is disposable.
                        if (block.hasBlockEntityData() || state.hasBlockEntity()
                                || SableBlueprintMapperRegistry.get(state) != null) throw invalid();
                        if (retained == null) retained = new ArrayList<>(body.blocks().subList(0, j));
                        removed.add(payload.ref());
                        continue;
                    }
                }
                if (retained != null) retained.add(block);
                printable |= !state.isAir();
            }
            if (retained == null) continue;
            if (!printable) throw invalid();
            if (result == null) result = new ArrayList<>(bodies);
            result.set(i, new SubLevelData(body.id(), body.sourceUuid(), body.relativePose(), body.localBounds(),
                    body.anchorBounds(), body.blocksOrigin(), palette, body.rawBlockPalette(), body.unavailablePaletteIds(),
                    retained, body.blockEntities(), body.entities(), body.extraData(), body.name()));
        }
        var extra = source.globalExtraData();
        parts.verify(extra);
        if (!removed.isEmpty()) {
            checkReferences(extra, removed);
            for (var body : bodies) {
                checkReferences(body.extraData(), removed);
                for (var entity : body.entities()) checkReferences(entity.tag(), removed);
                for (var tag : body.blockEntities()) checkReferences(tag, removed);
            }
        }
        return result == null ? bodies : result;
    }

    // Only canonical blueprint references count, not arbitrary coordinates or runtime offsets.
    private static void checkReferences(Tag tag, Set<BlueprintBlockRef> removed) {
        if (tag instanceof CompoundTag group) {
            for (String key : group.getAllKeys()) {
                Tag child = group.get(key);
                if (child instanceof CompoundTag nested && nested.contains("sub_level_id", Tag.TAG_INT)) {
                    var ref = BlueprintRefTags.read(group, key);
                    if (ref.isPresent() && removed.contains(ref.get())) throw invalid();
                }
                if (child instanceof CompoundTag || child instanceof ListTag) checkReferences(child, removed);
            }
        } else if (tag instanceof ListTag list) {
            for (Tag item : list) checkReferences(item, removed);
        }
    }

    static ListTag entries(CompoundTag group, String key) {
        if (!group.contains(key)) return new ListTag();
        if (!(group.get(key) instanceof ListTag list) || (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND))
            throw invalid();
        return list;
    }
}
