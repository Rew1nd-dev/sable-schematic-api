package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.AllEntityTypes;
import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.AllTags;
import com.simibubi.create.api.schematic.nbt.PartialSafeNBT;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import com.simibubi.create.compat.Mods;
import com.simibubi.create.foundation.utility.BlockHelper;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtLoadDecision;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtLoadMode;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import com.simibubi.create.content.equipment.clipboard.ClipboardContent;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.operation.BlueprintPostProcessRegistry;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import dev.rew1nd.sableschematicapi.survival.BlueprintCannonMaterialSources;
import dev.rew1nd.sableschematicapi.survival.BudgetLine;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.EntityBlock;
import org.jetbrains.annotations.ApiStatus;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

public final class CreateBlueprintCompat {
    private static boolean registered;

    private CreateBlueprintCompat() {
    }

    public static void register() {
        if (registered) {
            return;
        }

        final CreateContraptionEntityMapper mapper = new CreateContraptionEntityMapper();
        SableBlueprintMapperRegistry.register(AllEntityTypes.ORIENTED_CONTRAPTION.get(), mapper);
        SableBlueprintMapperRegistry.register(AllEntityTypes.CONTROLLED_CONTRAPTION.get(), mapper);
        SableBlueprintMapperRegistry.register(AllEntityTypes.GANTRY_CONTRAPTION.get(), mapper);
        SableBlueprintMapperRegistry.register(AllEntityTypes.CARRIAGE_CONTRAPTION.get(), mapper);
        SableBlueprintMapperRegistry.register(AllEntityTypes.SUPER_GLUE.get(), new CreateSuperGlueEntityMapper());
        SableBlueprintEventRegistry.register(new CreateSuperGlueBlueprintEvent());

        final var links = new CreateLinkMapper();
        SableBlueprintMapperRegistry.register(AllBlockEntityTypes.DISPLAY_LINK.get(), links);
        SableBlueprintMapperRegistry.register(AllBlockEntityTypes.FACTORY_PANEL.get(), links);
        SableBlueprintMapperRegistry.register(AllBlockEntityTypes.REDSTONE_LINK.get(), links);
        for (String name : List.of("integer_selector", "display_collector", "linked_control",
                "linked_lever", "redstone_port", "rose_quartz_port")) {
            BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("extra_gauges", name))
                    .filter(type -> SableBlueprintMapperRegistry.get(type) == null)
                    .ifPresent(type -> SableBlueprintMapperRegistry.register(type, links));
        }

        // Typed post-process operations for survival material costs
        BlueprintPostProcessRegistry.registerParser(
                ContraptionPlaceParser.SIDECAR_ID, new ContraptionPlaceParser());
        BlueprintPostProcessRegistry.registerMapper(
                ContraptionPlaceOperation.TYPE, new ContraptionPlaceMapper());
        BlueprintPostProcessRegistry.registerCost(
                ContraptionPlaceOperation.TYPE, new ContraptionPlaceCost());
        BlueprintCannonMaterialSources.registerProvider(new CreateCreativeCrateMaterialSourceProvider());
        BlueprintBlockCostRules.registerFallback(new CreateSchematicRequirementCostRule());

        registered = true;

        SableSchematicApi.LOGGER.info("Registered Create blueprint compatibility mappers");
    }

    /** Narrow SANITIZED data only. Never instantiate a block entity chosen by the input tag. */
    @ApiStatus.Internal
    public static BlueprintNbtLoadDecision safeNbt(final ServerLevel level, final BlueprintBuildBlockPayload payload) {
        final var state = payload.state();
        final var input = payload.effectiveBlockEntityTag();
        final var none = new BlueprintNbtLoadDecision(BlueprintNbtLoadMode.NONE, null);
        if (input == null || !(state.getBlock() instanceof EntityBlock factory)) return none;
        final var be = factory.newBlockEntity(BlockPos.ZERO, state);
        if (be == null || !be.getType().isValid(state)) return none;
        final var id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
        if (id == null || (input.contains("id") && !id.toString().equals(input.getString("id")))) {
            return new BlueprintNbtLoadDecision(BlueprintNbtLoadMode.DENY, null);
        }
        final var blockMapper = SableBlueprintMapperRegistry.get(state);
        final var typeMapper = SableBlueprintMapperRegistry.get(be.getType());
        final boolean mapped = typeMapper != null || blockMapper != null;
        CompoundTag safe = null;
        if (AllTags.AllBlockTags.SAFE_NBT.matches(state) || be instanceof PartialSafeNBT
                || SafeNbtWriterRegistry.REGISTRY.get(be.getType()) != null || Mods.FRAMEDBLOCKS.contains(state.getBlock())) {
            be.loadWithComponents(input, level.registryAccess());
            safe = BlockHelper.prepareBlockEntityData(level, state, be);
        }
        // Even an empty entity can carry explicit material requirements (including DENY).
        // Preserve only its canonical type, not the saved payload, when there is no writer.
        if (safe == null) safe = new CompoundTag();
        safe.remove("x");
        safe.remove("y");
        safe.remove("z");
        safe.putString("id", id.toString());
        if (typeMapper instanceof CreateLinkMapper || blockMapper instanceof CreateLinkMapper) {
            CreateLinkMapper.preserveForSurvival(input, safe);
        }
        if (mapped) {
            for (String key : List.of("sable_schematic_api:spring_goal_ref", "sable_schematic_api:universal_joint_link_ref")) {
                if (!input.contains(key)) continue;
                final var ref = BlueprintRefTags.read(input, key).orElseThrow();
                final var canonical = BlueprintRefTags.write(ref);
                if (!canonical.equals(input.get(key))) return new BlueprintNbtLoadDecision(BlueprintNbtLoadMode.DENY, null);
                safe.put(key, canonical);
            }
            for (String key : List.of("sable_schematic_api:spring_goal_has_sub_level", "sable_schematic_api:swivel_bearing_disconnect")) {
                if (input.contains(key, Tag.TAG_BYTE)) safe.putBoolean(key, input.getBoolean(key));
            }
        }
        return new BlueprintNbtLoadDecision(BlueprintNbtLoadMode.SANITIZED, safe);
    }

    public static boolean isClipboard(final ItemStack stack) {
        return AllBlocks.CLIPBOARD.isIn(stack);
    }

    public static boolean writeBudgetToClipboard(final ItemStack clipboardStack,
                                                 final List<BudgetLine> budgetLines) {
        if (!isClipboard(clipboardStack)) {
            return false;
        }

        final MaterialChecklist checklist = new MaterialChecklist();
        for (final BudgetLine line : budgetLines) {
            final ItemStack stack = line.item();
            final Item item = stack.getItem();
            if (stack.isEmpty() || item == Items.AIR || line.required() <= 0) {
                continue;
            }

            checklist.required.put(item, checklist.required.getInt(item) + line.required());
            final int gathered = line.unlimited()
                    ? line.required()
                    : Math.min(line.available(), line.required());
            if (gathered > 0) {
                checklist.gathered.put(item, checklist.gathered.getInt(item) + gathered);
            }
        }

        final ItemStack writtenClipboard = checklist.createWrittenClipboard();
        final ClipboardContent content = writtenClipboard.getOrDefault(
                AllDataComponents.CLIPBOARD_CONTENT, ClipboardContent.EMPTY);
        clipboardStack.set(AllDataComponents.CLIPBOARD_CONTENT, content);

        final Component customName = writtenClipboard.get(DataComponents.CUSTOM_NAME);
        if (customName != null) {
            clipboardStack.set(DataComponents.CUSTOM_NAME, customName);
        }
        return true;
    }
}
