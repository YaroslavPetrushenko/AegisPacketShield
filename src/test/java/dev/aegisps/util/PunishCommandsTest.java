package dev.aegisps.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PunishCommandsTest {
    @Test
    void expandsOnlyServerControlledPlaceholders() {
        assertEquals("say Alice packet-rate:movement",
                PunishCommands.expand("/say %player% %check%", "Alice", "packet-rate:movement"));
        assertEquals("say Alice %detail% %unknown%",
                PunishCommands.expand("say %player% %detail% %unknown%", "Alice", "frame-rate"));
        assertEquals("", PunishCommands.expand(null, "Alice", "frame-rate"));
        assertEquals("", PunishCommands.expand("   ", "Alice", "frame-rate"));
    }

    @Test
    void playerNamedCheckCannotRewriteTheTemplate() {
        String expanded = PunishCommands.expand(
                "say %player% %check%", "%check%", "frame-rate");
        // Replacement is single-pass: a %check% token inside the player name is
        // not expanded again into the check name.
        assertEquals("say %check% frame-rate", expanded);
    }
}
