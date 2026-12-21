package dev.rew1nd.sableschematicapi.survival.premade;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import dev.rew1nd.sableschematicapi.network.PremadeFilmActionPayload;
import dev.rew1nd.sableschematicapi.network.PremadeFilmCatalogPayload;
import dev.rew1nd.sableschematicapi.survival.SableSchematicApiDataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

public final class PremadeFilmServerActions {
    private PremadeFilmServerActions() {
    }

    public static void handle(final ServerPlayer player, final PremadeFilmActionPayload payload) {
        if (!PremadeFilmItem.canEdit(player)
                || !(player.containerMenu instanceof final ModularUIContainerMenu menu)
                || menu.containerId != payload.menuId()
                || !(menu.uiHolder instanceof final PremadeFilmItem.FilmHolder holder)
                || !holder.matchesHeldStack()) {
            reply(player, payload, false, "permission", List.of());
            return;
        }
        switch (payload.action()) {
            case REQUEST_CATALOG -> {
                final var entries = PremadeFilmCatalog.list();
                if (!PremadeFilmCatalogPayload.fits(entries)) {
                    reply(player, payload, false, "catalog_too_large", List.of());
                } else {
                    reply(player, payload, false, "", entries);
                }
            }
            case SET_TARGET -> {
                if (payload.generation() != PremadeFilmCatalog.generation()) {
                    reply(player, payload, false, "reloaded", List.of());
                } else if (payload.target() == null || !PremadeFilmCatalog.contains(payload.target())) {
                    reply(player, payload, false, "target_missing", List.of());
                } else {
                    player.getMainHandItem().set(SableSchematicApiDataComponents.PREMADE_FILM_TARGET.get(),
                            payload.target());
                    changed(player, payload);
                }
            }
            case CLEAR_TARGET -> {
                player.getMainHandItem().remove(SableSchematicApiDataComponents.PREMADE_FILM_TARGET.get());
                changed(player, payload);
            }
        }
    }

    private static void changed(final ServerPlayer player, final PremadeFilmActionPayload payload) {
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        reply(player, payload, true, "", List.of());
    }

    private static void reply(final ServerPlayer player, final PremadeFilmActionPayload payload,
                              final boolean applied, final String error, final List<ResourceLocation> entries) {
        PacketDistributor.sendToPlayer(player, new PremadeFilmCatalogPayload(payload.menuId(), payload.requestId(),
                PremadeFilmCatalog.generation(), applied, error, PremadeFilmItem.target(player.getMainHandItem()), entries));
    }
}
