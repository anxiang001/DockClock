package app.dockclock;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.ZoneId;
import java.util.Locale;

final class ClockPreferences {
    enum Family {
        APPLE("苹果风格"), SAMSUNG("三星风格"), INDEPENDENT("独立风格"), BEDSIDE("床头风格");

        final String title;

        Family(String title) {
            this.title = title;
        }
    }

    enum Face {
        DUSK(Family.APPLE, "暮色", "暖色大字", 0xFFFFBC92),
        DAYLIGHT(Family.APPLE, "白昼", "极细数字", 0xFFF8F3E6),
        FLAP(Family.APPLE, "翻页", "暖色三段翻牌", 0xFFEFC995),
        SILVER(Family.APPLE, "银针", "留白指针", 0xFFCAD4DC),
        ORBIT(Family.SAMSUNG, "星环", "紫色刻度", 0xFFCDBCFF),
        MODULE(Family.SAMSUNG, "方格", "信息模块", 0xFFACDEE9),
        MATRIX(Family.SAMSUNG, "点阵", "彩色圆点", 0xFFACF1CD),
        AURORA(Family.SAMSUNG, "极光", "发光描边", 0xFF9AABFF),
        PRINT(Family.INDEPENDENT, "纸刊", "衬线印刷", 0xFFE0C381),
        TERMINAL(Family.INDEPENDENT, "终端", "七段数码", 0xFFC4E87E),
        HOURGLASS(Family.INDEPENDENT, "沙漏", "时间进度", 0xFFF99DB6),
        VERTICAL(Family.INDEPENDENT, "竖读", "汉字刻时", 0xFF8DC8FF),
        CLASSIC_DIAL(Family.BEDSIDE, "经典", "数字刻度与三针", 0xFF76E7AD),
        ENERGY_DIAL(Family.BEDSIDE, "电量环", "三针与充电圆环", 0xFF62EAA5),
        GIANT_DIGITS(Family.BEDSIDE, "巨字", "醒目黑白数字", 0xFFE8F3EB),
        GRAPHITE_FLAP(Family.BEDSIDE, "墨黑翻页", "黑白三段翻牌", 0xFFBCDBC7),
        STATION_DIAL(Family.BEDSIDE, "车站", "粗刻度与圆头秒针", 0xFFFF8079),
        INSTRUMENT_DIAL(Family.BEDSIDE, "仪表", "细刻度与秒轨", 0xFFB9E3C9),
        MINIMAL_HANDS(Family.BEDSIDE, "三针", "无数字极简指针", 0xFFAEE8D0),
        WORLD_MAP(Family.BEDSIDE, "世界", "地图与城市时间", 0xFF80E8BA),
        MONTH_CALENDAR(Family.BEDSIDE, "月历", "时间与当月日历", 0xFFCEEADC),
        LUNAR(Family.BEDSIDE, "月相", "时间与月面盈亏", 0xFFC3CBD8),
        DUAL_ZONE(Family.BEDSIDE, "双城", "两个时区并列", 0xFF96DCC0);

        final Family family;
        final String title;
        final String subtitle;
        final int accent;

        Face(Family family, String title, String subtitle, int accent) {
            this.family = family;
            this.title = title;
            this.subtitle = subtitle;
            this.accent = accent;
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        boolean flips() {
            return this == FLAP || this == GRAPHITE_FLAP;
        }

        boolean sweeps() {
            return switch (this) {
                case SILVER, ORBIT, CLASSIC_DIAL, ENERGY_DIAL, STATION_DIAL, INSTRUMENT_DIAL, MINIMAL_HANDS -> true;
                default -> false;
            };
        }

        boolean hasCity() {
            return this == WORLD_MAP || this == DUAL_ZONE;
        }
    }

    enum City {
        BEIJING("北京", "Asia/Shanghai", 39.9, 116.4),
        TOKYO("东京", "Asia/Tokyo", 35.7, 139.7),
        SINGAPORE("新加坡", "Asia/Singapore", 1.35, 103.8),
        LONDON("伦敦", "Europe/London", 51.5, -0.12),
        PARIS("巴黎", "Europe/Paris", 48.9, 2.35),
        NEW_YORK("纽约", "America/New_York", 40.7, -74.0),
        LOS_ANGELES("洛杉矶", "America/Los_Angeles", 34.05, -118.24),
        SYDNEY("悉尼", "Australia/Sydney", -33.87, 151.21);

        final String title;
        final ZoneId zone;
        final double latitude;
        final double longitude;

        City(String title, String zone, double latitude, double longitude) {
            this.title = title;
            this.zone = ZoneId.of(zone);
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    private final SharedPreferences values;

    ClockPreferences(Context context) {
        values = context.getSharedPreferences("dock_clock", Context.MODE_PRIVATE);
    }

    Face face() {
        String id = values.getString("face", "dusk");
        for (Face face : Face.values()) {
            if (face.id().equals(id)) return face;
        }
        return Face.DUSK;
    }

    Face face(Family family) {
        Face current = face();
        if (current.family == family) return current;
        String id = values.getString(family.name(), "");
        Face first = null;
        for (Face face : Face.values()) {
            if (face.family != family) continue;
            if (first == null) first = face;
            if (face.id().equals(id)) return face;
        }
        return first == null ? Face.DUSK : first;
    }

    void setFace(Face face) {
        values.edit().putString("face", face.id()).putString(face.family.name(), face.id()).apply();
    }

    City city(Face face) {
        City fallback = face == Face.DUAL_ZONE ? City.NEW_YORK : City.BEIJING;
        String saved = values.getString("city_" + face.id(), fallback.name());
        for (City city : City.values()) {
            if (city.name().equals(saved)) return city;
        }
        return fallback;
    }

    void setCity(Face face, City city) {
        values.edit().putString("city_" + face.id(), city.name()).apply();
    }

    ClockPalette palette(Face face) {
        return ClockPalette.decode(values.getString("palette_" + face.id(), ""));
    }

    void setPalette(Face face, ClockPalette palette) {
        SharedPreferences.Editor editor = values.edit();
        String key = "palette_" + face.id();
        if (palette == null) editor.remove(key);
        else editor.putString(key, palette.encode());
        editor.apply();
    }

    boolean night() {
        return values.getBoolean("ambient_night", true);
    }

    void setNight(boolean enabled) {
        values.edit().putBoolean("ambient_night", enabled).apply();
    }

    boolean instant() {
        return values.getBoolean("instant_wireless", false);
    }

    void setInstant(boolean enabled) {
        values.edit().putBoolean("instant_wireless", enabled).apply();
    }
}
