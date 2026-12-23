package org.jmonkeyengine.games.shared.desktop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DesktopTest {

    @Test
    void oldDriversAreExplained() {
        String message = GameStart.explain("Game", "Failed to create display\nRendererException: "
                + "OpenGL 3.2 core profile or higher is required for the LWJGL3 backend", Path.of("log.txt"));
        assertTrue(message.startsWith("Game can't start, because the graphics card"), message);
        assertTrue(message.endsWith("log.txt"), message);
    }

    @Test
    void unknownErrorsNameTheError() {
        String message = GameStart.explain("Game", "NullPointerException", null);
        assertEquals("Game has to stop because of an error.\n\nThe error was: NullPointerException", message);
    }

    @Test
    void timesAreSummarized() {
        long[] times = new long[100];
        java.util.Arrays.fill(times, 10_000_000);
        times[0] = 30_000_000;
        assertEquals("Frame: 10.20 ms on average, 10.00 ms median, 30.00 ms for the slowest 1%, 30.00 ms at most"
                + System.lineSeparator(), SpeedReport.summary("Frame", times));
        assertEquals("Frame: not available\n", SpeedReport.summary("Frame", new long[0]));
    }
}
