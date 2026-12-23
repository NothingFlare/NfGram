/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

 Upgraded Music Player Sheet for NfGram 13.1.1 (classes9.dex, zero lambdas):
 fullscreen bottom-sheet style, album cover thumbnail, low-res softened
 cover backdrop + dominant-color gradient tint (zero GPU RenderEffect lag),
 inline muted looping Yandex Music videoshot via TextureView + MediaPlayer,
 word-by-word synced lyrics with background vocals, duet alignment,
 translation/romanization toggles, 7-source manager, and optional Yandex token.

*/

package com.red.nfgram.chat;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class NfGramMusicPlayer {
    private static final String TAG = "NfGramMusicPlayer";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private NfGramMusicPlayer() {}

    public static void showPlayerDialog(Activity activity) {
        if (activity == null) return;
        try {
            Object mc = getMediaController();
            Object msg = mc != null ? invoke(mc, "getPlayingMessageObject") : null;
            if (msg == null) {
                Toast.makeText(activity, "Сейчас не играет музыка. Включите трек в чате.", Toast.LENGTH_SHORT).show();
                return;
            }
            new PlayerDialog(activity, mc, msg).show();
        } catch (Throwable t) {
            Log.e(TAG, "showPlayerDialog failed", t);
        }
    }

    private static Object getMediaController() {
        try {
            Class<?> cls = Class.forName("org.telegram.messenger.MediaController");
            return cls.getDeclaredMethod("getInstance").invoke(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object invoke(Object obj, String name) {
        try {
            Method m = obj.getClass().getMethod(name);
            return m.invoke(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String strInvoke(Object obj, String name) {
        Object v = invoke(obj, name);
        return v instanceof String ? (String) v : "";
    }

    private static boolean boolInvoke(Object obj, String name) {
        Object v = invoke(obj, name);
        return v instanceof Boolean && ((Boolean) v).booleanValue();
    }

    private static float getProgress(Object msg) {
        try {
            Field f = msg.getClass().getField("audioProgress");
            return f.getFloat(msg);
        } catch (Throwable ignored) {
            return 0f;
        }
    }

    private static int getDurationSec(Object msg) {
        try {
            Object d = invoke(msg, "getDuration");
            if (d instanceof Double) return (int) Math.round(((Double) d).doubleValue());
            if (d instanceof Float) return Math.round(((Float) d).floatValue());
            if (d instanceof Integer) return ((Integer) d).intValue();
        } catch (Throwable ignored) {}
        return 0;
    }

    private static Bitmap getPlayingCover(Object mc) {
        try {
            Object info = invoke(mc, "getAudioInfo");
            if (info == null) return null;
            Object bmp = invoke(info, "getCover");
            if (bmp instanceof Bitmap && !((Bitmap) bmp).isRecycled()) return (Bitmap) bmp;
            Object small = invoke(info, "getSmallCover");
            if (small instanceof Bitmap && !((Bitmap) small).isRecycled()) return (Bitmap) small;
        } catch (Throwable ignored) {}
        return null;
    }

    private static int extractDominantTint(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return 0xFF1B2838;
        try {
            Bitmap tiny = Bitmap.createScaledBitmap(bmp, 12, 12, true);
            long r = 0L, g = 0L, b = 0L, count = 0L;
            for (int y = 0; y < tiny.getHeight(); y++) {
                for (int x = 0; x < tiny.getWidth(); x++) {
                    int c = tiny.getPixel(x, y);
                    r += Color.red(c);
                    g += Color.green(c);
                    b += Color.blue(c);
                    count++;
                }
            }
            if (tiny != bmp) tiny.recycle();
            if (count == 0L) return 0xFF1B2838;
            int ar = (int) (r / count);
            int ag = (int) (g / count);
            int ab = (int) (b / count);
            // Darken cleanly so white lyrics stay sharp and readable
            return Color.rgb(Math.max(18, (int) (ar * 0.42f)), Math.max(22, (int) (ag * 0.42f)), Math.max(30, (int) (ab * 0.46f)));
        } catch (Throwable ignored) {
            return 0xFF1B2838;
        }
    }

    private static Bitmap makeSoftBackdrop(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return null;
        try {
            // Downscaling to 24x24 then bilinearly upscaling creates a smooth frosted-cover blur with 0 GPU shader cost
            return Bitmap.createScaledBitmap(bmp, 24, 24, true);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static String fmtTime(int sec) {
        int m = Math.max(0, sec) / 60;
        int s = Math.max(0, sec) % 60;
        return m + ":" + (s < 10 ? "0" + s : String.valueOf(s));
    }

    private static final class PlayerDialog extends Dialog implements View.OnClickListener, Runnable, SeekBar.OnSeekBarChangeListener, TextureView.SurfaceTextureListener, MediaPlayer.OnPreparedListener, MediaPlayer.OnErrorListener {
        private final Activity activity;
        private final Object mc;
        private Object msg;
        private String lastKey = "";
        private NfGramLyrics.Result lyrics;
        private boolean showTranslation = true;
        private boolean showRomanization;
        private boolean userSeeking;

        private FrameLayout cardRoot;
        private ImageView backdropCover;
        private TextureView videoView;
        private View scrimView;
        private ImageView thumbIv;
        private TextView titleTv, artistTv, sourceTv, timeTv, playBtn, trBtn, rmBtn, srcBtn, ymBtn, shotBtn, closeBtn;
        private SeekBar seekBar;
        private ScrollView lyricsScroll;
        private LinearLayout lyricsContainer;
        private int lastActiveIdx = -1;

        private MediaPlayer videoPlayer;
        private Surface videoSurface;
        private String currentVideoUrl = "";
        private String pendingVideoUrl = "";
        private Bitmap lastCoverBmp;
        private Bitmap softBackdropBmp;

        PlayerDialog(Activity activity, Object mc, Object msg) {
            super(activity);
            this.activity = activity;
            this.mc = mc;
            this.msg = msg;
            buildUi();
        }

        private void buildUi() {
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            Context ctx = getContext();

            cardRoot = new FrameLayout(ctx);
            GradientDrawable baseBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xFF1B2838, 0xFF0B121B}
            );
            float topRad = dp(ctx, 26f);
            baseBg.setCornerRadii(new float[]{topRad, topRad, topRad, topRad, 0f, 0f, 0f, 0f});
            cardRoot.setBackground(baseBg);
            cardRoot.setClipToOutline(true);

            // Layer 0: Soft blurred cover art backdrop
            backdropCover = new ImageView(ctx);
            backdropCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            backdropCover.setAlpha(0.55f);
            cardRoot.addView(backdropCover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Layer 1: Inline muted looping Yandex Music videoshot
            videoView = new TextureView(ctx);
            videoView.setAlpha(0f);
            videoView.setSurfaceTextureListener(this);
            cardRoot.addView(videoView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Layer 2: Readability scrim gradient
            scrimView = new View(ctx);
            GradientDrawable scrim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x880B121B, 0xAA0B121B, 0xDD080D14}
            );
            scrimView.setBackground(scrim);
            cardRoot.addView(scrimView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Layer 3: Foreground sheet content
            LinearLayout content = new LinearLayout(ctx);
            content.setOrientation(LinearLayout.VERTICAL);
            int p = dp(ctx, 18f);
            content.setPadding(p, dp(ctx, 12f), p, dp(ctx, 20f));

            View handle = new View(ctx);
            GradientDrawable hbg = new GradientDrawable();
            hbg.setColor(0x55FFFFFF);
            hbg.setCornerRadius(dp(ctx, 2f));
            handle.setBackground(hbg);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(ctx, 38f), dp(ctx, 4f));
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = dp(ctx, 14f);
            content.addView(handle, hlp);

            LinearLayout top = new LinearLayout(ctx);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            thumbIv = new ImageView(ctx);
            thumbIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable tbg = new GradientDrawable();
            tbg.setColor(0x28FFFFFF);
            tbg.setCornerRadius(dp(ctx, 12f));
            thumbIv.setBackground(tbg);
            thumbIv.setClipToOutline(true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(ctx, 54f), dp(ctx, 54f));
            tlp.rightMargin = dp(ctx, 12f);
            top.addView(thumbIv, tlp);

            LinearLayout titles = new LinearLayout(ctx);
            titles.setOrientation(LinearLayout.VERTICAL);
            titleTv = new TextView(ctx);
            titleTv.setTextColor(Color.WHITE);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            artistTv = new TextView(ctx);
            artistTv.setTextColor(0xFFB8CCE0);
            artistTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
            artistTv.setSingleLine(true);
            artistTv.setEllipsize(TextUtils.TruncateAt.END);
            titles.addView(titleTv);
            titles.addView(artistTv);
            top.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            closeBtn = makeChip(ctx, "×");
            closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
            closeBtn.setOnClickListener(this);
            top.addView(closeBtn);
            content.addView(top);

            LinearLayout metaRow = new LinearLayout(ctx);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            metaRow.setPadding(0, dp(ctx, 12f), 0, dp(ctx, 6f));
            sourceTv = new TextView(ctx);
            sourceTv.setTextColor(0xFF7EC8FF);
            sourceTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            sourceTv.setSingleLine(true);
            sourceTv.setEllipsize(TextUtils.TruncateAt.END);
            metaRow.addView(sourceTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            trBtn = makeChip(ctx, "Перевод");
            rmBtn = makeChip(ctx, "Транслит");
            srcBtn = makeChip(ctx, "Источники");
            ymBtn = makeChip(ctx, "YM");
            trBtn.setOnClickListener(this);
            rmBtn.setOnClickListener(this);
            srcBtn.setOnClickListener(this);
            ymBtn.setOnClickListener(this);
            addSp(metaRow, trBtn);
            addSp(metaRow, rmBtn);
            addSp(metaRow, ymBtn);
            metaRow.addView(srcBtn);
            content.addView(metaRow);

            shotBtn = makeChip(ctx, "Видеошот играет фоном · открыть в браузере");
            shotBtn.setVisibility(View.GONE);
            shotBtn.setOnClickListener(this);
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            shLp.bottomMargin = dp(ctx, 4f);
            content.addView(shotBtn, shLp);

            lyricsScroll = new ScrollView(ctx);
            lyricsScroll.setVerticalScrollBarEnabled(false);
            lyricsContainer = new LinearLayout(ctx);
            lyricsContainer.setOrientation(LinearLayout.VERTICAL);
            lyricsContainer.setPadding(dp(ctx, 2f), dp(ctx, 16f), dp(ctx, 2f), dp(ctx, 28f));
            lyricsScroll.addView(lyricsContainer);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            content.addView(lyricsScroll, slp);

            seekBar = new SeekBar(ctx);
            seekBar.setMax(1000);
            seekBar.setOnSeekBarChangeListener(this);
            content.addView(seekBar);

            timeTv = new TextView(ctx);
            timeTv.setTextColor(0xFFA0B6CA);
            timeTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
            timeTv.setGravity(Gravity.END);
            timeTv.setPadding(0, dp(ctx, 2f), 0, dp(ctx, 4f));
            content.addView(timeTv);

            LinearLayout ctrls = new LinearLayout(ctx);
            ctrls.setOrientation(LinearLayout.HORIZONTAL);
            ctrls.setGravity(Gravity.CENTER);
            ctrls.setPadding(0, dp(ctx, 4f), 0, 0);
            TextView prevBtn = makeCtrl(ctx, "⏮", false);
            prevBtn.setTag("prev");
            prevBtn.setOnClickListener(this);
            playBtn = makeCtrl(ctx, "⏸", true);
            playBtn.setTag("play");
            playBtn.setOnClickListener(this);
            TextView nextBtn = makeCtrl(ctx, "⏭", false);
            nextBtn.setTag("next");
            nextBtn.setOnClickListener(this);
            ctrls.addView(prevBtn);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(ctx, 74f), dp(ctx, 56f));
            plp.leftMargin = dp(ctx, 20f);
            plp.rightMargin = dp(ctx, 20f);
            ctrls.addView(playBtn, plp);
            ctrls.addView(nextBtn);
            content.addView(ctrls);

            cardRoot.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            setContentView(cardRoot);
            Window w = getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setGravity(Gravity.BOTTOM);
                int sh = ctx.getResources().getDisplayMetrics().heightPixels;
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(sh * 0.88f));
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.dimAmount = 0.55f;
                w.setAttributes(lp);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
            updateChipStyles();
            refreshTrack(true);
            MAIN.postDelayed(this, 180L);
        }

        private void addSp(LinearLayout row, View v) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(getContext(), 6f);
            row.addView(v, lp);
        }

        private TextView makeChip(Context ctx, String txt) {
            TextView tv = new TextView(ctx);
            tv.setText(txt);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            tv.setPadding(dp(ctx, 10f), dp(ctx, 5f), dp(ctx, 10f), dp(ctx, 5f));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0x28FFFFFF);
            bg.setCornerRadius(dp(ctx, 13f));
            tv.setBackground(bg);
            return tv;
        }

        private void updateChipStyles() {
            styleChip(trBtn, showTranslation);
            styleChip(rmBtn, showRomanization);
            styleChip(ymBtn, !TextUtils.isEmpty(NfGramLyrics.getYandexToken()));
        }

        private void styleChip(TextView tv, boolean active) {
            if (tv == null) return;
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(active ? 0x4464B5F6 : 0x22FFFFFF);
            bg.setCornerRadius(dp(getContext(), 13f));
            if (active) bg.setStroke(dp(getContext(), 1f), 0x8864B5F6);
            tv.setBackground(bg);
            tv.setTextColor(active ? 0xFFBBE1FF : 0xDDFFFFFF);
        }

        private TextView makeCtrl(Context ctx, String sym, boolean primary) {
            TextView tv = new TextView(ctx);
            tv.setText(sym);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, primary ? 23f : 20f);
            tv.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(primary ? 0x55FFFFFF : 0x26FFFFFF);
            bg.setCornerRadius(dp(ctx, 28f));
            tv.setBackground(bg);
            tv.setMinWidth(dp(ctx, primary ? 74f : 56f));
            tv.setMinHeight(dp(ctx, 56f));
            return tv;
        }

        private void updateCoverArt() {
            Bitmap cover = getPlayingCover(mc);
            if (cover == lastCoverBmp) return;
            lastCoverBmp = cover;
            if (softBackdropBmp != null && softBackdropBmp != cover && !softBackdropBmp.isRecycled()) {
                softBackdropBmp.recycle();
                softBackdropBmp = null;
            }
            if (cover != null && !cover.isRecycled()) {
                thumbIv.setImageBitmap(cover);
                softBackdropBmp = makeSoftBackdrop(cover);
                if (softBackdropBmp != null) {
                    backdropCover.setImageBitmap(softBackdropBmp);
                }
                int tint = extractDominantTint(cover);
                GradientDrawable bg = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{tint, 0xFF0A1018}
                );
                float topRad = dp(getContext(), 26f);
                bg.setCornerRadii(new float[]{topRad, topRad, topRad, topRad, 0f, 0f, 0f, 0f});
                cardRoot.setBackground(bg);
            } else {
                thumbIv.setImageDrawable(null);
                backdropCover.setImageDrawable(null);
            }
        }

        private void refreshTrack(boolean force) {
            Object cur = invoke(mc, "getPlayingMessageObject");
            if (cur == null) return;
            msg = cur;
            updateCoverArt();
            String title = strInvoke(msg, "getMusicTitle");
            String artist = strInvoke(msg, "getMusicAuthor");
            int dur = getDurationSec(msg);
            if (title.isEmpty()) title = "Трек";
            String key = artist + "|" + title + "|" + dur;
            titleTv.setText(title);
            artistTv.setText(artist.isEmpty() ? "Неизвестный исполнитель" : artist);
            if (force || !key.equals(lastKey)) {
                lastKey = key;
                lyrics = null;
                lastActiveIdx = -1;
                stopVideo();
                shotBtn.setVisibility(View.GONE);
                sourceTv.setText("Поиск текста по 7 источникам…");
                lyricsContainer.removeAllViews();
                IO.execute(new FetchLyricsTask(this, key, artist, title, dur));
            }
        }

        private void startVideo(String url) {
            if (TextUtils.isEmpty(url) || !url.startsWith("https://")) return;
            pendingVideoUrl = url;
            if (url.equals(currentVideoUrl) && videoPlayer != null) return;
            SurfaceTexture st = videoView.getSurfaceTexture();
            if (st == null) return;
            stopVideo();
            currentVideoUrl = url;
            try {
                videoSurface = new Surface(st);
                MediaPlayer mp = new MediaPlayer();
                if (Build.VERSION.SDK_INT >= 21) {
                    mp.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build());
                }
                mp.setDataSource(url);
                mp.setSurface(videoSurface);
                mp.setVolume(0f, 0f);
                mp.setLooping(true);
                mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                mp.setOnPreparedListener(this);
                mp.setOnErrorListener(this);
                mp.prepareAsync();
                videoPlayer = mp;
            } catch (Throwable t) {
                Log.w(TAG, "videoshot start failed", t);
                stopVideo();
            }
        }

        private void stopVideo() {
            currentVideoUrl = "";
            if (videoView != null) {
                videoView.animate().cancel();
                videoView.setAlpha(0f);
            }
            if (videoPlayer != null) {
                try { videoPlayer.stop(); } catch (Throwable ignored) {}
                try { videoPlayer.reset(); } catch (Throwable ignored) {}
                try { videoPlayer.release(); } catch (Throwable ignored) {}
                videoPlayer = null;
            }
            if (videoSurface != null) {
                try { videoSurface.release(); } catch (Throwable ignored) {}
                videoSurface = null;
            }
        }

        @Override
        public void onPrepared(MediaPlayer mp) {
            if (mp == videoPlayer && isShowing()) {
                try {
                    mp.start();
                    videoView.animate().alpha(0.65f).setDuration(420L).start();
                } catch (Throwable ignored) {}
            }
        }

        @Override
        public boolean onError(MediaPlayer mp, int what, int extra) {
            Log.w(TAG, "videoshot error " + what + "/" + extra);
            stopVideo();
            return true;
        }

        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
            if (!TextUtils.isEmpty(pendingVideoUrl)) {
                startVideo(pendingVideoUrl);
            }
        }

        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {}

        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
            stopVideo();
            return true;
        }

        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture surface) {}

        private void renderLyrics(long posMs) {
            if (lyrics == null || lyrics.lines.isEmpty()) return;
            int active = -1;
            if (lyrics.synced) {
                for (int i = 0; i < lyrics.lines.size(); i++) {
                    if (lyrics.lines.get(i).timeMs <= posMs + 150L) active = i;
                    else break;
                }
            }
            boolean rebuildAll = lyricsContainer.getChildCount() != lyrics.lines.size();
            Context ctx = getContext();
            if (rebuildAll) {
                lyricsContainer.removeAllViews();
                for (int i = 0; i < lyrics.lines.size(); i++) {
                    NfGramLyrics.Line line = lyrics.lines.get(i);
                    TextView tv = new TextView(ctx);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, line.isBackground ? 14f : 18.5f);
                    tv.setGravity(line.voice == 1 ? Gravity.END : Gravity.START);
                    int padL = line.isBackground ? dp(ctx, 16f) : 0;
                    tv.setPadding(padL, dp(ctx, 6f), 0, dp(ctx, 6f));
                    lyricsContainer.addView(tv);
                }
            }
            for (int i = 0; i < lyrics.lines.size(); i++) {
                NfGramLyrics.Line line = lyrics.lines.get(i);
                TextView tv = (TextView) lyricsContainer.getChildAt(i);
                boolean isAct = i == active;
                if (isAct && line.words != null && !line.words.isEmpty()) {
                    SpannableStringBuilder ssb = new SpannableStringBuilder();
                    for (int w = 0; w < line.words.size(); w++) {
                        NfGramLyrics.Word wd = line.words.get(w);
                        int st = ssb.length();
                        ssb.append(wd.text);
                        int col = wd.startMs <= posMs ? 0xFFFFFFFF : 0x72C4D8EC;
                        ssb.setSpan(new ForegroundColorSpan(col), st, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    appendExtras(ssb, line);
                    tv.setText(ssb);
                    tv.setTypeface(Typeface.DEFAULT_BOLD);
                } else {
                    SpannableStringBuilder ssb = new SpannableStringBuilder(line.text);
                    int col = isAct ? 0xFFFFFFFF : (line.isBackground ? 0x55B8CEE2 : 0x7CC4D8EC);
                    ssb.setSpan(new ForegroundColorSpan(col), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    appendExtras(ssb, line);
                    tv.setText(ssb);
                    tv.setTypeface(isAct ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
            }
            if (active >= 0 && active != lastActiveIdx) {
                lastActiveIdx = active;
                View v = lyricsContainer.getChildAt(active);
                if (v != null) {
                    int targetY = Math.max(0, v.getTop() - lyricsScroll.getHeight() / 3);
                    lyricsScroll.smoothScrollTo(0, targetY);
                }
            }
        }

        private void appendExtras(SpannableStringBuilder ssb, NfGramLyrics.Line line) {
            if (showRomanization && !TextUtils.isEmpty(line.romanization)) {
                int st = ssb.length();
                ssb.append("\n").append(line.romanization);
                ssb.setSpan(new ForegroundColorSpan(0x9980CBC4), st, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (showRomanization) {
                String tr = NfGramLyrics.transliterateCyrillic(line.text);
                if (!tr.equals(line.text)) {
                    int st = ssb.length();
                    ssb.append("\n").append(tr);
                    ssb.setSpan(new ForegroundColorSpan(0x9980CBC4), st, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            if (showTranslation && !TextUtils.isEmpty(line.translation)) {
                int st = ssb.length();
                ssb.append("\n").append(line.translation);
                ssb.setSpan(new ForegroundColorSpan(0xBB90CAF9), st, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        @Override
        public void run() {
            if (!isShowing()) return;
            refreshTrack(false);
            boolean paused = boolInvoke(mc, "isMessagePaused");
            playBtn.setText(paused ? "▶" : "⏸");
            if (videoPlayer != null) {
                try {
                    if (paused && videoPlayer.isPlaying()) videoPlayer.pause();
                    else if (!paused && !videoPlayer.isPlaying()) videoPlayer.start();
                } catch (Throwable ignored) {}
            }
            float prog = getProgress(msg);
            int dur = getDurationSec(msg);
            if (!userSeeking) {
                seekBar.setProgress(Math.round(prog * 1000f));
            }
            int curSec = Math.round(prog * dur);
            timeTv.setText(fmtTime(curSec) + " / " + fmtTime(dur));
            renderLyrics(Math.round(prog * dur * 1000.0));
            MAIN.postDelayed(this, 180L);
        }

        @Override
        public void onClick(View v) {
            if (v == closeBtn) {
                dismiss();
            } else if (v == trBtn) {
                showTranslation = !showTranslation;
                updateChipStyles();
            } else if (v == rmBtn) {
                showRomanization = !showRomanization;
                updateChipStyles();
            } else if (v == ymBtn) {
                NfGramLyrics.showYandexTokenDialog(activity, new ReloadLyricsTask(this));
            } else if (v == srcBtn) {
                NfGramLyrics.showSourcesDialog(activity, new ReloadLyricsTask(this));
            } else if (v == shotBtn && lyrics != null && !TextUtils.isEmpty(lyrics.videoShotUrl)) {
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(lyrics.videoShotUrl)));
                } catch (Throwable ignored) {}
            } else if ("play".equals(v.getTag())) {
                try {
                    boolean paused = boolInvoke(mc, "isMessagePaused");
                    if (paused) mc.getClass().getMethod("playMessage", msg.getClass()).invoke(mc, msg);
                    else mc.getClass().getMethod("pauseMessage", msg.getClass()).invoke(mc, msg);
                } catch (Throwable ignored) {}
            } else if ("prev".equals(v.getTag())) {
                invoke(mc, "playPreviousMessage");
            } else if ("next".equals(v.getTag())) {
                invoke(mc, "playNextMessage");
            }
        }

        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {}

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
            userSeeking = true;
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
            userSeeking = false;
            try {
                float frac = seekBar.getProgress() / 1000f;
                mc.getClass().getMethod("seekToProgress", msg.getClass(), float.class).invoke(mc, msg, Float.valueOf(frac));
            } catch (Throwable ignored) {}
        }

        @Override
        public void dismiss() {
            MAIN.removeCallbacks(this);
            stopVideo();
            if (softBackdropBmp != null && softBackdropBmp != lastCoverBmp && !softBackdropBmp.isRecycled()) {
                softBackdropBmp.recycle();
            }
            softBackdropBmp = null;
            super.dismiss();
        }
    }

    private static final class ReloadLyricsTask implements Runnable {
        private final PlayerDialog d;

        ReloadLyricsTask(PlayerDialog d) { this.d = d; }

        @Override
        public void run() {
            d.updateChipStyles();
            d.refreshTrack(true);
        }
    }

    private static final class FetchLyricsTask implements Runnable {
        private final PlayerDialog d;
        private final String key, artist, title;
        private final int dur;

        FetchLyricsTask(PlayerDialog d, String key, String artist, String title, int dur) {
            this.d = d; this.key = key; this.artist = artist; this.title = title; this.dur = dur;
        }

        @Override
        public void run() {
            NfGramLyrics.Result res = NfGramLyrics.fetch(artist, title, dur);
            MAIN.post(new ApplyLyricsTask(d, key, res));
        }
    }

    private static final class ApplyLyricsTask implements Runnable {
        private final PlayerDialog d;
        private final String key;
        private final NfGramLyrics.Result res;

        ApplyLyricsTask(PlayerDialog d, String key, NfGramLyrics.Result res) {
            this.d = d; this.key = key; this.res = res;
        }

        @Override
        public void run() {
            if (!d.isShowing() || !key.equals(d.lastKey)) return;
            d.lyrics = res;
            if (res == null || res.lines.isEmpty()) {
                d.sourceTv.setText("Текст не найден ни в одном из 7 источников");
                return;
            }
            d.sourceTv.setText(res.sourceTitle + (res.wordSynced ? " · пословно" : (res.synced ? " · синхр." : "")));
            if (!TextUtils.isEmpty(res.videoShotUrl)) {
                d.shotBtn.setVisibility(View.VISIBLE);
                d.startVideo(res.videoShotUrl);
            } else {
                d.shotBtn.setVisibility(View.GONE);
            }
            d.renderLyrics(Math.round(getProgress(d.msg) * getDurationSec(d.msg) * 1000.0));
        }
    }
}
