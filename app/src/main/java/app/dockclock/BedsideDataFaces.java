package app.dockclock;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Information-focused bedside faces drawn in the normal clock canvas coordinate system. */
final class BedsideDataFaces {
    private static final Typeface TIME = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface COPY = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface LABEL = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final DateTimeFormatter CLOCK_24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter CLOCK_12 = DateTimeFormatter.ofPattern("h:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日  EEEE", Locale.CHINA);
    private static final String[] WEEK = {"一", "二", "三", "四", "五", "六", "日"};
    private static final String[] PHASES = {"新月", "蛾眉月", "上弦月", "盈凸月", "满月", "亏凸月", "下弦月", "残月"};
    private static final long NEW_MOON = Instant.parse("2000-01-06T18:14:00Z").getEpochSecond();
    private static final double SYNODIC_SECONDS = 29.530588 * 86_400;
    private static final int MOON_PIXELS = 384;

    private final ClockView view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bitmapBounds = new RectF();
    private Bitmap worldDots;
    private Bitmap shadedMoon;
    private int[] lunarTexture;
    private int[] moonPixels;
    private long moonBucket = Long.MIN_VALUE;
    private boolean moonDimmed;

    BedsideDataFaces(ClockView view) {
        this.view = view;
    }

    void draw(Canvas canvas, boolean wide, ClockPreferences.Face face, BedsideState state) {
        Palette palette = palette(state.night());
        switch (face) {
            case WORLD_MAP -> world(canvas, wide, state, palette);
            case MONTH_CALENDAR -> calendar(canvas, wide, state, palette);
            case LUNAR -> lunar(canvas, wide, state, palette);
            case DUAL_ZONE -> dual(canvas, wide, state, palette);
            default -> throw new IllegalArgumentException("Face is outside the bedside data group");
        }
    }

    private void world(Canvas canvas, boolean wide, BedsideState state, Palette palette) {
        ClockPreferences.City city = state.city();
        ZonedDateTime cityTime = state.time().withZoneSameInstant(city.zone);
        if (wide) {
            drawWorldMap(canvas, 39, 88, 440, city, state, palette);
            view.line(canvas, 516, 67, 516, 294, 1, palette.rule);
            text(canvas, city.title, 555, 112, 28, LABEL, palette.detail);
            text(canvas, clock(cityTime, state), 548, 209, 89, TIME, palette.time);
            text(canvas, period(cityTime, state), 557, 235, 18, COPY, palette.detail);
            text(canvas, cityTime.format(DATE), 555, 272, 21, COPY, palette.detail);
            battery(canvas, 555, 309, false, state, palette);
        } else {
            text(canvas, city.title, 35, 153, 33, LABEL, palette.detail);
            text(canvas, clock(cityTime, state), 29, 274, 112, TIME, palette.time);
            text(canvas, joinPeriod(cityTime, state, cityTime.format(DATE)), 35, 315, 23, COPY, palette.detail);
            view.line(canvas, 35, 367, 355, 367, 1, palette.rule);
            drawWorldMap(canvas, 35, 405, 320, city, state, palette);
            battery(canvas, 35, 584, false, state, palette);
        }
    }

    private void drawWorldMap(Canvas canvas, float left, float top, float width, ClockPreferences.City city,
                              BedsideState state, Palette palette) {
        if (worldDots == null) {
            // Natural Earth public-domain land polygons rasterized as an original dot pattern.
            worldDots = BitmapFactory.decodeResource(view.getResources(), R.drawable.bedside_world_dots);
        }
        float height = width * .4f;
        bitmapBounds.set(left, top, left + width, top + height);
        paint.setAlpha(state.night() ? 112 : 185);
        canvas.drawBitmap(worldDots, null, bitmapBounds, paint);
        float markerX = left + (float) ((city.longitude + 180) / 360) * width;
        float markerY = top + (float) ((84 - city.latitude) / 144) * height;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(palette.accent);
        paint.setAlpha(state.night() ? 42 : 62);
        canvas.drawCircle(markerX, markerY, 9, paint);
        paint.setColor(palette.accent);
        canvas.drawCircle(markerX, markerY, 3.4f, paint);
    }

    private void calendar(Canvas canvas, boolean wide, BedsideState state, Palette palette) {
        LocalDate today = state.time().toLocalDate();
        if (wide) {
            text(canvas, today.getMonthValue() + "月", 48, 122, 46, LABEL, palette.detail);
            text(canvas, localClock(state), 41, 224, 96, TIME, palette.time);
            text(canvas, joinPeriod(state.time(), state, state.weekday()), 48, 260, 23, COPY, palette.detail);
            battery(canvas, 48, 300, false, state, palette);
            view.line(canvas, 340, 56, 340, 306, 1, palette.rule);
            calendarGrid(canvas, 373, 84, 404, 30, 19, today, palette);
        } else {
            text(canvas, today.getMonthValue() + "月", 34, 130, 44, LABEL, palette.detail);
            view.drawText(canvas, Integer.toString(today.getYear()), 354, 127, 24, COPY, palette.muted, Paint.Align.RIGHT);
            text(canvas, localClock(state), 25, 252, 105, TIME, palette.time);
            text(canvas, joinPeriod(state.time(), state, state.weekday()), 34, 288, 22, COPY, palette.detail);
            calendarGrid(canvas, 30, 355, 330, 34, 22, today, palette);
            battery(canvas, 34, 618, false, state, palette);
        }
    }

