package dev.adventurecraft.awakening.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FileDisplayUtilTest {

    private static String format(long millis) {
        return FileDisplayUtil.shortDuration(Duration.ofMillis(millis));
    }

    @Test
    void durationsRoundUpToTheNextForm() {
        assertEquals("%.1f s".formatted(59.9), format(59_949));
        assertEquals("1:00", format(59_950));
        assertEquals("1:00", format(60_499));
        assertEquals("2:00", format(119_500));
        assertEquals("59:59", format(3_599_499));
        assertEquals("1:00:00", format(3_599_500));
        assertEquals("1:02:05", format(3_725_000));
    }
}
