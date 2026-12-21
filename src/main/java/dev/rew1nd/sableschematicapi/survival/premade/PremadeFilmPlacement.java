package dev.rew1nd.sableschematicapi.survival.premade;

import dev.rew1nd.sableschematicapi.SableSchematicApi;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.rew1nd.sableschematicapi.survival.BlueprintPlacementPlan;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class PremadeFilmPlacement {
    private PremadeFilmPlacement() {
    }

    public static boolean place(final ServerPlayer player, final ItemStack stack, final Vec3 target) {
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return false;
        }
        final var id = PremadeFilmItem.target(stack);
        if (id == null) {
            return fail(player, "unassigned");
        }
        final double reach = player.blockInteractionRange();
        if (!Double.isFinite(target.x) || !Double.isFinite(target.y) || !Double.isFinite(target.z)
                || player.getEyePosition().distanceToSqr(target) > (reach + 0.01) * (reach + 0.01)
                || !player.serverLevel().getWorldBorder().isWithinBounds(BlockPos.containing(target))) {
            return fail(player, "out_of_reach");
        }
        if (SubLevelContainer.getContainer(player.serverLevel()) == null) {
            return fail(player, "no_container");
        }
        // Also throttle invalid/expensive reads, without consuming a failed film.
        player.getCooldowns().addCooldown(stack.getItem(), 20);
        final SableBlueprintPlacer.Result result;
        try {
            final var decoded = PremadeFilmCatalog.read(id);
            decoded.diagnostics().logSummary(SableSchematicApi.LOGGER, "Premade film " + id);
            final var plan = BlueprintPlacementPlan.forLookTarget(decoded.blueprint(), target, 0.0D);
            final var bounds = plan.bounds();
            if (!Double.isFinite(bounds.minX()) || !Double.isFinite(bounds.minY())
                    || !Double.isFinite(bounds.minZ()) || !Double.isFinite(bounds.maxX())
                    || !Double.isFinite(bounds.maxY()) || !Double.isFinite(bounds.maxZ())) {
                return fail(player, "invalid", id.toString());
            }
            result = SableBlueprintPlacer.place(player.serverLevel(), decoded.blueprint(), plan);
        } catch (final PremadeFilmException exception) {
            player.displayClientMessage(exception.message(id), true);
            SableSchematicApi.LOGGER.warn("Rejected premade film {}: {}", id, exception.reason(), exception);
            return false;
        } catch (final RuntimeException exception) {
            SableSchematicApi.LOGGER.error("Failed to place premade film {}", id, exception);
            return fail(player, "failed");
        }
        if (result.placedSubLevels() <= 0) {
            return fail(player, "failed");
        }
        // Recoverable placement issues can leave real bodies behind, so success still costs one film.
        stack.consume(1, player);
        player.getInventory().setChanged();
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.PLAYERS, 0.6F, 1.2F);
        if (!result.diagnostics().isEmpty()) {
            result.diagnostics().logSummary(SableSchematicApi.LOGGER, "Premade film placement " + id);
            player.displayClientMessage(result.diagnostics().summaryComponent(), false);
        }
        return true;
    }

    private static boolean fail(final ServerPlayer player, final String key, final Object... args) {
        player.displayClientMessage(Component.translatable(
                "message.sable_schematic_api.premade_film." + key, args), true);
        return false;
    }
}
