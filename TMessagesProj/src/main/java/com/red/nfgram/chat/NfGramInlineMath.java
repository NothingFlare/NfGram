/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Superscript powers (exteraGram 13.2.2), ':' division, and N(expr) power
 normalization for NfGram 13.1.1 (classes9.dex).

*/

package com.red.nfgram.chat;

public final class NfGramInlineMath {
    private static final String SUPERSCRIPT_DIGITS = "\u2070\u00b9\u00b2\u00b3\u2074\u2075\u2076\u2077\u2078\u2079";

    private NfGramInlineMath() {}

    private static boolean isBlank(char c) {
        return c == ' ' || c == '\t' || c == '\u00a0';
    }

    private static boolean isDivisionColon(CharSequence src, int idx) {
        int left = idx - 1;
        while (left >= 0 && isBlank(src.charAt(left))) {
            left--;
        }
        if (left < 0) {
            return false;
        }
        char l = src.charAt(left);
        if (!Character.isDigit(l) && l != ')' && l != '%' && l != '!' && !isSuperscriptChar(l)) {
            return false;
        }
        int len = src.length();
        int right = idx + 1;
        while (right < len && isBlank(src.charAt(right))) {
            right++;
        }
        if (right >= len) {
            return false;
        }
        char r = src.charAt(right);
        return Character.isDigit(r) || r == '(' || r == '-' || r == '+' || r == '\u2212'
                || r == '\u221a' || r == '.' || r == ',' || Character.isLetter(r);
    }

    private static boolean isPowerBaseBeforeParen(CharSequence src, int parenIdx) {
        if (parenIdx <= 0 || !Character.isDigit(src.charAt(parenIdx - 1))) {
            return false;
        }
        int j = parenIdx - 1;
        while (j >= 0 && Character.isDigit(src.charAt(j))) {
            j--;
        }
        if (j >= 0 && (src.charAt(j) == '.' || src.charAt(j) == ',')) {
            int k = j - 1;
            while (k >= 0 && Character.isDigit(src.charAt(k))) {
                k--;
            }
            j = k;
        }
        if (j >= 0) {
            char before = src.charAt(j);
            if (Character.isLetter(before) || before == '_') {
                return false;
            }
        }
        return true;
    }

    public static boolean isSuperscriptChar(char c) {
        return c == '\u207a' || c == '\u207b' || SUPERSCRIPT_DIGITS.indexOf(c) >= 0;
    }

    public static CharSequence normalize(Object input) {
        if (!(input instanceof CharSequence)) {
            return null;
        }
        CharSequence src = (CharSequence) input;
        int len = src.length();
        boolean needsNorm = false;
        for (int i = 0; i < len; i++) {
            char c = src.charAt(i);
            if (isSuperscriptChar(c) || c == ':' || c == '(') {
                needsNorm = true;
                break;
            }
        }
        if (!needsNorm) {
            return src;
        }
        StringBuilder out = null;
        int i = 0;
        while (i < len) {
            char c = src.charAt(i);
            if (c == ':') {
                if (isDivisionColon(src, i)) {
                    if (out == null) {
                        out = new StringBuilder(len + 8);
                        out.append(src, 0, i);
                    }
                    out.append('/');
                } else if (out != null) {
                    out.append(c);
                }
                i++;
                continue;
            }
            if (c == '(') {
                if (isPowerBaseBeforeParen(src, i)) {
                    if (out == null) {
                        out = new StringBuilder(len + 8);
                        out.append(src, 0, i);
                    }
                    out.append("^(");
                } else if (out != null) {
                    out.append(c);
                }
                i++;
                continue;
            }
            if (!isSuperscriptChar(c)) {
                if (out != null) {
                    out.append(c);
                }
                i++;
                continue;
            }
            // Preserve letter-glued single '²' (e.g. m², м², km², км²) for area unit parsing.
            if (c == '\u00b2' && i > 0 && Character.isLetter(src.charAt(i - 1))
                    && (i + 1 >= len || !isSuperscriptChar(src.charAt(i + 1)))) {
                if (out != null) {
                    out.append(c);
                }
                i++;
                continue;
            }
            int end = i;
            char sign = 0;
            if (c == '\u207a') {
                sign = '+';
                end++;
            } else if (c == '\u207b') {
                sign = '-';
                end++;
            }
            int digitsStart = end;
            while (end < len && SUPERSCRIPT_DIGITS.indexOf(src.charAt(end)) >= 0) {
                end++;
            }
            // Match exteraGram 13.2.2 readSuperscript(): reject sign without digits or chained signs.
            if (end == digitsStart || (end < len && isSuperscriptChar(src.charAt(end)))) {
                int runEnd = Math.max(end, i + 1);
                while (runEnd < len && isSuperscriptChar(src.charAt(runEnd))) {
                    runEnd++;
                }
                if (out != null) {
                    out.append(src, i, runEnd);
                }
                i = runEnd;
                continue;
            }
            if (out == null) {
                out = new StringBuilder(len + 8);
                out.append(src, 0, i);
            }
            out.append('^');
            if (sign != 0) {
                out.append(sign);
            }
            for (int j = digitsStart; j < end; j++) {
                out.append((char) ('0' + SUPERSCRIPT_DIGITS.indexOf(src.charAt(j))));
            }
            i = end;
        }
        return out != null ? out : src;
    }
}
