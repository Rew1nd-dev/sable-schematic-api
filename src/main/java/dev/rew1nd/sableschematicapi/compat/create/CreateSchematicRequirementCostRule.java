package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries;
import com.simibubi.create.api.schematic.requirement.SpecialBlockEntityItemRequirement;
import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.logistics.filter.FilterItem;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostContext;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostLine;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class CreateSchematicRequirementCostRule implements BlueprintBlockCostRules.FilmFallback {
    private static final ResourceLocation PLACEMENT_ID = SableSchematicApi.id("create_schematic_requirement");
    private static final ResourceLocation NBT_LOAD_ID = SableSchematicApi.id("create_schematic_nbt_requirement");
    private static final ResourceLocation POWERED_SHAFT = ResourceLocation.fromNamespaceAndPath("create", "powered_shaft");
    private static final ResourceLocation SHAFT = ResourceLocation.fromNamespaceAndPath("create", "shaft");

    @Override
    public ResourceLocation id() {
        return PLACEMENT_ID;
    }

    @Override
    public boolean hasRequirement(final BlueprintBuildBlockPayload payload) {
        final var state = payload.state();
        if (state.hasBlockEntity() && payload.nbtDecision().loadsNbt()) {
            var type = ResourceLocation.tryParse(payload.effectiveBlockEntityTag().getString("id"));
            if (type != null && BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(type)
                    .map(t -> SchematicRequirementRegistries.BLOCK_ENTITIES.get(t) != null).orElse(false)) return true;
        }
        return state.getBlock() instanceof SpecialBlockItemRequirement
                || SchematicRequirementRegistries.BLOCKS.get(state.getBlock()) != null
                || POWERED_SHAFT.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()))
                || !ItemRequirement.of(state, null).isInvalid();
    }

    @Override
    public CostQuote quotePlacement(final BlueprintBuildBlockPayload payload,
                                    final BlueprintBlockCostContext context) {
        return quote(requirement(payload, null), CostTiming.IMMEDIATE_BLOCK, PLACEMENT_ID);
    }

    @Override
    public CostQuote quoteNbtLoad(final BlueprintBuildBlockPayload payload,
                                  final BlueprintBlockCostContext context) {
        final BlockEntity blockEntity = loadBlockEntity(payload, context);
        if (blockEntity == null) {
            return CostQuote.empty(CostTiming.COMMIT);
        }

        final ItemRequirement base = requirement(payload, null);
        final ItemRequirement full = requirement(payload, blockEntity);
        if (base.isInvalid() || full.isInvalid()) {
            return CostQuote.denied(CostTiming.COMMIT);
        }
        return quote(difference(full, base), CostTiming.COMMIT, NBT_LOAD_ID);
    }

    private static ItemRequirement requirement(final BlueprintBuildBlockPayload payload,
                                               final @Nullable BlockEntity blockEntity) {
        // Only replace INVALID in the fallback. Never override a registered requirement or a waterlogged block.
        final var state = payload.state();
        if (!state.is(Blocks.WATER) && !state.is(Blocks.LAVA) && state.getBlock().asItem() != Items.AIR) {
            return ItemRequirement.of(state, blockEntity);
        }
        if (state.getBlock() instanceof SpecialBlockItemRequirement
                || SchematicRequirementRegistries.BLOCKS.get(state.getBlock()) != null) {
            return ItemRequirement.of(state, blockEntity);
        }
        // SmartBlockEntity has a separate requirement. Create unions it with the block cost;
        // doing that before replacing the INVALID base would discard even valid extras.
        if (POWERED_SHAFT.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()))
                && ItemRequirement.of(state, null).isInvalid()) {
            final var shaft = BuiltInRegistries.ITEM.getOptional(SHAFT)
                    .map(item -> new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, item))
                    .orElse(ItemRequirement.INVALID);
            if (blockEntity == null) return shaft;
            final var provider = SchematicRequirementRegistries.BLOCK_ENTITIES.get(blockEntity.getType());
            if (provider != null) return shaft.union(provider.getRequiredItems(blockEntity, state));
            return blockEntity instanceof SpecialBlockEntityItemRequirement special
                    ? shaft.union(special.getRequiredItems(state)) : shaft;
        }
        final var original = ItemRequirement.of(state, blockEntity);
        if (!original.isInvalid() || blockEntity != null) return original;
        if (state.is(Blocks.WATER)) return ItemRequirement.NONE;
        if (state.is(Blocks.LAVA)) {
            return state.getFluidState().isSource()
                    ? new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, Items.LAVA_BUCKET)
                    : ItemRequirement.NONE;
        }
        return original;
    }

    private static CostQuote quote(final ItemRequirement requirement,
                                   final CostTiming timing,
                                   final ResourceLocation id) {
        if (requirement.isInvalid()) {
            return CostQuote.denied(timing);
        }
        if (requirement.isEmpty()) {
            return CostQuote.empty(timing);
        }

        CostQuote total = CostQuote.empty(timing);
        for (final ItemRequirement.StackRequirement required : requirement.getRequiredItems()) {
            total = total.merge(quote(required.stack, timing, id));
        }
        return total.compact();
    }

    private static CostQuote quote(final List<MutableRequirement> requirements,
                                   final CostTiming timing,
                                   final ResourceLocation id) {
        CostQuote total = CostQuote.empty(timing);
        for (final MutableRequirement required : requirements) {
            total = total.merge(quote(required.stack, timing, id));
        }
        return total.compact();
    }

    private static CostQuote quote(final ItemStack required,
                                   final CostTiming timing,
                                   final ResourceLocation id) {
        if (required.isEmpty()) {
            return CostQuote.empty(timing);
        }

        // Filter settings are restored from the block entity. Charge a blank filter
        // of the same kind without erasing components from other material requests.
        final ItemStack stack = required.getItem() instanceof FilterItem
                ? new ItemStack(required.getItem(), required.getCount())
                : required.copy();
        if (stack.getCount() < 1) {
            stack.setCount(1);
        }
        return CostQuote.of(new CostLine(id, stack, stack.getHoverName()), timing);
    }

    private static List<MutableRequirement> difference(final ItemRequirement full,
                                                       final ItemRequirement base) {
        final List<MutableRequirement> remaining = mutable(full);
        if (remaining.isEmpty() || base.isEmpty()) {
            return remaining;
        }

        for (final ItemRequirement.StackRequirement baseRequirement : base.getRequiredItems()) {
            int amount = baseRequirement.stack.getCount();
            for (final MutableRequirement candidate : remaining) {
                if (amount <= 0) {
                    break;
                }
                if (!candidate.sameKind(baseRequirement)) {
                    continue;
                }

                final int removed = Math.min(amount, candidate.stack.getCount());
                candidate.stack.shrink(removed);
                amount -= removed;
            }
        }

        remaining.removeIf(requirement -> requirement.stack.isEmpty());
        return remaining;
    }

    private static List<MutableRequirement> mutable(final ItemRequirement requirement) {
        if (requirement.isEmpty()) {
            return List.of();
        }

        final List<MutableRequirement> result = new ArrayList<>();
        for (final ItemRequirement.StackRequirement required : requirement.getRequiredItems()) {
            if (!required.stack.isEmpty()) {
                result.add(new MutableRequirement(required));
            }
        }
        return result;
    }

    private static @Nullable BlockEntity loadBlockEntity(final BlueprintBuildBlockPayload payload,
                                                         final BlueprintBlockCostContext context) {
        final CompoundTag effectiveTag = payload.effectiveBlockEntityTag();
        if (effectiveTag == null) {
            return null;
        }

        final CompoundTag tag = effectiveTag.copy();
        tag.putInt("x", BlockPos.ZERO.getX());
        tag.putInt("y", BlockPos.ZERO.getY());
        tag.putInt("z", BlockPos.ZERO.getZ());
        try {
            return BlockEntity.loadStatic(BlockPos.ZERO, payload.state(), tag, context.level().registryAccess());
        } catch (final RuntimeException ignored) {
            return null;
        }
    }

    private static final class MutableRequirement {
        private final ItemRequirement.StackRequirement source;
        private final ItemStack stack;

        private MutableRequirement(final ItemRequirement.StackRequirement source) {
            this.source = source;
            this.stack = source.stack.copy();
        }

        private boolean sameKind(final ItemRequirement.StackRequirement other) {
            return this.source.usage == other.usage
                    && this.source.matches(other.stack)
                    && other.matches(this.source.stack);
        }
    }
}
