/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Ported cleanly to NfGram 13.1.1 (classes9.dex, zero lambdas / inner classes).

*/

package com.red.nfgram.chat;

import android.graphics.Color;
import android.util.Log;

import java.lang.reflect.Method;

public final class NfGramProfileColorPalette {
    private static final String TAG = "NfGramProfileColor";

    public static final int ROLE_BACKGROUND = 0;
    public static final int ROLE_CARD = 1;
    public static final int ROLE_TEXT = 2;
    public static final int ROLE_TEXT_SECONDARY = 3;
    public static final int ROLE_TEXT_HINT = 4;
    public static final int ROLE_ICON = 5;
    public static final int ROLE_ACCENT = 6;
    public static final int ROLE_ON_ACCENT = 7;
    public static final int ROLE_ACCENT_PRESSED = 8;
    public static final int ROLE_DIVIDER = 9;
    public static final int ROLE_SELECTOR = 10;
    public static final int ROLE_TRACK = 11;
    public static final int ROLE_PLACEHOLDER = 12;
    public static final int ROLE_LINK_SELECTION = 13;
    public static final int ROLE_RAISED = 14;
    public static final int ROLES_COUNT = 15;

    private static final float WHITE_CONTENT_MIN_CONTRAST = 2.6f;
    private static final float CARD_MIN_CONTRAST = 5.6f;
    private static final double CARD_MIN_DELTA = 0.085;
    private static final double CARD_MAX_DELTA = 0.16;
    private static final double CARD_CHROMA = 0.94;

    private static volatile boolean sOklchInit;
    private static Method sRgbInt;
    private static Method sRgbArr;
    private static Method sRgb2Linear;
    private static Method sLinear2Rgb;
    private static Method sRgb2Oklch;
    private static Method sOklch2Rgb;

    public final int edgeColor;
    public final int centerColor;
    public final boolean lightContent;
    public final int[] colors = new int[ROLES_COUNT];
    public final int headerAccent;

    private final double hue;
    private final double chroma;

    public NfGramProfileColorPalette(int edgeColor, int centerColor) {
        edgeColor = setAlphaComponent(edgeColor, 0xFF);
        centerColor = setAlphaComponent(centerColor, 0xFF);
        this.edgeColor = edgeColor;
        this.centerColor = centerColor;

        final double[] lch = toLch(edgeColor);
        final double lightness = lch[0];
        chroma = lch[1];
        hue = lch[2];
        lightContent = calculateContrast(Color.WHITE, edgeColor) >= WHITE_CONTENT_MIN_CONTRAST;

        final int background = edgeColor;
        final int card;
        final int raised;
        final int text;
        if (lightContent) {
            if (lightness >= 0.38) {
                double delta = CARD_MIN_DELTA;
                int color = fromLch(lightness - delta, chroma * CARD_CHROMA, hue);
                while (calculateContrast(Color.WHITE, color) < CARD_MIN_CONTRAST && delta < CARD_MAX_DELTA) {
                    delta += 0.005;
                    color = fromLch(lightness - delta, chroma * CARD_CHROMA, hue);
                }
                card = color;
                raised = fromLch(lightness - delta - 0.06, chroma * CARD_CHROMA, hue);
            } else {
                card = fromLch(lightness + 0.062, chroma, hue);
                raised = fromLch(lightness + 0.118, chroma, hue);
            }
            text = Color.WHITE;
        } else {
            if (lightness <= 0.9) {
                card = fromLch(Math.min(0.985, lightness + 0.07), chroma * 0.8, hue);
                raised = fromLch(Math.min(1.0, lightness + 0.12), chroma * 0.6, hue);
            } else {
                card = fromLch(lightness - 0.045, chroma, hue);
                raised = fromLch(lightness - 0.09, chroma, hue);
            }
            text = fromLch(0.22, Math.min(chroma, 0.045), hue);
        }
        final int accent = lightContent ? Color.WHITE : fromLch(0.36, Math.min(Math.max(chroma, 0.04) * 1.25, 0.13), hue);

        headerAccent = lightContent ? fromLch(0.92, Math.min(Math.max(chroma, 0.02) * 0.6, 0.07), hue) : text;

        colors[ROLE_BACKGROUND] = background;
        colors[ROLE_CARD] = card;
        colors[ROLE_RAISED] = raised;
        colors[ROLE_TEXT] = text;
        colors[ROLE_TEXT_SECONDARY] = alpha(text, lightContent ? 0.8f : 0.72f);
        colors[ROLE_TEXT_HINT] = alpha(text, lightContent ? 0.6f : 0.56f);
        colors[ROLE_ICON] = alpha(text, lightContent ? 0.86f : 0.76f);
        colors[ROLE_ACCENT] = accent;
        colors[ROLE_ON_ACCENT] = lightContent ? onLight(card) : Color.WHITE;
        colors[ROLE_ACCENT_PRESSED] = blendARGB(accent, card, 0.18f);
        colors[ROLE_DIVIDER] = alpha(text, lightContent ? 0.14f : 0.12f);
        colors[ROLE_SELECTOR] = alpha(text, lightContent ? 0.12f : 0.08f);
        colors[ROLE_TRACK] = alpha(text, 0.32f);
        colors[ROLE_PLACEHOLDER] = alpha(text, 0.1f);
        colors[ROLE_LINK_SELECTION] = alpha(text, 0.22f);
    }

