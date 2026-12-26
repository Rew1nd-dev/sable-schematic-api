package dev.rew1nd.sableschematicapi.compat.create;

import com.cappe.aviate.CreateAirframes;
import com.cappe.aviate.content.PropellerMountBlockEntity;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import dev.rew1nd.sableschematicapi.survival.SableBlueprintIncrementalPlacer;
import dev.rew1nd.sableschematicapi.survival.filmprinter.BlueprintMaterialQuoteCompiler;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class CreateMaterialGameTests {
    @GameTest(batch = "createMaterials", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void createMaterials(GameTestHelper helper) {
        var context = new BlueprintBlockCostContext(helper.getLevel(), Vec3.ZERO);
        for (var color : DyeColor.values()) {
            var envelope = AeroBlocks.DYED_ENVELOPE_BLOCKS.get(color);
            var fabric = BlueprintBlockCostRules.quotePlacementForState(envelope.getDefaultState(), context);
            helper.assertTrue(fabric.lines().size() == 1 && requires(fabric, AeroBlocks.WHITE_ENVELOPE_BLOCK.asStack()), "Envelope " + color);
            var state = AeroBlocks.ENVELOPE_ENCASED_SHAFTS.get(color).getDefaultState();
            var quote = BlueprintBlockCostRules.quotePlacementForState(state, context);
            helper.assertTrue(quote.lines().size() == 2 && requires(quote, AllBlocks.SHAFT.asStack())
                    && requires(quote, AeroBlocks.WHITE_ENVELOPE_BLOCK.asStack()), "Envelope shaft " + color);
        }
        var plain = BlueprintBlockCostRules.quotePlacementForState(AllBlocks.BRASS_ENCASED_SHAFT.getDefaultState(), context);
        helper.assertTrue(plain.lines().size() == 1 && requires(plain, AllBlocks.SHAFT.asStack()), "Brass encased shaft");

        var state = AllBlocks.BRASS_FUNNEL.getDefaultState();
        var funnel = ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
        var registries = helper.getLevel().registryAccess();
        var tag = funnel.saveWithFullMetadata(registries);
        var filter = AllItems.FILTER.asStack();
        filter.set(DataComponents.CUSTOM_NAME, Component.literal("configured"));
        tag.put("Filter", filter.save(registries));
        var payload = new BlueprintBuildBlockPayload(new BlueprintBlockRef(0, BlockPos.ZERO), null, null, state,
                tag, new BlueprintNbtLoadDecision(BlueprintNbtLoadMode.FULL, tag));
        var extras = BlueprintBlockCostRules.quoteNbtLoad(payload, context);
        helper.assertTrue(extras.lines().size() == 1 && requires(extras, AllItems.FILTER.asStack()), "Blank filter");
        helper.assertTrue(payload.effectiveBlockEntityTag().get("Filter").equals(filter.save(registries)), "Filter settings lost");
        helper.succeed();
    }

    @GameTest(batch = "createFallback", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void createFallback(GameTestHelper helper) {
        var context = new BlueprintBlockCostContext(helper.getLevel(), Vec3.ZERO);
        var slab = Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        var quote = BlueprintBlockCostRules.quotePlacementForState(slab, context);
        helper.assertTrue(requires(quote, new ItemStack(Blocks.STONE_SLAB, 2)), "Vanilla double slab");
        var free = BlueprintBlockCostRules.quotePlacementForState(Blocks.AIR.defaultBlockState(), context);
        helper.assertTrue(free.isEmpty() && free.severity() == CostSeverity.NORMAL, "NONE should remain free");

        // Aviate declares its blade cost only on the block entity.
        var state = CreateAirframes.PROPELLER_MOUNT.get().defaultBlockState();
        var mount = (PropellerMountBlockEntity) ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
        var blade = CreateAirframes.WOODEN_PROPELLER_BLADE.get().getDefaultInstance();
        helper.assertTrue(mount.installBlade(blade.copy()), "Failed to install blade");
        var data = mount.saveWithFullMetadata(helper.getLevel().registryAccess());
        // Ordinary survival placement sanitizes Items. Nested costs must follow the safe writer too.
        var ordinary = new BlueprintMaterialQuoteCompiler(helper.getLevel(), BlockPos.ZERO, blueprint(state, data, List.of()));
        ordinary.step(100);
        helper.assertTrue(ordinary.result().admitted() && ordinary.result().requiredCount(blade) == 0
                && ordinary.result().requiredCount(new ItemStack(state.getBlock())) == 1, "Charged sanitized Items: " + ordinary.result());
        var source = blueprint(Blocks.STONE.defaultBlockState(), null, List.of(contraption(state, data)));
        var compiler = new BlueprintMaterialQuoteCompiler(helper.getLevel(), BlockPos.ZERO, source);
        compiler.step(100);
        var result = compiler.result();
        var projected = source.forSurvivalProjection(helper.getLevel()).subLevels().getFirst().entities().getFirst()
                .tag().getCompound("Contraption").getCompound("Blocks").getList("BlockList", Tag.TAG_COMPOUND).getCompound(1);
        var restored = (PropellerMountBlockEntity) ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
        if (projected.contains("Data")) restored.loadWithComponents(projected.getCompound("Data"), helper.getLevel().registryAccess());
        var expected = ItemRequirement.of(state, restored).getRequiredItems().stream()
                .filter(line -> line.stack.is(blade.getItem())).mapToInt(line -> line.stack.getCount()).sum();
        helper.assertTrue(result.admitted() && result.requiredCount(blade) == expected
                && result.requiredCount(new ItemStack(state.getBlock())) == 1, "Mount cost differs from projected data: " + result);
        helper.succeed();
    }

    @GameTest(batch = "createInvalid", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void createInvalid(GameTestHelper helper) {
        var invalid = Blocks.FIRE.defaultBlockState();
        helper.assertTrue(ItemRequirement.of(invalid, null).isInvalid(), "Expected INVALID fixture");
        assertDenied(helper, blueprint(invalid, null, List.of()));
        assertDenied(helper, blueprint(Blocks.STONE.defaultBlockState(), null, List.of(contraption(invalid, null))));

        // Create caches provider results, so invalidate on both entry and exit.
        var state = Blocks.BEACON.defaultBlockState();
        var beacon = ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
        var data = beacon.saveWithFullMetadata(helper.getLevel().registryAccess());
        var registry = SchematicRequirementRegistries.BLOCK_ENTITIES;
        var enabled = new AtomicBoolean(true);
        registry.registerProvider(type -> type == BlockEntityType.BEACON && enabled.get()
                ? (be, block) -> ItemRequirement.INVALID : null);
        registry.invalidate();
        try {
            assertDenied(helper, blueprint(state, data, List.of()));
            assertDenied(helper, blueprint(Blocks.STONE.defaultBlockState(), null, List.of(contraption(state, data))));
        } finally {
            enabled.set(false);
            registry.invalidate();
        }
        helper.succeed();
    }

    private static void assertDenied(GameTestHelper helper, SableBlueprint blueprint) {
        var compiler = new BlueprintMaterialQuoteCompiler(helper.getLevel(), BlockPos.ZERO, blueprint);
        compiler.step(100);
        var result = compiler.result();
        helper.assertTrue(!result.admitted() && result.lines().isEmpty()
                && result.issue().orElseThrow().code().equals("cost_denied"), "Film accepted INVALID: " + result);
        var cannon = SableBlueprintIncrementalPlacer.estimateRemainingCost(helper.getLevel(), blueprint, new BlueprintBuildProgress());
        helper.assertTrue(cannon.severity() == CostSeverity.DENY, "Cannon accepted INVALID");
    }

    private static SableBlueprint blueprint(BlockState state, CompoundTag data, List<SableBlueprint.EntityData> entities) {
        var entry = new SableBlueprint.SubLevelData(0, UUID.randomUUID(),
                new Pose3d(new Vector3d(), new Quaterniond(), new Vector3d(), new Vector3d(1)),
                new BoundingBox3i(0, 0, 0, 0, 0, 0), BlockPos.ZERO, List.of(state),
                List.of(new SableBlueprint.BlockData(BlockPos.ZERO, 0, data == null ? -1 : 0)),
                data == null ? List.of() : List.of(data), entities, new CompoundTag(), null);
        return new SableBlueprint(new Vector3d(), new BoundingBox3d(0, 0, 0, 1, 1, 1), List.of(entry), new CompoundTag());
    }

    private static SableBlueprint.EntityData contraption(BlockState state, CompoundTag data) {
        var palette = new ListTag();
        palette.add(NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState()));
        palette.add(NbtUtils.writeBlockState(state));
        var blocks = new ListTag();
        for (int i = 0; i < 2; i++) {
            var block = new CompoundTag();
            block.putInt("State", i);
            block.putLong("Pos", BlockPos.ZERO.above(i).asLong());
            if (i == 1 && data != null) block.put("Data", data);
            blocks.add(block);
        }
        var contents = new CompoundTag();
        contents.put("Palette", palette);
        contents.put("BlockList", blocks);
        var contraption = new CompoundTag();
        contraption.put("Blocks", contents);
        var entity = new CompoundTag();
        entity.putString("id", "create:stationary_contraption");
        entity.put("Contraption", contraption);
        return new SableBlueprint.EntityData(new Vector3d(), entity);
    }

    private static boolean requires(CostQuote quote, ItemStack item) {
        return quote.lines().stream().anyMatch(line -> ItemStack.matches(line.stack(), item));
    }
}
