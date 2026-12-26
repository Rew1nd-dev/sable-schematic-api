// Adapted from Sable SafeNBT 0.1.9, SafeTags and BlockFilter (MIT).
// Copyright (c) 2026 Sable SafeNBT contributors. See LICENSE.md.
package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.AllTags;
import com.simibubi.create.api.schematic.nbt.PartialSafeNBT;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries;
import com.simibubi.create.api.schematic.requirement.SpecialBlockEntityItemRequirement;
import com.simibubi.create.compat.Mods;
import com.simibubi.create.foundation.utility.BlockHelper;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtLoadDecision;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtLoadMode;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtPolicyTags;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** One instance per quote or placement. No world attachment, global cache or change to the saved blueprint. */
@ApiStatus.Internal
public final class CreateSurvivalNbt {
    private final MapperLinks links;

    public CreateSurvivalNbt(SableBlueprint source, @Nullable BlueprintBuildProgress progress) {
        links = new MapperLinks(source.subLevels(), progress);
    }

    public void verify() {
        links.verify();
    }

    public BlueprintNbtLoadDecision project(ServerLevel level, BlueprintBuildBlockPayload payload) {
        var result = filter(level, payload.state(), payload.effectiveBlockEntityTag(), payload.ref(), links);
        return new BlueprintNbtLoadDecision(result == null ? BlueprintNbtLoadMode.NONE : BlueprintNbtLoadMode.SANITIZED, result);
    }

    private static @Nullable CompoundTag filter(ServerLevel level, BlockState state, @Nullable CompoundTag input,
                                                @Nullable BlueprintBlockRef ref, @Nullable MapperLinks links) {
        if (input == null || !(state.getBlock() instanceof EntityBlock factory)) return null;
        // Select the factory from the placed block, never from the untrusted tag.
        var detached = factory.newBlockEntity(BlockPos.ZERO, state);
        if (detached == null || !detached.getType().isValid(state)) throw MapperLinks.invalid();
        var type = detached.getType();
        String id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString();
        if (input.contains("id") && !id.equals(input.getString("id"))) throw MapperLinks.invalid();
        var blockMapper = SableBlueprintMapperRegistry.get(state);
        var typeMapper = SableBlueprintMapperRegistry.get(type);
        boolean mapped = links != null && (blockMapper != null || typeMapper != null);
        CompoundTag safe = null;
        // Do not deserialize unsupported inventories just to discover there is no writer.
        if (AllTags.AllBlockTags.SAFE_NBT.matches(state) || detached instanceof PartialSafeNBT
                || SafeNbtWriterRegistry.REGISTRY.get(type) != null || Mods.FRAMEDBLOCKS.contains(state.getBlock())) {
            detached.loadWithComponents(input, level.registryAccess());
            safe = BlockHelper.prepareBlockEntityData(level, state, detached);
        }
        // An empty entity can still carry an explicit additional requirement or denial.
        if (safe == null && !mapped && !(detached instanceof SpecialBlockEntityItemRequirement)
                && SchematicRequirementRegistries.BLOCK_ENTITIES.get(type) == null) return null;
        if (safe == null) safe = new CompoundTag();
        safe.remove("x");
        safe.remove("y");
        safe.remove("z");
        safe.getAllKeys().removeIf(key -> key.startsWith("sable_schematic_api:"));
        if (mapped) {
            if (blockMapper != typeMapper) links.merge(blockMapper, ref, input, safe);
            if (GaugeLinks.handles(typeMapper, id)) {
                links.gauges().project(id, input, safe, detached, level.registryAccess());
            } else {
                links.merge(typeMapper, ref, input, safe);
            }
        }
        safe.putString("id", id);
        return safe;
    }

    /** Only sanitize block payloads, never remove or promote an entity or passenger. */
    public static void projectEntity(ServerLevel level, CompoundTag entity) {
        projectEntity(level, entity, 0);
    }

    private static void projectEntity(ServerLevel level, CompoundTag entity, int depth) {
        if (depth > 32) throw MapperLinks.invalid();
        if (entity.contains("Contraption", Tag.TAG_COMPOUND)) {
            var data = entity.getCompound("Contraption").getCompound("Blocks");
            var palette = data.getList("Palette", Tag.TAG_COMPOUND);
            var blocks = data.getList("BlockList", Tag.TAG_COMPOUND);
            if (palette.isEmpty() || blocks.isEmpty()) throw MapperLinks.invalid();
            var states = new BlockState[palette.size()];
            var positions = new LongOpenHashSet(Math.min(4096, blocks.size()));
            for (int i = 0; i < blocks.size(); i++) {
                var block = blocks.getCompound(i);
                int index = stateIndex(block, states.length, positions);
                if (states[index] == null) states[index] = readState(level, palette.getCompound(index));
                var safe = dynamicTag(level, states[index], block);
                if (safe == null) block.remove("Data"); else block.put("Data", safe);
                block.remove("UpdateTag");
            }
        }
        if (entity.contains("Passengers")) {
            for (Tag child : entity.getList("Passengers", Tag.TAG_COMPOUND)) projectEntity(level, (CompoundTag) child, depth + 1);
        }
    }

    static int stateIndex(CompoundTag block, int size, LongOpenHashSet positions) {
        int index = block.getInt("State");
        if (!block.contains("State", Tag.TAG_INT) || index < 0 || index >= size
                || !block.contains("Pos", Tag.TAG_LONG) || !positions.add(block.getLong("Pos"))) throw MapperLinks.invalid();
        return index;
    }

    static BlockState readState(ServerLevel level, CompoundTag encoded) {
        var state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), encoded);
        if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(ResourceLocation.tryParse(encoded.getString("Name")))) {
            throw MapperLinks.invalid();
        }
        return state;
    }

    static @Nullable CompoundTag dynamicTag(ServerLevel level, BlockState state, CompoundTag block) {
        if (state.is(BlueprintNbtPolicyTags.BUILD_DENIED)) throw MapperLinks.invalid();
        if (state.is(BlueprintNbtPolicyTags.NO_NBT_LOAD) || !block.contains("Data")) return null;
        if (!block.contains("Data", Tag.TAG_COMPOUND)) throw MapperLinks.invalid();
        return filter(level, state, block.getCompound("Data").copy(), null, null);
    }
}
