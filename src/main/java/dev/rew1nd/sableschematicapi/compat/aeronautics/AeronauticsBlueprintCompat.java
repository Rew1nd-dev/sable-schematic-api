package dev.rew1nd.sableschematicapi.compat.aeronautics;

import dev.eriksonn.aeronautics.index.AeroBlocks;
import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import net.minecraft.world.item.DyeColor;

public final class AeronauticsBlueprintCompat {
    private static boolean registered;

    private AeronauticsBlueprintCompat() {
    }

    public static void register() {
        if (registered) {
            return;
        }

        SableBlueprintEventRegistry.register(new AeronauticsHotAirBalloonBlueprintEvent());
        final var envelopeCost = new EnvelopeCostRule();
        for (final DyeColor color : DyeColor.values()) {
            BlueprintBlockCostRules.register(AeroBlocks.ENVELOPE_ENCASED_SHAFTS.get(color).get(), 500, envelopeCost);
            BlueprintBlockCostRules.register(AeroBlocks.DYED_ENVELOPE_BLOCKS.get(color).get(), 500, envelopeCost);
        }
        registered = true;

        SableSchematicApi.LOGGER.info("Registered Create Aeronautics blueprint compatibility events");
    }
}
