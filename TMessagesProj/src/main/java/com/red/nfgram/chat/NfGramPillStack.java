/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Self-contained Custom Pill Stack port for NfGram 13.1.1 (classes9.dex):
 JsonPath resolver, HTTP fetcher with cache/timeout, template formatter,
 conditional color/text rules, built-in templates, JSON import/export,
 manager UI, and compact live pill strip rendered inside DialogsActivity.

*/

package com.red.nfgram.chat;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class NfGramPillStack {
    private static final String TAG = "NfGramPillStack";
    private static final String STORE_FILE = "nfgram_pills.json";
    private static final String PREFS_NAME = "nfgram_newyear";
    private static final String KEY_ENABLED = "pillstack_enabled";
    private static final String STRIP_TAG = "nfgram_pillstack_strip";

    private static final Pattern JSON_SEG = Pattern.compile("\\[(-?\\d+)]|\\[\"([^\"]*)\"]|([^.\\[\\]]+)");
    private static final Pattern TOKEN_PAT = Pattern.compile("\\{([^}]+)\\}");

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final ArrayList<PillSpec> sSpecs = new ArrayList<PillSpec>();
    private static volatile boolean sLoaded;

    private static android.view.ViewGroup sLastParent;

    private NfGramPillStack() {}

    private static Context getAppContext() {
        try {
            Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
            return (Context) al.getField("applicationContext").get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static SharedPreferences getPrefs() {
        Context ctx = getAppContext();
        return ctx != null ? ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) : null;
    }

    public static boolean isEnabled() {
        SharedPreferences p = getPrefs();
        return p != null && p.getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(boolean enabled) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit().putBoolean(KEY_ENABLED, enabled).apply();
        }
    }

    public static String getSummary() {
        ensureLoaded();
        if (!isEnabled()) {
            return "Выключен";
        }
        int active = 0;
        for (int i = 0; i < sSpecs.size(); i++) {
            if (sSpecs.get(i).enabled) active++;
        }
        return "Активно: " + active + " / " + sSpecs.size();
    }

    private static synchronized void ensureLoaded() {
        if (sLoaded) {
            return;
        }
        sLoaded = true;
        sSpecs.clear();
        Context ctx = getAppContext();
        if (ctx == null) return;
        File f = new File(ctx.getFilesDir(), STORE_FILE);
        if (!f.exists()) return;
        try {
            String raw = readAll(new FileInputStream(f));
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                PillSpec sp = PillSpec.fromJson(arr.getJSONObject(i));
                if (sp != null) sSpecs.add(sp);
            }
        } catch (Throwable t) {
            Log.e(TAG, "load store failed", t);
        }
    }

    private static synchronized void saveStore() {
        Context ctx = getAppContext();
        if (ctx == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (int i = 0; i < sSpecs.size(); i++) {
                arr.put(sSpecs.get(i).toJson());
            }
            File f = new File(ctx.getFilesDir(), STORE_FILE);
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(arr.toString(2).getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
        } catch (Throwable t) {
            Log.e(TAG, "save store failed", t);
        }
    }

    private static String readAll(InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line).append('\n');
        }
        br.close();
        return sb.toString();
    }

    public static Object resolveJsonPath(Object root, String path) {
        if (root == null || TextUtils.isEmpty(path)) {
            return null;
        }
        Object cur = root;
        Matcher m = JSON_SEG.matcher(path);
        while (m.find()) {
            if (cur == null) return null;
            String idxStr = m.group(1);
            String key = m.group(2) != null ? m.group(2) : m.group(3);
            if (idxStr != null) {
                if (!(cur instanceof JSONArray)) return null;
                JSONArray arr = (JSONArray) cur;
                int idx = Integer.parseInt(idxStr);
                if (idx < 0) idx += arr.length();
                if (idx < 0 || idx >= arr.length()) return null;
                cur = arr.opt(idx);
            } else if (cur instanceof JSONArray && "length".equals(key)) {
                cur = Integer.valueOf(((JSONArray) cur).length());
            } else if (cur instanceof JSONObject) {
                JSONObject obj = (JSONObject) cur;
                if (!obj.has(key) || obj.isNull(key)) return null;
                cur = obj.opt(key);
            } else {
                return null;
            }
        }
        return cur;
    }

    private static String formatValue(Object val, String[] filters) {
        if (val == null) return "—";
        if (filters.length == 0) {
            return String.valueOf(val);
        }
        double num = Double.NaN;
        boolean isNum = false;
        if (val instanceof Number) {
            num = ((Number) val).doubleValue();
            isNum = true;
        } else {
            try {
                num = Double.parseDouble(String.valueOf(val).trim());
                isNum = true;
            } catch (Throwable ignored) {
            }
        }
        String out = String.valueOf(val);
        boolean showSign = false;
        for (int i = 0; i < filters.length; i++) {
            String f = filters[i].trim();
            if (f.startsWith("div:") && isNum) {
                try {
                    double d = Double.parseDouble(f.substring(4));
                    if (d != 0) num /= d;
                } catch (Throwable ignored) {}
            } else if (f.startsWith("fixed:") && isNum) {
                try {
                    int dec = Math.max(0, Math.min(8, Integer.parseInt(f.substring(6))));
                    out = String.format(Locale.US, "%." + dec + "f", num);
                } catch (Throwable ignored) {}
            } else if ("compact".equals(f) && isNum) {
                double abs = Math.abs(num);
                if (abs >= 1_000_000_000d) out = String.format(Locale.US, "%.1fB", num / 1_000_000_000d);
                else if (abs >= 1_000_000d) out = String.format(Locale.US, "%.1fM", num / 1_000_000d);
                else if (abs >= 1_000d) out = String.format(Locale.US, "%.1fK", num / 1_000d);
                else out = String.format(Locale.US, "%.0f", num);
            } else if ("sign".equals(f)) {
                showSign = true;
            } else if (f.startsWith("until:")) {
                try {
                    SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                    Date target = sdf.parse(f.substring(6).trim());
                    if (target != null) {
                        long days = (target.getTime() - System.currentTimeMillis()) / (24L * 3600L * 1000L);
                        out = days + " дн";
                    }
                } catch (Throwable ignored) {}
            }
        }
        if (showSign && isNum && num > 0 && !out.startsWith("+")) {
            out = "+" + out;
        }
        return out;
    }

    private static String renderTemplate(String template, Object jsonRoot, int httpStatus) {
        if (TextUtils.isEmpty(template)) return "";
        Matcher m = TOKEN_PAT.matcher(template);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String expr = m.group(1);
            String[] parts = expr.split("\\|");
            String path = parts[0].trim();
            String[] filters = new String[Math.max(0, parts.length - 1)];
            for (int i = 1; i < parts.length; i++) filters[i - 1] = parts[i];
            Object val;
            if ("$now".equals(path)) {
                val = Long.valueOf(System.currentTimeMillis());
            } else if ("$status".equals(path)) {
                val = Integer.valueOf(httpStatus);
            } else {
                val = resolveJsonPath(jsonRoot, path);
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(formatValue(val, filters)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static int resolveColor(PillSpec spec, Object jsonRoot, int httpStatus) {
        int base = parseColorSafe(spec.color, 0xFF2B87D3);
        if (!TextUtils.isEmpty(spec.rulePath) && !TextUtils.isEmpty(spec.ruleOp)) {
            Object v = "$status".equals(spec.rulePath) ? Integer.valueOf(httpStatus) : resolveJsonPath(jsonRoot, spec.rulePath);
            if (evalRule(v, spec.ruleOp, spec.ruleValue)) {
                return parseColorSafe(spec.ruleColor, 0xFFE53935);
            }
        }
        return base;
    }

    private static boolean evalRule(Object val, String op, String target) {
        if (val == null) return false;
        String sv = String.valueOf(val).trim();
        if ("!=".equals(op)) return !sv.equals(target);
        if ("==".equals(op)) return sv.equals(target);
        try {
            double a = Double.parseDouble(sv);
            double b = Double.parseDouble(target);
            if ("<".equals(op)) return a < b;
            if (">".equals(op)) return a > b;
            if ("<=".equals(op)) return a <= b;
            if (">=".equals(op)) return a >= b;
        } catch (Throwable ignored) {}
        return false;
    }

    private static int parseColorSafe(String s, int def) {
        if (TextUtils.isEmpty(s)) return def;
        try {
            return Color.parseColor(s.trim());
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    public static void syncOverlay(ViewGroup parent, View anchorTopBar) {
        ensureLoaded();
        if (parent == null) return;
        sLastParent = parent;
        View existing = parent.findViewWithTag(STRIP_TAG);
        boolean show = isEnabled() && hasEnabledPill();
        if (!show) {
            if (existing != null) existing.setVisibility(View.GONE);
            return;
        }
        HorizontalScrollView hsv;
        LinearLayout row;
        if (existing instanceof HorizontalScrollView) {
            hsv = (HorizontalScrollView) existing;
            row = (LinearLayout) hsv.getChildAt(0);
        } else {
            Context ctx = parent.getContext();
            hsv = new HorizontalScrollView(ctx);
            hsv.setTag(STRIP_TAG);
            hsv.setHorizontalScrollBarEnabled(false);
            row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pH = dp(ctx, 10f);
            row.setPadding(pH, dp(ctx, 1f), pH, dp(ctx, 1f));
            hsv.addView(row);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
            parent.addView(hsv, lp);
        }
        int topMargin = anchorTopBar != null ? Math.max(dp(parent.getContext(), 48f), anchorTopBar.getBottom() - dp(parent.getContext(), 22f)) : dp(parent.getContext(), 76f);
        ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) hsv.getLayoutParams();
        if (mlp != null && mlp.topMargin != topMargin) {
            mlp.topMargin = topMargin;
            hsv.setLayoutParams(mlp);
        }
        hsv.setVisibility(View.VISIBLE);
        rebuildStrip(row);
        maybeRefreshAll(row);
    }

    private static boolean hasEnabledPill() {
        for (int i = 0; i < sSpecs.size(); i++) {
            if (sSpecs.get(i).enabled) return true;
        }
        return false;
    }

    private static void rebuildStrip(LinearLayout row) {
        Context ctx = row.getContext();
        row.removeAllViews();
        for (int i = 0; i < sSpecs.size(); i++) {
            PillSpec sp = sSpecs.get(i);
            if (!sp.enabled) continue;
            TextView tv = new TextView(ctx);
            String valText = !TextUtils.isEmpty(sp.lastRendered) ? sp.lastRendered : sp.name;
            if (!TextUtils.isEmpty(sp.icon)) {
                valText = sp.icon + " " + valText;
            }
            tv.setText(valText);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setSingleLine(true);
            tv.setPadding(dp(ctx, 8f), dp(ctx, 3f), dp(ctx, 8f), dp(ctx, 3f));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(sp.lastColor != 0 ? sp.lastColor : parseColorSafe(sp.color, 0xFF2B87D3));
            bg.setCornerRadius(dp(ctx, 11f));
            tv.setBackground(bg);
            tv.setElevation(dp(ctx, 2f));
            NfGramDialogUi.attachPressHighlight(tv, 11f);
            tv.setOnClickListener(new PillTapClick(ctx, sp));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(ctx, 6f);
            row.addView(tv, lp);
        }
    }

    private static void maybeRefreshAll(LinearLayout row) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < sSpecs.size(); i++) {
            PillSpec sp = sSpecs.get(i);
            if (!sp.enabled) continue;
            if (!sp.http) {
                sp.lastRendered = renderTemplate(sp.text, null, 200);
                sp.lastColor = resolveColor(sp, null, 200);
                continue;
            }
            long intervalMs = Math.max(30L, sp.refreshSec) * 1000L;
            if (!sp.fetching && (now - sp.lastFetchMs > intervalMs || TextUtils.isEmpty(sp.lastRendered))) {
                sp.fetching = true;
                IO.execute(new FetchPillTask(sp, row));
            }
        }
    }

    private static PillSpec createTemplate(int which) {
        PillSpec sp = new PillSpec();
        sp.id = UUID.randomUUID().toString();
        sp.enabled = true;
        if (which == 0) {
            sp.name = "Bitcoin";
            sp.icon = "₿";
            sp.color = "#FF7043";
            sp.url = "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd&include_24hr_change=true";
            sp.text = "BTC {bitcoin.usd|compact}$ {bitcoin.usd_24h_change|fixed:1|sign}%";
            sp.rulePath = "bitcoin.usd_24h_change";
            sp.ruleOp = "<";
            sp.ruleValue = "0";
            sp.ruleColor = "#E53935";
            sp.refreshSec = 300;
        } else if (which == 1) {
            sp.name = "USD/RUB";
            sp.icon = "💵";
            sp.color = "#2ECC71";
            sp.url = "https://open.er-api.com/v6/latest/USD";
            sp.text = "USD {rates.RUB|fixed:2} ₽";
            sp.refreshSec = 3600;
        } else if (which == 2) {
            sp.name = "GitHub";
            sp.icon = "★";
            sp.color = "#546E7A";
            sp.url = "https://api.github.com/repos/NothingFlare/NfGram";
            sp.text = "{stargazers_count|compact}";
            sp.link = "https://github.com/NothingFlare/NfGram";
            sp.refreshSec = 1800;
        } else if (which == 3) {
            sp.name = "Погода";
            sp.icon = "☀";
            sp.color = "#42A5F5";
            sp.url = "https://api.open-meteo.com/v1/forecast?latitude=55.75&longitude=37.62&current=temperature_2m";
            sp.text = "МСК {current.temperature_2m|fixed:0}°C";
            sp.refreshSec = 1800;
        } else if (which == 4) {
            sp.name = "Статус";
            sp.icon = "●";
            sp.color = "#26A69A";
            sp.url = "https://example.com";
            sp.text = "HTTP {$status}";
            sp.rulePath = "$status";
            sp.ruleOp = "!=";
            sp.ruleValue = "200";
            sp.ruleColor = "#E53935";
            sp.refreshSec = 120;
        } else {
            int nextYear = Calendar.getInstance().get(Calendar.YEAR) + 1;
            sp.name = "До НГ";
            sp.icon = "🎄";
            sp.color = "#7E57C2";
            sp.http = false;
            sp.text = "НГ: {$now|until:" + nextYear + "-01-01}";
            sp.refreshSec = 3600;
        }
        return sp;
    }

    public static void showManagerDialog(Activity activity, Runnable onChanged) {
        if (activity == null) return;
        ensureLoaded();
        ScrollView sv = new ScrollView(activity);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(activity, 20f), dp(activity, 8f), dp(activity, 20f), dp(activity, 8f));
        sv.addView(list);

        Object b = NfGramDialogUi.createBuilder(activity);
        NfGramDialogUi.setTitle(b, "Pill Stack (" + (isEnabled() ? "Вкл" : "Выкл") + ")");
        NfGramDialogUi.setView(b, sv);

        final Object[] holder = new Object[1];
        populateManagerList(activity, list, holder, onChanged);

        NfGramDialogUi.setPositiveButton(b, "Добавить", new ShowTemplatesClick(activity, onChanged));
        NfGramDialogUi.setNeutralButton(b, isEnabled() ? "Выключить" : "Включить", new ToggleStackClick(activity, onChanged));
        NfGramDialogUi.setNegativeButton(b, "Закрыть", null);
        Object dlg = NfGramDialogUi.create(b);
        holder[0] = dlg;
        NfGramDialogUi.showDialog(dlg);
    }

    private static void populateManagerList(Activity act, LinearLayout list, Object[] holder, Runnable onChanged) {
        list.removeAllViews();
        int textColor = NfGramDialogUi.themeColor("key_dialogTextBlack", NfGramDialogUi.isDark() ? 0xFFFFFFFF : 0xFF222222);
        int mutedColor = NfGramDialogUi.themeColor("key_dialogTextGray3", 0xFF8C9CAC);
        int accent = NfGramDialogUi.themeColor("key_featuredStickers_addButton", 0xFF5294E2);
        int secondaryBg = NfGramDialogUi.setAlpha(accent, 0x26);
        int secondaryFg = NfGramDialogUi.themeColor("key_dialogTextBlue2", accent);
        int cardBg = NfGramDialogUi.themeColor("key_dialogBackgroundGray", NfGramDialogUi.isDark() ? 0x1AFFFFFF : 0x0F000000);
        int redColor = NfGramDialogUi.themeColor("key_text_RedRegular", 0xFFE53935);

        LinearLayout ioRow = new LinearLayout(act);
        ioRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView imp = makeSmallBtn(act, "Импорт JSON", accent, 0xFFFFFFFF);
        imp.setOnClickListener(new ImportClick(act, holder, onChanged));
        TextView exp = makeSmallBtn(act, "Экспорт JSON", secondaryBg, secondaryFg);
        exp.setOnClickListener(new ExportClick(act));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(act, 8f);
        ioRow.addView(imp, lp1);
        ioRow.addView(exp, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(act, 14f);
        list.addView(ioRow, rowLp);

        if (sSpecs.isEmpty()) {
            TextView empty = new TextView(act);
            empty.setText("Пока нет виджетов.\nНажми «Добавить» и выбери шаблон.");
            empty.setTextColor(mutedColor);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(act, 2f), 1.0f);
            empty.setPadding(dp(act, 8f), dp(act, 14f), dp(act, 8f), dp(act, 10f));
            list.addView(empty);
            return;
        }
        for (int i = 0; i < sSpecs.size(); i++) {
            PillSpec sp = sSpecs.get(i);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(cardBg);
            bg.setCornerRadius(dp(act, 12f));
            row.setBackground(bg);
            row.setPadding(dp(act, 12f), dp(act, 10f), dp(act, 8f), dp(act, 10f));

            View dot = new View(act);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            int pillCol = parseColorSafe(sp.color, accent);
            dotBg.setColor(sp.enabled ? pillCol : NfGramDialogUi.setAlpha(mutedColor, 0x77));
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(act, 10f), dp(act, 10f));
            dotLp.rightMargin = dp(act, 10f);
            row.addView(dot, dotLp);

            LinearLayout texts = new LinearLayout(act);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView nameTv = new TextView(act);
            nameTv.setText((!TextUtils.isEmpty(sp.icon) ? (sp.icon + " ") : "") + sp.name);
            nameTv.setTextColor(sp.enabled ? textColor : mutedColor);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);
            nameTv.setSingleLine(true);
            nameTv.setEllipsize(TextUtils.TruncateAt.END);
            TextView subTv = new TextView(act);
            String ruleHint = (!TextUtils.isEmpty(sp.rulePath) && !TextUtils.isEmpty(sp.ruleOp)) ? (" · правило " + sp.ruleOp + " " + sp.ruleValue) : "";
            subTv.setText((sp.http ? sp.url : sp.text) + ruleHint);
            subTv.setTextColor(mutedColor);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(nameTv);
            texts.addView(subTv);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            int iconColor = NfGramDialogUi.themeColor("key_dialogIcon", 0xFF8C9CAC);
            ImageView upBtn = makeIconBtn(act, "msg_arrow_back", iconColor, 90f, i > 0);
            if (i > 0) upBtn.setOnClickListener(new MovePillClick(act, i, i - 1, list, holder, onChanged));
            row.addView(upBtn);

            ImageView dnBtn = makeIconBtn(act, "msg_arrow_back", iconColor, -90f, i < sSpecs.size() - 1);
            if (i < sSpecs.size() - 1) dnBtn.setOnClickListener(new MovePillClick(act, i, i + 1, list, holder, onChanged));
            row.addView(dnBtn);

            ImageView editBtn = makeIconBtn(act, "msg_edit", secondaryFg, 0f, true);
            editBtn.setOnClickListener(new EditPillClick(act, sp, holder, onChanged));
            row.addView(editBtn);

            ImageView del = makeIconBtn(act, "msg_delete", redColor, 0f, true);
            Drawable delSel = NfGramDialogUi.createRoundSelectorDrawable(NfGramDialogUi.setAlpha(redColor, 0x26));
            if (delSel != null) del.setBackground(delSel);
            del.setOnClickListener(new DeletePillClick(act, sp, list, holder, onChanged));
            row.addView(del);

            NfGramDialogUi.attachPressHighlight(row, 12f);
            row.setOnClickListener(new TogglePillClick(act, sp, list, holder, onChanged));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(act, 8f);
            list.addView(row, rlp);
        }
    }

    private static ImageView makeIconBtn(Context ctx, String drawableName, int tint, float rotationDeg, boolean enabled) {
        ImageView iv = new ImageView(ctx);
        int id = NfGramDialogUi.drawableId(drawableName);
        if (id != 0) {
            iv.setImageResource(id);
            iv.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY));
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setRotation(rotationDeg);
        iv.setAlpha(enabled ? 0.9f : 0.25f);
        iv.setEnabled(enabled);
        int pad = dp(ctx, 5f);
        iv.setPadding(pad, pad, pad, pad);
        if (enabled) {
            Drawable sel = NfGramDialogUi.createRoundSelectorDrawable(NfGramDialogUi.themeColor("key_listSelector", 0x22888888));
            if (sel != null) iv.setBackground(sel);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 29f), dp(ctx, 29f));
        lp.leftMargin = dp(ctx, 2f);
        iv.setLayoutParams(lp);
        return iv;
    }

    private static TextView makeSmallBtn(Context ctx, String txt, int bgColor, int fgColor) {
        TextView tv = new TextView(ctx);
        tv.setText(txt);
        tv.setTextColor(fgColor);
        tv.setGravity(Gravity.CENTER);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        tv.setPadding(dp(ctx, 12f), dp(ctx, 10f), dp(ctx, 12f), dp(ctx, 10f));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(ctx, 10f));
        tv.setBackground(bg);
        NfGramDialogUi.attachPressHighlight(tv, 10f);
        return tv;
    }

    private static void showTemplatesDialog(Activity activity, Runnable onChanged) {
        final CharSequence[] names = {"Bitcoin (CoinGecko)", "USD/RUB (open.er-api)", "GitHub Stars (NfGram)", "Погода (Open-Meteo)", "HTTP Статус", "Обратный отсчёт до НГ", "Свой JSON API…"};
        NfGramDialogUi.showItemsDialog(activity, "Новый виджет Pill Stack", names, null, "Отмена", new TemplatePickClick(activity, onChanged));
    }

    private static void showPillEditor(Activity activity, PillSpec existing, Runnable onChanged) {
        ScrollView sv = new ScrollView(activity);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 22f), dp(activity, 8f), dp(activity, 22f), dp(activity, 4f));
        sv.addView(box);

        String ruleDefault = (existing != null && !TextUtils.isEmpty(existing.rulePath) && !TextUtils.isEmpty(existing.ruleOp))
                ? (existing.rulePath + "|" + existing.ruleOp + "|" + existing.ruleValue + "|" + existing.ruleColor)
                : "";
        EditText etName = NfGramDialogUi.createThemedEditText(activity, "Название (например: Курс)", existing != null ? existing.name : "");
        EditText etIcon = NfGramDialogUi.createThemedEditText(activity, "Иконка / эмодзи (напр. ₿, ★, ☀)", existing != null ? existing.icon : "");
        EditText etUrl = NfGramDialogUi.createThemedEditText(activity, "URL JSON API (пусто = локальный текст)", existing != null ? existing.url : "");
        EditText etText = NfGramDialogUi.createThemedEditText(activity, "Шаблон ({path|fixed:2} или текст)", existing != null ? existing.text : "");
        EditText etColor = NfGramDialogUi.createThemedEditText(activity, "Цвет (#2ECC71)", existing != null ? existing.color : "#2B87D3");
        EditText etLink = NfGramDialogUi.createThemedEditText(activity, "Ссылка по тапу (пусто = обновить)", existing != null ? existing.link : "");
        EditText etRule = NfGramDialogUi.createThemedEditText(activity, "Правило: путь|<|0|#E53935", ruleDefault);
        EditText etRefresh = NfGramDialogUi.createThemedEditText(activity, "Обновление (сек, мин. 30)", String.valueOf(existing != null ? existing.refreshSec : 300));
        etRefresh.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        addField(activity, box, etName);
        addField(activity, box, etIcon);
        addField(activity, box, etUrl);
        addField(activity, box, etText);
        addField(activity, box, etColor);
        addField(activity, box, etLink);
        addField(activity, box, etRule);
        addField(activity, box, etRefresh);

        Object b = NfGramDialogUi.createBuilder(activity);
        NfGramDialogUi.setTitle(b, existing == null ? "Новый API-виджет" : "Настройка виджета");
        NfGramDialogUi.setView(b, sv);
        NfGramDialogUi.setPositiveButton(b, "Сохранить", new SaveCustomClick(activity, existing, etName, etIcon, etUrl, etText, etColor, etLink, etRule, etRefresh, onChanged));
        NfGramDialogUi.setNegativeButton(b, "Отмена", null);
        NfGramDialogUi.showBuilder(b);
    }

    private static void addField(Context ctx, LinearLayout box, EditText et) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 8f);
        box.addView(et, lp);
    }

    private static final class PillSpec {
        String id;
        String name = "";
        String icon = "";
        String color = "#2B87D3";
        boolean http = true;
        boolean enabled = true;
        String url = "";
        String text = "";
        String link = "";
        String rulePath = "";
        String ruleOp = "";
        String ruleValue = "";
        String ruleColor = "#E53935";
        int refreshSec = 300;

        volatile long lastFetchMs;
        volatile boolean fetching;
        volatile String lastRendered = "";
        volatile int lastColor;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            o.put("icon", icon);
            o.put("color", color);
            o.put("http", http);
            o.put("enabled", enabled);
            o.put("url", url);
            o.put("text", text);
            o.put("link", link);
            o.put("rulePath", rulePath);
            o.put("ruleOp", ruleOp);
            o.put("ruleValue", ruleValue);
            o.put("ruleColor", ruleColor);
            o.put("refreshSec", refreshSec);
            return o;
        }

        static PillSpec fromJson(JSONObject o) {
            if (o == null) return null;
            PillSpec sp = new PillSpec();
            sp.id = o.optString("id", UUID.randomUUID().toString());
            sp.name = o.optString("name", "Pill");
            sp.icon = o.optString("icon", "");
            sp.color = o.optString("color", "#2B87D3");
            sp.http = o.optBoolean("http", true);
            sp.enabled = o.optBoolean("enabled", true);
            sp.url = o.optString("url", "");
            sp.text = o.optString("text", sp.name);
            sp.link = o.optString("link", "");
            sp.rulePath = o.optString("rulePath", "");
            sp.ruleOp = o.optString("ruleOp", "");
            sp.ruleValue = o.optString("ruleValue", "");
            sp.ruleColor = o.optString("ruleColor", "#E53935");
            sp.refreshSec = Math.max(30, o.optInt("refreshSec", 300));
            return sp;
        }
    }

    private static final class FetchPillTask implements Runnable {
        private final PillSpec spec;
        private final LinearLayout row;

        FetchPillTask(PillSpec spec, LinearLayout row) {
            this.spec = spec;
            this.row = row;
        }

        @Override
        public void run() {
            int code = 0;
            Object root = null;
            try {
                URL u = new URL(spec.url);
                HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("User-Agent", "NfGram/13.1.1");
                code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    String body = readAll(conn.getInputStream()).trim();
                    if (body.startsWith("{")) root = new JSONObject(body);
                    else if (body.startsWith("[")) root = new JSONArray(body);
                }
                conn.disconnect();
            } catch (Throwable t) {
                Log.w(TAG, "fetch failed: " + spec.url, t);
            }
            spec.lastFetchMs = System.currentTimeMillis();
            spec.lastRendered = code > 0 ? renderTemplate(spec.text, root, code) : (spec.name + " !");
            spec.lastColor = resolveColor(spec, root, code);
            spec.fetching = false;
            MAIN.post(new RefreshRowTask(row));
        }
    }

    private static final class RefreshRowTask implements Runnable {
        private final LinearLayout row;

        RefreshRowTask(LinearLayout row) {
            this.row = row;
        }

        @Override
        public void run() {
            if (row != null && row.isAttachedToWindow()) {
                rebuildStrip(row);
            }
        }
    }

    private static final class PillTapClick implements View.OnClickListener {
        private final Context ctx;
        private final PillSpec spec;

        PillTapClick(Context ctx, PillSpec spec) {
            this.ctx = ctx;
            this.spec = spec;
        }

        @Override
        public void onClick(View v) {
            if (!TextUtils.isEmpty(spec.link)) {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(spec.link));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                    return;
                } catch (Throwable ignored) {}
            }
            Toast.makeText(ctx, spec.name + ": " + spec.lastRendered, Toast.LENGTH_SHORT).show();
            spec.lastFetchMs = 0L;
            if (sLastParent != null) syncOverlay(sLastParent, null);
        }
    }

    private static final class ShowTemplatesClick implements NfGramDialogUi.ButtonCallback {
        private final Activity act;
        private final Runnable onChanged;

        ShowTemplatesClick(Activity act, Runnable onChanged) {
            this.act = act;
            this.onChanged = onChanged;
        }

        @Override
        public void onClick(Object dialog, int which) {
            showTemplatesDialog(act, onChanged);
        }
    }

    private static final class ToggleStackClick implements NfGramDialogUi.ButtonCallback {
        private final Activity act;
        private final Runnable onChanged;

        ToggleStackClick(Activity act, Runnable onChanged) {
            this.act = act;
            this.onChanged = onChanged;
        }

        @Override
        public void onClick(Object dialog, int which) {
            boolean next = !isEnabled();
            setEnabled(next);
            Toast.makeText(act, next ? "Pill Stack включён" : "Pill Stack выключен", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        }
    }

    private static final class TemplatePickClick implements NfGramDialogUi.IndexCallback {
        private final Activity act;
        private final Runnable onChanged;

        TemplatePickClick(Activity act, Runnable onChanged) {
            this.act = act;
            this.onChanged = onChanged;
        }

        @Override
        public void onSelected(int which) {
            if (which == 6) {
                showPillEditor(act, null, onChanged);
                return;
            }
            sSpecs.add(createTemplate(which));
            setEnabled(true);
            saveStore();
            Toast.makeText(act, "Добавлено в Pill Stack", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        }
    }

    private static final class SaveCustomClick implements NfGramDialogUi.ButtonCallback {
        private final Activity act;
        private final PillSpec existing;
        private final EditText n, ic, u, t, c, lk, rl, rf;
        private final Runnable onChanged;

        SaveCustomClick(Activity act, PillSpec existing, EditText n, EditText ic, EditText u, EditText t, EditText c, EditText lk, EditText rl, EditText rf, Runnable onChanged) {
            this.act = act;
            this.existing = existing;
            this.n = n;
            this.ic = ic;
            this.u = u;
            this.t = t;
            this.c = c;
            this.lk = lk;
            this.rl = rl;
            this.rf = rf;
            this.onChanged = onChanged;
        }

        @Override
        public void onClick(Object dialog, int which) {
            PillSpec sp = existing != null ? existing : new PillSpec();
            if (existing == null) sp.id = UUID.randomUUID().toString();
            sp.name = n.getText().toString().trim();
            if (sp.name.isEmpty()) sp.name = "API";
            sp.icon = ic.getText().toString().trim();
            sp.url = u.getText().toString().trim();
            sp.http = sp.url.startsWith("http://") || sp.url.startsWith("https://");
            sp.text = t.getText().toString().trim();
            if (sp.text.isEmpty()) sp.text = sp.name;
            sp.color = c.getText().toString().trim();
            sp.link = lk.getText().toString().trim();
            String ruleStr = rl.getText().toString().trim();
            if (ruleStr.isEmpty()) {
                sp.rulePath = "";
                sp.ruleOp = "";
                sp.ruleValue = "";
            } else {
                String[] parts = ruleStr.split("\\|");
                if (parts.length >= 3) {
                    sp.rulePath = parts[0].trim();
                    sp.ruleOp = parts[1].trim();
                    sp.ruleValue = parts[2].trim();
                    if (parts.length >= 4 && !parts[3].trim().isEmpty()) sp.ruleColor = parts[3].trim();
                }
            }
            try {
                sp.refreshSec = Math.max(30, Integer.parseInt(rf.getText().toString().trim()));
            } catch (Throwable ignored) {
                sp.refreshSec = 300;
            }
            sp.lastFetchMs = 0L;
            sp.lastRendered = "";
            if (existing == null) sSpecs.add(sp);
            setEnabled(true);
            saveStore();
            Toast.makeText(act, existing == null ? "Виджет добавлен" : "Виджет обновлён", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        }
    }

    private static final class MovePillClick implements View.OnClickListener {
        private final Activity act;
        private final int from, to;
        private final LinearLayout list;
        private final Object[] holder;
        private final Runnable onChanged;

        MovePillClick(Activity act, int from, int to, LinearLayout list, Object[] holder, Runnable onChanged) {
            this.act = act; this.from = from; this.to = to; this.list = list; this.holder = holder; this.onChanged = onChanged;
        }

        @Override
        public void onClick(View v) {
            Collections.swap(sSpecs, from, to);
            saveStore();
            populateManagerList(act, list, holder, onChanged);
            if (onChanged != null) onChanged.run();
        }
    }

    private static final class EditPillClick implements View.OnClickListener {
        private final Activity act;
        private final PillSpec sp;
        private final Object[] holder;
        private final Runnable onChanged;

        EditPillClick(Activity act, PillSpec sp, Object[] holder, Runnable onChanged) {
            this.act = act; this.sp = sp; this.holder = holder; this.onChanged = onChanged;
        }

        @Override
        public void onClick(View v) {
            if (holder[0] != null) NfGramDialogUi.dismiss(holder[0]);
            showPillEditor(act, sp, onChanged);
        }
    }

    private static final class TogglePillClick implements View.OnClickListener {
        private final Activity act;
        private final PillSpec sp;
        private final LinearLayout list;
        private final Object[] holder;
        private final Runnable onChanged;

        TogglePillClick(Activity act, PillSpec sp, LinearLayout list, Object[] holder, Runnable onChanged) {
            this.act = act;
            this.sp = sp;
            this.list = list;
            this.holder = holder;
            this.onChanged = onChanged;
        }

        @Override
        public void onClick(View v) {
            sp.enabled = !sp.enabled;
            saveStore();
            populateManagerList(act, list, holder, onChanged);
            if (onChanged != null) onChanged.run();
        }
    }

    private static final class DeletePillClick implements View.OnClickListener {
        private final Activity act;
        private final PillSpec sp;
        private final LinearLayout list;
        private final Object[] holder;
        private final Runnable onChanged;

        DeletePillClick(Activity act, PillSpec sp, LinearLayout list, Object[] holder, Runnable onChanged) {
            this.act = act;
            this.sp = sp;
            this.list = list;
            this.holder = holder;
            this.onChanged = onChanged;
        }

        @Override
        public void onClick(View v) {
            sSpecs.remove(sp);
            saveStore();
            populateManagerList(act, list, holder, onChanged);
            if (onChanged != null) onChanged.run();
        }
    }

    private static final class ExportClick implements View.OnClickListener {
        private final Activity act;

        ExportClick(Activity act) {
            this.act = act;
        }

        @Override
        public void onClick(View v) {
            try {
                JSONArray arr = new JSONArray();
                for (int i = 0; i < sSpecs.size(); i++) arr.put(sSpecs.get(i).toJson());
                ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("NfGram Pill Stack", arr.toString(2)));
                    Toast.makeText(act, "JSON скопирован в буфер", Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(act, "Ошибка экспорта", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private static final class ImportClick implements View.OnClickListener {
        private final Activity act;
        private final Object[] holder;
        private final Runnable onChanged;

        ImportClick(Activity act, Object[] holder, Runnable onChanged) {
            this.act = act;
            this.holder = holder;
            this.onChanged = onChanged;
        }

        @Override
        public void onClick(View v) {
            try {
                ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) {
                    Toast.makeText(act, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
                    return;
                }
                String txt = String.valueOf(cm.getPrimaryClip().getItemAt(0).getText()).trim();
                int added = 0;
                if (txt.startsWith("[")) {
                    JSONArray arr = new JSONArray(txt);
                    for (int i = 0; i < arr.length(); i++) {
                        PillSpec sp = PillSpec.fromJson(arr.getJSONObject(i));
                        if (sp != null) { sSpecs.add(sp); added++; }
                    }
                } else if (txt.startsWith("{")) {
                    PillSpec sp = PillSpec.fromJson(new JSONObject(txt));
                    if (sp != null) { sSpecs.add(sp); added++; }
                }
                if (added > 0) {
                    setEnabled(true);
                    saveStore();
                    Toast.makeText(act, "Импортировано: " + added, Toast.LENGTH_SHORT).show();
                    if (holder[0] != null) NfGramDialogUi.dismiss(holder[0]);
                    if (onChanged != null) onChanged.run();
                } else {
                    Toast.makeText(act, "Неверный JSON Pill Stack", Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable t) {
                Toast.makeText(act, "Ошибка JSON: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }
}
