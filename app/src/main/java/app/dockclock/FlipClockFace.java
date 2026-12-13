package app.dockclock;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

final class FlipClockFace {
    private static final Typeface DIGITS = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private static final Typeface LABEL = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final float CONTACT = .78f;

    record Frame(String hour, String minute, String second,
                 String oldHour, String oldMinute, String oldSecond,
                 String date, String weekday, String dayPeriod, boolean night) {}

    private final ClockView view;
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numeral = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint shadow = new Paint();
    private final LinearGradient shadowGradient = new LinearGradient(
            0, 0, 0, 1, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
    private final Rect glyphBounds = new Rect();
    private final char[] glyph = new char[1];
    private final RectF tile = new RectF();
    private final Path outline = new Path();
    private final Matrix rotation = new Matrix();
    private final Matrix shadowTransform = new Matrix();
    private final float[] flatPanel = new float[8];
    private final float[] turnedPanel = new float[8];

    private int ink;
    private int detail;
    private int accent;
    private int upperPanel;
    private int lowerPanel;
    private int seam;

    FlipClockFace(ClockView view) {
        this.view = view;
        numeral.setTypeface(DIGITS);
        numeral.setTextAlign(Paint.Align.CENTER);
        numeral.setFontFeatureSettings("'tnum'");
        shadow.setShader(shadowGradient);
    }

    void draw(Canvas canvas, boolean wide, boolean graphite, Frame frame, float progress) {
        chooseColors(graphite, frame.night());
        float angle = motionAngle(progress);
        if (graphite) {
            drawGraphite(canvas, wide, frame, angle);
            return;
        }
        drawWarm(canvas, wide, frame, angle);
    }

    private void drawGraphite(Canvas canvas, boolean wide, Frame frame, float angle) {
        int secondsInk = mix(ink, view.accentColor(ink), 20);
        if (wide) {
            float left = 54;
            float top = 88;
            float width = 218;
            float height = 184;
            float stride = 247;
            pair(canvas, frame.hour(), frame.oldHour(), null, left, top, width, height, ink, angle);
            pair(canvas, frame.minute(), frame.oldMinute(), null, left + stride, top, width, height, ink, angle);
            pair(canvas, frame.second(), frame.oldSecond(), null, left + 2 * stride, top, width, height, secondsInk, angle);
        } else {
            float left = 75;
            float top = 86;
            float width = 240;
            float height = 150;
            float stride = 174;
            pair(canvas, frame.hour(), frame.oldHour(), null, left, top, width, height, ink, angle);
            pair(canvas, frame.minute(), frame.oldMinute(), null, left, top + stride, width, height, ink, angle);
            pair(canvas, frame.second(), frame.oldSecond(), null, left, top + 2 * stride, width, height, secondsInk, angle);
        }
    }

    private void drawWarm(Canvas canvas, boolean wide, Frame frame, float angle) {
        int secondsInk = mix(ink, accent, 28);
        if (wide) {
            float left = 54;
            float width = 218;
            float gap = 29;
            drawDate(canvas, frame, left, 62, 22, false);
            view.drawBattery(canvas, 625, 54, false, accent, detail, seam);
            pair(canvas, frame.hour(), frame.oldHour(), "时", left, 95, width, 161, ink, angle);
            pair(canvas, frame.minute(), frame.oldMinute(), "分",
                    left + width + gap, 95, width, 161, ink, angle);
            pair(canvas, frame.second(), frame.oldSecond(), "秒",
                    left + 2 * (width + gap), 95, width, 161, secondsInk, angle);
        } else {
            drawDate(canvas, frame, 195, 112, 21, true);
            pair(canvas, frame.hour(), frame.oldHour(), "时", 30, 150, 156, 142, ink, angle);
            pair(canvas, frame.minute(), frame.oldMinute(), "分", 204, 150, 156, 142, ink, angle);
            pair(canvas, frame.second(), frame.oldSecond(), "秒",
                    117, 352, 156, 142, secondsInk, angle);
            view.drawBattery(canvas, 195, 559, true, accent, detail, seam);
        }
    }

    private void chooseColors(boolean graphite, boolean night) {
        if (graphite) {
            ink = view.color(night ? 0xFF9DAFA3 : 0xFFF3F4F0);
            detail = view.detailColor(night ? 0xFF7D9888 : 0xFFADB8B1);
            accent = view.accentColor(night ? 0xFF74A892 : 0xFF69DDA4);
            lowerPanel = view.panelColor(night ? 0xFF151E19 : 0xFF171D1A);
        } else {
            ink = view.color(night ? 0xFFD26656 : 0xFFFFDCB1);
            detail = view.detailColor(night ? 0xFFBE6C61 : 0xFFCFAF8C);
            accent = view.accentColor(night ? 0xFFCE7669 : 0xFFF5AD78);
            lowerPanel = view.panelColor(night ? 0xFF210D0A : 0xFF231914);
        }
        upperPanel = mix(lowerPanel, Color.WHITE, night ? 4 : 7);
        seam = mix(lowerPanel, ink, 19);
    }

    private static float motionAngle(float progress) {
        if (progress < CONTACT) {
            double falling = progress / CONTACT;
            return (float) (Math.PI * (.5 - Math.cos(Math.PI * falling) / 2));
        }
        double settling = (progress - CONTACT) / (1 - CONTACT);
        double rebound = Math.toRadians(5) * Math.sin(Math.PI * settling) * (1 - settling);
        return (float) (Math.PI - rebound);
    }

    private void drawDate(Canvas canvas, Frame frame, float x, float y, float size, boolean centered) {
        float dateWidth = view.measure(frame.date(), size, LABEL);
        float weekdayWidth = view.measure(frame.weekday(), size, LABEL);
        float periodWidth = view.measure(frame.dayPeriod(), size, LABEL);
        float spaces = frame.dayPeriod().isEmpty() ? 10 : 22;
        float start = centered ? x - (dateWidth + weekdayWidth + periodWidth + spaces) / 2 : x;
        view.drawText(canvas, frame.date(), start, y, size, LABEL, detail, Paint.Align.LEFT);
        view.drawText(canvas, frame.weekday(), start + dateWidth + 10, y, size, LABEL, detail, Paint.Align.LEFT);
        if (!frame.dayPeriod().isEmpty()) {
            view.drawText(canvas, frame.dayPeriod(), start + dateWidth + weekdayWidth + 22,
                    y, size, LABEL, accent, Paint.Align.LEFT);
        }
    }

    private void pair(Canvas canvas, String shown, String previous, String label, float x, float y,
                      float width, float height, int digitColor, float angle) {
        float gap = 7;
        float digitWidth = (width - gap) / 2;
        numeral.setTextSize(Math.min(height * .90f, digitWidth * 1.38f));
        numeral.getTextBounds("0", 0, 1, glyphBounds);
        float baseline = y + height / 2 - (glyphBounds.top + glyphBounds.bottom) / 2f;
        for (int index = 0; index < 2; index++) {
            char digit = digitAt(shown, index);
            char oldDigit = previous.isEmpty() ? digit : digitAt(previous, index);
            drawTile(canvas, x + index * (digitWidth + gap), y, digitWidth, height,
                    baseline, digit, oldDigit, digitColor, angle);
        }
        if (label != null) {
            view.drawText(canvas, label, x + width / 2, y + height + 33, 20, LABEL, detail, Paint.Align.CENTER);
        }
    }

    private char digitAt(String value, int index) {
        if (value.isEmpty()) return '–';
        if (value.length() == 1) return index == 0 ? '0' : value.charAt(0);
        return value.charAt(index);
    }

    private void drawTile(Canvas canvas, float left, float top, float width, float height, float baseline,
                          char digit, char oldDigit, int digitColor, float angle) {
        tile.set(left, top, left + width, top + height);
        float hinge = tile.centerY();
        float radius = Math.min(13, width * .16f);
        outline.rewind();
        outline.addRoundRect(tile, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(outline);
        surface.setColor(mix(lowerPanel, Color.BLACK, 38));
        canvas.drawRect(tile, surface);

        boolean moving = digit != oldDigit && angle < (float) Math.PI;
        drawHalf(canvas, baseline, hinge, digit, digitColor, true, 0);
        drawHalf(canvas, baseline, hinge, moving ? oldDigit : digit, digitColor, false, 0);
        if (moving) {
            float depth = (float) Math.sin(angle);
            drawFlapShadow(canvas, hinge, depth);
            boolean upper = angle < Math.PI / 2;
            drawTurningHalf(canvas, baseline, hinge, upper ? oldDigit : digit, digitColor, upper, angle, depth);
        }

        surface.setColor(seam);
        canvas.drawRect(tile.left, hinge + 1.4f, tile.left + 3.1f, hinge + 4.4f, surface);
        canvas.drawRect(tile.right - 3.1f, hinge + 1.4f, tile.right, hinge + 4.4f, surface);
        canvas.restore();
    }

    private void drawFlapShadow(Canvas canvas, float hinge, float depth) {
        float reach = (tile.bottom - hinge) * (.22f + .73f * depth);
        shadowTransform.setScale(1, reach);
        shadowTransform.postTranslate(0, hinge);
        shadowGradient.setLocalMatrix(shadowTransform);
        shadow.setAlpha((int) (122 * depth));
        canvas.drawRect(tile.left, hinge, tile.right, hinge + reach, shadow);
    }

    private void drawHalf(Canvas canvas, float baseline, float hinge, char digit, int digitColor,
                          boolean upper, int shade) {
        float top = upper ? tile.top : hinge + 1.2f;
        float bottom = upper ? hinge - 1.2f : tile.bottom;
        canvas.save();
        canvas.clipRect(tile.left, top, tile.right, bottom);
        surface.setColor(upper ? upperPanel : lowerPanel);
        canvas.drawRect(tile.left, top, tile.right, bottom, surface);
        surface.setColor(upper ? mix(upperPanel, Color.WHITE, 12) : seam);
        canvas.drawRect(tile.left, top, tile.right, top + 1, surface);
        glyph[0] = digit;
        numeral.setColor(digitColor);
        canvas.drawText(glyph, 0, 1, tile.centerX(), baseline, numeral);
        if (shade > 0) {
            surface.setColor(shade << 24);
            canvas.drawRect(tile.left, top, tile.right, bottom, surface);
        }
        canvas.restore();
    }

    private void drawTurningHalf(Canvas canvas, float baseline, float hinge, char digit, int digitColor,
                                 boolean upper, float angle, float depth) {
        float distance = (upper ? tile.top : tile.bottom) - hinge;
        float perspective = 1f / (1f - .16f * depth);
        float height = (tile.top - hinge) * (float) Math.cos(angle) * perspective;

        float center = tile.centerX();
        float turnedLeft = center - tile.width() * .5f * perspective;
        float turnedRight = center + tile.width() * .5f * perspective;
        float edge = hinge + height;
        if (Math.abs(height) >= .55f) {
            setQuad(flatPanel, tile.left, tile.right, hinge + distance, hinge);
            setQuad(turnedPanel, turnedLeft, turnedRight, edge, hinge);
            if (rotation.setPolyToPoly(flatPanel, 0, turnedPanel, 0, 4)) {
                canvas.save();
                canvas.concat(rotation);
                drawHalf(canvas, baseline, hinge, digit, digitColor, upper, (int) (depth * (upper ? 84 : 72)));
                canvas.restore();
            }
        }
        if (depth > .02f) {
            surface.setColor(mix(seam, Color.BLACK, upper ? 24 : 10));
            canvas.drawRect(turnedLeft, edge, turnedRight, edge + 2.3f * depth, surface);
        }
    }

    private void setQuad(float[] points, float outerLeft, float outerRight, float outerY, float hingeY) {
        points[0] = outerLeft;
        points[1] = outerY;
        points[2] = outerRight;
        points[3] = outerY;
        points[4] = tile.right;
        points[5] = hingeY;
        points[6] = tile.left;
        points[7] = hingeY;
    }

    private int mix(int first, int second, int percent) {
        int keep = 100 - percent;
        return Color.rgb((Color.red(first) * keep + Color.red(second) * percent) / 100,
                (Color.green(first) * keep + Color.green(second) * percent) / 100,
                (Color.blue(first) * keep + Color.blue(second) * percent) / 100);
    }
}
