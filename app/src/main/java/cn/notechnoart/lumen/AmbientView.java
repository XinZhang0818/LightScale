package cn.notechnoart.lumen;

import android.content.Context;
import android.graphics.*;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;


import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static cn.notechnoart.lumen.MeterArt.*;
import static cn.notechnoart.lumen.Photometry.*;

/** Incident light only. Update on ambient sensor changes. */
final class AmbientView extends LinearLayout {
    private final Dial dial;
    private final TextView hint;

    AmbientView(Widgets ui) {
        super(ui.a);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        dial = new Dial(ui.a);
        ui.add(this, dial, MATCH_PARENT, 265, 1, 4);
        hint = ui.text("", 14, SUB, false);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(ui.dp(2), 1);
        ui.add(this, hint, WRAP_CONTENT, 12);
        ui.space(this, 24);
        setReading(NONE, false, false, "");
    }

    void setReading(double lux, boolean held, boolean calibrated, String warning) {
        dial.update(lux, held, calibrated);
        boolean warn = warning != null && !warning.isEmpty();
        String guide = warn ? warning : "让屏幕与受光面平行，避免遮挡顶部光感。";
        if (!guide.contentEquals(hint.getText())) hint.setText(guide);
        hint.setTextColor(warn ? SUN : SUB);
    }

    private static final class Dial extends View {
        private static final String[] LABELS = {"0.1", "1", "10", "100", "1k", "10k", "100k"};
        private static final double[] DIVISIONS = {
                1, 1.1, 1.2, 1.3, 1.4, 1.5, 1.6, 1.7, 1.8, 1.9,
                2, 2.2, 2.4, 2.6, 2.8, 3, 3.5, 4, 4.5, 5, 6, 7, 8, 9
        };
        private static final float START = 140, SWEEP = 260;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final float dp;
        private double lux = NONE;
        private String number = "—", state = "";
        private int stateColor;
        Dial(Context c) {
            super(c);
            dp = d(c);
            p.setTextAlign(Paint.Align.CENTER);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setFontFeatureSettings("tnum");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
        void update(double value, boolean hold, boolean calibrated) {
            value = valid(value) && value >= 0 ? value : NONE;
            String s = hold ? "已锁定" : valid(value) ? "实时测光" : "等待读数";
            if (calibrated) s += "  ·  已校准";
            if (state.equals(s) && Double.compare(value, lux) == 0) return;
            lux = value;
            state = s;
            number = level(value);
            stateColor = hold ? SUN : valid(value) ? MINT : SUB;
            setContentDescription("照度 " + number + " 勒克斯，" + s);
            invalidate();
        }
        private void label(Canvas c, String text, float x, float mid) {
            c.drawText(text, x, mid - (p.ascent() + p.descent()) * .5f, p);
        }
        @Override protected void onDraw(Canvas c) {
            float r = Math.min((getWidth() - 26 * dp) / 2f, (getHeight() - 30 * dp) / 1.68f);
            if (r <= 0) return;
            float cx = getWidth() * .5f, cy = getHeight() * .5f + .16f * r;
            c.save();
            c.translate(cx, cy);
            double position = valid(lux) ? Math.max(0, Math.min(6, 1 + Math.log10(Math.max(.1, lux)))) : -1;
            float track = r + 5 * dp;
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0x457d91a7);
            p.setStrokeWidth(1.3f * dp);
            c.drawArc(-track, -track, track, track, START, SWEEP, false, p);
            if (position >= 0) {
                float arc = (float)(SWEEP * position / 6);
                p.setColor(SUN);
                p.setStrokeWidth(1.8f * dp);
                c.drawArc(-track, -track, track, track, START, arc, false, p);
                c.save();
                c.rotate(START + arc);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x35ffce71);
                c.drawCircle(track, 0, 8 * dp, p);
                p.setColor(SUN);
                c.drawCircle(track, 0, 4.6f * dp, p);
                c.restore();
            }
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(Math.min(sp(getContext(), 13), r * .091f));
            for (int decade = 0; decade <= 6; decade++) {
                for (double m : DIVISIONS) {
                    double step = decade + Math.log10(m);
                    if (step > 6) break;
                    boolean major = m == 1, mid = m == 2 || m == 5;
                    double angle = Math.toRadians(START + SWEEP * step / 6);
                    float x = (float)Math.cos(angle), y = (float)Math.sin(angle);
                    float length = r * (major ? .117f : mid ? .078f : .04f);
                    p.setStrokeWidth(dp * (major ? 2 : mid ? 1.45f : .95f));
                    p.setColor(step <= position ? SUN : major ? SUB : 0xff748496);
                    c.drawLine(x * r, y * r, x * (r - length), y * (r - length), p);
                    if (major) {
                        p.setColor(step <= position ? SUN : SUB);
                        label(c, LABELS[decade], x * r * .752f, y * r * .752f);
                    }
                }
            }
            p.setTypeface(medium);
            p.setColor(TEXT);
            p.setTextSize(Math.min(sp(getContext(), 72), r * .46f));
            float width = p.measureText(number);
            if (width > r * 1.19f) p.setTextSize(p.getTextSize() * r * 1.19f / width);
            label(c, number, 0, -.04f * r);
            p.setTextSize(Math.min(sp(getContext(), 21), r * .145f));
            p.setColor(SUN);
            label(c, "Lux", 0, .254f * r);
            p.setTextSize(Math.min(sp(getContext(), 15), r * .104f));
            float statusWidth = p.measureText(state);
            if (statusWidth > r * .87f) p.setTextSize(p.getTextSize() * r * .87f / statusWidth);
            p.setColor(stateColor);
            float statusY = r * .62f;
            c.drawCircle(-p.measureText(state) / 2 - dp * 5, statusY, dp * 3.1f, p);
            label(c, state, dp * 5, statusY);
            c.restore();
        }
    }
}
