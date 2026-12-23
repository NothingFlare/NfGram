/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Ported cleanly to NfGram 13.1.1 (enhances ChatReactionsEditActivity in place
 while preserving Telegram server save, channel/group rules, and theme colors).

*/

package com.red.nfgram.chat;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

public final class NfGramReactionsEdit {
    private static final String TAG = "NfGramReactionsEdit";
    private static final int SELECT_TYPE_ALL = 0;
    private static final int SELECT_TYPE_SOME = 1;
    private static final int SELECT_TYPE_NONE = 2;

    private static final WeakHashMap<Object, Controller> sControllers = new WeakHashMap<Object, Controller>();

    private static volatile boolean sInitDone;
    private static Class<?> sActivityCls;
    private static Field sContentView;
    private static Field sListView;
    private static Field sListAdapter;
    private static Field sAvailableReactions;
    private static Field sChatReactions;
    private static Field sSelectedType;
    private static Method sSetCheckedEnableReactionCell;
    private static Method sUpdateColors;
    private static Method sNotifyDataSetChanged;
    private static Field sAvailReaction;
    private static Field sAvailTitle;
    private static Field sAvailInactive;

    private static Class<?> sThemeCls;
    private static Method sThemeGetColor;
    private static Method sThemeIsDark;

    private NfGramReactionsEdit() {}

