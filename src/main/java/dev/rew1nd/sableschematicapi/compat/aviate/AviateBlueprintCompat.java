package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import com.cappe.aviate.CreateAirframes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

public final class AviateBlueprintCompat {
    private AviateBlueprintCompat() {}

    public static void register() {
        SableBlueprintEventRegistry.register(new AviateNetworkEvent());
        SableBlueprintEventRegistry.register(new AviateAttachments());
        var endpoints = new EndpointMapper();
        SableBlueprintMapperRegistry.register(CreateAirframes.CABLE_ENDPOINT_BLOCK_ENTITY.get(), endpoints);
        SableBlueprintMapperRegistry.register(CreateAirframes.HOSE_CONNECTOR_BLOCK_ENTITY.get(), endpoints);
        var references = new AviateReferences();
        SableBlueprintMapperRegistry.register(CreateAirframes.AIRFRAME_STRUCTURE_BLOCK_ENTITY.get(), references);
        SableBlueprintMapperRegistry.register(CreateAirframes.AIRFRAME_STRUCTURE_PART_BLOCK_ENTITY.get(), references);
        for (String id : java.util.List.of("dashpanels:control_panel", "dashpanels:wall_control_panel",
                "dashpanels:ceiling_control_panel", "create_aviate:flat_control_panel")) {
            BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id))
                    .ifPresent(block -> SableBlueprintMapperRegistry.register(block, references));
        }
    }
}
