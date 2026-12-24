package dev.rew1nd.sableschematicapi.mixin.compat.aviate;

import com.cappe.aviate.content.CableSpoolBlock;
import com.cappe.aviate.content.VirtualCableSpools;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

@Pseudo
@Mixin(targets = "com.cappe.aviate.content.CableShaftKinetics", remap = false)
public abstract class CableShaftKineticsMixin {
    @ModifyReturnValue(
            method = "spoolSpace(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Ljava/util/UUID;",
            at = @At("RETURN"), require = 0, remap = false)
    private static UUID sableSchematicApi$resolveSpoolSpace(UUID original, Level level, BlockPos pos) {
        if (original == null) return null;
        var container = SubLevelContainer.getContainer(level);
        if (container == null || container.getSubLevel(original) != null || !container.inBounds(pos)) return original;

        // Unloading retains the plot. Only a new owner with its own live spool proves reuse.
        var plot = container.getPlot(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        if (plot == null) return original;
        var owner = plot.getSubLevel().getUniqueId();
        if (original.equals(owner)) return original;
        for (var module : VirtualCableSpools.atCell(level, pos)) {
            if (owner.equals(module.virtualSpace()) && module.getBlockState().getBlock() instanceof CableSpoolBlock
                    && VirtualCableSpools.isCurrent(module)) {
                return owner;
            }
        }
        return original;
    }
}
