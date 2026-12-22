package dev.rew1nd.sableschematicapi.compat.aeronautics;

import com.simibubi.create.AllBlocks;
import dev.eriksonn.aeronautics.content.blocks.hot_air.envelope.EnvelopeEncasedShaftBlock;
import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostContext;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostRule;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostLine;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import net.minecraft.resources.ResourceLocation;

/** Aeronautics 1.3.x requests white for both dyed envelopes and encased shafts. */
final class EnvelopeCostRule implements BlueprintBlockCostRule {
    private static final ResourceLocation ID = SableSchematicApi.id("envelope");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public CostQuote quotePlacement(BlueprintBuildBlockPayload payload, BlueprintBlockCostContext context) {
        if (!(payload.state().getBlock() instanceof EnvelopeEncasedShaftBlock shaft)) {
            return BlueprintBlockCostRules.quoteDefaultPlacement(payload, context);
        }
        var envelope = AeroBlocks.DYED_ENVELOPE_BLOCKS.get(shaft.getColor()).asStack();
        return BlueprintBlockCostRules.quotePlacementForState(AllBlocks.SHAFT.getDefaultState(), context)
                .merge(CostQuote.of(new CostLine(ID, envelope, envelope.getHoverName()), CostTiming.IMMEDIATE_BLOCK));
    }

    @Override
    public CostQuote quoteNbtLoad(BlueprintBuildBlockPayload payload, BlueprintBlockCostContext context) {
        return CostQuote.empty(CostTiming.COMMIT);
    }
}
