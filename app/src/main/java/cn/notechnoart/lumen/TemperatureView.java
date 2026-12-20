package cn.notechnoart.lumen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static cn.notechnoart.lumen.MeterArt.*;
import static cn.notechnoart.lumen.Photometry.*;

/** A sensor CCT readout. The warm-to-cool band is an orientation aid only. */
final class TemperatureView extends LinearLayout {
    private final Dial dial;
    private final TextView guide;

    TemperatureView(Widgets ui) {
        super(ui.a);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        dial = new Dial(ui.a);
        ui.add(this, dial, MATCH_PARENT, 265, 1, 4);
        guide = ui.text("", 14, SUB, false);
        guide.setGravity(Gravity.CENTER);
        guide.setLineSpacing(ui.dp(2), 1);
        ui.add(this, guide, WRAP_CONTENT, 12);
        ui.space(this, 24);
        setReading(NONE, false, "", false);
    }

    void setReading(double kelvin, boolean locked, String hint, boolean warning) {
        dial.update(kelvin, locked);
        String text = hint == null ? "" : hint;
        if (!text.contentEquals(guide.getText())) guide.setText(text);
        guide.setTextColor(warning ? SUN : SUB);
    }

    private static final class Dial extends View {
        private static final int[] K = {2000, 3000, 4000, 5000, 6500, 8000, 10000};
        private static final String[] LABELS = {"2k", "3k", "4k", "5k", "6.5k", "8k", "10k"};
        private static final int[] BAND = {
                0xffff8835, 0xffffb960, 0xffffdca5, 0xffffefd5, 0xffeaf4ff, 0xffadceff, 0xff76acff
        };
        // Keep the sweep shader's seam off the painted arc, including both rounded caps.
        private static final float ROTATION = 120, START = 20, SWEEP = 260;
        private static final double LOG_RANGE = Math.log(10000.0 / 2000);
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final SweepGradient band;
        private final float dp;
        private double kelvin = NONE;
        private String number = "—", state = "";
        private int stateColor;

        Dial(Context context) {
            super(context);
            dp = d(context);
            pen.setTextAlign(Paint.Align.CENTER);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setFontFeatureSettings("tnum");
            float[] stops = new float[K.length];
            for (int i = 0; i < K.length; i++) stops[i] = angle(K[i]) / 360f;
            band = new SweepGradient(0, 0, BAND, stops);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        // Only the marker saturates at the ends. Preserve the full measured number.
        private static float angle(double value) {
            double inBand = Math.min(10000, Math.max(2000, value));
            return START + SWEEP * (float)(Math.log(inBand / 2000) / LOG_RANGE);
        }

        void update(double value, boolean locked) {
            value = valid(value) && value > 0 ? value : NONE;
            String status = !valid(value) ? "等待读数" : locked ? "已锁定" : "实时测光";
            if (Double.compare(kelvin, value) == 0 && state.equals(status)) return;
            kelvin = value;
            number = valid(value) ? Long.toString(Math.round(value)) : "—";
            state = status;
            stateColor = !valid(value) ? SUB : locked ? SUN : MINT;
            setContentDescription(valid(value)
                    ? "色温 " + number + " 开尔文，" + state : "色温，" + state);
            invalidate();
        }

        private void label(Canvas c, String text, float x, float y) {
            c.drawText(text, x, y - (pen.ascent() + pen.descent()) / 2, pen);
        }

        @Override protected void onDraw(Canvas c) {
            float r = Math.min((getWidth() - 28 * dp) / 2, (getHeight() - 30 * dp) / 1.68f);
            if (r <= 0) return;
            c.save();
            c.translate(getWidth() * .5f, getHeight() * .5f + .16f * r);
            float track = r + 5 * dp;
            c.save();
            c.rotate(ROTATION);
            pen.setColor(Color.WHITE);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(5.5f * dp);
            pen.setShader(band);
            c.drawArc(-track, -track, track, track, START, SWEEP, false, pen);
            pen.setShader(null);
            c.restore();

            pen.setStyle(Paint.Style.FILL);
            pen.setTypeface(Typeface.DEFAULT);
            pen.setTextSize(Math.min(sp(getContext(), 13), r * .09f));
            int mark = 0;
            for (int k = 2000; k <= 10000; k += 100) {
                boolean major = k == K[mark];
                boolean middle = k % 500 == 0;
                double a = Math.toRadians(ROTATION + angle(k));
                float x = (float)Math.cos(a), y = (float)Math.sin(a);
                float length = r * (major ? .108f : middle ? .071f : .038f);
                pen.setStrokeWidth(dp * (major ? 2 : middle ? 1.4f : 1));
                pen.setColor(major ? BAND[mark] : middle ? SUB : 0xff748496);
                c.drawLine(x * r, y * r, x * (r - length), y * (r - length), pen);
                if (major) {
                    label(c, LABELS[mark], x * r * .752f, y * r * .752f);
                    mark++;
                }
            }
            if (valid(kelvin)) {
                c.save();
                c.rotate(ROTATION + angle(kelvin));
                pen.setColor(BG);
                c.drawCircle(track, 0, 8 * dp, pen);
                pen.setColor(Color.WHITE);
                pen.setStyle(Paint.Style.STROKE);
                pen.setStrokeWidth(2.2f * dp);
                c.drawCircle(track, 0, 5.55f * dp, pen);
                pen.setStyle(Paint.Style.FILL);
                c.restore();
            }
            pen.setTypeface(medium);
            pen.setColor(TEXT);
            pen.setTextSize(Math.min(sp(getContext(), 72), r * .46f));
            float width = pen.measureText(number);
            if (width > 1.15f * r) pen.setTextSize(pen.getTextSize() * 1.15f * r / width);
            label(c, number, 0, -.04f * r);
            pen.setTextSize(Math.min(sp(getContext(), 21), r * .145f));
            pen.setColor(SUN);
            label(c, "色温 · K", 0, .254f * r);
            pen.setTextSize(Math.min(sp(getContext(), 15), r * .104f));
            pen.setColor(stateColor);
            float statusY = r * .62f;
            c.drawCircle(-pen.measureText(state) / 2 - dp * 5, statusY, dp * 3.1f, pen);
            label(c, state, dp * 5, statusY);
            c.restore();
        }
    }
}