    private int onLight(int color) {
        if (calculateContrast(color, Color.WHITE) >= 4.5f) {
            return color;
        }
        final double[] lch = toLch(color);
        double lightness = lch[0];
        int result = color;
        for (int i = 0; i < 12 && calculateContrast(result, Color.WHITE) < 4.5f; ++i) {
            lightness -= 0.04;
            result = fromLch(Math.max(0, lightness), lch[1], lch[2]);
        }
        return result;
    }

    public int keepHue(int color, boolean fill) {
        final double[] lch = toLch(color);
        if (Double.isNaN(lch[2]) || lch[1] < 0.03) {
            return fill ? colors[ROLE_ACCENT] : colors[ROLE_TEXT];
        }
        final int surface = colors[ROLE_CARD];
        double lightness;
        double maxChroma;
        if (lightContent) {
            lightness = fill ? 0.8 : 0.87;
            maxChroma = fill ? 0.14 : 0.105;
        } else {
            lightness = fill ? 0.5 : 0.42;
            maxChroma = 0.19;
        }
        int result = fromLch(lightness, Math.min(lch[1], maxChroma), lch[2]);
        final float target = fill ? 2.4f : 3.6f;
        for (int i = 0; i < 6 && calculateContrast(result, surface) < target; ++i) {
            lightness += lightContent ? 0.025 : -0.04;
            result = fromLch(Math.max(0, Math.min(1, lightness)), Math.min(lch[1], maxChroma), lch[2]);
        }
        return setAlphaComponent(result, Color.alpha(color));
    }

    public boolean sameSource(int edgeColor, int centerColor) {
        return this.edgeColor == setAlphaComponent(edgeColor, 0xFF)
                && this.centerColor == setAlphaComponent(centerColor, 0xFF);
    }