    private void calendarGrid(Canvas canvas, float left, float header, float width, float rowHeight,
                              float font, LocalDate today, Palette palette) {
        float columnWidth = width / 7;
        for (int day = 0; day < 7; day++) {
            centered(canvas, WEEK[day], left + (day + .5f) * columnWidth, header, font - 2, LABEL, palette.muted);
        }
        view.line(canvas, left, header + 15, left + width, header + 15, 1, palette.rule);
        int start = today.withDayOfMonth(1).getDayOfWeek().getValue() - 1;
        for (int day = 1; day <= today.lengthOfMonth(); day++) {
            int position = start + day - 1;
            float x = left + (position % 7 + .5f) * columnWidth;
            float y = header + 44 + position / 7 * rowHeight;
            boolean current = day == today.getDayOfMonth();
            if (current) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(palette.accent);
                canvas.drawCircle(x, y - font * .35f, font * .73f, paint);
            }
            int color = current ? contrastInk(palette.accent) : palette.detail;
            centered(canvas, Integer.toString(day), x, y, font, current ? LABEL : COPY, color);
        }
    }

    private void lunar(Canvas canvas, boolean wide, BedsideState state, Palette palette) {
        double cycles = (state.time().toEpochSecond() - NEW_MOON) / SYNODIC_SECONDS;
        double phase = cycles - Math.floor(cycles);
        double angle = phase * 2 * Math.PI;
        String phaseName = PHASES[(int) Math.floor(phase * 8 + .5) % PHASES.length];
        int illuminated = (int) Math.round((1 - Math.cos(angle)) * 50);
        String moonInfo = phaseName + "  ·  照明约 " + illuminated + "%";
        if (wide) {
            text(canvas, state.dayPeriod(), 49, 89, 22, COPY, palette.detail);
            text(canvas, localClock(state), 40, 193, 121, TIME, palette.time);
            text(canvas, state.date() + "  " + state.weekday(), 49, 237, 23, COPY, palette.detail);
            view.line(canvas, 49, 264, 375, 264, 1, palette.rule);
            text(canvas, moonInfo, 49, 299, 21, LABEL, palette.detail);
            battery(canvas, 49, 327, false, state, palette);
            drawMoon(canvas, 604, 180, 130, angle, state, palette);
        } else {
            drawMoon(canvas, 195, 215, 129, angle, state, palette);
            centered(canvas, moonInfo, 195, 390, 23, LABEL, palette.detail);
            centered(canvas, localClock(state), 195, 506, 111, TIME, palette.time);
            centered(canvas, joinPeriod(state.time(), state, state.date() + "  " + state.weekday()),
                    195, 550, 21, COPY, palette.detail);
            battery(canvas, 195, 601, true, state, palette);
        }
    }

    private void drawMoon(Canvas canvas, float x, float y, float radius, double angle, BedsideState state,
                          Palette palette) {
        long bucket = Math.floorDiv(state.time().toEpochSecond(), 1_200);
        if (shadedMoon == null || moonBucket != bucket || moonDimmed != state.night()) {
            shadeMoon(angle, state.night());
            moonBucket = bucket;
            moonDimmed = state.night();
        }
        bitmapBounds.set(x - radius, y - radius, x + radius, y + radius);
        paint.setAlpha(255);
        canvas.drawBitmap(shadedMoon, null, bitmapBounds, paint);
        paint.setColor(palette.rule);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void shadeMoon(double angle, boolean night) {
        if (shadedMoon == null) {
            // Surface texture: NASA's Scientific Visualization Studio, 2026 Dial-A-Moon (SVS 5587).
            Bitmap original = BitmapFactory.decodeResource(view.getResources(), R.drawable.bedside_lunar_texture);
            lunarTexture = new int[MOON_PIXELS * MOON_PIXELS];
            Bitmap texture = Bitmap.createScaledBitmap(original, MOON_PIXELS, MOON_PIXELS, true);
            texture.getPixels(lunarTexture, 0, MOON_PIXELS, 0, 0, MOON_PIXELS, MOON_PIXELS);
            if (texture != original) texture.recycle();
            original.recycle();
            moonPixels = new int[lunarTexture.length];
            shadedMoon = Bitmap.createBitmap(MOON_PIXELS, MOON_PIXELS, Bitmap.Config.ARGB_8888);
        }
        double sunX = Math.sin(angle);
        double sunZ = -Math.cos(angle);
        double radius = MOON_PIXELS / 2.0;
        double limit = night ? .68 : 1;
        for (int row = 0; row < MOON_PIXELS; row++) {
            double y = (row + .5 - radius) / radius;
            for (int col = 0; col < MOON_PIXELS; col++) {
                double x = (col + .5 - radius) / radius;
                double radial = x * x + y * y;
                int index = row * MOON_PIXELS + col;
                if (radial >= 1) {
                    moonPixels[index] = Color.TRANSPARENT;
                    continue;
                }
                double z = Math.sqrt(1 - radial);
                double illumination = Math.max(0, sunX * x + sunZ * z);
                double tone = (.09 + .91 * Math.sqrt(illumination)) * limit;
                int albedo = Color.red(lunarTexture[index]);
                int gray = (int) Math.round(Math.min(255, (albedo * 1.06 + 9) * tone));
                int alpha = (int) Math.round(Math.min(255, (1 - Math.sqrt(radial)) * radius * 255));
                moonPixels[index] = Color.argb(alpha, gray, gray, gray);
            }
        }
        shadedMoon.setPixels(moonPixels, 0, MOON_PIXELS, 0, 0, MOON_PIXELS, MOON_PIXELS);
    }

    private void dual(Canvas canvas, boolean wide, BedsideState state, Palette palette) {
        ZonedDateTime local = state.time();
        ZonedDateTime city = local.withZoneSameInstant(state.city().zone);
        if (wide) {
            view.line(canvas, 410, 73, 410, 270, 1, palette.rule);
            zoneBlock(canvas, 215, 91, 102, "本地", local, state, palette);
            zoneBlock(canvas, 605, 91, 102, state.city().title, city, state, palette);
            battery(canvas, 410, 309, true, state, palette);
        } else {
            zoneBlock(canvas, 195, 112, 95, "本地", local, state, palette);
            view.line(canvas, 59, 319, 331, 319, 1, palette.rule);
            zoneBlock(canvas, 195, 390, 95, state.city().title, city, state, palette);
            battery(canvas, 195, 620, true, state, palette);
        }
    }

    private void zoneBlock(Canvas canvas, float x, float top, float clockSize, String title, ZonedDateTime zone,
                           BedsideState state, Palette palette) {
        centered(canvas, title, x, top, 27, LABEL, palette.detail);
        centered(canvas, clock(zone, state), x, top + 100, clockSize, TIME, palette.time);
        centered(canvas, joinPeriod(zone, state, zone.format(DATE)), x, top + 140, 22, COPY, palette.detail);
        String offset = zone.getOffset().getId();
        centered(canvas, offset.equals("Z") ? "UTC" : "UTC" + offset, x, top + 173, 17, LABEL, palette.muted);
    }

    private void battery(Canvas canvas, float x, float y, boolean centered, BedsideState state, Palette palette) {
        int powerInk = state.power().connected() ? palette.accent : palette.detail;
        view.drawBattery(canvas, x, y, centered, powerInk, palette.detail, palette.rule);
    }

    private static String localClock(BedsideState state) {
        return state.hour() + ":" + state.minute();
    }

    private static String clock(ZonedDateTime time, BedsideState state) {
        return (state.use24Hour() ? CLOCK_24 : CLOCK_12).format(time);
    }

    private static String period(ZonedDateTime time, BedsideState state) {
        if (state.use24Hour()) return "";
        return time.getHour() < 12 ? "上午" : "下午";
    }

    private static String joinPeriod(ZonedDateTime time, BedsideState state, String detail) {
        return state.use24Hour() ? detail : period(time, state) + "  " + detail;
    }

    private void text(Canvas canvas, String value, float x, float y, float size, Typeface font, int color) {
        view.drawText(canvas, value, x, y, size, font, color, Paint.Align.LEFT);
    }

    private void centered(Canvas canvas, String value, float x, float y, float size, Typeface font, int color) {
        view.drawText(canvas, value, x, y, size, font, color, Paint.Align.CENTER);
    }

    private Palette palette(boolean night) {
        return new Palette(
                view.color(night ? 0xFFA7B0AA : 0xFFF4F7F4),
                view.detailColor(night ? 0xFF87948B : 0xFFBAC3BD),
                view.detailColor(night ? 0xFF66746B : 0xFF838F87),
                0xFF27302B,
                view.accentColor(night ? 0xFF659D7A : 0xFF57DF8E));
    }

    private static int contrastInk(int color) {
        return Color.luminance(color) > .35 ? 0xFF101714 : Color.WHITE;
    }

    private record Palette(int time, int detail, int muted, int rule, int accent) {}
}
