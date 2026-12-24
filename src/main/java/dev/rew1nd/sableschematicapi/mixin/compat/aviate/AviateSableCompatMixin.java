package dev.rew1nd.sableschematicapi.mixin.compat.aviate;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.cappe.aviate.compat.SableCompat", remap = false)
public abstract class AviateSableCompatMixin {
    @ModifyExpressionValue(
            method = "hostChunkLoaded(Lnet/minecraft/world/level/Level;Ljava/util/UUID;Lnet/minecraft/core/BlockPos;)Z",
            at = @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/sublevel/plot/LevelPlot;getCenterBlock()Lnet/minecraft/core/BlockPos;"),
            require = 0, remap = false)
    private static BlockPos sableSchematicApi$chunkOrigin(BlockPos center) {
        // EmbeddedPlotLevelAccessor.hasChunk uses the center chunk, not the block at its midpoint.
        return new BlockPos(SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getX())),
                center.getY(), SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getZ())));
    }
}