    public static int setAlphaComponent(int color, int alpha) {
        if (alpha < 0) alpha = 0;
        if (alpha > 255) alpha = 255;
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    public static int alpha(int color, float alpha) {
        return setAlphaComponent(color, Math.round(0xFF * alpha));
    }

    public static int blendARGB(int color1, int color2, float ratio) {
        final float inverseRatio = 1.0f - ratio;
        float a = Color.alpha(color1) * inverseRatio + Color.alpha(color2) * ratio;
        float r = Color.red(color1) * inverseRatio + Color.red(color2) * ratio;
        float g = Color.green(color1) * inverseRatio + Color.green(color2) * ratio;
        float b = Color.blue(color1) * inverseRatio + Color.blue(color2) * ratio;
        return Color.argb(Math.round(a), Math.round(r), Math.round(g), Math.round(b));
    }

    private static double linearizeChannel(int c) {
        double v = c / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    public static double calculateLuminance(int color) {
        return 0.2126 * linearizeChannel(Color.red(color))
                + 0.7152 * linearizeChannel(Color.green(color))
                + 0.0722 * linearizeChannel(Color.blue(color));
    }

    public static double calculateContrast(int fg, int bg) {
        if (Color.alpha(fg) < 255) {
            fg = compositeColors(fg, bg);
        }
        double l1 = calculateLuminance(fg) + 0.05;
        double l2 = calculateLuminance(bg) + 0.05;
        return Math.max(l1, l2) / Math.min(l1, l2);
    }

    private static int compositeColors(int fg, int bg) {
        float fa = Color.alpha(fg) / 255.0f;
        float ba = Color.alpha(bg) / 255.0f;
        float a = fa + ba * (1.0f - fa);
        if (a <= 0f) return Color.TRANSPARENT;
        int r = Math.round((Color.red(fg) * fa + Color.red(bg) * ba * (1.0f - fa)) / a);
        int g = Math.round((Color.green(fg) * fa + Color.green(bg) * ba * (1.0f - fa)) / a);
        int b = Math.round((Color.blue(fg) * fa + Color.blue(bg) * ba * (1.0f - fa)) / a);
        return Color.argb(Math.round(a * 255.0f), r, g, b);
    }

    private static boolean ensureOklch() {
        if (sOklchInit) {
            return sOklch2Rgb != null;
        }
        sOklchInit = true;
        try {
            Class<?> cls = Class.forName("org.telegram.ui.ActionBar.OKLCH");
            Method mRgbInt = cls.getDeclaredMethod("rgb", int.class);
            Method mRgbArr = cls.getDeclaredMethod("rgb", double[].class);
            Method mR2L = cls.getDeclaredMethod("rgb2srgbLinear", double[].class);
            Method mL2R = cls.getDeclaredMethod("srgbLinear2rgb", double[].class);
            Method mR2O = cls.getDeclaredMethod("rgb2oklch", double[].class);
            Method mO2R = cls.getDeclaredMethod("oklch2rgb", double[].class);
            mRgbInt.setAccessible(true);
            mRgbArr.setAccessible(true);
            mR2L.setAccessible(true);
            mL2R.setAccessible(true);
            mR2O.setAccessible(true);
            mO2R.setAccessible(true);
            sRgbInt = mRgbInt;
            sRgbArr = mRgbArr;
            sRgb2Linear = mR2L;
            sLinear2Rgb = mL2R;
            sRgb2Oklch = mR2O;
            sOklch2Rgb = mO2R;
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "OKLCH init failed", t);
            return false;
        }
    }

    private static double[] toLch(int color) {
        if (ensureOklch()) {
            try {
                double[] rgb = (double[]) sRgbInt.invoke(null, Integer.valueOf(color));
                double[] lin = (double[]) sRgb2Linear.invoke(null, (Object) rgb);
                return (double[]) sRgb2Oklch.invoke(null, (Object) lin);
            } catch (Throwable t) {
                Log.e(TAG, "toLch failed", t);
            }
        }
        double lum = calculateLuminance(color);
        double l = Math.cbrt(lum);
        return new double[]{l, 0.0, 0.0};
    }

    private static int fromLch(double lightness, double chroma, double hue) {
        double lClamped = Math.max(0.0, Math.min(1.0, lightness));
        if (ensureOklch()) {
            try {
                final double[] lch = new double[]{lClamped, Math.max(0.0, chroma), hue};
                double[] linear = (double[]) sOklch2Rgb.invoke(null, (Object) lch);
                for (int i = 0; i < 40 && !inGamut(linear); ++i) {
                    lch[1] *= 0.93;
                    linear = (double[]) sOklch2Rgb.invoke(null, (Object) lch);
                }
                double[] srgb = (double[]) sLinear2Rgb.invoke(null, (Object) linear);
                Integer out = (Integer) sRgbArr.invoke(null, (Object) srgb);
                return out != null ? out.intValue() : Color.BLACK;
            } catch (Throwable t) {
                Log.e(TAG, "fromLch failed", t);
            }
        }
        int g = Math.max(0, Math.min(255, (int) Math.round(lClamped * 255.0)));
        return Color.rgb(g, g, g);
    }

    private static boolean inGamut(double[] linear) {
        for (int i = 0; i < 3; ++i) {
            if (linear[i] < -0.0005 || linear[i] > 1.0005) {
                return false;
            }
        }
        return true;
    }
}
