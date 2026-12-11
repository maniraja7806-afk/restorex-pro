package com.restorexpro.utils;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Formatting helpers for sizes, transfer speeds, timestamps, and durations.
 */
public final class FormatUtils {

    private static final DateTimeFormatter TS_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private FormatUtils() {
    }

    public static String formatBytes(long bytes) {
        if (bytes < 0) {
            return "0 B";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB", "PB"};
        double value = bytes;
        int unitIdx = -1;
        while (value >= 1024.0 && unitIdx < units.length - 1) {
            value /= 1024.0;
            unitIdx++;
        }
        return String.format(Locale.US, "%.2f %s", value, units[unitIdx]);
    }

    public static String formatSpeed(double bytesPerSecond) {
        if (bytesPerSecond <= 0) {
            return "0 B/s";
        }
        return formatBytes(Math.round(bytesPerSecond)) + "/s";
    }

    public static String formatTimestamp(Instant instant) {
        if (instant == null) {
            return "-";
        }
        return TS_FORMATTER.format(instant);
    }

    public static String formatTimestamp(long epochMillis) {
        if (epochMillis <= 0) {
            return "-";
        }
        return TS_FORMATTER.format(Instant.ofEpochMilli(epochMillis));
    }

    public static String formatDuration(long millis) {
        if (millis < 0) {
            return "0s";
        }
        Duration d = Duration.ofMillis(millis);
        long hours = d.toHours();
        long minutes = d.toMinutesPart();
        long seconds = d.toSecondsPart();
        if (hours > 0) {
            return String.format("%dh %dm %ds", hours, minutes, seconds);
        }
        if (minutes > 0) {
            return String.format("%dm %ds", minutes, seconds);
        }
        if (d.toSeconds() > 0) {
            return seconds + "s";
        }
        return millis + "ms";
    }
}
