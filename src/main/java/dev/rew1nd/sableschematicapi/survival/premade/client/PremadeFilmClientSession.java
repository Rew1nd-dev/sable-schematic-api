package dev.rew1nd.sableschematicapi.survival.premade.client;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import dev.rew1nd.sableschematicapi.network.PremadeFilmActionPayload;
import dev.rew1nd.sableschematicapi.network.PremadeFilmCatalogPayload;
import dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmItem;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class PremadeFilmClientSession {
    private static PremadeFilmClientSession active;
    private final PremadeFilmItem.FilmHolder holder;
    private List<ResourceLocation> entries = List.of();
    private ResourceLocation current;
    private UUID requestId;
    private int menuId = -1;
    private int waitingTicks;
    private long generation;
    private long revision;
    private boolean waiting;
    private boolean ready;
    private String error = "";
    private String search = "";

    private PremadeFilmClientSession(final PremadeFilmItem.FilmHolder holder) {
        this.holder = holder;
        this.current = PremadeFilmItem.target(holder.itemStack);
    }

    public static PremadeFilmClientSession begin(final PremadeFilmItem.FilmHolder holder) {
        active = new PremadeFilmClientSession(holder);
        return active;
    }

    public static void onLoggingOut(final ClientPlayerNetworkEvent.LoggingOut event) {
        active = null;
    }

    public static void handle(final PremadeFilmCatalogPayload payload) {
        final var session = active;
        if (session == null || !session.isOpen() || !session.waiting
                || payload.menuId() != session.menuId || !payload.requestId().equals(session.requestId)) {
            return;
        }
        session.waiting = false;
        session.error = payload.error();
        session.current = payload.current();
        session.generation = payload.generation();
        session.revision++;
        if (!session.error.isEmpty()) {
            session.ready = false;
            return;
        }
        if (payload.applied()) {
            Minecraft.getInstance().player.closeContainer();
            active = null;
        } else {
            session.entries = payload.entries();
            session.ready = true;
        }
    }

    public void tick() {
        // createUI runs before the client installs its menu; request only after that menu is active.
        if (this.menuId < 0 && isOpen()) {
            this.menuId = this.holder.player.containerMenu.containerId;
            refresh();
        }
        if (this.waiting && ++this.waitingTicks > 200) {
            this.waiting = false;
            this.ready = false;
            this.error = "timeout";
            this.revision++;
        }
    }

    private boolean isOpen() {
        return Minecraft.getInstance().player == this.holder.player
                && this.holder.player.containerMenu instanceof final ModularUIContainerMenu menu
                && menu.uiHolder == this.holder;
    }

    public void refresh() {
        if (!this.waiting) {
            this.ready = false;
            send(PremadeFilmActionPayload.Action.REQUEST_CATALOG, null);
        }
    }

    public void select(final ResourceLocation id) {
        if (this.ready) {
            send(PremadeFilmActionPayload.Action.SET_TARGET, id);
        }
    }

    public void clear() {
        send(PremadeFilmActionPayload.Action.CLEAR_TARGET, null);
    }

    private void send(final PremadeFilmActionPayload.Action action, final ResourceLocation target) {
        if (this.waiting || this.menuId < 0 || !isOpen()) {
            return;
        }
        this.waiting = true;
        this.waitingTicks = 0;
        this.error = "";
        this.requestId = UUID.randomUUID();
        this.revision++;
        PacketDistributor.sendToServer(new PremadeFilmActionPayload(this.menuId, this.requestId,
                action, this.generation, target));
    }

    public void search(final String search) {
        this.search = search.toLowerCase(Locale.ROOT).trim();
        this.revision++;
    }

    public List<ResourceLocation> visibleEntries() {
        return this.entries.stream().filter(id -> id.toString().contains(this.search)).toList();
    }

    public long revision() {
        return this.revision;
    }

    public boolean canSelect() {
        return this.ready && !this.waiting;
    }

    public boolean isSelected(final ResourceLocation id) {
        return id.equals(this.current);
    }

    public Component currentLabel() {
        return Component.translatable("gui.sable_schematic_api.premade_film.current", this.current == null
                ? Component.translatable("gui.sable_schematic_api.premade_film.none")
                : Component.literal(this.current.toString()));
    }

    public Component status() {
        if (this.waiting || this.menuId < 0) {
            return Component.translatable("gui.sable_schematic_api.premade_film.loading");
        }
        if (!this.error.isEmpty()) {
            return Component.translatable("message.sable_schematic_api.premade_film." + this.error);
        }
        if (this.entries.isEmpty()) {
            return Component.translatable("gui.sable_schematic_api.premade_film.empty");
        }
        return Component.translatable("gui.sable_schematic_api.premade_film.count", this.entries.size());
    }
}
