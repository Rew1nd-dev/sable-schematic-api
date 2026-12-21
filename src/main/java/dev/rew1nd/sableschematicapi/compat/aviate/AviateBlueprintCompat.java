package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import com.cappe.aviate.CreateAirframes;

public final class AviateBlueprintCompat {
    private AviateBlueprintCompat() {}

    public static void register() {
        SableBlueprintEventRegistry.register(new AviateNetworkEvent());
        var endpoints = new EndpointMapper();
        SableBlueprintMapperRegistry.register(CreateAirframes.CABLE_ENDPOINT_BLOCK_ENTITY.get(), endpoints);
        SableBlueprintMapperRegistry.register(CreateAirframes.HOSE_CONNECTOR_BLOCK_ENTITY.get(), endpoints);
    }
}
