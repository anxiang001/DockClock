package app.dockclock;

import android.graphics.Color;

import java.util.Locale;
import java.util.regex.Pattern;

record ClockPalette(int primary, int accent, int background) {
    private static final Pattern HEX = Pattern.compile("#?[0-9a-fA-F]{6}");

    enum Preset {
        ORIGINAL("表盘原色", null),
        MINT("雪白薄荷", new ClockPalette(0xFFF1FCF5, 0xFF71EBAC, 0xFF06110E)),
        AMBER("暖白琥珀", new ClockPalette(0xFFFFEBD3, 0xFFFFB45C, 0xFF180D06)),
        ICE("霜蓝深海", new ClockPalette(0xFFDAEEFF, 0xFF75C4FD, 0xFF07121F)),
        LILAC("暮紫", new ClockPalette(0xFFECE0FF, 0xFFB7A0FF, 0xFF150D22)),
        ROSE("玫瑰石墨", new ClockPalette(0xFFFFE4E8, 0xFFFF8F9E, 0xFF190A11)),
        PAPER("暖纸墨绿", new ClockPalette(0xFF212B25, 0xFF286547, 0xFFF4EADD));

        final String title;
        final ClockPalette palette;

        Preset(String title, ClockPalette palette) {
            this.title = title;
            this.palette = palette;
        }
    }

    static int parse(String value) {
        String cleaned = value.trim();
        if (!HEX.matcher(cleaned).matches()) throw new IllegalArgumentException("Expected an RGB hex color");
        return Color.parseColor(cleaned.startsWith("#") ? cleaned : "#" + cleaned);
    }

    static String format(int color) {
        return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
    }

    static ClockPalette decode(String value) {
        if (value.isEmpty()) return null;
        String[] colors = value.split(",");
        if (colors.length != 3) return null;
        try {
            return new ClockPalette(parse(colors[0]), parse(colors[1]), parse(colors[2]));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    String encode() {
        return format(primary) + "," + format(accent) + "," + format(background);
    }

    static int mix(int from, int to, float amount) {
        return Color.rgb(
                Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * amount),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * amount),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount));
    }

    static double contrast(int first, int second) {
        double a = Color.luminance(first);
        double b = Color.luminance(second);
        return (Math.max(a, b) + .05) / (Math.min(a, b) + .05);
    }
}
