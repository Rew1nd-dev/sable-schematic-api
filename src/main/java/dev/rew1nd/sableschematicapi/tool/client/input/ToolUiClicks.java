package dev.rew1nd.sableschematicapi.tool.client.input;

import java.util.function.BooleanSupplier;

public final class ToolUiClicks {
    private ToolUiClicks() {
    }

    /** Both mappings default to Tab. Drain even the inactive tool's queue every tick. */
    public static boolean consume(final BooleanSupplier consumeClick, final boolean active) {
        boolean clicked = false;
        while (consumeClick.getAsBoolean()) {
            clicked = true;
        }
        return active && clicked;
    }
}
