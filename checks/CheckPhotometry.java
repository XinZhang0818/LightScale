package cn.notechnoart.lumen;

import java.util.Locale;

/** Standalone JDK 17 checks. No device, camera or Android runtime is used.
 * Compile this file with Photometry.java and CameraMeter.java. Keep the SDK's
 * android.jar on both classpaths to resolve CameraMeter's Android interfaces.
 */
public final class CheckPhotometry {
    private static int passed;

    private static void near(String name, double expected, double actual) {
        if (!Double.isFinite(actual) ||
                Math.abs(expected - actual) > 1e-10 * Math.max(1, Math.abs(expected))) {
            throw new AssertionError(name + ": expected " + expected + ", got " + actual);
        }
        passed++;
    }

    private static void missing(String name, double actual) {
        if (!Double.isNaN(actual)) throw new AssertionError(name + ": expected NaN, got " + actual);
        passed++;
    }

    private static void text(String expected, String actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected [" + expected + "], got [" + actual + "]");
        }
        passed++;
    }

    public static void main(String[] args) {
        // Incident exposure, C = 250 (flat receptor).
        near("2.5 lux", 0, Photometry.incidentEv(2.5));
        near("0.625 lux", -2, Photometry.incidentEv(.625));
        near("500 lux", 7.643856189774724, Photometry.incidentEv(500));
        near("100000 lux", 15.287712379549449, Photometry.incidentEv(100000));
        near("twice the light", 1, Photometry.incidentEv(750) - Photometry.incidentEv(375));

        // Reflected exposure, K = 12.5. Absolute values checked separately from round trips.
        near("0.125 nit", 0, Photometry.reflectedEv(.125));
        near("100 nit", 9.643856189774725, Photometry.reflectedEv(100));
        near("EV -2", .03125, Photometry.luminance(-2));
        near("EV 3", 1, Photometry.luminance(3));
        near("EV 10", 128, Photometry.luminance(10));
        for (double n : new double[]{.001, .18, 3.14, 1000, 50000}) {
            near("nit round trip " + n, n, Photometry.luminance(Photometry.reflectedEv(n)));
        }

        // Camera2 exposure durations are in nanoseconds. Use total effective ISO.
        near("f/1, 1s, ISO 100", 0, CameraMeter.ev100(1, 1_000_000_000L, 100));
        near("f/4, 1/64s, ISO 100", 10, CameraMeter.ev100(4, 15_625_000L, 100));
        near("f/4, 1/64s, ISO 200", 9, CameraMeter.ev100(4, 15_625_000L, 200));
        near("f/2, 1/125s, ISO 100", 8.965784284662087, CameraMeter.ev100(2, 8_000_000L, 100));
        near("fractional ISO in nit", 32, Photometry.luminance(CameraMeter.ev100(2, 12_500_000L, 125)));

        // Calibration acts on the physical quantity before taking the logarithm.
        double gain = Photometry.gain(320, 640);
        near("double gain", 2, gain);
        near("calibrated lux", 8, Photometry.incidentEv(320 * gain));
        near("calibrated nit", 7, Photometry.reflectedEv(32 * Photometry.gain(32, 16)));
        near("min gain", .01, Photometry.gain(100, 1));
        near("max gain", 100, Photometry.gain(1, 100));
        missing("too low", Photometry.gain(101, 1));
        missing("too high", Photometry.gain(1, 101));

        // Zero lux is a physical reading but has no finite EV100.
        for (double n : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            missing("invalid lux " + n, Photometry.incidentEv(n));
            missing("invalid nit " + n, Photometry.reflectedEv(n));
            missing("invalid raw " + n, Photometry.gain(n, 1));
            missing("invalid reference " + n, Photometry.gain(1, n));
            missing("invalid aperture " + n, CameraMeter.ev100(n, 8_000_000L, 100));
            missing("invalid ISO " + n, CameraMeter.ev100(2, 8_000_000L, n));
        }
        missing("zero exposure", CameraMeter.ev100(2, 0, 100));
        missing("negative exposure", CameraMeter.ev100(2, -1, 100));
        missing("unknown EV", Photometry.luminance(Double.NaN));

        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY); // Force comma decimals in unqualified formatters.
            text("0", Photometry.level(0));
            text("—", Photometry.ev(Photometry.incidentEv(0)));
            text("—", Photometry.level(Double.POSITIVE_INFINITY));
            text("—", Photometry.level(-1));
            text("<0.001", Photometry.level(.0001));
            text("0.001", Photometry.level(.001));
            text("0.125", Photometry.level(.125));
            text("1.23", Photometry.level(1.234));
            text("10", Photometry.level(10));
            text("100", Photometry.level(100));
            text("123.5", Photometry.level(123.45));
            text("100,000", Photometry.level(100000));
            text("0.00", Photometry.ev(-.004));
            text("-2.50", Photometry.ev(-2.5));
            text("×1", Photometry.factor(1));
            text("×1.125", Photometry.factor(1.125));
            text("×100", Photometry.factor(100));
            text("ƒ/2.00     1/125 s     ISO 100", Photometry.exposure(2, 8_000_000L, 100));
            text("ƒ/1.80     0.50 s     ISO 320", Photometry.exposure(1.8, 500_000_000L, 320));
        } finally {
            Locale.setDefault(previous);
        }
        System.out.println("PASS: " + passed + " photometry checks");
    }
}
