package app.dockclock;

import android.animation.ValueAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class ClockView extends View {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA);
    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.CHINA);
    private static final int[][] OFFSETS = {
            {0, 0}, {-1, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, 1}, {0, -1}, {-1, 1}, {1, -1}
    };
    private static final Typeface LABEL = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface DUSK = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private static final Typeface ORBIT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    private static final Typeface SERIF = Typeface.create("serif", Typeface.ITALIC);
    private static final Typeface MONO = Typeface.create("monospace", Typeface.NORMAL);
    private static final int[][] DOT_DIGITS = {
            {14, 17, 17, 17, 17, 17, 14}, {4, 12, 4, 4, 4, 4, 14},
            {14, 17, 1, 2, 4, 8, 31}, {30, 1, 1, 14, 1, 1, 30},
            {2, 6, 10, 18, 31, 2, 2}, {31, 16, 16, 30, 1, 1, 30},
            {14, 16, 16, 30, 17, 17, 14}, {31, 1, 2, 4, 8, 8, 8},
            {14, 17, 17, 14, 17, 17, 14}, {14, 17, 17, 15, 1, 1, 14}
    };
    private static final int[] SEGMENTS = {63, 6, 91, 79, 102, 109, 125, 7, 127, 111};
    private static final float[][] SEGMENT_LINES = {
            {0.18f, 0.06f, 0.82f, 0.06f}, {0.9f, 0.13f, 0.9f, 0.43f},
            {0.9f, 0.57f, 0.9f, 0.87f}, {0.18f, 0.94f, 0.82f, 0.94f},
            {0.1f, 0.57f, 0.1f, 0.87f}, {0.1f, 0.13f, 0.1f, 0.43f},
            {0.18f, 0.5f, 0.82f, 0.5f}
    };
    private static final String CHINESE_DIGITS = "零一二三四五六七八九";

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF arc = new RectF();
    private final Rect textBounds = new Rect();
    private final Path bolt = new Path();
    private final ValueAnimator flip = ValueAnimator.ofFloat(0f, 1f);
    private final FlipClockFace flipFace = new FlipClockFace(this);
    private final BedsideCoreFaces bedsideCore = new BedsideCoreFaces(this);
    private final BedsideDataFaces bedsideData = new BedsideDataFaces(this);
    private final boolean thumbnail;
    private final Runnable tick = this::updateTime;
    private final BroadcastReceiver timeChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            stopFlip();
            updateTime();
        }
    };

    private ClockPreferences.Face face = ClockPreferences.Face.DUSK;
    private ClockPreferences.City city = ClockPreferences.City.BEIJING;
    private ClockPalette palette;
    private int paletteDetail;
    private int palettePanel;
    private FlipClockFace.Frame flipFrame;
    private BedsideState bedsideState;
    private PowerState power = new PowerState(0, -1);
    private boolean night;
    private boolean listening;
    private boolean use24Hour;
    private boolean smoothSweep;
    private ZonedDateTime time = ZonedDateTime.now();
    private long sampledAtNanos;
    private String hour = "";
    private String minute = "";
    private String second = "";
    private String dayPeriod = "";
    private String date = "";
    private String weekday = "";
    private String battery = "";
    private String oldHour = "";
    private String oldMinute = "";
    private String oldSecond = "";
    private float flipProgress = 1;

    ClockView(Context context, boolean thumbnail) {
        super(context);
        this.thumbnail = thumbnail;
        flip.setDuration(370);
        flip.setInterpolator(new LinearInterpolator());
        flip.addUpdateListener(animation -> {
            flipProgress = (float) animation.getAnimatedValue();
            invalidate();
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    void setAppearance(ClockPreferences.Face face, ClockPalette palette, ClockPreferences.City city) {
        boolean faceChanged = this.face != face;
        this.face = face;
        this.palette = palette;
        this.city = city;
        if (palette != null) {
            int detail = ClockPalette.mix(palette.background(), palette.primary(), .82f);
            paletteDetail = ClockPalette.contrast(detail, palette.background()) >= 3 ? detail : palette.primary();
            palettePanel = ClockPalette.mix(palette.background(), palette.primary(), .12f);
        }
        if (faceChanged) {
            stopFlip();
            // Refresh the seconds immediately on a change between minute and second faces.
            hour = "";
            updateTime();
        } else {
            refreshFaceState();
        }
        describeClock();
        invalidate();
    }

    void setPower(PowerState power) {
        if (this.power.equals(power)) return;
        this.power = power;
        battery = power.percent() >= 0 ? power.percent() + "%" : "";
        refreshFaceState();
        describeClock();
        invalidate();
    }

    void setNight(boolean night) {
        this.night = night;
        refreshFaceState();
        invalidate();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (isAttachedToWindow()) observeTime(visibility == VISIBLE);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        observeTime(getWindowVisibility() == VISIBLE);
    }

    @Override
    protected void onDetachedFromWindow() {
        observeTime(false);
        super.onDetachedFromWindow();
    }

    private void observeTime(boolean visible) {
        if (visible == listening) return;
        listening = visible;
        if (visible) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            PowerState.register(getContext(), timeChanges, filter);
            updateTime();
        } else {
            removeCallbacks(tick);
            getContext().unregisterReceiver(timeChanges);
            stopFlip();
        }
    }

    private void updateTime() {
        ZonedDateTime now = ZonedDateTime.now();
        long previousSecond = time.toEpochSecond();
        boolean minuteChanged = date.isEmpty() || now.toEpochSecond() / 60 != previousSecond / 60
                || !now.getZone().equals(time.getZone());
        boolean motion = ValueAnimator.areAnimatorsEnabled();
        time = now;
        sampledAtNanos = SystemClock.elapsedRealtimeNanos();
        use24Hour = DateFormat.is24HourFormat(getContext());
        smoothSweep = motion && face.sweeps() && !thumbnail;
        int number = use24Hour ? now.getHour() : (now.getHour() + 11) % 12 + 1;
        String nextHour = use24Hour ? twoDigits(number) : Integer.toString(number);
        String nextMinute = twoDigits(now.getMinute());
        String nextSecond = twoDigits(now.getSecond());
        boolean animate = face.flips() && !thumbnail && listening && !hour.isEmpty() && motion
                && now.toEpochSecond() == previousSecond + 1 && !nextSecond.equals(second);
        if (animate) {
            flip.cancel();
            oldHour = hour;
            oldMinute = minute;
            oldSecond = second;
            flipProgress = 0;
        }
        hour = nextHour;
        minute = nextMinute;
        second = nextSecond;
        dayPeriod = use24Hour ? "" : (now.getHour() < 12 ? "上午" : "下午");
        if (minuteChanged) {
            date = now.format(DATE);
            weekday = now.format(WEEKDAY);
        }
        if (minuteChanged || face.flips()) describeClock();
        refreshFaceState();
        if (animate) flip.start();
        invalidate();
        removeCallbacks(tick);
        if (listening) {
            long interval = face.flips() || face.sweeps() ? 1_000L : 60_000L;
            postDelayed(tick, interval - Math.floorMod(System.currentTimeMillis(), interval));
        }
    }

    private static String twoDigits(int value) {
        return value < 10 ? "0" + value : Integer.toString(value);
    }

    private double sweptSeconds() {
        if (!smoothSweep || sampledAtNanos == 0) return time.getSecond();
        double elapsed = (SystemClock.elapsedRealtimeNanos() - sampledAtNanos) / 1_000_000_000d;
        return time.getSecond() + time.getNano() / 1_000_000_000d + elapsed;
    }

    private void stopFlip() {
        flip.cancel();
        flipProgress = 1;
    }

    private void describeClock() {
        if (hour.isEmpty()) return;
        String level = battery.isEmpty() ? "" : "，电量" + battery;
        String seconds = face.flips() ? second + "秒" : "";
        String spokenTime = dayPeriod + hour + "点" + minute + "分" + seconds + "，" + date + weekday;
        if (face.hasCity()) {
            ZonedDateTime remote = time.withZoneSameInstant(city.zone);
            int displayHour = use24Hour ? remote.getHour() : (remote.getHour() + 11) % 12 + 1;
            String period = use24Hour ? "" : remote.getHour() < 12 ? "上午" : "下午";
            String remoteTime = city.title + "，" + period + displayHour + "点" + remote.getMinute()
                    + "分，" + remote.format(DATE) + remote.format(WEEKDAY);
            spokenTime = face == ClockPreferences.Face.WORLD_MAP ? remoteTime : spokenTime + "，" + remoteTime;
        }
        setContentDescription(face.title + "，" + spokenTime + level + (power.wireless() ? "，无线充电中" : ""));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean landscape = getWidth() > getHeight() * 1.25f;
        float width = landscape ? 820 : 390;
        float height = landscape ? 360 : 670;
        float scale = Math.min(getWidth() / width, getHeight() / height);
        canvas.drawColor(backdrop());
        canvas.save();
        canvas.translate((getWidth() - width * scale) / 2f, (getHeight() - height * scale) / 2f);
        canvas.scale(scale, scale);
        if (!thumbnail) {
            int shiftIndex = (int) Math.floorMod(time.toEpochSecond() / 120, (long) OFFSETS.length);
            int[] shift = OFFSETS[shiftIndex];
            canvas.translate(shift[0] * 7, shift[1] * 7);
        }
        switch (face) {
            case DUSK -> drawDusk(canvas, landscape);
            case DAYLIGHT -> drawDaylight(canvas, landscape);
            case FLAP, GRAPHITE_FLAP ->
                    flipFace.draw(canvas, landscape, face == ClockPreferences.Face.GRAPHITE_FLAP, flipFrame, flipProgress);
            case SILVER -> drawSilver(canvas, landscape);
            case ORBIT -> drawOrbit(canvas, landscape);
            case MODULE -> drawModule(canvas, landscape);
            case MATRIX -> drawDisplay(canvas, landscape, false);
            case AURORA -> drawAurora(canvas, landscape);
            case PRINT -> drawPrint(canvas, landscape);
            case TERMINAL -> drawDisplay(canvas, landscape, true);
            case HOURGLASS -> drawHourglass(canvas, landscape);
            case VERTICAL -> drawVertical(canvas, landscape);
            case CLASSIC_DIAL, ENERGY_DIAL, GIANT_DIGITS, STATION_DIAL, INSTRUMENT_DIAL, MINIMAL_HANDS ->
                    bedsideCore.draw(canvas, landscape, face, bedsideState);
            case WORLD_MAP, MONTH_CALENDAR, LUNAR, DUAL_ZONE ->
                    bedsideData.draw(canvas, landscape, face, bedsideState);
        }
        canvas.restore();
        if (listening && smoothSweep && isShown()) postInvalidateOnAnimation();
    }

    private void refreshFaceState() {
        if (face.flips()) {
            flipFrame = new FlipClockFace.Frame(hour, minute, second, oldHour, oldMinute, oldSecond,
                    date, weekday, dayPeriod, night);
        } else if (face.family == ClockPreferences.Family.BEDSIDE) {
            bedsideState = new BedsideState(time, hour, minute, dayPeriod, date, weekday, power, night,
                    use24Hour, city, smoothSweep, sampledAtNanos);
        }
    }

    int backdrop() {
        if (night) return Color.BLACK;
        if (palette != null) return palette.background();
        return defaultBackdrop(face);
    }

    static int defaultBackdrop(ClockPreferences.Face face) {
        return switch (face) {
            case ORBIT, AURORA -> 0xFF080710;
            case MODULE, VERTICAL -> 0xFF050B11;
            case MATRIX, TERMINAL -> 0xFF050B08;
            case PRINT, HOURGLASS -> 0xFF0D0909;
            default -> Color.BLACK;
        };
    }

    int color(int original) {
        return palette == null || night ? original : palette.primary();
    }

    int accentColor(int original) {
        return palette == null || night ? original : palette.accent();
    }

    int detailColor(int original) {
        return palette == null || night ? original : paletteDetail;
    }

    int panelColor(int original) {
        return palette == null || night ? original : palettePanel;
    }

    private void drawDusk(Canvas canvas, boolean wide) {
        int ink = color(night ? 0xFFE4534D : 0xFFFFBC92);
        int accent = accentColor(ink);
        int detail = detailColor(night ? 0xFFC35953 : 0xFFF2D7CB);
        int muted = detailColor(night ? 0xFFA34B46 : 0xFFCAA798);
        int rule = panelColor(night ? 0xFF592321 : 0xFF593426);
        if (wide) {
            float size = 196;
            float left = 37;
            float hourWidth = measure(hour, size, DUSK);
            float minuteWidth = measure(minute, size, DUSK);
            float start = left + (512 - (hourWidth + minuteWidth + 51)) / 2f;
            drawText(canvas, hour, start, 233, size, DUSK, ink, Paint.Align.LEFT);
            drawText(canvas, minute, start + hourWidth + 51, 233, size, DUSK, ink, Paint.Align.LEFT);
            float center = start + hourWidth + 25.5f;
            separator(canvas, center, 156, 8, accent);
            separator(canvas, center, 196, 8, accent);
            drawText(canvas, dayPeriod, start, 266, 20, LABEL, muted, Paint.Align.LEFT);
            line(canvas, 566, 104, 566, 257, 1.6f, rule);
            drawText(canvas, date, 601, 148, 32, LABEL, detail, Paint.Align.LEFT);
            drawText(canvas, weekday, 602, 186, 24, LABEL, muted, Paint.Align.LEFT);
            drawBattery(canvas, 602, 234, false, accent, muted, rule);
        } else {
            drawText(canvas, dayPeriod, 195, 106, 20, LABEL, muted, Paint.Align.CENTER);
            drawText(canvas, hour, 195, 273, 221, DUSK, ink, Paint.Align.CENTER);
            float minuteLeft = 195 - measure(minute, 221, DUSK) / 2f;
            separator(canvas, minuteLeft - 20, 387, 6.5f, accent);
            separator(canvas, minuteLeft - 20, 413, 6.5f, accent);
            drawText(canvas, minute, 195, 453, 221, DUSK, ink, Paint.Align.CENTER);
            line(canvas, 143, 489, 247, 489, 1.35f, rule);
            drawText(canvas, date + "  " + weekday, 195, 533, 25, LABEL, detail, Paint.Align.CENTER);
            drawBattery(canvas, 195, 573, true, accent, muted, rule);
        }
    }

    private void drawOrbit(Canvas canvas, boolean wide) {
        int ink = color(night ? 0xFFAD8EB9 : 0xFFF2EBFF);
        int accent = accentColor(night ? 0xFFA579AF : 0xFFCDBCFF);
        int muted = detailColor(night ? 0xFF9471A0 : 0xFFC0B3D0);
        int rule = panelColor(night ? 0xFF3A2542 : 0xFF3D3253);
        if (wide) {
            drawDial(canvas, 231, 180, 133, ink, accent, muted, rule);
            drawText(canvas, dayPeriod, 448, 105, 19, LABEL, muted, Paint.Align.LEFT);
            drawText(canvas, hour + ":" + minute, 441, 202, 118, ORBIT, ink, Paint.Align.LEFT);
            drawText(canvas, date + "  " + weekday, 448, 245, 24, LABEL, muted, Paint.Align.LEFT);
            drawBattery(canvas, 448, 281, false, accent, muted, rule);
        } else {
            drawDial(canvas, 195, 237, 147, ink, accent, muted, rule);
            drawText(canvas, dayPeriod, 195, 436, 20, LABEL, muted, Paint.Align.CENTER);
            drawText(canvas, hour + ":" + minute, 195, 500, 96, ORBIT, ink, Paint.Align.CENTER);
            drawText(canvas, date + "  " + weekday, 195, 544, 25, LABEL, muted, Paint.Align.CENTER);
            drawBattery(canvas, 195, 585, true, accent, muted, rule);
        }
    }

    private void drawDaylight(Canvas canvas, boolean wide) {
        int ink = color(tone(0xFFF9F4E8));
        int detail = detailColor(tone(0xFFD9D0BD));
        int accent = accentColor(ink);
        int rule = panelColor(0xFF493D30);
        float x = wide ? 410 : 195;
        String digits = hour + ":" + minute;
        if (wide) {
            float baseline = 230;
            drawText(canvas, digits, x, baseline, 218, THIN, ink, Paint.Align.CENTER);
            if (!dayPeriod.isEmpty()) {
                paint.getTextBounds(digits, 0, digits.length(), textBounds);
                float digitsTop = baseline + textBounds.top;
                paint.setTypeface(LABEL);
                paint.setTextSize(22);
                paint.getTextBounds(dayPeriod, 0, dayPeriod.length(), textBounds);
                float periodBaseline = digitsTop - 14 - textBounds.bottom;
                drawText(canvas, dayPeriod, x, periodBaseline, 22, LABEL, detail, Paint.Align.CENTER);
            }
            line(canvas, 198, 253, 622, 253, 1, panelColor(0xFF4A4135));
            drawText(canvas, date + "  " + weekday, 202, 298, 24, LABEL, detail, Paint.Align.LEFT);
            drawBattery(canvas, 504, 288, false, accent, detail, rule);
        } else {
            drawText(canvas, dayPeriod, x, 176, 22, LABEL, detail, Paint.Align.CENTER);
            drawText(canvas, digits, x, 374, 119, THIN, ink, Paint.Align.CENTER);
            centeredDetails(canvas, x, 468, accent, detail, rule);
        }
    }

    private void drawSilver(Canvas canvas, boolean wide) {
        int ink = color(tone(0xFFE4ECF2));
        int detail = detailColor(tone(0xFFB7C4D0));
        int accent = accentColor(tone(0xFFF5AE78));
        int rule = panelColor(0xFF33343D);
        float x = wide ? 258 : 195;
        float y = wide ? 180 : 238;
        float radius = wide ? 128 : 136;
        stroke(panelColor(night ? 0xFF522A29 : 0xFF44515A), 2);
        canvas.drawCircle(x, y, radius, paint);
        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI / 2;
            float dx = (float) Math.cos(angle);
            float dy = (float) Math.sin(angle);
            line(canvas, x + dx * (radius - 24), y + dy * (radius - 24),
                    x + dx * (radius - 12), y + dy * (radius - 12), 2.1f, ink);
        }
        double seconds = sweptSeconds();
        float minutePosition = (float) (time.getMinute() + seconds / 60);
        hand(canvas, x, y, (time.getHour() % 12 + minutePosition / 60) * 30, radius * .54f, 6, ink);
        hand(canvas, x, y, minutePosition * 6, radius * .78f, 2.5f, detail);
        hand(canvas, x, y, (float) (seconds * 6), radius * .90f, 1.4f, accent);
        fill(accent);
        canvas.drawCircle(x, y, 5, paint);
        if (wide) {
            drawText(canvas, dayPeriod, 471, 100, 19, LABEL, detail, Paint.Align.LEFT);
            drawText(canvas, hour + ":" + minute, 466, 191, 108, THIN, ink, Paint.Align.LEFT);
            drawText(canvas, date + "  " + weekday, 471, 234, 23, LABEL, detail, Paint.Align.LEFT);
            drawBattery(canvas, 471, 273, false, accent, detail, rule);
        } else {
            drawText(canvas, dayPeriod, 195, 432, 20, LABEL, detail, Paint.Align.CENTER);
            drawText(canvas, hour + ":" + minute, 195, 502, 92, THIN, ink, Paint.Align.CENTER);
            centeredDetails(canvas, 195, 544, accent, detail, rule);
        }
    }

    private void drawModule(Canvas canvas, boolean wide) {
        int ink = color(tone(0xFFBDEAF1));
        int detail = detailColor(tone(0xFFABC5E5));
        int accent = accentColor(ink);
        int panel = panelColor(night ? 0xFF1D1025 : 0xFF10262F);
        float top = wide ? 79 : 144;
        float tile = wide ? 219 : 151;
        float height = wide ? 202 : 170;
        float x = wide ? 53 : 35;
        for (int i = 0; i < 2; i++) {
            float left = x + (tile + 16) * i;
            block(canvas, left, top, tile, height, 29, panel);
            drawText(canvas, i == 0 ? hour : minute, left + tile / 2, top + height * .69f,
                    wide ? 139 : 108, DUSK, ink, Paint.Align.CENTER);
            drawText(canvas, i == 0 ? "时" : "分", left + 18, top + height - 15,
                    18, LABEL, detail, Paint.Align.LEFT);
        }
        drawText(canvas, dayPeriod, x + 6, top - 17, 20, LABEL, detail, Paint.Align.LEFT);
        if (wide) {
            block(canvas, 523, 79, 240, 110, 26, panel);
            block(canvas, 523, 201, 240, 80, 26, panel);
            drawText(canvas, date, 548, 126, 32, LABEL, ink, Paint.Align.LEFT);
            drawText(canvas, weekday, 549, 162, 21, LABEL, detail, Paint.Align.LEFT);
            drawBattery(canvas, 549, 242, false, accent, detail, panelColor(0xFF384851));
        } else {
            block(canvas, 35, 330, 318, 139, 26, panel);
            drawText(canvas, date + "  " + weekday, 57, 385, 25, LABEL, ink, Paint.Align.LEFT);
            drawBattery(canvas, 58, 431, false, accent, detail, panelColor(0xFF384851));
        }
    }

    private void drawDisplay(Canvas canvas, boolean wide, boolean segmented) {
        int ink = color(tone(segmented ? 0xFFD2EF91 : 0xFFACF1CD));
        int accent = accentColor(ink);
        int detail = detailColor(tone(segmented ? 0xFFAFC382 : 0xFF9EC7BA));
        int idle = panelColor(night ? 0xFF24151C : segmented ? 0xFF273018 : 0xFF153228);
        float x = wide ? 410 : 195;
        float cell = wide ? 22 : 12;
        String digits = hour + ":" + minute;
        float left = x - (digits.length() * 6 - 4) * cell / 2;
        float y = wide ? 108 : 255;
        for (int index = 0; index < digits.length(); index++) {
            char digit = digits.charAt(index);
            if (digit == ':') {
                fill(accent);
                canvas.drawCircle(left + cell, y + cell * 2, cell * .26f, paint);
                canvas.drawCircle(left + cell, y + cell * 4.5f, cell * .26f, paint);
                left += 3 * cell;
                continue;
            }
            int value = digit - '0';
            if (segmented) {
                int mask = SEGMENTS[value];
                for (int segment = 0; segment < SEGMENT_LINES.length; segment++) {
                    float[] points = SEGMENT_LINES[segment];
                    int color = (mask & (1 << segment)) == 0 ? idle : ink;
                    line(canvas, left + points[0] * cell * 4, y + points[1] * cell * 6,
                            left + points[2] * cell * 4, y + points[3] * cell * 6, cell * .47f, color);
                }
            } else {
                for (int row = 0; row < 7; row++) {
                    for (int column = 0; column < 5; column++) {
                        fill((DOT_DIGITS[value][row] & (16 >> column)) == 0 ? idle : ink);
                        canvas.drawCircle(left + cell * column, y + cell * row, cell * .34f, paint);
                    }
                }
            }
            left += 6 * cell;
        }
        drawText(canvas, dayPeriod, x, y - 32, 21, LABEL, detail, Paint.Align.CENTER);
        centeredDetails(canvas, x, wide ? 290 : 411, accent, detail, idle);
    }

    private void drawAurora(Canvas canvas, boolean wide) {
        int top = color(tone(0xFFE7B2FF));
        int bottom = accentColor(tone(0xFF7C9CFF));
        int detail = detailColor(tone(0xFFC7C9F3));
        float center = wide ? 410 : 195;
        float size = wide ? 192 : 173;
        float baseline = wide ? 224 : 281;
        float hourX = wide ? 274 : 195;
        float minuteX = wide ? 539 : 195;
        float minuteY = wide ? baseline : 435;
        stroke(top, wide ? 2.5f : 2);
        paint.setTypeface(ORBIT);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(hour, hourX, baseline, paint);
        fill(bottom);
        paint.setShader(new LinearGradient(0, minuteY - size * .73f, 0, minuteY,
                top, bottom, Shader.TileMode.CLAMP));
        canvas.drawText(minute, minuteX, minuteY, paint);
        paint.setShader(null);
        if (wide) {
            separator(canvas, center, 158, 6, top);
            separator(canvas, center, 192, 6, bottom);
        }
        drawText(canvas, dayPeriod, center, wide ? 65 : 142, 21, LABEL, detail, Paint.Align.CENTER);
        centeredDetails(canvas, center, wide ? 281 : 503, bottom, detail, panelColor(0xFF352C53));
    }

    private void drawPrint(Canvas canvas, boolean wide) {
        int ink = color(tone(0xFFF0DBAA));
        int detail = detailColor(tone(0xFFD1BFA0));
        int rule = panelColor(night ? 0xFF54251C : 0xFF5F4D36);
        float x = wide ? 65 : 37;
        float right = wide ? 755 : 353;
        float top = wide ? 63 : 165;
        line(canvas, x, top, right, top, 2, rule);
        drawText(canvas, weekday, x, top + 45, 28, LABEL, detail, Paint.Align.LEFT);
        drawText(canvas, date, right, top + 45, 28, LABEL, detail, Paint.Align.RIGHT);
        drawText(canvas, hour + ":" + minute, (right + x) / 2, top + (wide ? 195 : 214),
                wide ? 174 : 108, SERIF, ink, Paint.Align.CENTER);
        float foot = top + (wide ? 220 : 248);
        line(canvas, x, foot, right, foot, 2, rule);
        drawText(canvas, dayPeriod, x, foot + 41, 23, LABEL, detail, Paint.Align.LEFT);
        drawBattery(canvas, right - 121, foot + 33, false, accentColor(ink), detail, rule);
    }

    private void drawHourglass(Canvas canvas, boolean wide) {
        int ink = color(tone(0xFFFFCAD8));
        int outer = accentColor(tone(0xFFF291AD));
        int inner = color(tone(0xFFF1B276));
        int rule = panelColor(night ? 0xFF402225 : 0xFF492D3E);
        float x = wide ? 232 : 195;
        float y = wide ? 180 : 245;
        progressRing(canvas, x, y, 123, 360 * time.getMinute() / 60f, outer, rule);
        progressRing(canvas, x, y, 98, 360 * time.getHour() / 24f, inner, rule);
        drawText(canvas, minute, x, y + 20, 64, MONO, outer, Paint.Align.CENTER);
        float infoX = wide ? 566 : 195;
        drawText(canvas, dayPeriod, infoX, wide ? 102 : 411, 21, LABEL, ink, Paint.Align.CENTER);
        drawText(canvas, hour + ":" + minute, infoX, wide ? 213 : 505, wide ? 123 : 102,
                THIN, ink, Paint.Align.CENTER);
        centeredDetails(canvas, infoX, wide ? 256 : 550, outer, ink, rule);
    }

    private void drawVertical(Canvas canvas, boolean wide) {
        int ink = color(tone(0xFFBADDFE));
        int detail = detailColor(tone(0xFFADC6DB));
        int rule = panelColor(night ? 0xFF3E232C : 0xFF2A4B63);
        float x = wide ? 263 : 195;
        float y = wide ? 102 : 184;
        drawColumn(canvas, chineseNumber(hour) + "时", x + 69, y, ink);
        drawColumn(canvas, chineseNumber(minute) + "分", x - 69, y, ink);
        line(canvas, x, y - 46, x, y + 192, 1.4f, rule);
        float infoX = wide ? 577 : 195;
        drawText(canvas, dayPeriod, infoX, wide ? 120 : 466, 22, LABEL, detail, Paint.Align.CENTER);
        centeredDetails(canvas, infoX, wide ? 183 : 516, accentColor(ink), detail, rule);
    }

    private void drawColumn(Canvas canvas, String value, float x, float y, int ink) {
        for (int i = 0; i < value.length(); i++) {
            drawText(canvas, value.substring(i, i + 1), x, y + i * 58, 51, LABEL, ink, Paint.Align.CENTER);
        }
    }

    private String chineseNumber(String value) {
        if (value.isEmpty()) return "";
        int number = Integer.parseInt(value);
        int tens = number / 10;
        int ones = number % 10;
        if (tens == 0) return String.valueOf(CHINESE_DIGITS.charAt(ones));
        String prefix = tens == 1 ? "十" : CHINESE_DIGITS.charAt(tens) + "十";
        return ones == 0 ? prefix : prefix + CHINESE_DIGITS.charAt(ones);
    }

    private void progressRing(Canvas canvas, float x, float y, float radius, float amount, int ink, int track) {
        stroke(track, 7);
        canvas.drawCircle(x, y, radius, paint);
        if (amount <= 0) return;
        arc.set(x - radius, y - radius, x + radius, y + radius);
        stroke(ink, 7);
        canvas.drawArc(arc, -90, amount, false, paint);
    }

    private int tone(int normal) {
        if (!night) return normal;
        return switch (face.family) {
            case APPLE -> 0xFFD76255;
            case SAMSUNG -> 0xFFA78CC5;
            case INDEPENDENT -> 0xFFBF8581;
            case BEDSIDE -> 0xFFA3B9B0;
        };
    }

    private void centeredDetails(Canvas canvas, float x, float y, int ink, int detail, int rule) {
        drawText(canvas, date + "  " + weekday, x, y, 24, LABEL, detail, Paint.Align.CENTER);
        drawBattery(canvas, x, y + 32, true, ink, detail, rule);
    }

    void block(Canvas canvas, float left, float top, float width, float height, float radius, int color) {
        fill(color);
        canvas.drawRoundRect(left, top, left + width, top + height, radius, radius, paint);
    }

    private void drawDial(Canvas canvas, float x, float y, float radius, int ink,
                          int accent, int muted, int rule) {
        stroke(rule, 1.5f);
        canvas.drawCircle(x, y, radius, paint);
        for (int tick = 0; tick < 60; tick++) {
            boolean quarter = tick % 15 == 0;
            boolean hourTick = tick % 5 == 0;
            float angle = (float) (tick * Math.PI / 30);
            float inner = radius - (quarter ? 23 : hourTick ? 17 : 12);
            float outer = radius - 7;
            float dx = (float) Math.sin(angle);
            float dy = (float) -Math.cos(angle);
            line(canvas, x + dx * inner, y + dy * inner, x + dx * outer, y + dy * outer,
                    quarter ? 2.6f : hourTick ? 1.65f : 1.1f, hourTick ? accent : rule);
        }
        drawText(canvas, "12", x, y - radius + 48, 20, LABEL, muted, Paint.Align.CENTER);
        drawText(canvas, "3", x + radius - 42, y + 7, 19, LABEL, muted, Paint.Align.CENTER);
        drawText(canvas, "6", x, y + radius - 36, 19, LABEL, muted, Paint.Align.CENTER);
        drawText(canvas, "9", x - radius + 42, y + 7, 19, LABEL, muted, Paint.Align.CENTER);

        if (power.percent() >= 0) {
            float ring = radius + 5;
            arc.set(x - ring, y - ring, x + ring, y + ring);
            stroke(rule, 3);
            canvas.drawArc(arc, 38, 104, false, paint);
            if (power.percent() > 0) {
                stroke(accent, 3);
                canvas.drawArc(arc, 142, -104 * power.percent() / 100f, false, paint);
            }
        }
        double seconds = sweptSeconds();
        float minutePosition = (float) (time.getMinute() + seconds / 60);
        hand(canvas, x, y, (time.getHour() % 12 + minutePosition / 60) * 30, radius * 0.51f, 8, ink);
        hand(canvas, x, y, minutePosition * 6, radius * 0.72f, 4, accent);
        hand(canvas, x, y, (float) (seconds * 6), radius * 0.85f, 1.5f, accentColor(0xFFDDA4E9));
        fill(accent);
        canvas.drawCircle(x, y, 7, paint);
        fill(backdrop());
        canvas.drawCircle(x, y, 2.6f, paint);
    }

    void hand(Canvas canvas, float x, float y, float degrees, float length, float width, int color) {
        double angle = Math.toRadians(degrees);
        float dx = (float) Math.sin(angle);
        float dy = (float) -Math.cos(angle);
        line(canvas, x - dx * 12, y - dy * 12, x + dx * length, y + dy * length, width, color);
    }

    void drawBattery(Canvas canvas, float x, float y, boolean centered, int accent, int muted, int rule) {
        if (battery.isEmpty()) return;
        float textSize = 23;
        float width = 43 + measure(battery, textSize, LABEL) + (power.connected() ? 22 : 0);
        float left = centered ? x - width / 2 : x;
        stroke(muted, 1.6f);
        canvas.drawRoundRect(left, y - 9, left + 30, y + 8, 4, 4, paint);
        line(canvas, left + 33, y - 2, left + 33, y + 2, 2, muted);
        fill(rule);
        canvas.drawRoundRect(left + 4, y - 5, left + 26, y + 4, 1.5f, 1.5f, paint);
        if (power.percent() > 0) {
            fill(accent);
            canvas.drawRoundRect(left + 4, y - 5, left + 4 + 22 * power.percent() / 100f,
                    y + 4, 1.5f, 1.5f, paint);
        }
        drawText(canvas, battery, left + 43, y + 7, textSize, LABEL, muted, Paint.Align.LEFT);
        if (power.connected()) {
            float end = left + width - 19;
            fill(accent);
            bolt.rewind();
            bolt.moveTo(end + 7, y - 9);
            bolt.lineTo(end, y + 1);
            bolt.lineTo(end + 5, y + 1);
            bolt.lineTo(end + 3, y + 9);
            bolt.lineTo(end + 12, y - 2);
            bolt.lineTo(end + 7, y - 2);
            bolt.lineTo(end + 9, y - 9);
            bolt.close();
            canvas.drawPath(bolt, paint);
        }
    }

    private void separator(Canvas canvas, float x, float y, float radius, int color) {
        fill(color);
        canvas.save();
        canvas.rotate(45, x, y);
        canvas.drawRoundRect(x - radius, y - radius, x + radius, y + radius, 2.5f, 2.5f, paint);
        canvas.restore();
    }

    void line(Canvas canvas, float x, float y, float endX, float endY, float width, int color) {
        stroke(color, width);
        canvas.drawLine(x, y, endX, endY, paint);
    }

    private void fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    private void stroke(int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(color);
    }

    float measure(String value, float size, Typeface font) {
        paint.setTypeface(font);
        paint.setTextSize(size);
        return paint.measureText(value);
    }

    void drawText(Canvas canvas, String text, float x, float y, float size, Typeface font,
                          int color, Paint.Align align) {
        fill(color);
        paint.setTypeface(font);
        paint.setTextSize(size);
        paint.setTextAlign(align);
        canvas.drawText(text, x, y, paint);
    }
}
