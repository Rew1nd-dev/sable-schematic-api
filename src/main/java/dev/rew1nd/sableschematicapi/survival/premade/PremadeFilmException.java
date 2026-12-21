package dev.rew1nd.sableschematicapi.survival.premade;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.Locale;

public final class PremadeFilmException extends IOException {
    public enum Reason {
        MISSING, INVALID, VERSION, TOO_LARGE, READ_FAILED, EMPTY
    }

    private final Reason reason;

    public PremadeFilmException(final Reason reason) {
        this(reason, null);
    }

    public PremadeFilmException(final Reason reason, final Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
    }

    public Reason reason() {
        return this.reason;
    }

    public Component message(final ResourceLocation target) {
        return Component.translatable("message.sable_schematic_api.premade_film."
                + this.reason.name().toLowerCase(Locale.ROOT), target.toString());
    }
}
