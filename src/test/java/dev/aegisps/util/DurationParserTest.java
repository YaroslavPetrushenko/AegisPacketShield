package dev.aegisps.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DurationParserTest {
    @Test
    void parsesCompactDurationsAndCombinations() {
        assertEquals(Duration.ofSeconds(30), DurationParser.parse("30s"));
        assertEquals(Duration.ofMinutes(10), DurationParser.parse("10m"));
        assertEquals(Duration.ofHours(2), DurationParser.parse("2h"));
        assertEquals(Duration.ofDays(7), DurationParser.parse("7d"));
        assertEquals(Duration.ofDays(14), DurationParser.parse("2w"));
        assertEquals(Duration.ofSeconds(5_400), DurationParser.parse("1h30m"));
        assertEquals(Duration.ofSeconds(90_061), DurationParser.parse("1d1h1m1s"));
        assertEquals(Duration.ZERO, DurationParser.parse("perm"));
        assertEquals(Duration.ZERO, DurationParser.parse("PERMANENT"));
        assertEquals(Duration.ZERO, DurationParser.parse("forever"));
    }

    @Test
    void rejectsMalformedOrOutOfRangeDurations() {
        assertNull(DurationParser.parse(null));
        assertNull(DurationParser.parse(""));
        assertNull(DurationParser.parse("0s"));
        assertNull(DurationParser.parse("10"));
        assertNull(DurationParser.parse("10x"));
        assertNull(DurationParser.parse("h10"));
        assertNull(DurationParser.parse("10m junk"));
        assertNull(DurationParser.parse("999999999999999999999w"));
        assertNull(DurationParser.parse("5000d"));
    }

    @Test
    void detectsWhichBanipTokenIsMeantAsADuration() {
        assertTrue(DurationParser.looksLikeDuration("perm"));
        assertTrue(DurationParser.looksLikeDuration("30s"));
        assertTrue(DurationParser.looksLikeDuration("5x"));
        assertFalse(DurationParser.looksLikeDuration("griefer"));
        assertFalse(DurationParser.looksLikeDuration(""));
    }

    @Test
    void formatsCompactDurations() {
        assertEquals("0s", TimeFormat.humanSeconds(0));
        assertEquals("45s", TimeFormat.humanSeconds(45));
        assertEquals("5m", TimeFormat.humanSeconds(300));
        assertEquals("1h 30m", TimeFormat.humanSeconds(5_400));
        assertEquals("1d 1h 1m 1s", TimeFormat.humanSeconds(90_061));
    }
}
