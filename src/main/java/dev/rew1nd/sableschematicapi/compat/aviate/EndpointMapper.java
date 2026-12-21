package dev.rew1nd.sableschematicapi.compat.aviate;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockSaveContext;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintBlockMapper;
import net.minecraft.nbt.CompoundTag;

final class EndpointMapper implements SableBlueprintBlockMapper {
    @Override
    public CompoundTag save(BlueprintBlockSaveContext context, CompoundTag tag) {
        if (tag == null) return null;
        var result = tag.copy();
        AviateNetworkEvent.stripRuntime(result);
        return result;
    }
}
