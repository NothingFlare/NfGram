/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Ported cleanly to NfGram 13.1.1 (classes9.dex, zero okhttp3/lambdas):
 7-source lyrics engine (LRCLIB, lrcmux, Deezer, NetEase, QQ Music,
 Better Lyrics, Binimum) with user-configurable order & toggles,
 word-by-word LRC/YRC/TTML parsing, background vocals, duet voices,
 translation & romanization, plus Yandex Music videoshot lookup.

*/

package com.red.nfgram.chat;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class NfGramLyrics {
    private static final String TAG = "NfGramLyrics";
    private static final String PREFS = "nfgram_newyear";
    private static final String KEY_ORDER = "lyrics_source_order";
    private static final String KEY_ENABLED = "lyrics_source_enabled";
    private static final String KEY_YM_TOKEN = "ym_oauth_token";
    private static final String LRCMUX_URL = "https://api.lrcmux.dev/get";

    public static final String[] ALL_IDS = {"lrclib", "deezer", "netease", "qqmusic", "betterlyrics", "binimum", "lrcmux"};
    public static final String[] ALL_TITLES = {"LRCLIB", "Deezer", "NetEase Cloud Music", "QQ Music", "Better Lyrics", "Binimum", "lrcmux"};

    private static final String DEEZER_QUERY = "query TrackLyrics($trackId: String!) { track(trackId: $trackId) { lyrics { text synchronizedLines { milliseconds line } synchronizedWordByWordLines { start words { start end word } } } } }";
    private static final Pattern LRC_LINE = Pattern.compile("^\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?](.*)$");
    private static final Pattern ENH_WORD = Pattern.compile("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>([^<]*)");
    private static final Pattern YRC_LINE = Pattern.compile("^\\[(\\d+),(\\d+)]");
    private static final Pattern YRC_WORD = Pattern.compile("\\((\\d+),(\\d+),-?\\d+\\)([^\\(]*)");
    private static final Pattern BG_VOCAL = Pattern.compile("\\(([^()]{2,})\\)");

    private static String sDeezerToken;
    private static long sDeezerTokenAt;

    private NfGramLyrics() {}

    public static final class Word {
        public final long startMs;
        public final long endMs;
        public final String text;

        public Word(long startMs, long endMs, String text) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.text = text;
        }
    }

    public static final class Line {
        public final long timeMs;
        public final String text;
        public final ArrayList<Word> words;
        public final boolean isBackground;
        public final int voice; // 0=main, 1=duet second
        public String translation;
        public String romanization;

        public Line(long timeMs, String text, ArrayList<Word> words, boolean isBackground, int voice) {
            this.timeMs = timeMs;
            this.text = text;
            this.words = words;
            this.isBackground = isBackground;
            this.voice = voice;
        }
    }

    public static final class Result {
        public final String sourceTitle;
        public final boolean synced;
        public final boolean wordSynced;
        public final ArrayList<Line> lines;
        public String videoShotUrl;

        public Result(String sourceTitle, boolean synced, boolean wordSynced, ArrayList<Line> lines) {
            this.sourceTitle = sourceTitle;
            this.synced = synced;
            this.wordSynced = wordSynced;
            this.lines = lines;
        }
    }

    private static SharedPreferences getPrefs() {
        try {
            Class<?> al = Class.forName("org.telegram.messenger.ApplicationLoader");
            Context ctx = (Context) al.getField("applicationContext").get(null);
            return ctx != null ? ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String titleOf(String id) {
        for (int i = 0; i < ALL_IDS.length; i++) {
            if (ALL_IDS[i].equals(id)) return ALL_TITLES[i];
        }
        return id;
    }

    public static ArrayList<String> getOrderedSources() {
        ArrayList<String> out = new ArrayList<String>();
        SharedPreferences p = getPrefs();
        String saved = p != null ? p.getString(KEY_ORDER, "") : "";
        if (!TextUtils.isEmpty(saved)) {
            String[] parts = saved.split(",");
            for (int i = 0; i < parts.length; i++) {
                String s = parts[i].trim();
                if (!s.isEmpty() && isKnownId(s) && !out.contains(s)) {
                    out.add(s);
                }
            }
        }
        for (int i = 0; i < ALL_IDS.length; i++) {
            if (!out.contains(ALL_IDS[i])) out.add(ALL_IDS[i]);
        }
        return out;
    }

    public static ArrayList<String> getEnabledSet() {
        ArrayList<String> out = new ArrayList<String>();
        SharedPreferences p = getPrefs();
        String saved = p != null ? p.getString(KEY_ENABLED, null) : null;
        if (saved == null) {
            for (int i = 0; i < ALL_IDS.length; i++) out.add(ALL_IDS[i]);
            return out;
        }
        String[] parts = saved.split(",");
        for (int i = 0; i < parts.length; i++) {
            String s = parts[i].trim();
            if (!s.isEmpty() && isKnownId(s) && !out.contains(s)) out.add(s);
        }
        return out;
    }

    private static boolean isKnownId(String id) {
        for (int i = 0; i < ALL_IDS.length; i++) {
            if (ALL_IDS[i].equals(id)) return true;
        }
        return false;
    }

    private static void saveOrderAndEnabled(ArrayList<String> order, ArrayList<String> enabled) {
        SharedPreferences p = getPrefs();
        if (p == null) return;
        p.edit()
                .putString(KEY_ORDER, join(order))
                .putString(KEY_ENABLED, join(enabled))
                .apply();
    }

    private static String join(ArrayList<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    public static String getSourcesSummary() {
        ArrayList<String> en = getEnabledSet();
        return "Включено: " + en.size() + " / " + ALL_IDS.length;
    }

    public static Result fetch(String artist, String title, int durationSec) {
        String cleanArtist = artist == null ? "" : artist.trim();
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) return null;

        ArrayList<String> order = getOrderedSources();
        ArrayList<String> enabled = getEnabledSet();
        Result best = null;
        for (int i = 0; i < order.size(); i++) {
            String id = order.get(i);
            if (!enabled.contains(id)) continue;
            try {
                Result r = null;
                if ("lrclib".equals(id)) r = fetchLrclib(cleanArtist, cleanTitle, durationSec);
                else if ("deezer".equals(id)) r = fetchDeezer(cleanArtist, cleanTitle, durationSec);
                else if ("netease".equals(id)) r = fetchNetEase(cleanArtist, cleanTitle, durationSec);
                else if ("qqmusic".equals(id)) r = fetchQqMusic(cleanArtist, cleanTitle, durationSec);
                else if ("betterlyrics".equals(id)) r = fetchBetterLyrics(cleanArtist, cleanTitle, durationSec);
                else if ("binimum".equals(id)) r = fetchBinimum(cleanArtist, cleanTitle, durationSec);
                else if ("lrcmux".equals(id)) r = fetchLrcMux(cleanArtist, cleanTitle, durationSec);
                if (r != null && !r.lines.isEmpty()) {
                    best = r;
                    break;
                }
            } catch (Throwable t) {
                Log.w(TAG, "source " + id + " failed: " + t.getMessage());
            }
        }
        if (best != null) {
            best.videoShotUrl = tryLookupYandexVideoshot(cleanArtist, cleanTitle);
        }
        return best;
    }

    private static Result fetchLrclib(String artist, String title, int durationSec) throws Exception {
        String url = "https://lrclib.net/api/search?track_name=" + enc(title)
                + (artist.isEmpty() ? "" : "&artist_name=" + enc(artist));
        String body = httpGet(url, null);
        if (body == null || !body.startsWith("[")) return null;
        JSONArray arr = new JSONArray(body);
        JSONObject best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            int d = o.optInt("duration", 0);
            int diff = durationSec > 0 && d > 0 ? Math.abs(d - durationSec) : 0;
            if (diff < bestScore && (!TextUtils.isEmpty(o.optString("syncedLyrics")) || !TextUtils.isEmpty(o.optString("plainLyrics")))) {
                bestScore = diff;
                best = o;
            }
        }
        if (best == null) return null;
        String synced = best.optString("syncedLyrics", "");
        if (!synced.isEmpty()) {
            return parseLrc(synced, "LRCLIB");
        }
        return parsePlain(best.optString("plainLyrics", ""), "LRCLIB");
    }

    private static Result fetchLrcMux(String artist, String title, int durationSec) throws Exception {
        String url = LRCMUX_URL + "?title=" + enc(title) + "&level=word&format=json"
                + (artist.isEmpty() ? "" : "&artist=" + enc(artist))
                + (durationSec > 0 ? "&duration=" + durationSec : "");
        String body = httpGet(url, null);
        if (body == null || !body.startsWith("{")) return null;
        JSONObject o = new JSONObject(body);
        JSONObject meta = o.optJSONObject("meta");
        JSONObject source = meta != null ? meta.optJSONObject("source") : null;
        String sourceName = source != null ? source.optString("name", "") : "";
        String provider = !sourceName.isEmpty() ? ("lrcmux · " + sourceName) : "lrcmux";
        if (meta != null && meta.optBoolean("instrumental", false)) {
            ArrayList<Line> inst = new ArrayList<Line>();
            inst.add(new Line(0L, "♪ Инструментальный трек ♪", null, false, 0));
            return new Result(provider, false, false, inst);
        }
        JSONArray lines = o.optJSONArray("lines");
        if (lines == null || lines.length() == 0) return null;
        if (meta == null || "none".equals(meta.optString("level"))) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < lines.length(); i++) {
                JSONObject lo = lines.optJSONObject(i);
                if (lo != null) sb.append(lo.optString("text", "")).append('\n');
            }
            return parsePlain(sb.toString(), provider);
        }
        ArrayList<Line> out = new ArrayList<Line>();
        boolean hasWords = false;
        for (int i = 0; i < lines.length(); i++) {
            JSONObject lo = lines.optJSONObject(i);
            if (lo == null) continue;
            long start = Math.max(0L, lo.optLong("start", 0L));
            JSONArray ws = lo.optJSONArray("words");
            ArrayList<Word> words = null;
            StringBuilder clean = new StringBuilder();
            if (ws != null && ws.length() > 0) {
                words = new ArrayList<Word>();
                for (int j = 0; j < ws.length(); j++) {
                    JSONObject w = ws.optJSONObject(j);
                    if (w == null) continue;
                    String wt = w.optString("text", "");
                    clean.append(wt);
                    words.add(new Word(w.optLong("start", start), w.optLong("end", -1L), wt));
                }
                if (!words.isEmpty()) hasWords = true;
            }
            String txt = words != null ? clean.toString().trim() : lo.optString("text", "").trim();
            if (txt.isEmpty()) continue;
            boolean bg = txt.startsWith("(") && txt.endsWith(")");
            out.add(new Line(start, txt, words, bg, 0));
        }
        return out.isEmpty() ? null : new Result(provider, true, hasWords, out);
    }

    private static synchronized String deezerJwt() throws Exception {
        long now = System.currentTimeMillis();
        if (sDeezerToken != null && now - sDeezerTokenAt < 240_000L) return sDeezerToken;
        String body = httpGet("https://auth.deezer.com/login/anonymous?jo=p&rto=c&i=c", null);
        if (body == null) return null;
        String tok = new JSONObject(body).optString("jwt", "");
        if (!tok.isEmpty()) {
            sDeezerToken = tok;
            sDeezerTokenAt = now;
        }
        return tok.isEmpty() ? null : tok;
    }

    private static Result fetchDeezer(String artist, String title, int durationSec) throws Exception {
        String q = (artist + " " + title).trim();
        String sBody = httpGet("https://api.deezer.com/search?limit=8&q=" + enc(q), null);
        if (sBody == null) return null;
        JSONArray data = new JSONObject(sBody).optJSONArray("data");
        if (data == null || data.length() == 0) return null;
        String bestId = data.getJSONObject(0).optString("id", "");
        if (bestId.isEmpty()) return null;
        String jwt = deezerJwt();
        if (jwt == null) return null;
        JSONObject req = new JSONObject()
                .put("operationName", "TrackLyrics")
                .put("query", DEEZER_QUERY)
                .put("variables", new JSONObject().put("trackId", bestId));
        HashMap<String, String> hdr = new HashMap<String, String>();
        hdr.put("Authorization", "Bearer " + jwt);
        hdr.put("Content-Type", "application/json; charset=utf-8");
        String resp = httpPost("https://pipe.deezer.com/api", req.toString(), hdr);
        if (resp == null) return null;
        JSONObject lyr = new JSONObject(resp).optJSONObject("data");
        if (lyr != null) lyr = lyr.optJSONObject("track");
        if (lyr != null) lyr = lyr.optJSONObject("lyrics");
        if (lyr == null) return null;

        JSONArray wLines = lyr.optJSONArray("synchronizedWordByWordLines");
        if (wLines != null && wLines.length() > 0) {
            ArrayList<Line> out = new ArrayList<Line>();
            for (int i = 0; i < wLines.length(); i++) {
                JSONObject lo = wLines.optJSONObject(i);
                JSONArray ws = lo != null ? lo.optJSONArray("words") : null;
                if (ws == null || ws.length() == 0) continue;
                ArrayList<Word> words = new ArrayList<Word>();
                StringBuilder sb = new StringBuilder();
                for (int j = 0; j < ws.length(); j++) {
                    JSONObject w = ws.optJSONObject(j);
                    if (w == null) continue;
                    String wt = w.optString("word", "");
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(wt);
                    words.add(new Word(w.optLong("start", 0L), w.optLong("end", -1L), wt));
                }
                String lt = sb.toString().trim();
                boolean bg = lt.startsWith("(") && lt.endsWith(")");
                out.add(new Line(Math.max(0L, lo.optLong("start", 0L)), lt, words, bg, 0));
            }
            if (!out.isEmpty()) return new Result("Deezer", true, true, out);
        }
        JSONArray sLines = lyr.optJSONArray("synchronizedLines");
        if (sLines != null && sLines.length() > 0) {
            ArrayList<Line> out = new ArrayList<Line>();
            for (int i = 0; i < sLines.length(); i++) {
                JSONObject lo = sLines.optJSONObject(i);
                if (lo == null) continue;
                String lt = lo.optString("line", "").trim();
                if (!lt.isEmpty()) {
                    out.add(new Line(Math.max(0L, lo.optLong("milliseconds", 0L)), lt, null, lt.startsWith("(") && lt.endsWith(")"), 0));
                }
            }
            if (!out.isEmpty()) return new Result("Deezer", true, false, out);
        }
        return parsePlain(lyr.optString("text", ""), "Deezer");
    }

    private static Result fetchNetEase(String artist, String title, int durationSec) throws Exception {
        HashMap<String, String> hdr = new HashMap<String, String>();
        hdr.put("Referer", "https://music.163.com/");
        String q = (artist + " " + title).trim();
        String sBody = httpGet("https://music.163.com/api/cloudsearch/pc?type=1&limit=8&s=" + enc(q), hdr);
        if (sBody == null) return null;
        JSONObject res = new JSONObject(sBody).optJSONObject("result");
        JSONArray songs = res != null ? res.optJSONArray("songs") : null;
        if (songs == null || songs.length() == 0) return null;
        long songId = songs.getJSONObject(0).optLong("id", 0L);
        if (songId == 0L) return null;
        String lBody = httpGet("https://music.163.com/api/song/lyric?id=" + songId + "&lv=-1&kv=-1&tv=-1&yv=-1&rv=-1", hdr);
        if (lBody == null) return null;
        JSONObject root = new JSONObject(lBody);
        Result r = null;
        JSONObject yrc = root.optJSONObject("yrc");
        if (yrc != null && !TextUtils.isEmpty(yrc.optString("lyric"))) {
            r = parseYrc(yrc.optString("lyric"), "NetEase Cloud Music");
        }
        if (r == null || r.lines.isEmpty()) {
            JSONObject lrc = root.optJSONObject("lrc");
            if (lrc != null && !TextUtils.isEmpty(lrc.optString("lyric"))) {
                r = parseLrc(lrc.optString("lyric"), "NetEase Cloud Music");
            }
        }
        if (r != null) {
            JSONObject tl = root.optJSONObject("tlyric");
            JSONObject rm = root.optJSONObject("romalrc");
            if (tl != null && !TextUtils.isEmpty(tl.optString("lyric"))) {
                attachExtras(r.lines, parseLrc(tl.optString("lyric"), "tr"), false);
            }
            if (rm != null && !TextUtils.isEmpty(rm.optString("lyric"))) {
                attachExtras(r.lines, parseLrc(rm.optString("lyric"), "rm"), true);
            }
        }
        return r;
    }

    private static Result fetchQqMusic(String artist, String title, int durationSec) throws Exception {
        HashMap<String, String> hdr = new HashMap<String, String>();
        hdr.put("Referer", "https://y.qq.com/");
        String q = (artist + " " + title).trim();
        String sBody = httpGet("https://c.y.qq.com/soso/fcgi-bin/client_search_cp?format=json&p=1&n=8&w=" + enc(q), hdr);
        if (sBody == null) return null;
        JSONObject data = new JSONObject(sBody).optJSONObject("data");
        JSONObject song = data != null ? data.optJSONObject("song") : null;
        JSONArray list = song != null ? song.optJSONArray("list") : null;
        if (list == null || list.length() == 0) return null;
        String mid = list.getJSONObject(0).optString("songmid", "");
        if (mid.isEmpty()) return null;
        String lBody = httpGet("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?format=json&nobase64=1&songmid=" + enc(mid), hdr);
        if (lBody == null) return null;
        JSONObject o = new JSONObject(lBody);
        String lyr = o.optString("lyric", "");
        if (lyr.isEmpty()) return null;
        Result r = parseLrc(lyr, "QQ Music");
        String trans = o.optString("trans", "");
        if (r != null && !trans.isEmpty()) {
            attachExtras(r.lines, parseLrc(trans, "tr"), false);
        }
        return r;
    }

    private static Result fetchBetterLyrics(String artist, String title, int durationSec) throws Exception {
        if (artist.isEmpty()) return null;
        String url = "https://lyrics-api.boidu.dev/getLyrics?s=" + enc(title) + "&a=" + enc(artist)
                + (durationSec > 0 ? "&d=" + durationSec : "");
        String body = httpGet(url, null);
        if (body == null || !body.startsWith("{")) return null;
        String ttml = new JSONObject(body).optString("ttml", "");
        return ttml.isEmpty() ? null : parseTtml(ttml, "Better Lyrics");
    }

    private static Result fetchBinimum(String artist, String title, int durationSec) throws Exception {
        if (artist.isEmpty()) return null;
        String url = "https://lyrics-api.binimum.org/?track=" + enc(title) + "&artist=" + enc(artist)
                + (durationSec > 0 ? "&duration=" + durationSec : "");
        String body = httpGet(url, null);
        if (body == null || !body.startsWith("{")) return null;
        JSONArray results = new JSONObject(body).optJSONArray("results");
        if (results == null || results.length() == 0) return null;
        String link = null;
        for (int i = 0; i < results.length(); i++) {
            JSONObject ro = results.optJSONObject(i);
            if (ro == null) continue;
            String u = ro.optString("lyricsUrl", "");
            if (u.startsWith("https://")) {
                link = u;
                if ("word".equalsIgnoreCase(ro.optString("timing_type"))) break;
            }
        }
        if (link == null) return null;
        HashMap<String, String> hdr = new HashMap<String, String>();
        hdr.put("Accept", "application/ttml+xml, application/xml;q=0.9, */*;q=0.5");
        String ttml = httpGet(link, hdr);
        return ttml == null ? null : parseTtml(ttml, "Binimum");
    }

    public static String getYandexToken() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getString(KEY_YM_TOKEN, "") : "";
    }

    public static void setYandexToken(String token) {
        SharedPreferences p = getPrefs();
        if (p != null) {
            p.edit().putString(KEY_YM_TOKEN, token != null ? token.trim() : "").apply();
        }
    }

    public static void showYandexTokenDialog(Activity act, Runnable onSaved) {
        if (act == null) return;
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(NfGramDialogUi.dp(act, 22f), NfGramDialogUi.dp(act, 8f), NfGramDialogUi.dp(act, 22f), NfGramDialogUi.dp(act, 4f));
        TextView hint = new TextView(act);
        hint.setText("Опциональный OAuth-токен Яндекс Музыки для воспроизведения фоновых видеошотов прямо за плеером.");
        hint.setTextColor(NfGramDialogUi.themeColor("key_dialogTextGray3", 0xFF8C9CAC));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
        box.addView(hint);
        android.widget.EditText et = NfGramDialogUi.createThemedEditText(act, "OAuth токен (оставьте пустым для сброса)", getYandexToken());
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = NfGramDialogUi.dp(act, 10f);
        box.addView(et, elp);
        Object b = NfGramDialogUi.createBuilder(act);
        NfGramDialogUi.setTitle(b, "Видеошоты Яндекс Музыки");
        NfGramDialogUi.setView(b, box);
        NfGramDialogUi.setPositiveButton(b, "Сохранить", new SaveYmTokenClick(act, et, onSaved));
        NfGramDialogUi.setNegativeButton(b, "Отмена", null);
        NfGramDialogUi.showBuilder(b);
    }

    private static String tryLookupYandexVideoshot(String artist, String title) {
        try {
            String q = (artist + " " + title).trim();
            String url = "https://api.music.yandex.net/search?type=track&page=0&nocorrect=false&text=" + enc(q);
            HashMap<String, String> hdr = new HashMap<String, String>();
            String tok = getYandexToken();
            if (!TextUtils.isEmpty(tok)) {
                hdr.put("Authorization", "OAuth " + tok);
                hdr.put("X-Yandex-Music-Client", "YandexMusicAndroid/24024312");
            }
            String body = httpGet(url, hdr.isEmpty() ? null : hdr);
            if (body == null || !body.startsWith("{")) return null;
            JSONObject res = new JSONObject(body).optJSONObject("result");
            JSONObject tracks = res != null ? res.optJSONObject("tracks") : null;
            JSONArray items = tracks != null ? tracks.optJSONArray("results") : null;
            if (items != null) {
                for (int i = 0; i < items.length() && i < 5; i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item == null) continue;
                    String shot = item.optString("backgroundVideoUri", "");
                    if (shot.startsWith("https://")) return shot;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static final class SaveYmTokenClick implements NfGramDialogUi.ButtonCallback {
        private final Activity act;
        private final android.widget.EditText et;
        private final Runnable onSaved;

        SaveYmTokenClick(Activity act, android.widget.EditText et, Runnable onSaved) {
            this.act = act; this.et = et; this.onSaved = onSaved;
        }

        @Override
        public void onClick(Object dialog, int which) {
            setYandexToken(et.getText() != null ? et.getText().toString() : "");
            Toast.makeText(act, TextUtils.isEmpty(getYandexToken()) ? "Токен очищен" : "Токен Яндекс Музыки сохранён", Toast.LENGTH_SHORT).show();
            if (onSaved != null) onSaved.run();
        }
    }

    private static void attachExtras(ArrayList<Line> target, Result extra, boolean isRoma) {
        if (extra == null || extra.lines.isEmpty()) return;
        for (int i = 0; i < target.size(); i++) {
            Line l = target.get(i);
            for (int j = 0; j < extra.lines.size(); j++) {
                Line e = extra.lines.get(j);
                if (Math.abs(e.timeMs - l.timeMs) <= 600L) {
                    if (isRoma) l.romanization = e.text;
                    else l.translation = e.text;
                    break;
                }
            }
        }
    }

    private static Result parseYrc(String yrc, String source) {
        ArrayList<Line> out = new ArrayList<Line>();
        String[] rows = yrc.split("\\r?\\n");
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i].trim();
            Matcher lm = YRC_LINE.matcher(row);
            if (!lm.find()) continue;
            long start = Long.parseLong(lm.group(1));
            ArrayList<Word> words = new ArrayList<Word>();
            StringBuilder sb = new StringBuilder();
            Matcher wm = YRC_WORD.matcher(row);
            wm.region(lm.end(), row.length());
            while (wm.find()) {
                long ws = Long.parseLong(wm.group(1));
                long wd = Long.parseLong(wm.group(2));
                String wt = wm.group(3);
                sb.append(wt);
                words.add(new Word(ws, ws + wd, wt));
            }
            String txt = sb.toString().trim();
            if (!txt.isEmpty()) {
                out.add(new Line(start, txt, words.isEmpty() ? null : words, txt.startsWith("(") && txt.endsWith(")"), 0));
            }
        }
        return out.isEmpty() ? null : new Result(source, true, true, out);
    }

    private static Result parseLrc(String lrc, String source) {
        ArrayList<Line> out = new ArrayList<Line>();
        boolean hasWords = false;
        String[] rows = lrc.split("\\r?\\n");
        for (int i = 0; i < rows.length; i++) {
            Matcher m = LRC_LINE.matcher(rows[i].trim());
            if (!m.matches()) continue;
            long timeMs = parseTs(m.group(1), m.group(2), m.group(3));
            String raw = m.group(4).trim();
            int voice = 0;
            if (raw.startsWith("v2:") || raw.startsWith("V2:")) {
                voice = 1;
                raw = raw.substring(3).trim();
            } else if (raw.startsWith("v1:") || raw.startsWith("V1:")) {
                raw = raw.substring(3).trim();
            }
            ArrayList<Word> words = null;
            Matcher wm = ENH_WORD.matcher(raw);
            StringBuilder clean = new StringBuilder();
            while (wm.find()) {
                if (words == null) words = new ArrayList<Word>();
                long wt = parseTs(wm.group(1), wm.group(2), wm.group(3));
                String part = wm.group(4);
                clean.append(part);
                words.add(new Word(wt, -1L, part));
                hasWords = true;
            }
            String txt = words != null ? clean.toString().trim() : raw;
            if (txt.isEmpty()) continue;
            boolean bg = txt.startsWith("(") && txt.endsWith(")");
            out.add(new Line(timeMs, txt, words, bg, voice));
        }
        for (int i = 0; i < out.size(); i++) {
            for (int j = i + 1; j < out.size(); j++) {
                if (out.get(j).timeMs < out.get(i).timeMs) {
                    Collections.swap(out, i, j);
                }
            }
        }
        return out.isEmpty() ? null : new Result(source, true, hasWords, out);
    }

    private static Result parsePlain(String plain, String source) {
        if (TextUtils.isEmpty(plain)) return null;
        ArrayList<Line> out = new ArrayList<Line>();
        String[] rows = plain.split("\\r?\\n");
        for (int i = 0; i < rows.length; i++) {
            String r = rows[i].trim();
            if (!r.isEmpty()) {
                out.add(new Line(i * 4000L, r, null, r.startsWith("(") && r.endsWith(")"), 0));
            }
        }
        return out.isEmpty() ? null : new Result(source, false, false, out);
    }

    private static Result parseTtml(String ttml, String source) {
        try {
            XmlPullParserFactory f = XmlPullParserFactory.newInstance();
            XmlPullParser p = f.newPullParser();
            p.setInput(new StringReader(ttml));
            ArrayList<Line> out = new ArrayList<Line>();
            boolean inP = false;
            long pBegin = 0L;
            int voice = 0;
            StringBuilder textBuf = new StringBuilder();
            ArrayList<Word> words = new ArrayList<Word>();
            long spanBegin = -1L;
            long spanEnd = -1L;
            boolean hasWords = false;
            int ev = p.getEventType();
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String tag = p.getName();
                    if ("p".equals(tag)) {
                        inP = true;
                        pBegin = parseTtmlTime(p.getAttributeValue(null, "begin"));
                        String agent = p.getAttributeValue(null, "ttm:agent");
                        voice = (agent != null && agent.endsWith("2")) ? 1 : 0;
                        textBuf.setLength(0);
                        words.clear();
                    } else if (inP && "span".equals(tag)) {
                        String b = p.getAttributeValue(null, "begin");
                        if (b != null) {
                            spanBegin = parseTtmlTime(b);
                            spanEnd = parseTtmlTime(p.getAttributeValue(null, "end"));
                        }
                    }
                } else if (ev == XmlPullParser.TEXT && inP) {
                    String t = p.getText();
                    if (t != null) {
                        textBuf.append(t);
                        if (spanBegin >= 0L && !t.trim().isEmpty()) {
                            words.add(new Word(spanBegin, spanEnd, t));
                            hasWords = true;
                        }
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    String tag = p.getName();
                    if ("span".equals(tag)) {
                        spanBegin = -1L;
                        spanEnd = -1L;
                    } else if ("p".equals(tag) && inP) {
                        inP = false;
                        String txt = textBuf.toString().replaceAll("\\s+", " ").trim();
                        if (!txt.isEmpty()) {
                            boolean bg = BG_VOCAL.matcher(txt).matches();
                            ArrayList<Word> copy = words.isEmpty() ? null : new ArrayList<Word>(words);
                            out.add(new Line(pBegin, txt, copy, bg, voice));
                        }
                    }
                }
                ev = p.next();
            }
            return out.isEmpty() ? null : new Result(source, true, hasWords, out);
        } catch (Throwable t) {
            Log.w(TAG, "parseTtml failed", t);
            return null;
        }
    }

    private static long parseTtmlTime(String s) {
        if (TextUtils.isEmpty(s)) return 0L;
        try {
            if (s.endsWith("ms")) return Long.parseLong(s.substring(0, s.length() - 2));
            if (s.endsWith("s")) return Math.round(Double.parseDouble(s.substring(0, s.length() - 1)) * 1000.0);
            String[] parts = s.split(":");
            double sec = 0.0;
            for (int i = 0; i < parts.length; i++) {
                sec = sec * 60.0 + Double.parseDouble(parts[i]);
            }
            return Math.round(sec * 1000.0);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static long parseTs(String min, String sec, String frac) {
        long m = Long.parseLong(min);
        long s = Long.parseLong(sec);
        long ms = 0L;
        if (!TextUtils.isEmpty(frac)) {
            if (frac.length() == 1) ms = Long.parseLong(frac) * 100L;
            else if (frac.length() == 2) ms = Long.parseLong(frac) * 10L;
            else ms = Long.parseLong(frac.substring(0, 3));
        }
        return (m * 60L + s) * 1000L + ms;
    }

    public static String transliterateCyrillic(String s) {
        if (TextUtils.isEmpty(s)) return "";
        StringBuilder sb = new StringBuilder(s.length() * 2);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String r = mapChar(Character.toLowerCase(c));
            if (r == null) sb.append(c);
            else sb.append(Character.isUpperCase(c) && !r.isEmpty() ? (Character.toUpperCase(r.charAt(0)) + r.substring(1)) : r);
        }
        return sb.toString();
    }

    private static String mapChar(char c) {
        if (c == 'а') return "a"; if (c == 'б') return "b"; if (c == 'в') return "v"; if (c == 'г') return "g";
        if (c == 'д') return "d"; if (c == 'е') return "e"; if (c == 'ё') return "yo"; if (c == 'ж') return "zh";
        if (c == 'з') return "z"; if (c == 'и') return "i"; if (c == 'й') return "y"; if (c == 'к') return "k";
        if (c == 'л') return "l"; if (c == 'м') return "m"; if (c == 'н') return "n"; if (c == 'о') return "o";
        if (c == 'п') return "p"; if (c == 'р') return "r"; if (c == 'с') return "s"; if (c == 'т') return "t";
        if (c == 'у') return "u"; if (c == 'ф') return "f"; if (c == 'х') return "kh"; if (c == 'ц') return "ts";
        if (c == 'ч') return "ch"; if (c == 'ш') return "sh"; if (c == 'щ') return "shch"; if (c == 'ъ') return "";
        if (c == 'ы') return "y"; if (c == 'ь') return ""; if (c == 'э') return "e"; if (c == 'ю') return "yu";
        if (c == 'я') return "ya";
        return null;
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static String httpGet(String url, HashMap<String, String> headers) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(7000);
        conn.setRequestProperty("User-Agent", "NfGram/13.1.1 (Android)");
        if (headers != null) {
            for (String k : headers.keySet()) conn.setRequestProperty(k, headers.get(k));
        }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            return null;
        }
        String res = readStream(conn.getInputStream());
        conn.disconnect();
        return res;
    }

    private static String httpPost(String url, String jsonBody, HashMap<String, String> headers) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(7000);
        conn.setRequestProperty("User-Agent", "NfGram/13.1.1 (Android)");
        if (headers != null) {
            for (String k : headers.keySet()) conn.setRequestProperty(k, headers.get(k));
        }
        OutputStream os = conn.getOutputStream();
        os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
        os.flush();
        os.close();
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            return null;
        }
        String res = readStream(conn.getInputStream());
        conn.disconnect();
        return res;
    }

    private static String readStream(InputStream is) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString().trim();
    }

    public static void showSourcesDialog(Activity act, Runnable onChanged) {
        if (act == null) return;
        final ArrayList<String> order = getOrderedSources();
        final ArrayList<String> enabled = getEnabledSet();

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, NfGramDialogUi.dp(act, 4f), 0, NfGramDialogUi.dp(act, 4f));
        sv.addView(list);

        rebuildSourcesUi(act, list, order, enabled, onChanged);

        Object b = NfGramDialogUi.createBuilder(act);
        NfGramDialogUi.setTitle(b, "Источники текстов");
        NfGramDialogUi.setView(b, sv);
        NfGramDialogUi.setPositiveButton(b, "Сохранить", new SaveSourcesClick(order, enabled, onChanged, act));
        NfGramDialogUi.setNegativeButton(b, "Отмена", null);
        NfGramDialogUi.showBuilder(b);
    }

    private static void rebuildSourcesUi(Activity act, LinearLayout list, ArrayList<String> order, ArrayList<String> enabled, Runnable onChanged) {
        list.removeAllViews();
        int textColor = NfGramDialogUi.themeColor("key_dialogTextBlack", NfGramDialogUi.isDark() ? 0xFFFFFFFF : 0xFF222222);
        int mutedColor = NfGramDialogUi.themeColor("key_dialogTextGray3", 0xFF8C9CAC);
        int iconColor = NfGramDialogUi.themeColor("key_dialogIcon", 0xFF8C9CAC);

        for (int i = 0; i < order.size(); i++) {
            String id = order.get(i);
            boolean on = enabled.contains(id);

            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(NfGramDialogUi.dp(act, 48f));
            row.setPadding(NfGramDialogUi.dp(act, 22f), NfGramDialogUi.dp(act, 6f), NfGramDialogUi.dp(act, 10f), NfGramDialogUi.dp(act, 6f));
            Drawable sel = NfGramDialogUi.getSelectorDrawable(false);
            if (sel != null) row.setBackground(sel);

            View check = NfGramDialogUi.createCheckWidget(act, on);
            LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) check.getLayoutParams();
            clp.rightMargin = NfGramDialogUi.dp(act, 14f);
            row.addView(check, clp);

            TextView idx = new TextView(act);
            idx.setText((i + 1) + ".");
            idx.setTextColor(mutedColor);
            idx.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
            idx.setMinWidth(NfGramDialogUi.dp(act, 20f));
            row.addView(idx);

            TextView tv = new TextView(act);
            tv.setText(titleOf(id));
            tv.setTextColor(on ? textColor : mutedColor);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(new ToggleSourceClick(act, list, order, enabled, id, onChanged));

            ImageView up = makeArrowBtn(act, iconColor, 90f, i > 0);
            if (i > 0) {
                up.setOnClickListener(new MoveSourceClick(act, list, order, enabled, i, i - 1, onChanged));
            }
            row.addView(up);

            ImageView dn = makeArrowBtn(act, iconColor, -90f, i < order.size() - 1);
            if (i < order.size() - 1) {
                dn.setOnClickListener(new MoveSourceClick(act, list, order, enabled, i, i + 1, onChanged));
            }
            row.addView(dn);

            list.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < order.size() - 1) {
                View div = NfGramDialogUi.createDivider(act);
                LinearLayout.LayoutParams dlp = (LinearLayout.LayoutParams) div.getLayoutParams();
                dlp.leftMargin = NfGramDialogUi.dp(act, 60f);
                list.addView(div, dlp);
            }
        }
    }

    private static ImageView makeArrowBtn(Context ctx, int tint, float rotationDeg, boolean enabled) {
        ImageView iv = new ImageView(ctx);
        int id = NfGramDialogUi.drawableId("msg_arrow_back");
        if (id != 0) {
            iv.setImageResource(id);
            iv.setColorFilter(new android.graphics.PorterDuffColorFilter(tint, android.graphics.PorterDuff.Mode.MULTIPLY));
        }
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setRotation(rotationDeg);
        iv.setAlpha(enabled ? 0.9f : 0.25f);
        iv.setEnabled(enabled);
        int pad = NfGramDialogUi.dp(ctx, 7f);
        iv.setPadding(pad, pad, pad, pad);
        if (enabled) {
            Drawable sel = NfGramDialogUi.createRoundSelectorDrawable(NfGramDialogUi.themeColor("key_listSelector", 0x22888888));
            if (sel != null) iv.setBackground(sel);
        }
        int sz = NfGramDialogUi.dp(ctx, 34f);
        iv.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        return iv;
    }

    private static final class ToggleSourceClick implements View.OnClickListener {
        private final Activity act;
        private final LinearLayout list;
        private final ArrayList<String> order, enabled;
        private final String id;
        private final Runnable onChanged;

        ToggleSourceClick(Activity act, LinearLayout list, ArrayList<String> order, ArrayList<String> enabled, String id, Runnable onChanged) {
            this.act = act; this.list = list; this.order = order; this.enabled = enabled; this.id = id; this.onChanged = onChanged;
        }

        @Override
        public void onClick(View v) {
            if (!enabled.remove(id)) enabled.add(id);
            rebuildSourcesUi(act, list, order, enabled, onChanged);
        }
    }

    private static final class MoveSourceClick implements View.OnClickListener {
        private final Activity act;
        private final LinearLayout list;
        private final ArrayList<String> order, enabled;
        private final int from, to;
        private final Runnable onChanged;

        MoveSourceClick(Activity act, LinearLayout list, ArrayList<String> order, ArrayList<String> enabled, int from, int to, Runnable onChanged) {
            this.act = act; this.list = list; this.order = order; this.enabled = enabled; this.from = from; this.to = to; this.onChanged = onChanged;
        }

        @Override
        public void onClick(View v) {
            Collections.swap(order, from, to);
            rebuildSourcesUi(act, list, order, enabled, onChanged);
        }
    }

    private static final class SaveSourcesClick implements NfGramDialogUi.ButtonCallback {
        private final ArrayList<String> order, enabled;
        private final Runnable onChanged;
        private final Activity act;

        SaveSourcesClick(ArrayList<String> order, ArrayList<String> enabled, Runnable onChanged, Activity act) {
            this.order = order; this.enabled = enabled; this.onChanged = onChanged; this.act = act;
        }

        @Override
        public void onClick(Object dialog, int which) {
            saveOrderAndEnabled(order, enabled);
            Toast.makeText(act, "Порядок источников сохранён", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        }
    }
}
