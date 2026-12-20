package cn.notechnoart.lumen;

import java.util.Locale;

/** Independent reflected and incident light scales. No implicit surface reflectance. */
final class Photometry {
    private Photometry() {}
    static final double C = 250, K = 12.5;
    static final double NONE = Double.NaN;
    static boolean valid(double n) { return Double.isFinite(n); }

    static double log2(double n) {
        return valid(n) && n > 0 ? Math.log(n) / Math.log(2) : NONE;
    }
    static double incidentEv(double lux) { return log2(lux * (100 / C)); }
    static double reflectedEv(double nit) { return log2(nit * (100 / K)); }
    static double luminance(double ev) { return Math.pow(2, ev) * (K / 100); }

    static double gain(double raw, double reference) {
        double g = reference / raw;
        return raw > 0 && valid(raw) && valid(g) && g >= 0.01 && g <= 100 ? g : NONE;
    }
    static String fmt(String format, Object... args) { return String.format(Locale.US, format, args); }
    static String level(double n) {
        if (!valid(n) || n < 0) return "—";
        if (n == 0) return "0";
        if (n < .001) return "<0.001";
        if (n >= 1e7) return fmt("%.2g",n);
        if (n >= 1000) return fmt("%,.0f",n);
        String s = fmt(n < 1 ? "%.3f" : n < 10 ? "%.2f" : "%.1f",n);
        return s.replaceFirst("\\.?0+$", "");
    }
    static String ev(double n) {
        return valid(n) ? fmt("%.2f", Math.abs(n)<.005 ? 0 : n) : "—";
    }
    static String factor(double n) { return fmt("×%.4f",n).replaceFirst("\\.?0+$", ""); }
    static String exposure(double f, long t, int iso) {
        String shutter = t >= 500_000_000L ? fmt("%.2f s", t / 1e9) : fmt("1/%.0f s", 1e9 / t);
        return fmt("ƒ/%.2f     %s     ISO %d", f, shutter, iso);
    }
}
