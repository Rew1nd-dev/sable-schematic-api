package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintEventRegistry;

public final class AviateBlueprintCompat {
    private AviateBlueprintCompat() {}

    public static void register() {
        SableBlueprintEventRegistry.register(new AviateNetworkEvent());
    }
}
