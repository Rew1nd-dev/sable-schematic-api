package dev.rew1nd.sableschematicapi.tool.client.input;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;

import static org.junit.jupiter.api.Assertions.*;

class ToolUiClicksTest {
    @Test
    void switchingToolsCannotReplayTab() {
        var camera = new ArrayDeque<Integer>();
        var tool = new ArrayDeque<Integer>();
        for (int i = 0; i < 3; i++) {
            camera.add(i);
            tool.add(i);
        }
        assertFalse(ToolUiClicks.consume(() -> camera.poll() != null, false));
        assertTrue(ToolUiClicks.consume(() -> tool.poll() != null, true));
        assertFalse(ToolUiClicks.consume(() -> camera.poll() != null, true));
        assertFalse(ToolUiClicks.consume(() -> tool.poll() != null, true));
        camera.add(1);
        assertTrue(ToolUiClicks.consume(() -> camera.poll() != null, true));
    }
}
