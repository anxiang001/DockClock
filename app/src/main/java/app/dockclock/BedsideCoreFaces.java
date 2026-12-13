package app.dockclock;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.time.ZonedDateTime;

final class BedsideCoreFaces {
    private static final Typeface LABEL = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface CONDENSED = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private static final Palette DAY = new Palette(0xFFFAFCFA, 0xFFA9B2AC, 0xFF33413A, 0xFF78F4AD);
    private static final Palette NIGHT = new Palette(0xFF929E96, 0xFF717D75, 0xFF29332D, 0xFF6AA681);
    private static final String[] HOURS = {"12", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"};
    private static final String[] SECONDS = {
            "00", "01", "02", "03", "04", "05", "06", "07", "08", "09",
            "10", "11", "12", "13", "14", "15", "16", "17", "18", "19",
            "20", "21", "22", "23", "24", "25", "26", "27", "28", "29",
            "30", "31", "32", "33", "34", "35", "36", "37", "38", "39",
            "40", "41", "42", "43", "44", "45", "46", "47", "48", "49",
            "50", "51", "52", "53", "54", "55", "56", "57", "58", "59"
    };
    private static final float[] TICK_X = new float[60];
    private static final float[] TICK_Y = new float[60];

    static {
        for (int mark = 0; mark < 60; mark++) {
            double angle = Math.PI * mark / 30.0;
            TICK_X[mark] = (float) Math.sin(angle);
            TICK_Y[mark] = -(float) Math.cos(angle);
        }
    }

    private final ClockView view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();
    private final Path chargeBolt = new Path();
    private final Path minuteHand = new Path();
    private BedsideState prepared;
    private Palette palette;
    private String timeText;
    private String dateText;
    private String periodTimeText;
    private String periodDateText;
    private String levelText;
    private String powerLineText;

    BedsideCoreFaces(ClockView view) {
        this.view = view;
    }

    void draw(Canvas canvas, boolean wide, ClockPreferences.Face face, BedsideState state) {
        prepare(state);
        Palette colors = palette;
        switch (face) {
            case CLASSIC_DIAL -> drawClassic(canvas, wide, state, colors);
            case ENERGY_DIAL -> drawEnergy(canvas, wide, state, colors);
            case GIANT_DIGITS -> drawGiant(canvas, wide, state, colors);
            case STATION_DIAL -> drawStation(canvas, wide, state, colors);
            case INSTRUMENT_DIAL -> drawInstrument(canvas, wide, state, colors);
            case MINIMAL_HANDS -> drawMinimal(canvas, wide, state, colors);
            default -> throw new IllegalArgumentException("Unsupported bedside face " + face);
        }
    }

    private void prepare(BedsideState state) {
        if (prepared == state) return;
        prepared = state;
        Palette original = state.night() ? NIGHT : DAY;
        palette = new Palette(view.color(original.ink()), view.detailColor(original.detail()),
                view.panelColor(original.track()), view.accentColor(original.green()));
        timeText = state.hour() + ":" + state.minute();
        dateText = state.date() + "  " + state.weekday();
        String period = state.dayPeriod();
        periodTimeText = period.isEmpty() ? timeText : period + "  " + timeText;
        periodDateText = period.isEmpty() ? dateText : period + "  " + dateText;
        PowerState power = state.power();
        levelText = power.percent() < 0 ? "—" : power.percent() + "%";
        if (power.percent() < 0) powerLineText = gaugeStatus(power);
        else powerLineText = power.connected() ? levelText + "  " + gaugeStatus(power) : levelText;
    }

    private void drawClassic(Canvas canvas, boolean wide, BedsideState state, Palette colors) {
        float dialX = wide ? 207 : 195;
        float dialY = wide ? 180 : 225;
        drawDial(canvas, dialX, dialY, wide ? 137 : 140, true, state, colors, redHand(state));

        if (wide) {
            float x = 398;
            String clock = timeText;
            view.drawText(canvas, clock, x - 5, 188, fit(clock, LIGHT, 131, 352),
                    LIGHT, colors.ink(), Paint.Align.LEFT);
            view.drawText(canvas, state.dayPeriod(), x + 2, 80, 23,
                    LABEL, colors.detail(), Paint.Align.LEFT);
            view.line(canvas, x, 209, 738, 209, 1.3f, colors.track());
            view.drawText(canvas, dateText, x + 2, 250, 31,
                    LABEL, colors.ink(), Paint.Align.LEFT);
            drawPowerLine(canvas, x + 3, 286, false, state.power(), colors);
        } else {
            String clock = timeText;
            view.drawText(canvas, state.dayPeriod(), 195, 412, 20,
                    LABEL, colors.detail(), Paint.Align.CENTER);
            view.drawText(canvas, clock, 195, 506, fit(clock, LIGHT, 106, 346),
                    LIGHT, colors.ink(), Paint.Align.CENTER);
            view.drawText(canvas, dateText, 195, 553, 28,
                    LABEL, colors.ink(), Paint.Align.CENTER);
            drawPowerLine(canvas, 195, 595, true, state.power(), colors);
        }
    }

    private void drawEnergy(Canvas canvas, boolean wide, BedsideState state, Palette colors) {
        if (wide) {
            float x = 216;
            drawDial(canvas, x, 158, 113, false, state, colors, colors.green());
            view.drawText(canvas, periodTimeText, x, 313, 31,
                    LABEL, colors.ink(), Paint.Align.CENTER);
            view.line(canvas, 412, 87, 412, 272, 1.4f, colors.track());
            drawBatteryGauge(canvas, 610, 158, 106, state.power(), colors);
            view.drawText(canvas, gaugeStatus(state.power()), 610, 313, 25,
                    LABEL, state.power().connected() ? colors.green() : colors.detail(), Paint.Align.CENTER);
        } else {
            drawDial(canvas, 195, 184, 107, false, state, colors, colors.green());
            view.drawText(canvas, periodTimeText, 195, 332, 33,
                    LABEL, colors.ink(), Paint.Align.CENTER);
            view.line(canvas, 156, 362, 234, 362, 1.3f, colors.track());
            drawBatteryGauge(canvas, 195, 475, 83, state.power(), colors);
            view.drawText(canvas, gaugeStatus(state.power()), 195, 600, 24,
                    LABEL, state.power().connected() ? colors.green() : colors.detail(), Paint.Align.CENTER);
        }
    }

    private void drawGiant(Canvas canvas, boolean wide, BedsideState state, Palette colors) {
        if (wide) {
            String clock = timeText;
            float size = fit(clock, CONDENSED, 237, 567);
            view.drawText(canvas, clock, 34, 239, size,
                    CONDENSED, colors.ink(), Paint.Align.LEFT);
            view.drawText(canvas, periodDateText, 43, 284, 26,
                    LABEL, colors.detail(), Paint.Align.LEFT);
            view.line(canvas, 622, 102, 622, 246, 1.6f, colors.track());
            drawGiantPower(canvas, 711, 176, state.power(), colors);
        } else {
            view.drawText(canvas, state.dayPeriod(), 46, 94, 22,
                    LABEL, colors.detail(), Paint.Align.LEFT);
            view.drawText(canvas, state.hour(), 52, 272, 216,
                    CONDENSED, colors.ink(), Paint.Align.LEFT);
            view.drawText(canvas, state.minute(), 103, 452, 216,
                    CONDENSED, colors.ink(), Paint.Align.LEFT);
            view.line(canvas, 51, 338, 67, 338, 5, colors.detail());
            view.line(canvas, 51, 376, 67, 376, 5, colors.detail());
            view.line(canvas, 52, 493, 338, 493, 1.4f, colors.track());
            view.drawText(canvas, dateText, 54, 542, 28,
                    LABEL, colors.ink(), Paint.Align.LEFT);
            drawPowerLine(canvas, 55, 581, false, state.power(), colors);
        }
    }

    private void drawStation(Canvas canvas, boolean wide, BedsideState state, Palette colors) {
        float x = wide ? 410 : 195;
        float y = wide ? 180 : 253;
        float radius = wide ? 138 : 142;
        stroke(colors.track(), 2.4f);
        canvas.drawCircle(x, y, radius, paint);
        filled(colors.ink());
        for (int mark = 0; mark < 12; mark++) {
            boolean major = mark % 3 == 0;
            float halfWidth = major ? 5 : 3.2f;
            canvas.save();
            canvas.rotate(mark * 30, x, y);
            canvas.drawRect(x - halfWidth, y - radius + 7, x + halfWidth,
                    y - radius + (major ? 30 : 21), paint);
            canvas.restore();
        }
        view.hand(canvas, x, y, hours(state), radius * 0.51f, 11f, colors.ink());
        view.hand(canvas, x, y, minutes(state), radius * 0.73f, 6.6f, colors.ink());
        int secondColor = redHand(state);
        float seconds = seconds(state);
        view.hand(canvas, x, y, seconds, radius * 0.84f, 2.4f, secondColor);
        double angle = Math.toRadians(seconds);
        float tip = radius * 0.75f;
        filled(secondColor);
        canvas.drawCircle(x + tip * (float) Math.sin(angle), y - tip * (float) Math.cos(angle), 7.1f, paint);
        canvas.drawCircle(x, y, 7, paint);
        if (wide) {
            float left = 131;
            view.drawText(canvas, state.weekday(), left, 143, 27, LABEL, colors.detail(), Paint.Align.CENTER);
            view.drawText(canvas, state.date(), left, 191, 31, LABEL, colors.ink(), Paint.Align.CENTER);
            view.drawText(canvas, periodTimeText, left, 233, 21, LABEL, colors.detail(), Paint.Align.CENTER);
            drawGiantPower(canvas, 693, 174, state.power(), colors);
        } else {
            view.drawText(canvas, periodTimeText, x, 473, 54, LIGHT, colors.ink(), Paint.Align.CENTER);
            view.drawText(canvas, dateText, x, 530, 28, LABEL, colors.detail(), Paint.Align.CENTER);
            drawPowerLine(canvas, x, 574, true, state.power(), colors);
        }
    }

    private void drawInstrument(Canvas canvas, boolean wide, BedsideState state, Palette colors) {
        float x = wide ? 215 : 195;
        float y = wide ? 178 : 239;
        float radius = wide ? 108 : 112;
        stroke(colors.track(), 1.1f);
        canvas.drawCircle(x, y, radius * 0.72f, paint);
        drawDial(canvas, x, y, radius, false, state, colors, colors.green());
        float scaleRadius = radius + 23;
        for (int mark = 0; mark < 60; mark += 5) {
            view.drawText(canvas, SECONDS[mark], x + TICK_X[mark] * scaleRadius,
                    y + TICK_Y[mark] * scaleRadius + 7, 17, LABEL, colors.detail(), Paint.Align.CENTER);
        }
        if (wide) {
            String clock = timeText;
            view.drawText(canvas, state.dayPeriod(), 407, 88, 21, LABEL, colors.detail(), Paint.Align.LEFT);
            view.drawText(canvas, clock, 400, 166, fit(clock, LIGHT, 108, 323),
                    LIGHT, colors.ink(), Paint.Align.LEFT);
            drawSecondsRail(canvas, 408, 204, 296, state, colors);
            view.drawText(canvas, dateText, 408, 258, 25, LABEL, colors.detail(), Paint.Align.LEFT);
            drawPowerLine(canvas, 407, 290, false, state.power(), colors);
        } else {
            view.drawText(canvas, periodTimeText, x, 468, 47, LIGHT, colors.ink(), Paint.Align.CENTER);
            drawSecondsRail(canvas, 70, 501, 250, state, colors);
            view.drawText(canvas, dateText, x, 566, 26, LABEL, colors.detail(), Paint.Align.CENTER);
            drawPowerLine(canvas, x, 608, true, state.power(), colors);
        }
    }

    private void drawSecondsRail(Canvas canvas, float x, float y, float width, BedsideState state, Palette colors) {
        float offset = width * (float) state.sweepSeconds() / 60;
        view.line(canvas, x, y, x + width, y, 1.5f, colors.track());
        for (int i = 0; i <= 12; i++) {
            float mark = x + width * i / 12;
            view.line(canvas, mark, y - 4, mark, y + 4, 1.3f, colors.track());
        }
        filled(colors.green());
        canvas.drawCircle(x + offset, y, 4.7f, paint);
        int second = Math.floorMod((int) state.sweepSeconds(), 60);
        view.drawText(canvas, SECONDS[second], x + offset, y + 24, 15,
                LABEL, colors.green(), Paint.Align.CENTER);
    }

    private void drawMinimal(Canvas canvas, boolean wide, BedsideState state, Palette colors) {
        float x = wide ? 410 : 195;
        float y = wide ? 166 : 271;
        float radius = wide ? 119 : 141;
        for (int mark = 0; mark < 60; mark += 5) {
            boolean major = mark % 15 == 0;
            filled(major ? colors.detail() : colors.track());
            canvas.drawCircle(x + TICK_X[mark] * radius, y + TICK_Y[mark] * radius,
                    major ? 3.9f : 2.2f, paint);
        }
        view.hand(canvas, x, y, hours(state), radius * 0.53f, 9.5f, colors.ink());
        canvas.save();
        canvas.rotate(minutes(state), x, y);
        filled(colors.ink());
        minuteHand.rewind();
        minuteHand.moveTo(x + 3.5f, y + 10);
        minuteHand.lineTo(x - 3.5f, y + 10);
        minuteHand.lineTo(x - 2, y - radius * 0.68f);
        minuteHand.lineTo(x, y - radius * 0.82f);
        minuteHand.lineTo(x + 2, y - radius * 0.68f);
        minuteHand.close();
        canvas.drawPath(minuteHand, paint);
        canvas.restore();
        view.hand(canvas, x, y, seconds(state), radius * 0.91f, 1.7f, colors.green());
        stroke(colors.ink(), 2);
        canvas.drawCircle(x, y, 5, paint);
        if (wide) {
            view.drawText(canvas, dateText, 164, 287, 23, LABEL, colors.detail(), Paint.Align.CENTER);
            drawPowerLine(canvas, 664, 280, true, state.power(), colors);
        } else {
            view.drawText(canvas, periodTimeText, x, 495, 32, LABEL, colors.ink(), Paint.Align.CENTER);
            view.drawText(canvas, dateText, x, 542, 25, LABEL, colors.detail(), Paint.Align.CENTER);
            drawPowerLine(canvas, x, 581, true, state.power(), colors);
        }
    }

    private void drawDial(Canvas canvas, float x, float y, float radius, boolean numbered,
            BedsideState state, Palette colors, int secondColor) {
        stroke(colors.track(), numbered ? 1.15f : 1.5f);
        canvas.drawCircle(x, y, radius, paint);
        for (int mark = 0; mark < 60; mark++) {
            boolean hourMark = mark % 5 == 0;
            boolean majorMark = mark % 15 == 0;
            float dx = TICK_X[mark];
            float dy = TICK_Y[mark];
            float outside = radius - 5;
            float inside = outside - (hourMark ? (majorMark ? 13 : 9) : 4);
            view.line(canvas, x + dx * inside, y + dy * inside, x + dx * outside, y + dy * outside,
                    hourMark ? (majorMark ? 3.1f : 2.2f) : 1.05f,
                    hourMark ? colors.ink() : colors.track());
        }
        if (numbered) drawHourNumbers(canvas, x, y, radius, colors.ink());

        view.hand(canvas, x, y, hours(state), radius * (numbered ? 0.51f : 0.56f),
                numbered ? 8 : 5.5f, colors.ink());
        view.hand(canvas, x, y, minutes(state), radius * (numbered ? 0.73f : 0.76f),
                numbered ? 4.2f : 3.3f, colors.ink());
        view.hand(canvas, x, y, seconds(state), radius * 0.91f, numbered ? 1.65f : 1.4f, secondColor);
        filled(secondColor);
        canvas.drawCircle(x, y, numbered ? 6 : 4.5f, paint);
    }

    private void drawHourNumbers(Canvas canvas, float x, float y, float radius, int color) {
        float textRadius = radius - 35;
        for (int index = 0; index < HOURS.length; index++) {
            float dx = TICK_X[index * 5];
            float dy = TICK_Y[index * 5];
            view.drawText(canvas, HOURS[index], x + dx * textRadius, y + dy * textRadius + 8,
                    radius * 0.18f, LABEL, color, Paint.Align.CENTER);
        }
    }

    private void drawBatteryGauge(Canvas canvas, float x, float y, float radius, PowerState power, Palette colors) {
        float arcStart = 136;
        float arcSweep = 268;
        arc.set(x - radius, y - radius, x + radius, y + radius);
        float width = radius * 0.115f;
        stroke(colors.track(), width);
        canvas.drawArc(arc, arcStart, arcSweep, false, paint);
        if (power.percent() > 0) {
            stroke(power.connected() ? colors.green() : colors.detail(), width);
            canvas.drawArc(arc, arcStart, arcSweep * power.percent() / 100, false, paint);
        }
        drawPowerIcon(canvas, x, y - radius * 0.38f, radius * 0.14f, power.connected(), colors);
        view.drawText(canvas, levelText, x, y + radius * 0.43f, radius * 0.57f,
                LIGHT, colors.ink(), Paint.Align.CENTER);
    }

    private void drawPowerLine(Canvas canvas, float x, float y, boolean centered, PowerState power, Palette colors) {
        if (!power.connected() && power.percent() < 0) return;
        float labelSize = 24;
        float left = centered ? x - (view.measure(powerLineText, labelSize, LABEL) + 34) / 2 : x;
        drawPowerIcon(canvas, left + 13, y, 12, power.connected(), colors);
        view.drawText(canvas, powerLineText, left + 34, y + 8, labelSize,
                LABEL, colors.detail(), Paint.Align.LEFT);
    }

    private void drawGiantPower(Canvas canvas, float x, float y, PowerState power, Palette colors) {
        drawPowerIcon(canvas, x, y - 33, 21, power.connected(), colors);
        view.drawText(canvas, levelText, x, y + 30, 39,
                LIGHT, colors.ink(), Paint.Align.CENTER);
        view.drawText(canvas, gaugeStatus(power), x, y + 60, 17,
                LABEL, colors.detail(), Paint.Align.CENTER);
    }

    private void drawPowerIcon(Canvas canvas, float x, float y, float radius, boolean connected, Palette colors) {
        if (connected) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(colors.green());
            chargeBolt.reset();
            chargeBolt.moveTo(x + radius * 0.18f, y - radius);
            chargeBolt.lineTo(x - radius * 0.65f, y + radius * 0.13f);
            chargeBolt.lineTo(x - radius * 0.06f, y + radius * 0.13f);
            chargeBolt.lineTo(x - radius * 0.20f, y + radius);
            chargeBolt.lineTo(x + radius * 0.68f, y - radius * 0.18f);
            chargeBolt.lineTo(x + radius * 0.06f, y - radius * 0.18f);
            chargeBolt.close();
            canvas.drawPath(chargeBolt, paint);
        } else {
            stroke(colors.detail(), Math.max(1.4f, radius * 0.12f));
            canvas.drawRoundRect(x - radius, y - radius * 0.48f, x + radius * 0.77f,
                    y + radius * 0.48f, radius * 0.21f, radius * 0.21f, paint);
            canvas.drawLine(x + radius * 1.07f, y - radius * 0.19f,
                    x + radius * 1.07f, y + radius * 0.19f, paint);
        }
    }

    private void stroke(int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(width);
        paint.setColor(color);
    }

    private void filled(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    private int redHand(BedsideState state) {
        return view.accentColor(state.night() ? 0xFFA97165 : 0xFFF48D7A);
    }

    private static float hours(BedsideState state) {
        ZonedDateTime time = state.time();
        return (float) ((time.getHour() % 12 + (time.getMinute() + state.sweepSeconds() / 60) / 60) * 30);
    }

    private static float minutes(BedsideState state) {
        return (float) ((state.time().getMinute() + state.sweepSeconds() / 60) * 6);
    }

    private static float seconds(BedsideState state) {
        return (float) (state.sweepSeconds() * 6);
    }

    private float fit(String value, Typeface face, float size, float available) {
        float measured = view.measure(value, size, face);
        return measured <= available ? size : size * available / measured;
    }

    private static String gaugeStatus(PowerState power) {
        if (power.wireless()) return "无线充电";
        return power.connected() ? "充电中" : "电量";
    }

    private record Palette(int ink, int detail, int track, int green) { }
}
