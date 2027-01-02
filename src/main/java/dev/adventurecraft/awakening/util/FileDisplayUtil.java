package dev.adventurecraft.awakening.util;

import dev.adventurecraft.awakening.chat.ChatFormat;
import dev.adventurecraft.awakening.text.ByteSizeFormat;
import dev.adventurecraft.awakening.text.LayoutFormatter;
import dev.adventurecraft.awakening.text.StyleSchema;
import dev.adventurecraft.awakening.text.TextLayout;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.Duration;

public final class FileDisplayUtil {

    /** The path with its separators and its extension in other colors. */
    public static TextLayout colorizePath(StringBuilder path, String separator) {
        var out = new LayoutFormatter(StyleSchema.DRAWN);

        int start = 0;
        int end;
        while ((end = path.indexOf(separator, start)) != -1) {
            out.write(path.substring(start, end));
            out.write(separator, ChatFormat.GRAY.toStyle());
            start = end + separator.length();
        }

        int extension = path.lastIndexOf(".");
        if (extension < start) { // Folders can have dots too.
            extension = path.length();
        }
        out.write(path.substring(start, extension));
        out.write(path.substring(extension), ChatFormat.YELLOW.toStyle());
        return out.build();
    }

    public static TextLayout colorizePath(CharSequence path, String separator) {
        return colorizePath(new StringBuilder(path), separator);
    }

    public static TextLayout colorizePath(Path path) {
        return colorizePath(path.toString(), path.getFileSystem().getSeparator());
    }

    /** With at most three digits. */
    public static String shortLength(long length) {
        // Rounded before choosing the unit, so that 999,950 bytes are "1 MB" and not "1,000 kB".
        long rounded = BigDecimal.valueOf(length).round(new MathContext(3, RoundingMode.HALF_UP)).longValue();
        var format = NumberFormat.getInstance();
        format.setMaximumFractionDigits(2);
        return new ByteSizeFormat(format, 1000).format(rounded);
    }

    /** Such as "4.2 s", "3:07" and "1:02:45". */
    public static String shortDuration(Duration duration) {
        // Rounded before choosing the form, so that 59.96 seconds are "1:00" and not "60.0 s".
        long tenths = Math.round(duration.toMillis() / 100.0);
        if (tenths < 600) {
            return "%.1f s".formatted(tenths / 10.0);
        }
        long seconds = Math.round(duration.toMillis() / 1000.0);
        long minutes = seconds / 60;
        return minutes < 60
            ? "%d:%02d".formatted(minutes, seconds % 60)
            : "%d:%02d:%02d".formatted(minutes / 60, minutes % 60, seconds % 60);
    }

    public static String readableLength(Number length) {
        return ByteSizeFormat.getMetricInstance().format(length);
    }
}