    private static boolean ensureInit() {
        if (sInitDone) {
            return sActivityCls != null && sContentView != null;
        }
        sInitDone = true;
        try {
            Class<?> act = Class.forName("org.telegram.ui.ChatReactionsEditActivity");
            sContentView = getDeclaredFieldAcc(act, "contentView");
            sListView = getDeclaredFieldAcc(act, "listView");
            sListAdapter = getDeclaredFieldAcc(act, "listAdapter");
            sAvailableReactions = getDeclaredFieldAcc(act, "availableReactions");
            sChatReactions = getDeclaredFieldAcc(act, "chatReactions");
            sSelectedType = getDeclaredFieldAcc(act, "selectedType");
            sSetCheckedEnableReactionCell = act.getDeclaredMethod("setCheckedEnableReactionCell", int.class, boolean.class);
            sSetCheckedEnableReactionCell.setAccessible(true);
            sUpdateColors = act.getDeclaredMethod("updateColors");
            sUpdateColors.setAccessible(true);

            Class<?> adapterCls = Class.forName("androidx.recyclerview.widget.RecyclerView$Adapter");
            sNotifyDataSetChanged = adapterCls.getDeclaredMethod("notifyDataSetChanged");
            sNotifyDataSetChanged.setAccessible(true);

            Class<?> arCls = Class.forName("org.telegram.tgnet.TLRPC$TL_availableReaction");
            sAvailReaction = getDeclaredFieldAcc(arCls, "reaction");
            sAvailTitle = getDeclaredFieldAcc(arCls, "title");
            sAvailInactive = getDeclaredFieldAcc(arCls, "inactive");

            sThemeCls = Class.forName("org.telegram.ui.ActionBar.Theme");
            sThemeGetColor = sThemeCls.getDeclaredMethod("getColor", int.class);
            sThemeGetColor.setAccessible(true);
            sThemeIsDark = sThemeCls.getDeclaredMethod("isCurrentThemeDark");
            sThemeIsDark.setAccessible(true);

            sActivityCls = act;
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "init failed", t);
            return false;
        }
    }

    private static Field getDeclaredFieldAcc(Class<?> cls, String name) throws NoSuchFieldException {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static int themeColor(String keyName, int fallback) {
        try {
            Field f = sThemeCls.getDeclaredField(keyName);
            f.setAccessible(true);
            int key = f.getInt(null);
            Object v = sThemeGetColor.invoke(null, Integer.valueOf(key));
            if (v instanceof Integer) {
                return ((Integer) v).intValue();
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static boolean isDark() {
        try {
            Object v = sThemeIsDark.invoke(null);
            return v instanceof Boolean && ((Boolean) v).booleanValue();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    public static void onCreateViewTail(Object activity) {
        if (activity == null || !ensureInit()) {
            return;
        }
        try {
            sUpdateColors.invoke(activity);
        } catch (Throwable t) {
            Log.e(TAG, "updateColors failed", t);
        }
        try {
            Controller existing = sControllers.get(activity);
            if (existing != null) {
                existing.refreshColorsAndCounter();
                return;
            }
            LinearLayout contentView = (LinearLayout) sContentView.get(activity);
            View listView = (View) sListView.get(activity);
            if (contentView == null || listView == null) {
                return;
            }
            Controller ctrl = new Controller(activity, contentView, listView);
            sControllers.put(activity, ctrl);
            ctrl.attach();
        } catch (Throwable t) {
            Log.e(TAG, "enhance failed", t);
        }
    }

    private static final class Controller implements View.OnClickListener, TextWatcher, View.OnTouchListener, Runnable, View.OnAttachStateChangeListener {
        private final Object activity;
        private final LinearLayout contentView;
        private final View listView;
        private final ArrayList<Object> backupReactions = new ArrayList<Object>();

        private LinearLayout bar;
        private TextView counterView;
        private TextView selectAllBtn;
        private TextView clearAllBtn;
        private EditText searchInput;
        private TextView searchClearBtn;

        Controller(Object activity, LinearLayout contentView, View listView) {
            this.activity = activity;
            this.contentView = contentView;
            this.listView = listView;
        }

        @SuppressWarnings("unchecked")
        void attach() {
            try {
                ArrayList<Object> avail = (ArrayList<Object>) sAvailableReactions.get(activity);
                if (avail != null) {
                    backupReactions.clear();
                    backupReactions.addAll(avail);
                }
            } catch (Throwable t) {
                Log.e(TAG, "backup failed", t);
            }

            Context ctx = contentView.getContext();
            bar = new LinearLayout(ctx);
            bar.setOrientation(LinearLayout.VERTICAL);
            int pH = dp(ctx, 12f);
            int pV = dp(ctx, 8f);
            bar.setPadding(pH, pV, pH, pV);

            LinearLayout topRow = new LinearLayout(ctx);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            counterView = new TextView(ctx);
            counterView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
            counterView.setSingleLine(true);
            LinearLayout.LayoutParams counterLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            topRow.addView(counterView, counterLp);

            selectAllBtn = createPillButton(ctx, "Все");
            selectAllBtn.setOnClickListener(this);
            LinearLayout.LayoutParams allLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            allLp.setMargins(dp(ctx, 6f), 0, 0, 0);
            topRow.addView(selectAllBtn, allLp);

            clearAllBtn = createPillButton(ctx, "Сброс");
            clearAllBtn.setOnClickListener(this);
            LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clrLp.setMargins(dp(ctx, 6f), 0, 0, 0);
            topRow.addView(clearAllBtn, clrLp);

            bar.addView(topRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout searchRow = new LinearLayout(ctx);
            searchRow.setOrientation(LinearLayout.HORIZONTAL);
            searchRow.setGravity(Gravity.CENTER_VERTICAL);
            int sPadH = dp(ctx, 10f);
            searchRow.setPadding(sPadH, 0, sPadH / 2, 0);

            searchInput = new EditText(ctx);
            searchInput.setHint("Поиск реакций…");
            searchInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
            searchInput.setSingleLine(true);
            searchInput.setBackground(null);
            searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            searchInput.setPadding(0, dp(ctx, 6f), 0, dp(ctx, 6f));
            searchInput.addTextChangedListener(this);
            searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            searchClearBtn = new TextView(ctx);
            searchClearBtn.setText("×");
            searchClearBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
            searchClearBtn.setGravity(Gravity.CENTER);
            searchClearBtn.setVisibility(View.GONE);
            searchClearBtn.setOnClickListener(this);
            int cSize = dp(ctx, 30f);
            searchRow.addView(searchClearBtn, new LinearLayout.LayoutParams(cSize, cSize));

            LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            searchLp.setMargins(0, dp(ctx, 6f), 0, 0);
            bar.addView(searchRow, searchLp);

            int idx = contentView.indexOfChild(listView);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            barLp.setMargins(dp(ctx, 10f), dp(ctx, 6f), dp(ctx, 10f), dp(ctx, 4f));
            if (idx >= 0) {
                contentView.addView(bar, idx, barLp);
            } else {
                contentView.addView(bar, barLp);
            }

            listView.setOnTouchListener(this);
            contentView.addOnAttachStateChangeListener(this);
            refreshColorsAndCounter();
        }

        private TextView createPillButton(Context ctx, String label) {
            TextView tv = new TextView(ctx);
            tv.setText(label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(ctx, 10f), dp(ctx, 4f), dp(ctx, 10f), dp(ctx, 4f));
            tv.setClickable(true);
            tv.setFocusable(true);
            return tv;
        }

        void refreshColorsAndCounter() {
            if (bar == null) {
                return;
            }
            Context ctx = bar.getContext();
            boolean dark = isDark();
            int cardBg = themeColor("key_windowBackgroundWhite", dark ? 0xFF1F2733 : 0xFFFFFFFF);
            int textCol = themeColor("key_windowBackgroundWhiteBlackText", dark ? 0xFFFFFFFF : 0xFF222222);
            int grayCol = themeColor("key_windowBackgroundWhiteGrayText", dark ? 0xFF8C97A4 : 0xFF7D858E);
            int accentCol = themeColor("key_windowBackgroundWhiteBlueText4", dark ? 0xFF64B5F6 : 0xFF1E88E5);
            int inputBg = themeColor("key_windowBackgroundGray", dark ? 0xFF151B23 : 0xFFF2F4F7);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(cardBg);
            bg.setCornerRadius(dp(ctx, 12f));
            bar.setBackground(bg);

            GradientDrawable pillAll = new GradientDrawable();
            pillAll.setColor(NfGramProfileColorPalette.setAlphaComponent(accentCol, 0x22));
            pillAll.setCornerRadius(dp(ctx, 14f));
            selectAllBtn.setBackground(pillAll);
            selectAllBtn.setTextColor(accentCol);

            GradientDrawable pillClr = new GradientDrawable();
            pillClr.setColor(NfGramProfileColorPalette.setAlphaComponent(grayCol, 0x22));
            pillClr.setCornerRadius(dp(ctx, 14f));
            clearAllBtn.setBackground(pillClr);
            clearAllBtn.setTextColor(textCol);

            counterView.setTextColor(grayCol);
            searchInput.setTextColor(textCol);
            searchInput.setHintTextColor(grayCol);
            searchClearBtn.setTextColor(grayCol);

            ViewGroup searchRow = (ViewGroup) searchInput.getParent();
            GradientDrawable sBg = new GradientDrawable();
            sBg.setColor(inputBg);
            sBg.setCornerRadius(dp(ctx, 10f));
            searchRow.setBackground(sBg);

            updateCounter();
        }

        @SuppressWarnings("unchecked")
        private void updateCounter() {
            try {
                int type = sSelectedType.getInt(activity);
                List<String> selected = (List<String>) sChatReactions.get(activity);
                int selCount = selected != null ? selected.size() : 0;
                int total = backupReactions.size();
                if (type == SELECT_TYPE_ALL) {
                    counterView.setText("Разрешены все (" + total + ")");
                } else if (type == SELECT_TYPE_NONE) {
                    counterView.setText("Реакции выключены");
                } else {
                    counterView.setText("Выбрано: " + selCount + " / " + total);
                }
            } catch (Throwable ignored) {
            }
        }

        @SuppressWarnings("unchecked")
        private void selectAll() {
            try {
                List<String> selected = (List<String>) sChatReactions.get(activity);
                if (selected == null) {
                    return;
                }
                selected.clear();
                for (int i = 0; i < backupReactions.size(); i++) {
                    Object ar = backupReactions.get(i);
                    if (ar == null) {
                        continue;
                    }
                    if (sAvailInactive.getBoolean(ar)) {
                        continue;
                    }
                    String rx = (String) sAvailReaction.get(ar);
                    if (rx != null && !rx.isEmpty() && !selected.contains(rx)) {
                        selected.add(rx);
                    }
                }
                if (sSelectedType.getInt(activity) != SELECT_TYPE_SOME) {
                    sSetCheckedEnableReactionCell.invoke(activity, Integer.valueOf(SELECT_TYPE_SOME), Boolean.TRUE);
                }
                notifyAdapter();
                updateCounter();
            } catch (Throwable t) {
                Log.e(TAG, "selectAll failed", t);
            }
        }

        @SuppressWarnings("unchecked")
        private void clearAll() {
            try {
                List<String> selected = (List<String>) sChatReactions.get(activity);
                if (selected == null) {
                    return;
                }
                selected.clear();
                if (sSelectedType.getInt(activity) != SELECT_TYPE_SOME) {
                    sSetCheckedEnableReactionCell.invoke(activity, Integer.valueOf(SELECT_TYPE_SOME), Boolean.TRUE);
                }
                notifyAdapter();
                updateCounter();
            } catch (Throwable t) {
                Log.e(TAG, "clearAll failed", t);
            }
        }

        @SuppressWarnings("unchecked")
        private void applyFilter(String rawQuery) {
            try {
                ArrayList<Object> avail = (ArrayList<Object>) sAvailableReactions.get(activity);
                if (avail == null) {
                    return;
                }
                String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
                searchClearBtn.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                avail.clear();
                if (q.isEmpty()) {
                    avail.addAll(backupReactions);
                } else {
                    for (int i = 0; i < backupReactions.size(); i++) {
                        Object ar = backupReactions.get(i);
                        if (ar == null) {
                            continue;
                        }
                        String rx = (String) sAvailReaction.get(ar);
                        String title = (String) sAvailTitle.get(ar);
                        if ((rx != null && rx.toLowerCase(Locale.ROOT).contains(q))
                                || (title != null && title.toLowerCase(Locale.ROOT).contains(q))) {
                            avail.add(ar);
                        }
                    }
                }
                notifyAdapter();
                updateCounter();
            } catch (Throwable t) {
                Log.e(TAG, "applyFilter failed", t);
            }
        }

        private void notifyAdapter() {
            try {
                Object adapter = sListAdapter.get(activity);
                if (adapter != null) {
                    sNotifyDataSetChanged.invoke(adapter);
                }
            } catch (Throwable ignored) {
            }
        }

        @SuppressWarnings("unchecked")
        private void restoreBackup() {
            try {
                ArrayList<Object> avail = (ArrayList<Object>) sAvailableReactions.get(activity);
                if (avail != null && !backupReactions.isEmpty() && avail.size() != backupReactions.size()) {
                    avail.clear();
                    avail.addAll(backupReactions);
                }
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void onClick(View v) {
            if (v == selectAllBtn) {
                selectAll();
            } else if (v == clearAllBtn) {
                clearAll();
            } else if (v == searchClearBtn) {
                searchInput.setText("");
            }
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            applyFilter(s != null ? s.toString() : "");
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            int act = event.getActionMasked();
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                contentView.removeCallbacks(this);
                contentView.postDelayed(this, 60L);
            }
            return false;
        }

        @Override
        public void run() {
            updateCounter();
        }

        @Override
        public void onViewAttachedToWindow(View v) {}

        @Override
        public void onViewDetachedFromWindow(View v) {
            contentView.removeCallbacks(this);
            restoreBackup();
        }
    }
}
