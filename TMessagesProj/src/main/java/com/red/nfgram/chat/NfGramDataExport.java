/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Self-contained Telegram data exporter for NfGram 13.1.1 (classes9.dex):
 exports account overview (dialogs/chats) or a single chat's history
 to Telegram Desktop-compatible JSON (result.json) and/or styled HTML
 (messages.html), with period filter, message limit, size limit,
 and live progress dialog saved into Downloads/NfGram Export/.

*/

package com.red.nfgram.chat;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class NfGramDataExport {
    private static final String TAG = "NfGramDataExport";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final int SCOPE_ACCOUNT_DIALOGS = 0;
    private static final int SCOPE_CHOOSE_CHAT = 1;

    private static final int FMT_HTML = 0;
    private static final int FMT_JSON = 1;
    private static final int FMT_BOTH = 2;

    private NfGramDataExport() {}

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    public static void showExportDialog(Activity activity) {
        if (activity == null) return;
        final CharSequence[] scopes = {
                "Весь аккаунт (список чатов и контактов)",
                "Отдельный чат (история сообщений из кэша)"
        };
        int[] icons = new int[]{
                NfGramDialogUi.drawableId("msg_folders"),
                NfGramDialogUi.drawableId("msg_discussion")
        };
        if (icons[0] == 0) icons[0] = NfGramDialogUi.drawableId("msg_list");
        if (icons[1] == 0) icons[1] = NfGramDialogUi.drawableId("msg_media");
        NfGramDialogUi.showItemsDialog(activity, "Экспорт данных NfGram", scopes, icons, "Отмена", new ScopePickClick(activity));
    }

    private static int getCurrentAccount() {
        try {
            Class<?> uc = Class.forName("org.telegram.messenger.UserConfig");
            return uc.getField("selectedAccount").getInt(null);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Object getMessagesController(int account) {
        try {
            Class<?> mc = Class.forName("org.telegram.messenger.MessagesController");
            return mc.getDeclaredMethod("getInstance", int.class).invoke(null, Integer.valueOf(account));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object getMessagesStorage(int account) {
        try {
            Class<?> ms = Class.forName("org.telegram.messenger.MessagesStorage");
            return ms.getDeclaredMethod("getInstance", int.class).invoke(null, Integer.valueOf(account));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void showFormatDialog(Activity activity, int scope, long dialogId, String chatTitle) {
        final CharSequence[] fmts = {"HTML (messages.html)", "JSON (Telegram Desktop)", "HTML + JSON"};
        NfGramDialogUi.showItemsDialog(activity, "Формат экспорта", fmts, null, "Отмена", new FormatPickClick(activity, scope, dialogId, chatTitle));
    }

    private static void showPeriodDialog(Activity activity, int scope, long dialogId, String chatTitle, int fmt) {
        final CharSequence[] periods = {"За всё время", "Последние 7 дней", "Последние 30 дней", "Последний год"};
        NfGramDialogUi.showItemsDialog(activity, "Период", periods, null, "Отмена", new PeriodPickClick(activity, scope, dialogId, chatTitle, fmt));
    }

    private static void showLimitDialog(Activity activity, int scope, long dialogId, String chatTitle, int fmt, int days) {
        final CharSequence[] limits = {"До 500 сообщений (быстро)", "До 2 000 сообщений", "До 10 000 сообщений", "Без лимита (лимит 50 МБ)"};
        NfGramDialogUi.showItemsDialog(activity, "Лимит объёма", limits, null, "Отмена", new LimitPickClick(activity, scope, dialogId, chatTitle, fmt, days));
    }

    private static void showFolderAndModeDialog(Activity activity, int scope, long dialogId, String chatTitle, int fmt, int days, int maxItems, long maxBytes) {
        final CharSequence[] choices = scope == SCOPE_CHOOSE_CHAT ? new CharSequence[]{
                "Downloads/NfGram Export (только кэш)",
                "Downloads/NfGram Export (кэш + сервер)",
                "Documents/NfGram Export (кэш + сервер)",
                "Своя подпапка в Downloads (кэш + сервер)"
        } : new CharSequence[]{
                "Downloads/NfGram Export",
                "Documents/NfGram Export",
                "Своя подпапка в Downloads"
        };
        NfGramDialogUi.showItemsDialog(activity, "Папка и источник", choices, null, "Отмена", new FolderPickClick(activity, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes));
    }

    private static void showCustomSubfolderDialog(Activity activity, int scope, long dialogId, String chatTitle, int fmt, int days, int maxItems, long maxBytes, boolean fetchServer) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(activity);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 22f), dp(activity, 8f), dp(activity, 22f), dp(activity, 4f));
        android.widget.EditText et = NfGramDialogUi.createThemedEditText(activity, "Имя папки (например: Backup2026)", "NfGram Export");
        box.addView(et);
        Object b = NfGramDialogUi.createBuilder(activity);
        NfGramDialogUi.setTitle(b, "Папка внутри Downloads");
        NfGramDialogUi.setView(b, box);
        NfGramDialogUi.setPositiveButton(b, "Начать", new CustomFolderStartClick(activity, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, fetchServer, et));
        NfGramDialogUi.setNegativeButton(b, "Отмена", null);
        NfGramDialogUi.showBuilder(b);
    }

    private static void pickChatDialog(Activity activity) {
        int account = getCurrentAccount();
        Object mc = getMessagesController(account);
        if (mc == null) {
            Toast.makeText(activity, "Не удалось получить список чатов", Toast.LENGTH_SHORT).show();
            return;
        }
        ArrayList<Long> ids = new ArrayList<Long>();
        ArrayList<String> titles = new ArrayList<String>();
        try {
            Method getAll = findMethod(mc.getClass(), "getAllDialogs");
            Object res = getAll != null ? getAll.invoke(mc) : null;
            if (res instanceof List) {
                List<?> dlgs = (List<?>) res;
                for (int i = 0; i < dlgs.size() && ids.size() < 150; i++) {
                    Object d = dlgs.get(i);
                    long did = getLongField(d, "id");
                    if (did == 0L) continue;
                    String title = resolveDialogTitle(mc, did);
                    ids.add(Long.valueOf(did));
                    titles.add(title);
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "pickChatDialog failed", t);
        }
        if (ids.isEmpty()) {
            Toast.makeText(activity, "Чаты ещё загружаются", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence[] arr = titles.toArray(new CharSequence[titles.size()]);
        NfGramDialogUi.showItemsDialog(activity, "Выберите чат", arr, null, "Отмена", new ChatPickClick(activity, ids, titles));
    }

    private static String resolveDialogTitle(Object mc, long dialogId) {
        try {
            if (dialogId > 0L) {
                Object u = mc.getClass().getMethod("getUser", Long.class).invoke(mc, Long.valueOf(dialogId));
                if (u != null) {
                    String fn = strVal(getObjField(u, "first_name"));
                    String ln = strVal(getObjField(u, "last_name"));
                    String full = (fn + " " + ln).trim();
                    if (!full.isEmpty()) return full;
                }
            } else {
                Object c = mc.getClass().getMethod("getChat", Long.class).invoke(mc, Long.valueOf(-dialogId));
                if (c != null) {
                    String t = strVal(getObjField(c, "title"));
                    if (!t.isEmpty()) return t;
                }
            }
        } catch (Throwable ignored) {}
        return "Chat " + dialogId;
    }

    private static void startExport(Activity activity, int scope, long dialogId, String chatTitle, int fmt, int days, int maxItems, long maxBytes, String rootType, String customSubfolder, boolean fetchServer) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 24f), dp(activity, 10f), dp(activity, 24f), dp(activity, 8f));
        TextView status = new TextView(activity);
        status.setText("Подготовка экспорта…");
        status.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        status.setTextColor(NfGramDialogUi.themeColor("key_dialogTextBlack", NfGramDialogUi.isDark() ? 0xFFFFFFFF : 0xFF222222));
        ProgressBar pb = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        pb.setIndeterminate(true);
        int accent = NfGramDialogUi.themeColor("key_dialogLineProgress", NfGramDialogUi.themeColor("key_featuredStickers_addButton", 0xFF5294E2));
        if (pb.getIndeterminateDrawable() != null) {
            pb.getIndeterminateDrawable().setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
        }
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(activity, 12f);
        box.addView(status);
        box.addView(pb, plp);

        Object b = NfGramDialogUi.createBuilder(activity);
        NfGramDialogUi.setTitle(b, "Экспорт данных");
        NfGramDialogUi.setView(b, box);
        NfGramDialogUi.setNegativeButton(b, "Отмена", new CancelClick(cancelled));
        Object progDlg = NfGramDialogUi.create(b);
        NfGramDialogUi.setCancelable(progDlg, false);
        NfGramDialogUi.showDialog(progDlg);

        int account = getCurrentAccount();
        new Thread(new ExportWorker(activity, account, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, rootType, customSubfolder, fetchServer, cancelled, progDlg, status), "NfGramDataExport").start();
    }

    private static File getExportDir(Context ctx, String rootType, String customSubfolder, String folderName) {
        String sub = TextUtils.isEmpty(customSubfolder) ? "NfGram Export" : safeFileName(customSubfolder);
        File base;
        try {
            String dirType = "Documents".equals(rootType) ? Environment.DIRECTORY_DOCUMENTS : Environment.DIRECTORY_DOWNLOADS;
            File dl = Environment.getExternalStoragePublicDirectory(dirType);
            if (dl != null && (dl.exists() || dl.mkdirs()) && dl.canWrite()) {
                base = new File(dl, sub + "/" + folderName);
            } else {
                base = new File(ctx.getExternalFilesDir(null), sub + "/" + folderName);
            }
        } catch (Throwable ignored) {
            base = new File(ctx.getFilesDir(), sub + "/" + folderName);
        }
        base.mkdirs();
        return base;
    }

    private static String safeFileName(String s) {
        if (TextUtils.isEmpty(s)) return "export";
        String out = s.replaceAll("[^a-zA-Z0-9а-яА-ЯёЁ_\\- ]", "_").trim();
        if (out.isEmpty()) return "export";
        return out.length() > 40 ? out.substring(0, 40) : out;
    }

    private static String htmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("\n", "<br/>");
    }

    private static void writeChatExport(File outDir, String chatTitle, long dialogId, ArrayList<MsgRecord> records, int fmt, long maxBytes) throws Exception {
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        SimpleDateFormat human = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault());

        if (fmt == FMT_JSON || fmt == FMT_BOTH) {
            File jf = new File(outDir, "result.json");
            JSONObject root = new JSONObject();
            root.put("name", chatTitle);
            root.put("type", dialogId > 0 ? "personal_chat" : "private_group");
            root.put("id", Math.abs(dialogId));
            JSONArray msgs = new JSONArray();
            long approx = 0L;
            for (int i = 0; i < records.size(); i++) {
                MsgRecord r = records.get(i);
                JSONObject m = new JSONObject();
                m.put("id", r.id);
                m.put("type", "message");
                m.put("date", iso.format(new Date(r.dateSec * 1000L)));
                m.put("date_unixtime", String.valueOf(r.dateSec));
                m.put("from", r.fromName);
                m.put("from_id", r.fromId > 0 ? ("user" + r.fromId) : ("channel" + Math.abs(r.fromId)));
                if (!TextUtils.isEmpty(r.mediaType)) {
                    m.put("media_type", r.mediaType);
                }
                m.put("text", r.text);
                String s = m.toString();
                approx += s.length();
                if (maxBytes > 0L && approx > maxBytes) break;
                msgs.put(m);
            }
            root.put("messages", msgs);
            BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(jf), StandardCharsets.UTF_8));
            bw.write(root.toString(2));
            bw.flush();
            bw.close();
        }

        if (fmt == FMT_HTML || fmt == FMT_BOTH) {
            File hf = new File(outDir, "messages.html");
            BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(hf), StandardCharsets.UTF_8));
            bw.write("<!DOCTYPE html><html lang=\"ru\"><head><meta charset=\"utf-8\"><title>" + htmlEscape(chatTitle) + "</title>");
            bw.write("<style>body{background:#0e1621;color:#f5f5f5;font-family:system-ui,sans-serif;max-width:780px;margin:24px auto;padding:0 12px}");
            bw.write(".m{background:#182533;border-radius:12px;padding:10px 14px;margin:8px 0}.o{background:#2b5278;margin-left:15%}");
            bw.write(".h{color:#7eb6ea;font-size:12px;margin-bottom:4px}.t{font-size:14px;line-height:1.45}.d{color:#8fa3b5;font-size:11px;float:right}</style></head><body>");
            bw.write("<h2>" + htmlEscape(chatTitle) + "</h2><p style=\"color:#8fa3b5\">Экспортировано сообщений: " + records.size() + "</p>");
            long approx = 0L;
            for (int i = 0; i < records.size(); i++) {
                MsgRecord r = records.get(i);
                String line = "<div class=\"m" + (r.isOut ? " o" : "") + "\"><div class=\"h\">"
                        + htmlEscape(r.fromName) + "<span class=\"d\">" + human.format(new Date(r.dateSec * 1000L)) + "</span></div>"
                        + (TextUtils.isEmpty(r.mediaType) ? "" : "<div style=\"color:#90caf9;font-size:12px\">[" + htmlEscape(r.mediaType) + "]</div>")
                        + "<div class=\"t\">" + htmlEscape(r.text) + "</div></div>\n";
                approx += line.length();
                if (maxBytes > 0L && approx > maxBytes) break;
                bw.write(line);
            }
            bw.write("</body></html>");
            bw.flush();
            bw.close();
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... pt) {
        Class<?> c = cls;
        while (c != null) {
            try {
                Method m = c.getDeclaredMethod(name, pt);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Object getObjField(Object obj, String name) {
        if (obj == null) return null;
        Class<?> c = obj.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static long getLongField(Object obj, String name) {
        Object v = getObjField(obj, name);
        return v instanceof Long ? ((Long) v).longValue() : 0L;
    }

    private static int getIntField(Object obj, String name) {
        Object v = getObjField(obj, name);
        return v instanceof Integer ? ((Integer) v).intValue() : 0;
    }

    private static String strVal(Object o) {
        return o instanceof String ? ((String) o) : "";
    }

    private static final class MsgRecord {
        final int id;
        final int dateSec;
        final long fromId;
        final String fromName;
        final boolean isOut;
        final String mediaType;
        final String text;

        MsgRecord(int id, int dateSec, long fromId, String fromName, boolean isOut, String mediaType, String text) {
            this.id = id;
            this.dateSec = dateSec;
            this.fromId = fromId;
            this.fromName = fromName;
            this.isOut = isOut;
            this.mediaType = mediaType;
            this.text = text;
        }
    }

    private static final class ExportWorker implements Runnable {
        private final Activity activity;
        private final int account;
        private final int scope;
        private final long dialogId;
        private final String chatTitle;
        private final int fmt;
        private final int days;
        private final int maxItems;
        private final long maxBytes;
        private final String rootType;
        private final String customSubfolder;
        private final boolean fetchServer;
        private final AtomicBoolean cancelled;
        private final Object progDlg;
        private final TextView status;

        ExportWorker(Activity activity, int account, int scope, long dialogId, String chatTitle, int fmt, int days, int maxItems, long maxBytes, String rootType, String customSubfolder, boolean fetchServer, AtomicBoolean cancelled, Object progDlg, TextView status) {
            this.activity = activity;
            this.account = account;
            this.scope = scope;
            this.dialogId = dialogId;
            this.chatTitle = chatTitle;
            this.fmt = fmt;
            this.days = days;
            this.maxItems = maxItems;
            this.maxBytes = maxBytes;
            this.rootType = rootType;
            this.customSubfolder = customSubfolder;
            this.fetchServer = fetchServer;
            this.cancelled = cancelled;
            this.progDlg = progDlg;
            this.status = status;
        }

        private void setStatus(String s) {
            MAIN.post(new StatusUpdate(status, s));
        }

        @Override
        public void run() {
            try {
                SimpleDateFormat ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
                String folderName = safeFileName(scope == SCOPE_ACCOUNT_DIALOGS ? "account" : chatTitle) + "_" + ts.format(new Date());
                File outDir = getExportDir(activity.getApplicationContext(), rootType, customSubfolder, folderName);
                Object mc = getMessagesController(account);
                int minDateSec = days > 0 ? (int) (System.currentTimeMillis() / 1000L - days * 86400L) : 0;

                if (scope == SCOPE_ACCOUNT_DIALOGS) {
                    setStatus("Чтение диалогов аккаунта…");
                    ArrayList<MsgRecord> list = new ArrayList<MsgRecord>();
                    if (mc != null) {
                        Method getAll = findMethod(mc.getClass(), "getAllDialogs");
                        Object res = getAll != null ? getAll.invoke(mc) : null;
                        if (res instanceof List) {
                            List<?> dlgs = (List<?>) res;
                            for (int i = 0; i < dlgs.size() && !cancelled.get(); i++) {
                                Object d = dlgs.get(i);
                                long did = getLongField(d, "id");
                                if (did == 0L) continue;
                                int lastDate = getIntField(d, "last_message_date");
                                if (minDateSec > 0 && lastDate > 0 && lastDate < minDateSec) continue;
                                String title = resolveDialogTitle(mc, did);
                                int unread = getIntField(d, "unread_count");
                                String info = "ID: " + did + (unread > 0 ? " | Непрочитано: " + unread : "");
                                list.add(new MsgRecord(i + 1, lastDate > 0 ? lastDate : (int) (System.currentTimeMillis() / 1000L), did, title, false, did > 0 ? "user" : "chat", info));
                            }
                        }
                    }
                    if (cancelled.get()) {
                        finish(null, true);
                        return;
                    }
                    setStatus("Запись " + list.size() + " диалогов…");
                    writeChatExport(outDir, "Аккаунт — список чатов", 0L, list, fmt, maxBytes);
                    finish(outDir, false);
                    return;
                }

                // Single chat export: local SQLite cache + optional server history fetch
                setStatus("Чтение локального кэша «" + chatTitle + "»…");
                ArrayList<MsgRecord> records = readChatFromSqlite(account, dialogId, mc, minDateSec, maxItems, cancelled);
                if (fetchServer && !cancelled.get() && (maxItems <= 0 || records.size() < maxItems)) {
                    mergeServerHistory(account, dialogId, mc, minDateSec, maxItems, records, cancelled);
                }
                if (cancelled.get()) {
                    finish(null, true);
                    return;
                }
                for (int i = 0; i < records.size(); i++) {
                    for (int j = i + 1; j < records.size(); j++) {
                        if (records.get(j).dateSec < records.get(i).dateSec) {
                            Collections.swap(records, i, j);
                        }
                    }
                }
                setStatus("Сохранение " + records.size() + " сообщений…");
                writeChatExport(outDir, chatTitle, dialogId, records, fmt, maxBytes);
                finish(outDir, false);
            } catch (Throwable t) {
                Log.e(TAG, "export worker failed", t);
                MAIN.post(new DoneTask(activity, progDlg, null, false, t.getMessage()));
            }
        }

        private void mergeServerHistory(int account, long dialogId, Object mc, int minDateSec, int maxItems, ArrayList<MsgRecord> records, AtomicBoolean cancelled) {
            if (mc == null) return;
            try {
                Object peer = mc.getClass().getMethod("getInputPeer", long.class).invoke(mc, Long.valueOf(dialogId));
                if (peer == null) return;
                Class<?> cmCls = Class.forName("org.telegram.messenger.ConnectionsManager");
                Object cm = cmCls.getDeclaredMethod("getInstance", int.class).invoke(null, Integer.valueOf(account));
                Class<?> reqCls = Class.forName("org.telegram.tgnet.TLRPC$TL_messages_getHistory");
                Class<?> tlObjCls = Class.forName("org.telegram.tgnet.TLObject");
                Class<?> rdCls = Class.forName("org.telegram.tgnet.RequestDelegate");
                Method sendReq = cmCls.getMethod("sendRequest", tlObjCls, rdCls);

                HashSet<Integer> seen = new HashSet<Integer>();
                int oldestId = 0;
                for (int i = 0; i < records.size(); i++) {
                    int id = records.get(i).id;
                    seen.add(Integer.valueOf(id));
                    if (oldestId == 0 || id < oldestId) oldestId = id;
                }

                int maxTotal = maxItems > 0 ? maxItems : 15000;
                int pages = 0;
                int fetched = 0;
                while (!cancelled.get() && records.size() < maxTotal && pages < 80) {
                    pages++;
                    Object req = reqCls.getConstructor().newInstance();
                    reqCls.getField("peer").set(req, peer);
                    reqCls.getField("offset_id").setInt(req, oldestId);
                    reqCls.getField("limit").setInt(req, 100);

                    final CountDownLatch latch = new CountDownLatch(1);
                    final AtomicReference<Object> respRef = new AtomicReference<Object>(null);
                    Object delegate = Proxy.newProxyInstance(
                            rdCls.getClassLoader(),
                            new Class<?>[]{rdCls},
                            new HistoryCallback(latch, respRef)
                    );
                    sendReq.invoke(cm, req, delegate);
                    boolean ok = latch.await(12L, TimeUnit.SECONDS);
                    Object resp = ok ? respRef.get() : null;
                    if (resp == null) break;
                    Object msgsObj = getObjField(resp, "messages");
                    if (!(msgsObj instanceof List) || ((List<?>) msgsObj).isEmpty()) break;
                    List<?> msgs = (List<?>) msgsObj;
                    boolean hitMinDate = false;
                    int nextOldest = oldestId;
                    for (int i = 0; i < msgs.size() && records.size() < maxTotal; i++) {
                        Object msg = msgs.get(i);
                        if (msg == null) continue;
                        int mid = getIntField(msg, "id");
                        int dt = getIntField(msg, "date");
                        if (mid > 0 && (nextOldest == 0 || mid < nextOldest)) nextOldest = mid;
                        if (minDateSec > 0 && dt > 0 && dt < minDateSec) {
                            hitMinDate = true;
                            break;
                        }
                        if (seen.contains(Integer.valueOf(mid))) continue;
                        seen.add(Integer.valueOf(mid));
                        boolean isOut = Boolean.TRUE.equals(getObjField(msg, "out"));
                        String text = strVal(getObjField(msg, "message"));
                        String mediaType = "";
                        Object media = getObjField(msg, "media");
                        if (media != null && !media.getClass().getSimpleName().contains("Empty")) {
                            mediaType = media.getClass().getSimpleName().replace("TL_messageMedia", "");
                        }
                        long fromId = dialogId;
                        Object fp = getObjField(msg, "from_id");
                        if (fp != null) {
                            long u = getLongField(fp, "user_id");
                            long c = getLongField(fp, "channel_id");
                            long g = getLongField(fp, "chat_id");
                            if (u != 0) fromId = u;
                            else if (c != 0) fromId = -c;
                            else if (g != 0) fromId = -g;
                        }
                        if (!text.isEmpty() || !mediaType.isEmpty()) {
                            String fromName = isOut ? "Вы" : resolveDialogTitle(mc, fromId);
                            records.add(new MsgRecord(mid, dt, fromId, fromName, isOut, mediaType, text));
                            fetched++;
                        }
                    }
                    setStatus("Докачано с сервера: " + fetched + " (всего " + records.size() + ")");
                    if (hitMinDate || nextOldest == oldestId || msgs.size() < 100) break;
                    oldestId = nextOldest;
                }
            } catch (Throwable t) {
                Log.w(TAG, "mergeServerHistory partial/failed", t);
            }
        }

        private ArrayList<MsgRecord> readChatFromSqlite(int account, long dialogId, Object mc, int minDateSec, int maxItems, AtomicBoolean cancelled) {
            ArrayList<MsgRecord> out = new ArrayList<MsgRecord>();
            try {
                Object ms = getMessagesStorage(account);
                if (ms == null) return out;
                Method getDb = findMethod(ms.getClass(), "getDatabase");
                Object db = getDb != null ? getDb.invoke(ms) : null;
                if (db == null) return out;
                int limit = maxItems > 0 ? maxItems : 50000;
                String sql = "SELECT mid, date, out, data FROM messages_v2 WHERE uid = " + dialogId
                        + (minDateSec > 0 ? (" AND date >= " + minDateSec) : "")
                        + " ORDER BY date DESC LIMIT " + limit;
                Method queryFinal = findMethod(db.getClass(), "queryFinalized", String.class, Object[].class);
                Object cursor = queryFinal != null ? queryFinal.invoke(db, sql, new Object[0]) : null;
                if (cursor == null) return out;
                Method nextM = findMethod(cursor.getClass(), "next");
                Method intM = findMethod(cursor.getClass(), "intValue", int.class);
                Method byteBufM = findMethod(cursor.getClass(), "byteBufferValue", int.class);
                Method dispM = findMethod(cursor.getClass(), "dispose");

                Class<?> tlrpcMsgCls = Class.forName("org.telegram.tgnet.TLRPC$Message");
                Method tlDeser = findMethod(tlrpcMsgCls, "TLdeserialize", Class.forName("org.telegram.tgnet.InputSerializedData"), int.class, boolean.class);
                Method readInt32 = null;
                Method freeAndShare = null;
                int count = 0;
                while (Boolean.TRUE.equals(nextM.invoke(cursor)) && !cancelled.get()) {
                    int mid = ((Integer) intM.invoke(cursor, Integer.valueOf(0))).intValue();
                    int dt = ((Integer) intM.invoke(cursor, Integer.valueOf(1))).intValue();
                    boolean isOut = ((Integer) intM.invoke(cursor, Integer.valueOf(2))).intValue() != 0;
                    Object data = byteBufM.invoke(cursor, Integer.valueOf(3));
                    String text = "";
                    String mediaType = "";
                    long fromId = dialogId;
                    if (data != null) {
                        if (readInt32 == null) {
                            readInt32 = findMethod(data.getClass(), "readInt32", boolean.class);
                            freeAndShare = findMethod(data.getClass(), "reuse");
                        }
                        try {
                            int ctor = ((Integer) readInt32.invoke(data, Boolean.FALSE)).intValue();
                            Object msg = tlDeser.invoke(null, data, Integer.valueOf(ctor), Boolean.FALSE);
                            if (msg != null) {
                                String rawMsg = strVal(getObjField(msg, "message"));
                                if (!rawMsg.isEmpty()) text = rawMsg;
                                Object media = getObjField(msg, "media");
                                if (media != null && !media.getClass().getSimpleName().contains("Empty")) {
                                    mediaType = media.getClass().getSimpleName().replace("TL_messageMedia", "");
                                }
                                Object fp = getObjField(msg, "from_id");
                                if (fp != null) {
                                    long u = getLongField(fp, "user_id");
                                    long c = getLongField(fp, "channel_id");
                                    long g = getLongField(fp, "chat_id");
                                    if (u != 0) fromId = u;
                                    else if (c != 0) fromId = -c;
                                    else if (g != 0) fromId = -g;
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (freeAndShare != null) {
                                try { freeAndShare.invoke(data); } catch (Throwable ignored) {}
                            }
                        }
                    }
                    String fromName = isOut ? "Вы" : (mc != null ? resolveDialogTitle(mc, fromId) : ("ID " + fromId));
                    if (!text.isEmpty() || !mediaType.isEmpty()) {
                        out.add(new MsgRecord(mid, dt, fromId, fromName, isOut, mediaType, text));
                        count++;
                        if (count % 250 == 0) {
                            setStatus("Прочитано сообщений: " + count);
                        }
                    }
                }
                if (dispM != null) dispM.invoke(cursor);
            } catch (Throwable t) {
                Log.e(TAG, "readChatFromSqlite failed", t);
            }
            return out;
        }

        private void finish(File outDir, boolean wasCancelled) {
            MAIN.post(new DoneTask(activity, progDlg, outDir, wasCancelled, null));
        }
    }

    private static final class StatusUpdate implements Runnable {
        private final TextView tv;
        private final String s;

        StatusUpdate(TextView tv, String s) {
            this.tv = tv;
            this.s = s;
        }

        @Override
        public void run() {
            if (tv != null) tv.setText(s);
        }
    }

    private static final class DoneTask implements Runnable {
        private final Activity activity;
        private final Object progDlg;
        private final File outDir;
        private final boolean wasCancelled;
        private final String err;

        DoneTask(Activity activity, Object progDlg, File outDir, boolean wasCancelled, String err) {
            this.activity = activity;
            this.progDlg = progDlg;
            this.outDir = outDir;
            this.wasCancelled = wasCancelled;
            this.err = err;
        }

        @Override
        public void run() {
            NfGramDialogUi.dismiss(progDlg);
            if (wasCancelled) {
                Toast.makeText(activity, "Экспорт отменён", Toast.LENGTH_SHORT).show();
                return;
            }
            if (err != null) {
                Toast.makeText(activity, "Ошибка экспорта: " + err, Toast.LENGTH_LONG).show();
                return;
            }
            Object b = NfGramDialogUi.createBuilder(activity);
            NfGramDialogUi.setTitle(b, "Экспорт завершён");
            NfGramDialogUi.setMessage(b, "Файлы сохранены в:\n" + outDir.getAbsolutePath());
            NfGramDialogUi.setPositiveButton(b, "OK", null);
            NfGramDialogUi.showBuilder(b);
        }
    }

    private static final class CancelClick implements NfGramDialogUi.ButtonCallback {
        private final AtomicBoolean cancelled;

        CancelClick(AtomicBoolean cancelled) {
            this.cancelled = cancelled;
        }

        @Override
        public void onClick(Object dialog, int which) {
            cancelled.set(true);
        }
    }

    private static final class ScopePickClick implements NfGramDialogUi.IndexCallback {
        private final Activity act;

        ScopePickClick(Activity act) {
            this.act = act;
        }

        @Override
        public void onSelected(int which) {
            if (which == SCOPE_ACCOUNT_DIALOGS) {
                showFormatDialog(act, SCOPE_ACCOUNT_DIALOGS, 0L, "Аккаунт");
            } else {
                pickChatDialog(act);
            }
        }
    }

    private static final class ChatPickClick implements NfGramDialogUi.IndexCallback {
        private final Activity act;
        private final ArrayList<Long> ids;
        private final ArrayList<String> titles;

        ChatPickClick(Activity act, ArrayList<Long> ids, ArrayList<String> titles) {
            this.act = act;
            this.ids = ids;
            this.titles = titles;
        }

        @Override
        public void onSelected(int which) {
            showFormatDialog(act, SCOPE_CHOOSE_CHAT, ids.get(which).longValue(), titles.get(which));
        }
    }

    private static final class FormatPickClick implements NfGramDialogUi.IndexCallback {
        private final Activity act;
        private final int scope;
        private final long dialogId;
        private final String chatTitle;

        FormatPickClick(Activity act, int scope, long dialogId, String chatTitle) {
            this.act = act;
            this.scope = scope;
            this.dialogId = dialogId;
            this.chatTitle = chatTitle;
        }

        @Override
        public void onSelected(int which) {
            showPeriodDialog(act, scope, dialogId, chatTitle, which);
        }
    }

    private static final class PeriodPickClick implements NfGramDialogUi.IndexCallback {
        private final Activity act;
        private final int scope;
        private final long dialogId;
        private final String chatTitle;
        private final int fmt;

        PeriodPickClick(Activity act, int scope, long dialogId, String chatTitle, int fmt) {
            this.act = act;
            this.scope = scope;
            this.dialogId = dialogId;
            this.chatTitle = chatTitle;
            this.fmt = fmt;
        }

        @Override
        public void onSelected(int which) {
            int days = which == 1 ? 7 : (which == 2 ? 30 : (which == 3 ? 365 : 0));
            showLimitDialog(act, scope, dialogId, chatTitle, fmt, days);
        }
    }

    private static final class LimitPickClick implements NfGramDialogUi.IndexCallback {
        private final Activity act;
        private final int scope;
        private final long dialogId;
        private final String chatTitle;
        private final int fmt;
        private final int days;

        LimitPickClick(Activity act, int scope, long dialogId, String chatTitle, int fmt, int days) {
            this.act = act;
            this.scope = scope;
            this.dialogId = dialogId;
            this.chatTitle = chatTitle;
            this.fmt = fmt;
            this.days = days;
        }

        @Override
        public void onSelected(int which) {
            int maxItems = which == 0 ? 500 : (which == 1 ? 2000 : (which == 2 ? 10000 : 0));
            long maxBytes = which == 3 ? (50L * 1024L * 1024L) : 0L;
            showFolderAndModeDialog(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes);
        }
    }

    private static final class HistoryCallback implements InvocationHandler {
        private final CountDownLatch latch;
        private final AtomicReference<Object> respRef;

        HistoryCallback(CountDownLatch latch, AtomicReference<Object> respRef) {
            this.latch = latch;
            this.respRef = respRef;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            if ("run".equals(method.getName()) && args != null && args.length >= 1) {
                respRef.set(args[0]);
                latch.countDown();
            }
            return null;
        }
    }

    private static final class FolderPickClick implements NfGramDialogUi.IndexCallback {
        private final Activity act;
        private final int scope;
        private final long dialogId;
        private final String chatTitle;
        private final int fmt;
        private final int days;
        private final int maxItems;
        private final long maxBytes;

        FolderPickClick(Activity act, int scope, long dialogId, String chatTitle, int fmt, int days, int maxItems, long maxBytes) {
            this.act = act; this.scope = scope; this.dialogId = dialogId; this.chatTitle = chatTitle;
            this.fmt = fmt; this.days = days; this.maxItems = maxItems; this.maxBytes = maxBytes;
        }

        @Override
        public void onSelected(int which) {
            if (scope == SCOPE_CHOOSE_CHAT) {
                if (which == 0) startExport(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, "Downloads", "NfGram Export", false);
                else if (which == 1) startExport(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, "Downloads", "NfGram Export", true);
                else if (which == 2) startExport(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, "Documents", "NfGram Export", true);
                else showCustomSubfolderDialog(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, true);
            } else {
                if (which == 0) startExport(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, "Downloads", "NfGram Export", false);
                else if (which == 1) startExport(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, "Documents", "NfGram Export", false);
                else showCustomSubfolderDialog(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, false);
            }
        }
    }

    private static final class CustomFolderStartClick implements NfGramDialogUi.ButtonCallback {
        private final Activity act;
        private final int scope;
        private final long dialogId;
        private final String chatTitle;
        private final int fmt;
        private final int days;
        private final int maxItems;
        private final long maxBytes;
        private final boolean fetchServer;
        private final android.widget.EditText et;

        CustomFolderStartClick(Activity act, int scope, long dialogId, String chatTitle, int fmt, int days, int maxItems, long maxBytes, boolean fetchServer, android.widget.EditText et) {
            this.act = act; this.scope = scope; this.dialogId = dialogId; this.chatTitle = chatTitle;
            this.fmt = fmt; this.days = days; this.maxItems = maxItems; this.maxBytes = maxBytes;
            this.fetchServer = fetchServer; this.et = et;
        }

        @Override
        public void onClick(Object dialog, int which) {
            String name = et.getText() != null ? et.getText().toString().trim() : "";
            startExport(act, scope, dialogId, chatTitle, fmt, days, maxItems, maxBytes, "Downloads", name.isEmpty() ? "NfGram Export" : name, fetchServer);
        }
    }
}
