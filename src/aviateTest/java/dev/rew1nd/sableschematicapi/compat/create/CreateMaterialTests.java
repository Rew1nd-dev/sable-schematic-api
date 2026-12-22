package dev.rew1nd.sableschematicapi.compat.create;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SableSchematicApi.MODID)
@PrefixGameTestTemplate(false)
public final class CreateMaterialTests {
    @GameTest(batch = "createMaterials", templateNamespace = "minecraft", template = "bastion/mobs/empty")
    public static void createMaterials(GameTestHelper helper) {
        var context = new BlueprintBlockCostContext(helper.getLevel(), Vec3.ZERO);
        for (var color : DyeColor.values()) {
            var envelope = AeroBlocks.DYED_ENVELOPE_BLOCKS.get(color);
            var fabric = BlueprintBlockCostRules.quotePlacementForState(envelope.getDefaultState(), context);
            helper.assertTrue(fabric.lines().size() == 1 && requires(fabric, envelope.asStack()), "Envelope " + color);
            var state = AeroBlocks.ENVELOPE_ENCASED_SHAFTS.get(color).getDefaultState();
            var quote = BlueprintBlockCostRules.quotePlacementForState(state, context);
            helper.assertTrue(quote.lines().size() == 2 && requires(quote, AllBlocks.SHAFT.asStack())
                    && requires(quote, AeroBlocks.DYED_ENVELOPE_BLOCKS.get(color).asStack()), "Envelope shaft " + color);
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

    private static boolean requires(CostQuote quote, ItemStack item) {
        return quote.lines().stream().anyMatch(line -> ItemStack.matches(line.stack(), item));
    }
}
