package com.zhaoju.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.TranslateAnimation;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Player (Bilibili-style UI):
 *  Portrait: title line -> video (16:9) -> toolbar (progress + transport) -> 3 tabs (选集/视频源/倍速), always visible.
 *  Landscape: video fills screen; floating top bar + compact bottom bar auto-hide; right-side drawer for 选集/倍速/换源.
 *  Gestures: horizontal swipe = seek (drag progress), double tap = play/pause, long press = 3x speed.
 */
public class PlayerActivity extends Activity implements TextureView.SurfaceTextureListener {

    private static final float[] SPEEDS = {1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 0.75f, 0.5f};
    private static final String TAG = "ZJPlayer";
    private static final int MODE_PORTRAIT = 0;
    private static final int MODE_LANDSCAPE = 1;
    private static final int MODE_TABLET = 2;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // ---- intent / source state ----
    private Models.Source src;
    private boolean maccms;
    private Zhaoju zj;
    private String host = "";
    private String sourceId = "zhaoju";
    private String movieTitle = "";
    private String initDesc = "";
    private String initMeta = "";
    private String initPoster = "";
    private String variantId = "";
    private List<Models.Episode> eps = new ArrayList<>();
    private int epIndex = 0;
    private JSONArray linesArr;
    private int lineIndex = 0;

    // ---- player ----
    private MediaPlayer mp;
    private VideoTextureView textureView;
    private Surface surface;
    private boolean surfaceReady = false;
    private boolean prepared = false;
    private boolean wantPlaying = true;
    private String currentUrl = null;
    private String pendingUrl = null;
    private long durationMs = 0;
    private long resumeSeekMs = 0;
    private long pendingResumeMs = 0;
    private boolean needSurfaceRebind = false;
    private float videoRatio = 16f / 9f;
    private boolean dragging = false;

    // ---- lines ----
    private volatile List<Models.LineOption> lineOptions = null;
    private volatile String currentProvider = null;
    private volatile String currentLineId = null;
    private final Set<String> triedIds = new HashSet<>();

    // ---- speed / danmaku ----
    private int speedIdx = 0;
    private boolean danmakuOn = true;
    private DanmakuView danmakuView;
    private int session = 0;
    private volatile int danSession = 0;
    private boolean longPressing = false;
    private float longPressPrevSpeed = 1.0f;
    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            startLongPressSpeed();
        }
    };

    // ---- ui: shared ----
    private FrameLayout videoContainer;
    private ProgressBar loading;
    private TextView loadingText;
    private TextView errorView;
    private LinearLayout loadingBox;
    private TextView seekIndicator;
    private TextView speedIndicator;
    private TextView titleView, timeNow, timeTotal, speedBtn;
    private PlayPauseView playBtn;
    private SeekBar seekBar;
    private LinearLayout sharedSeekRow;
    private FrameLayout portraitSeekSlot;
    private FrameLayout landSeekSlot;
    private PlayPauseView portraitPlayBtn, landPlayBtn;

    // ---- ui: orientation layers ----
    private FrameLayout switcher;
    private LinearLayout portraitLayer;
    private FrameLayout landscapeLayer;
    private FrameLayout portraitVideoSlot;
    private FrameLayout landscapeVideoSlot;
    private LinearLayout topBar;          // portrait title line
    private LinearLayout landTopBar;      // landscape floating title line
    private LinearLayout bottomPanel;     // portrait toolbar (below video)
    private LinearLayout tabPanel;        // portrait 3 tabs
    private LinearLayout tabButtonRow;
    private FrameLayout tabContentHost;
    private ScrollView tabScrollView;
    private TextView[] tabButtons = new TextView[4];
    private int activeTab = TAB_INTRO;    // 介绍默认显示
    private static final int TAB_INTRO = 0;
    private static final int TAB_EPISODE = 1;
    private static final int TAB_SOURCE = 2;
    private static final int TAB_SPEED = 3;
    private static final String[] TAB_NAMES = {"介绍", "选集", "视频源", "倍速"};

    private LinearLayout landBottomBar;   // landscape floating bottom controls
    private LinearLayout drawer;          // right-side drawer
    private TextView drawerTitle;
    private FrameLayout drawerContentHost;
    private ScrollView drawerScrollView;
    private int drawerTab = TAB_EPISODE;
    private int currentMode = MODE_PORTRAIT;
    private boolean tabletFullscreen = false;

    // ---- ui: tablet two-pane layer ----
    private FrameLayout tabletLayer;
    private LinearLayout tabletMain;
    private FrameLayout tabletVideoSlot;
    private LinearLayout tabletPanel;
    private FrameLayout tabletSeekSlot;
    private FrameLayout tabletFsSeekSlot;
    private LinearLayout tabletFsBar;
    private LinearLayout tabletTabButtonRow;
    private FrameLayout tabletTabContentHost;
    private ScrollView tabletTabScrollView;
    private TextView[] tabletTabButtons = new TextView[4];
    private PlayPauseView tabletPlayBtn;
    private final List<TextView> danmakuButtons = new ArrayList<>();

    private boolean controlsVisible = true;
    private final Runnable hideControlsRunnable = new Runnable() {
        @Override
        public void run() {
            if (currentMode == MODE_PORTRAIT) return;
            if (currentMode == MODE_LANDSCAPE && drawer != null && drawer.getVisibility() == View.VISIBLE) return;
            if (prepared && mp != null && mp.isPlaying() && !dragging) hideControls();
        }
    };
    private final Runnable seekIndicatorHide = new Runnable() {
        @Override
        public void run() {
            if (seekIndicator != null) seekIndicator.setVisibility(View.GONE);
        }
    };

    private static String msg(Throwable e) {
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    public static void start(Context ctx, String sourceId, String movieId, String title, String poster, String meta) {
        Intent i = new Intent(ctx, PlayerActivity.class);
        i.putExtra("sourceId", sourceId);
        i.putExtra("title", title);
        i.putExtra("variantId", movieId);
        i.putExtra("meta", meta == null ? "" : meta);
        if (poster != null) i.putExtra("poster", poster);
        ctx.startActivity(i);
    }

    private static String formatSpeed(float s) {
        String t = String.format(Locale.US, "%.2f", s);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        if (t.endsWith(".")) t = t + "0";
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Intent it = getIntent();
        String sid = it.getStringExtra("sourceId");
        if (sid != null && !sid.isEmpty()) sourceId = sid;
        src = Prefs.findSource(this, sourceId);
        maccms = Repository.isMaccms(src);
        if (!maccms) {
            zj = new Zhaoju(this, src);
            host = zj.host();
        }
        movieTitle = it.getStringExtra("title");
        if (movieTitle == null) movieTitle = "";
        initPoster = it.getStringExtra("poster");
        if (initPoster == null) initPoster = "";
        variantId = it.getStringExtra("variantId");
        if (variantId == null) variantId = "";
        initMeta = it.getStringExtra("meta");
        if (initMeta == null) initMeta = "";
        eps = new ArrayList<>();
        epIndex = 0;
        speedIdx = Prefs.getSpeedIndex(this);
        if (speedIdx < 0 || speedIdx >= SPEEDS.length) speedIdx = 0;
        danmakuOn = Prefs.getDanmakuEnabled(this);
        wantPlaying = true;

        buildUi();

        mp = new MediaPlayer();
        mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer mediaPlayer) {
                onPlayerPrepared();
            }
        });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer mediaPlayer) {
                onPlayerCompletion();
            }
        });
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer mediaPlayer, int what, int extra) {
                if (isFinishing()) return true;
                handlePlaybackError("播放出错（错误码 " + what + "/" + extra + "）");
                return true;
            }
        });
        mp.setOnInfoListener(new MediaPlayer.OnInfoListener() {
            @Override
            public boolean onInfo(MediaPlayer mediaPlayer, int what, int extra) {
                if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
                    if (prepared && errorView.getVisibility() != View.VISIBLE) showLoading("缓冲中…");
                } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                    hideLoading();
                }
                return false;
            }
        });
        mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
            @Override
            public void onVideoSizeChanged(MediaPlayer mediaPlayer, int width, int height) {
                if (width > 0 && height > 0) {
                    videoRatio = (float) width / (float) height;
                    textureView.setRatio(videoRatio);
                    textureView.post(centerVideo); // re-centre once the real aspect ratio is known
                }
            }
        });

        applyOrientation();
        loadDetail();
    }

    /** Fetch detail (episodes / lines / description) then resume last watched episode + position. */
    private void loadDetail() {
        final Models.Movie stub = new Models.Movie();
        stub.sourceId = sourceId;
        stub.id = variantId;
        stub.title = movieTitle;
        stub.poster = initPoster;
        showLoading("加载影片信息…");
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    final Models.DetailData d = Repository.detail(PlayerActivity.this, src, stub);
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            applyDetail(d);
                        }
                    });
                } catch (final Exception e) {
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            showError("影片信息加载失败：" + msg(e));
                        }
                    });
                }
            }
        });
    }

    private void applyDetail(Models.DetailData d) {
        if (!TextUtils.isEmpty(d.desc)) initDesc = d.desc;
        if (!TextUtils.isEmpty(d.meta)) initMeta = d.meta;
        if (!TextUtils.isEmpty(d.poster)) initPoster = d.poster;
        if (!TextUtils.isEmpty(d.title)) movieTitle = d.title;
        if (d.maccms && d.lines != null && !d.lines.isEmpty()) {
            try {
                linesArr = new JSONArray(Maccms.linesToJson(d.lines));
            } catch (Exception ignored) {
            }
            lineIndex = 0;
            eps = episodeListOfLine(linesArr, 0);
        } else {
            eps = new ArrayList<>(d.episodes);
        }
        if (eps.isEmpty()) {
            showError("没有可播放的剧集");
            return;
        }

        int resumeEp = -1;
        long resumePos = 0;
        for (JSONObject h : Prefs.getHistory(this)) {
            if (sourceId.equals(h.optString("sourceId", "")) && variantId.equals(h.optString("movieId", ""))) {
                resumeEp = h.optInt("epIndex", -1);
                resumePos = h.optLong("positionMs", 0);
                break;
            }
        }
        int target = (resumeEp >= 0 && resumeEp < eps.size()) ? resumeEp : 0;
        pendingResumeMs = resumePos;
        refreshTabContent();
        loadEpisode(target);
    }

    /** Last played episode index from watch history, or -1. */
    private int resumeEpisodeIndex() {
        for (JSONObject h : Prefs.getHistory(this)) {
            if (sourceId.equals(h.optString("sourceId", "")) && variantId.equals(h.optString("movieId", ""))) {
                int idx = h.optInt("epIndex", -1);
                return (idx >= 0 && idx < eps.size()) ? idx : -1;
            }
        }
        return -1;
    }

    private List<Models.Episode> episodeListOfLine(JSONArray arr, int idx) {
        List<Models.Episode> out = new ArrayList<>();
        if (arr == null || arr.length() == 0) return out;
        if (idx < 0 || idx >= arr.length()) idx = 0;
        JSONObject lg = arr.optJSONObject(idx);
        if (lg == null) return out;
        JSONArray es = lg.optJSONArray("episodes");
        if (es == null) return out;
        for (int i = 0; i < es.length(); i++) {
            JSONObject o = es.optJSONObject(i);
            if (o != null) out.add(Models.Episode.fromJson(o));
        }
        return out;
    }

    private boolean isLandscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private boolean isTablet() {
        return getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void showSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyOrientation();
    }

    private void applyOrientation() {
        if (switcher == null) return;
        boolean land = isLandscape();
        boolean tablet = land && isTablet();
        currentMode = tablet ? MODE_TABLET : (land ? MODE_LANDSCAPE : MODE_PORTRAIT);
        if (!tablet) tabletFullscreen = false;

        portraitLayer.setVisibility(currentMode == MODE_PORTRAIT ? View.VISIBLE : View.GONE);
        landscapeLayer.setVisibility(currentMode == MODE_LANDSCAPE ? View.VISIBLE : View.GONE);
        tabletLayer.setVisibility(tablet ? View.VISIBLE : View.GONE);
        if (tablet) applyTabletFullscreen();

        ViewGroup seekParent = (ViewGroup) sharedSeekRow.getParent();
        if (seekParent != null) seekParent.removeView(sharedSeekRow);
        FrameLayout seekSlot = tablet
                ? (tabletFullscreen ? tabletFsSeekSlot : tabletSeekSlot)
                : (land ? landSeekSlot : portraitSeekSlot);
        seekSlot.addView(sharedSeekRow,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        playBtn = tablet ? tabletPlayBtn : (land ? landPlayBtn : portraitPlayBtn);
        try {
            if (playBtn != null && prepared && mp != null) playBtn.setPlaying(mp.isPlaying());
        } catch (Exception ignored) {
        }

        ViewGroup oldParent = (ViewGroup) videoContainer.getParent();
        if (oldParent != null) oldParent.removeView(videoContainer);
        FrameLayout slot = tablet ? tabletVideoSlot : (land ? landscapeVideoSlot : portraitVideoSlot);
        slot.addView(videoContainer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Keep the aspect ratio and fill the container as much as possible: minimal, equal-width side bars.
        textureView.setFill(false);
        textureView.setScale(1.0f);
        FrameLayout.LayoutParams tvLp = (FrameLayout.LayoutParams) textureView.getLayoutParams();
        tvLp.gravity = Gravity.CENTER;
        textureView.setLayoutParams(tvLp);
        // The system may shift the fullscreen window horizontally (cutout letterbox). Only translate the
        // video (do NOT pad the container, which would shrink it): equal minimal side bars clear the corners.
        videoContainer.setPadding(0, 0, 0, 0);
        textureView.setTranslationX(0f);
        if (currentMode == MODE_LANDSCAPE || (currentMode == MODE_TABLET && tabletFullscreen)) {
            videoContainer.post(new Runnable() {
                @Override
                public void run() {
                    textureView.post(centerVideo); // wait for a full layout pass
                }
            });
        }

        if (land) {
            closeDrawer(false);
            if (tabletFullscreen || !tablet) hideSystemBars();
            else showSystemBars();
            hideControls(); // enter fullscreen fully immersive; tap the video to reveal the bars
        } else {
            showSystemBars();
            controlsVisible = true;
            ui.removeCallbacks(hideControlsRunnable);
        }
    }

    /** Tablet: two-pane layout, or video-only fullscreen with a compact bottom bar. */
    private final Runnable centerVideo = new Runnable() {
        @Override
        public void run() {
            int vw = textureView.getWidth();
            if (vw <= 0) return;
            int screenW;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                screenW = getWindowManager().getCurrentWindowMetrics().getBounds().width();
            } else {
                screenW = getResources().getDisplayMetrics().widthPixels;
            }
            int[] loc = new int[2];
            textureView.getLocationOnScreen(loc); // actual screen position, includes translation
            int wanted = (screenW - vw) / 2;
            int delta = wanted - loc[0];
            if (delta != 0) textureView.setTranslationX(textureView.getTranslationX() + delta);
        }
    };

    private void applyTabletFullscreen() {
        if (tabletLayer == null) return;
        tabletPanel.setVisibility(tabletFullscreen ? View.GONE : View.VISIBLE);
        tabletFsBar.setVisibility(tabletFullscreen ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams vp = (LinearLayout.LayoutParams) tabletVideoSlot.getLayoutParams();
        if (tabletFullscreen) {
            vp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            vp.weight = 0f;
        } else {
            vp.width = 0;
            vp.weight = 0.62f;
        }
        tabletVideoSlot.setLayoutParams(vp);
        textureView.setFill(false);
        textureView.setScale(1.0f);
        FrameLayout.LayoutParams tvLp = (FrameLayout.LayoutParams) textureView.getLayoutParams();
        tvLp.gravity = Gravity.CENTER;
        textureView.setLayoutParams(tvLp);
        if (tabletFullscreen) hideSystemBars();
        else showSystemBars();
    }

    private void toggleFullscreen() {
        if (currentMode == MODE_TABLET) {
            tabletFullscreen = !tabletFullscreen;
            applyTabletFullscreen();
            ViewGroup seekParent = (ViewGroup) sharedSeekRow.getParent();
            if (seekParent != null) seekParent.removeView(sharedSeekRow);
            (tabletFullscreen ? tabletFsSeekSlot : tabletSeekSlot).addView(sharedSeekRow,
                    new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            refreshTabContent();
            showControls();
            return;
        }
        setRequestedOrientation(isLandscape()
                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private void showControls() {
        controlsVisible = true;
        if (currentMode == MODE_LANDSCAPE) {
            if (landTopBar != null) landTopBar.setVisibility(View.VISIBLE);
            if (landBottomBar != null) landBottomBar.setVisibility(View.VISIBLE);
        } else if (currentMode == MODE_TABLET && tabletFullscreen) {
            if (tabletFsBar != null) tabletFsBar.setVisibility(View.VISIBLE);
        }
        ui.removeCallbacks(hideControlsRunnable);
        if (currentMode != MODE_PORTRAIT) ui.postDelayed(hideControlsRunnable, 4000);
    }

    private void hideControls() {
        if (currentMode == MODE_PORTRAIT) return;
        controlsVisible = false;
        ui.removeCallbacks(hideControlsRunnable);
        if (currentMode == MODE_LANDSCAPE) {
            if (landTopBar != null) landTopBar.setVisibility(View.GONE);
            if (landBottomBar != null) landBottomBar.setVisibility(View.GONE);
            closeDrawer(false);
        } else if (currentMode == MODE_TABLET && tabletFullscreen) {
            if (tabletFsBar != null) tabletFsBar.setVisibility(View.GONE);
        }
    }

    private void toggleControls() {
        if (currentMode == MODE_PORTRAIT) return;
        if (currentMode == MODE_TABLET) {
            if (!tabletFullscreen) return;
            showControls(); // tapping the video always reveals the compact bottom bar
            return;
        }
        if (controlsVisible) hideControls();
        else showControls();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isLandscape()) hideSystemBars();
        try {
            if (prepared && wantPlaying && mp != null && !mp.isPlaying()) {
                mp.start();
                applySpeed();
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        recordHistory();
        try {
            if (prepared && mp != null && mp.isPlaying()) mp.pause();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        session++;
        danSession++;
        recordHistory();
        ui.removeCallbacksAndMessages(null);
        releaseSurface();
        try {
            if (mp != null) mp.release();
        } catch (Exception ignored) {
        }
        mp = null;
        super.onDestroy();
    }

    private void releaseSurface() {
        if (surface != null) {
            try {
                surface.release();
            } catch (Exception ignored) {
            }
            surface = null;
        }
    }

    // ---------------------------------------------------------------- ui helpers

    private TextView smallBtn(String label) {
        TextView t = Ui.tv(this, label, 13f, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        t.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 9)));
        return t;
    }

    private TextView iconBtn(String glyph, float sizeSp) {
        TextView t = Ui.tv(this, glyph, sizeSp, Ui.TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        t.setBackground(Ui.round(0x1FFFFFFF, Ui.dp(this, 24)));
        return t;
    }

    private LinearLayout.LayoutParams transportLp(int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = margin;
        lp.rightMargin = margin;
        return lp;
    }

    private LinearLayout.LayoutParams portraitTransportLp(int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = margin;
        lp.rightMargin = margin;
        return lp;
    }

    private LinearLayout.LayoutParams squareLp() {
        int size = Ui.dp(this, 30);
        return new LinearLayout.LayoutParams(size, size);
    }

    private LinearLayout.LayoutParams equalLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        return lp;
    }

    private LinearLayout titleLine(boolean landscape) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(landscape ? 0xAA000000 : Ui.BG);
        int barPadV = Ui.dp(this, landscape ? 5 : 10);
        bar.setPadding(Ui.dp(this, 12), barPadV, Ui.dp(this, 12), barPadV);

        TextView back = Ui.tv(this, "‹", landscape ? 26f : 30f, Ui.TEXT, false);
        back.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 12), Ui.dp(this, 2));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (landscape) {
                    // In phone fullscreen, back returns to portrait instead of leaving the player.
                    setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                } else {
                    finish();
                }
            }
        });
        bar.addView(back);

        TextView tv = Ui.tv(this, movieTitle, landscape ? 14f : 16f, Ui.TEXT, true);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView danmakuSet = smallBtn("弹");
        danmakuSet.setTextSize(landscape ? 13f : 15f);
        if (landscape) danmakuSet.setPadding(Ui.dp(this, 9), Ui.dp(this, 6), Ui.dp(this, 9), Ui.dp(this, 6));
        if (!landscape) danmakuSet.setTag("portrait"); // portrait: text only, no frame
        danmakuButtons.add(danmakuSet);
        styleDanmakuButton(danmakuSet);
        danmakuSet.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDanmakuSettings();
            }
        });
        bar.addView(danmakuSet);

        TextView fs = smallBtn("⛶");
        fs.setTextSize(landscape ? 14f : 17f);
        if (landscape) fs.setPadding(Ui.dp(this, 9), Ui.dp(this, 6), Ui.dp(this, 9), Ui.dp(this, 6));
        fs.setBackground(Ui.round(0x22FFFFFF, Ui.dp(this, 9)));
        LinearLayout.LayoutParams fslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fslp.leftMargin = Ui.dp(this, landscape ? 6 : 8);
        fs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleFullscreen();
            }
        });
        bar.addView(fs, fslp);
        if (!landscape) titleView = tv;
        return bar;
    }

    private void styleDanmakuButton(TextView b) {
        if (b == null) return;
        if ("portrait".equals(b.getTag())) {
            b.setTextColor(danmakuOn ? Ui.ACCENT : Ui.TEXT2);
            b.setBackground(null);
            return;
        }
        if (danmakuOn) {
            b.setTextColor(Ui.ACCENT);
            b.setBackground(Ui.roundStroke(0x33FB7299, Ui.ACCENT, Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 9)));
        } else {
            b.setTextColor(Ui.TEXT2);
            b.setBackground(Ui.round(0x22FFFFFF, Ui.dp(this, 9)));
        }
    }

    private void refreshDanmakuButtons() {
        for (TextView b : danmakuButtons) styleDanmakuButton(b);
    }

    private LinearLayout seekRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        timeNow = Ui.tv(this, "00:00", 11f, Ui.TEXT2, false);
        row.addView(timeNow);
        seekBar = new SeekBar(this);
        seekBar.setMax(1000);
        seekBar.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        row.addView(seekBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        timeTotal = Ui.tv(this, "00:00", 11f, Ui.TEXT2, false);
        row.addView(timeTotal);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) timeNow.setText(Ui.fmtTime(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                if (prepared && mp != null) {
                    try {
                        mp.seekTo(sb.getProgress());
                        danmakuView.seekTo(sb.getProgress());
                    } catch (Exception ignored) {
                    }
                }
            }
        });
        return row;
    }

    private FrameLayout seekSlot() {
        FrameLayout slot = new FrameLayout(this);
        return slot;
    }

    private void buildUi() {
        switcher = new FrameLayout(this);
        switcher.setBackgroundColor(Ui.BG);

        // ---------------- portrait layer ----------------
        portraitLayer = new LinearLayout(this);
        portraitLayer.setOrientation(LinearLayout.VERTICAL);
        switcher.addView(portraitLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        topBar = titleLine(false);
        portraitLayer.addView(topBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int screenW = Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        int videoH = Math.round(screenW * 9f / 16f);
        portraitVideoSlot = new FrameLayout(this);
        portraitVideoSlot.setBackgroundColor(Ui.BLACK);
        portraitLayer.addView(portraitVideoSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, videoH));

        // toolbar directly below video
        bottomPanel = new LinearLayout(this);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setBackgroundColor(Ui.SURFACE);
        bottomPanel.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        portraitLayer.addView(bottomPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sharedSeekRow = seekRow();
        portraitSeekSlot = seekSlot();
        bottomPanel.addView(portraitSeekSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        portraitSeekSlot.addView(sharedSeekRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout transportRow = new LinearLayout(this);
        transportRow.setOrientation(LinearLayout.HORIZONTAL);
        transportRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trlp.topMargin = Ui.dp(this, 8);
        bottomPanel.addView(transportRow, trlp);

        TextView rw = Ui.tv(this, "−10s", 12f, Ui.TEXT, true);
        rw.setGravity(Gravity.CENTER);
        rw.setSingleLine(true);
        rw.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        rw.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 20)));
        rw.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBy(-10000);
            }
        });
        transportRow.addView(rw, portraitTransportLp(Ui.dp(this, 6)));

        TextView prev = iconBtn("⏮", 20f);
        prev.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 24)));
        prev.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prevEpisode();
            }
        });
        transportRow.addView(prev, portraitTransportLp(Ui.dp(this, 6)));

        playBtn = new PlayPauseView(this);
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlay();
            }
        });
        transportRow.addView(playBtn, portraitTransportLp(Ui.dp(this, 6)));
        portraitPlayBtn = playBtn;

        TextView next = iconBtn("⏭", 20f);
        next.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 24)));
        next.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nextEpisode();
            }
        });
        transportRow.addView(next, portraitTransportLp(Ui.dp(this, 6)));

        TextView fw = Ui.tv(this, "+10s", 12f, Ui.TEXT, true);
        fw.setGravity(Gravity.CENTER);
        fw.setSingleLine(true);
        fw.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        fw.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 20)));
        fw.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBy(10000);
            }
        });
        transportRow.addView(fw, portraitTransportLp(Ui.dp(this, 6)));

        // 3 tabs below toolbar
        tabPanel = new LinearLayout(this);
        tabPanel.setOrientation(LinearLayout.VERTICAL);
        tabPanel.setBackgroundColor(Ui.BG);
        LinearLayout.LayoutParams tplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        portraitLayer.addView(tabPanel, tplp);

        tabButtonRow = new LinearLayout(this);
        tabButtonRow.setOrientation(LinearLayout.HORIZONTAL);
        tabButtonRow.setBackgroundColor(Ui.SURFACE);
        tabPanel.addView(tabButtonRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            TextView b = Ui.tv(this, TAB_NAMES[i], 14f, Ui.TEXT2, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    activeTab = idx;
                    refreshTabButtons();
                    refreshTabContent();
                }
            });
            tabButtonRow.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabButtons[i] = b;
        }

        tabContentHost = new FrameLayout(this);
        ScrollView tabScroll = new ScrollView(this);
        tabScroll.setVerticalScrollBarEnabled(false);
        tabScroll.addView(tabContentHost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tabPanel.addView(tabScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        tabScrollView = tabScroll;

        // ---------------- landscape layer ----------------
        landscapeLayer = new FrameLayout(this);
        landscapeLayer.setBackgroundColor(Ui.BLACK);
        switcher.addView(landscapeLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        landscapeVideoSlot = new FrameLayout(this);
        landscapeLayer.addView(landscapeVideoSlot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        landTopBar = titleLine(true);
        FrameLayout.LayoutParams ltblp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ltblp.gravity = Gravity.TOP;
        landscapeLayer.addView(landTopBar, ltblp);

        landBottomBar = new LinearLayout(this);
        landBottomBar.setOrientation(LinearLayout.VERTICAL);
        landBottomBar.setBackgroundColor(0xE6000000);
        landBottomBar.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 10));
        FrameLayout.LayoutParams lbblp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbblp.gravity = Gravity.BOTTOM;
        landscapeLayer.addView(landBottomBar, lbblp);
        landSeekSlot = seekSlot();
        landBottomBar.addView(landSeekSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout landTransport = new LinearLayout(this);
        landTransport.setOrientation(LinearLayout.HORIZONTAL);
        landTransport.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ltrlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ltrlp.topMargin = Ui.dp(this, 6);
        landBottomBar.addView(landTransport, ltrlp);

        PlayPauseView landPlay = new PlayPauseView(this);
        landPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlay();
            }
        });
        landTransport.addView(landPlay, squareLp());
        landPlayBtn = landPlay;

        NextIconView landNext = new NextIconView(this);
        landNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nextEpisode();
            }
        });
        landTransport.addView(landNext, squareLp());

        View spacer = new View(this);
        landTransport.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView bMinus = smallBtn("-10s");
        bMinus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBy(-10000);
            }
        });
        landTransport.addView(bMinus, transportLp(Ui.dp(this, 3)));

        TextView bPlus = smallBtn("+10s");
        bPlus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBy(10000);
            }
        });
        landTransport.addView(bPlus, transportLp(Ui.dp(this, 3)));

        TextView bEp = smallBtn("选集");
        bEp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDrawer(TAB_EPISODE);
            }
        });
        landTransport.addView(bEp, transportLp(Ui.dp(this, 3)));

        TextView bSpeed = smallBtn("倍速");
        bSpeed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDrawer(TAB_SPEED);
            }
        });
        landTransport.addView(bSpeed, transportLp(Ui.dp(this, 3)));

        TextView bSource = smallBtn("换源");
        bSource.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDrawer(TAB_SOURCE);
            }
        });
        landTransport.addView(bSource, transportLp(Ui.dp(this, 3)));

        // right-side drawer
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(0xE6151618);
        drawer.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 16));
        drawer.setVisibility(View.GONE);
        drawer.setClickable(true);
        int drawerW = Math.round(getResources().getDisplayMetrics().widthPixels * 0.42f);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Math.max(drawerW, Ui.dp(this, 320)), ViewGroup.LayoutParams.MATCH_PARENT);
        dl.gravity = Gravity.END;
        landscapeLayer.addView(drawer, dl);

        drawerTitle = Ui.tv(this, "选集", 16f, Ui.ACCENT, true);
        drawer.addView(drawerTitle);
        View line = new View(this);
        line.setBackgroundColor(Ui.SURFACE3);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 0.5f)));
        lineLp.topMargin = Ui.dp(this, 10);
        drawer.addView(line, lineLp);
        drawerContentHost = new FrameLayout(this);
        ScrollView drawerScroll = new ScrollView(this);
        drawerScroll.setVerticalScrollBarEnabled(false);
        drawerScroll.addView(drawerContentHost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        drawer.addView(drawerScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        drawerScrollView = drawerScroll;
        // Keep floating bars above the drawer so 选集/倍速/换源 stay tappable while it is open.
        landTopBar.bringToFront();
        landBottomBar.bringToFront();

        // ---------------- tablet two-pane layer ----------------
        tabletLayer = new FrameLayout(this);
        tabletLayer.setBackgroundColor(Ui.BLACK);
        tabletLayer.setVisibility(View.GONE);
        switcher.addView(tabletLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabletMain = new LinearLayout(this);
        tabletMain.setOrientation(LinearLayout.HORIZONTAL);
        tabletLayer.addView(tabletMain, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabletVideoSlot = new FrameLayout(this);
        tabletVideoSlot.setBackgroundColor(Ui.BLACK);
        tabletMain.addView(tabletVideoSlot, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.62f));

        tabletPanel = new LinearLayout(this);
        tabletPanel.setOrientation(LinearLayout.VERTICAL);
        tabletPanel.setBackgroundColor(Ui.BG);
        tabletMain.addView(tabletPanel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.38f));

        LinearLayout tbTitle = new LinearLayout(this);
        tbTitle.setOrientation(LinearLayout.HORIZONTAL);
        tbTitle.setGravity(Gravity.CENTER_VERTICAL);
        tbTitle.setBackgroundColor(Ui.SURFACE);
        tbTitle.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        TextView tbBack = Ui.tv(this, "‹", 30f, Ui.TEXT, false);
        tbBack.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 12), Ui.dp(this, 2));
        tbBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        tbTitle.addView(tbBack);
        TextView tbName = Ui.tv(this, movieTitle, 16f, Ui.TEXT, true);
        tbName.setSingleLine(true);
        tbName.setEllipsize(TextUtils.TruncateAt.END);
        tbTitle.addView(tbName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tbDan = smallBtn("弹");
        tbDan.setTextSize(15f);
        danmakuButtons.add(tbDan);
        styleDanmakuButton(tbDan);
        tbDan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDanmakuSettings();
            }
        });
        tbTitle.addView(tbDan);
        TextView tbFs = smallBtn("⛶");
        tbFs.setTextSize(17f);
        tbFs.setBackground(Ui.round(0x22FFFFFF, Ui.dp(this, 9)));
        LinearLayout.LayoutParams tbFsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbFsLp.leftMargin = Ui.dp(this, 8);
        tbFs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleFullscreen();
            }
        });
        tbTitle.addView(tbFs, tbFsLp);
        tabletPanel.addView(tbTitle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout tbToolbar = new LinearLayout(this);
        tbToolbar.setOrientation(LinearLayout.VERTICAL);
        tbToolbar.setBackgroundColor(Ui.SURFACE);
        tbToolbar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        tabletSeekSlot = seekSlot();
        tbToolbar.addView(tabletSeekSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout tbTransport = new LinearLayout(this);
        tbTransport.setOrientation(LinearLayout.HORIZONTAL);
        tbTransport.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tbtLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbtLp.topMargin = Ui.dp(this, 8);
        tbToolbar.addView(tbTransport, tbtLp);

        TextView tbRew = Ui.tv(this, "−10s", 12f, Ui.TEXT, true);
        tbRew.setGravity(Gravity.CENTER);
        tbRew.setSingleLine(true);
        tbRew.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        tbRew.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 20)));
        tbRew.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { seekBy(-10000); } });
        tbTransport.addView(tbRew, portraitTransportLp(Ui.dp(this, 6)));
        TextView tbPrev = iconBtn("⏮", 20f);
        tbPrev.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 24)));
        tbPrev.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        tbPrev.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { prevEpisode(); } });
        tbTransport.addView(tbPrev, portraitTransportLp(Ui.dp(this, 6)));
        tabletPlayBtn = new PlayPauseView(this);
        tabletPlayBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { togglePlay(); } });
        tbTransport.addView(tabletPlayBtn, portraitTransportLp(Ui.dp(this, 6)));
        TextView tbNext = iconBtn("⏭", 20f);
        tbNext.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 24)));
        tbNext.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        tbNext.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { nextEpisode(); } });
        tbTransport.addView(tbNext, portraitTransportLp(Ui.dp(this, 6)));
        TextView tbFwd = Ui.tv(this, "+10s", 12f, Ui.TEXT, true);
        tbFwd.setGravity(Gravity.CENTER);
        tbFwd.setSingleLine(true);
        tbFwd.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        tbFwd.setBackground(Ui.round(Ui.SURFACE3, Ui.dp(this, 20)));
        tbFwd.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { seekBy(10000); } });
        tbTransport.addView(tbFwd, portraitTransportLp(Ui.dp(this, 6)));
        tabletPanel.addView(tbToolbar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tabletTabButtonRow = new LinearLayout(this);
        tabletTabButtonRow.setOrientation(LinearLayout.HORIZONTAL);
        tabletTabButtonRow.setBackgroundColor(Ui.SURFACE);
        LinearLayout.LayoutParams ttbrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttbrLp.topMargin = Ui.dp(this, 6);
        tabletPanel.addView(tabletTabButtonRow, ttbrLp);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            TextView b = Ui.tv(this, TAB_NAMES[i], 13f, Ui.TEXT2, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    activeTab = idx;
                    refreshTabButtons();
                    refreshTabContent();
                }
            });
            tabletTabButtonRow.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabletTabButtons[i] = b;
        }

        tabletTabContentHost = new FrameLayout(this);
        tabletTabScrollView = new ScrollView(this);
        tabletTabScrollView.setVerticalScrollBarEnabled(false);
        tabletTabScrollView.addView(tabletTabContentHost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tabletPanel.addView(tabletTabScrollView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        tabletFsBar = new LinearLayout(this);
        tabletFsBar.setOrientation(LinearLayout.VERTICAL);
        tabletFsBar.setBackgroundColor(0xE6000000);
        tabletFsBar.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 12));
        tabletFsBar.setVisibility(View.GONE);
        tabletFsSeekSlot = seekSlot();
        tabletFsBar.addView(tabletFsSeekSlot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView shrink = Ui.button(this, "⤡ 缩小 · 显示侧栏", Ui.ACCENT, Ui.ACCENT_DARK);
        shrink.setTextSize(14f);
        LinearLayout.LayoutParams shrinkLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44));
        shrinkLp.topMargin = Ui.dp(this, 10);
        shrink.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (tabletFullscreen) toggleFullscreen();
            }
        });
        tabletFsBar.addView(shrink, shrinkLp);
        FrameLayout.LayoutParams tfbLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tfbLp.gravity = Gravity.BOTTOM;
        tabletLayer.addView(tabletFsBar, tfbLp);

        // ---------------- video container (shared, moved between layers) ----------------
        videoContainer = new FrameLayout(this);
        videoContainer.setBackgroundColor(Ui.BLACK);
        portraitVideoSlot.addView(videoContainer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        textureView = new VideoTextureView(this);
        videoContainer.addView(textureView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        textureView.setSurfaceTextureListener(this);

        danmakuView = new DanmakuView(this);
        danmakuView.setDanmakuEnabled(danmakuOn);
        danmakuView.setAreaRatio(Prefs.getDanmakuArea(this));
        danmakuView.setFontScale(Prefs.getDanmakuFont(this));
        danmakuView.setOpacity(Prefs.getDanmakuOpacity(this));
        danmakuView.setSpeedScale(1.0f);
        videoContainer.addView(danmakuView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View gestureLayer = new View(this);
        videoContainer.addView(gestureLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        attachGestures(gestureLayer);

        loadingBox = new LinearLayout(this);
        loadingBox.setOrientation(LinearLayout.VERTICAL);
        loadingBox.setGravity(Gravity.CENTER);
        loadingBox.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        loadingBox.setBackground(Ui.round(0xB0000000, Ui.dp(this, 10)));
        loading = new ProgressBar(this);
        loadingBox.addView(loading);
        loadingText = Ui.tv(this, "加载中…", 12f, Ui.TEXT, false);
        LinearLayout.LayoutParams ltlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ltlp.topMargin = Ui.dp(this, 8);
        loadingBox.addView(loadingText, ltlp);
        FrameLayout.LayoutParams lblp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblp.gravity = Gravity.CENTER;
        videoContainer.addView(loadingBox, lblp);
        loadingBox.setVisibility(View.GONE);

        errorView = Ui.tv(this, "", 13.5f, 0xFFFCA5A5, false);
        errorView.setGravity(Gravity.CENTER);
        errorView.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        errorView.setBackground(Ui.round(0xCC000000, Ui.dp(this, 10)));
        errorView.setMaxWidth(Ui.dp(this, 520));
        errorView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onErrorTap();
            }
        });
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.CENTER;
        videoContainer.addView(errorView, elp);
        errorView.setVisibility(View.GONE);

        seekIndicator = Ui.tv(this, "", 15f, Ui.TEXT, true);
        seekIndicator.setGravity(Gravity.CENTER);
        seekIndicator.setPadding(Ui.dp(this, 22), Ui.dp(this, 12), Ui.dp(this, 22), Ui.dp(this, 12));
        seekIndicator.setBackground(Ui.round(0xB0000000, Ui.dp(this, 12)));
        seekIndicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams silp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        silp.gravity = Gravity.CENTER;
        videoContainer.addView(seekIndicator, silp);

        speedIndicator = Ui.tv(this, "", 16f, Ui.TEXT, true);
        speedIndicator.setGravity(Gravity.CENTER);
        speedIndicator.setPadding(Ui.dp(this, 24), Ui.dp(this, 14), Ui.dp(this, 24), Ui.dp(this, 14));
        speedIndicator.setBackground(Ui.round(0xB0000000, Ui.dp(this, 12)));
        speedIndicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams splp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        splp.gravity = Gravity.CENTER;
        videoContainer.addView(speedIndicator, splp);

        setContentView(switcher);
        refreshTabButtons();
        refreshTabContent();
        updateHeader();
    }

    // ---------------------------------------------------------------- tab / drawer content

    private void refreshTabButtons() {
        for (int i = 0; i < TAB_NAMES.length; i++) {
            boolean sel = i == activeTab;
            styleTabButton(tabButtons[i], sel);
            if (i < tabletTabButtons.length) styleTabButton(tabletTabButtons[i], sel);
        }
    }

    private void styleTabButton(TextView b, boolean sel) {
        if (b == null) return;
        b.setTextColor(sel ? Ui.ACCENT : Ui.TEXT2);
        b.setBackground(sel ? Ui.roundStroke(Ui.SURFACE, Ui.ACCENT, Math.max(1, Ui.dp(this, 1)), 0) : Ui.round(Ui.SURFACE, 0));
    }

    private void refreshTabContent() {
        if (tabContentHost != null) {
            tabContentHost.removeAllViews();
            View grid = buildGridView(activeTab, false);
            tabContentHost.addView(grid);
            if (activeTab == TAB_EPISODE) scrollGridToTarget(grid, tabScrollView);
        }
        if (tabletTabContentHost != null) {
            tabletTabContentHost.removeAllViews();
            View grid = buildGridView(activeTab, false);
            tabletTabContentHost.addView(grid);
            if (activeTab == TAB_EPISODE) scrollGridToTarget(grid, tabletTabScrollView);
        }
    }

    /** Scroll the episode grid so the last watched / current episode is visible. */
    private void scrollGridToTarget(final View box, final ScrollView scroll) {
        if (box == null || scroll == null || !(box.getTag() instanceof View)) return;
        final View target = (View) box.getTag();
        scroll.post(new Runnable() {
            @Override
            public void run() {
                int y = 0;
                View v = target;
                while (v != null && v != box) {
                    y += v.getTop();
                    Object p = v.getParent();
                    if (!(p instanceof View)) break;
                    v = (View) p;
                }
                scroll.smoothScrollTo(0, Math.max(0, y - Ui.dp(PlayerActivity.this, 48)));
            }
        });
    }

    private void openDrawer(int tab) {
        if (drawer == null) return;
        if (drawer.getVisibility() == View.VISIBLE && drawerTab == tab) {
            closeDrawer(true);
            return;
        }
        drawerTab = tab;
        String suffix;
        if (tab == TAB_EPISODE) suffix = " (" + eps.size() + ")";
        else if (tab == TAB_SOURCE) suffix = " (" + sourceCount() + ")";
        else suffix = "";
        drawerTitle.setText(TAB_NAMES[tab] + suffix);
        drawerContentHost.removeAllViews();
        View grid = buildGridView(tab, true);
        drawerContentHost.addView(grid);
        drawer.setVisibility(View.VISIBLE);
        if (tab == TAB_EPISODE) scrollGridToTarget(grid, drawerScrollView);
        TranslateAnimation anim = new TranslateAnimation(TranslateAnimation.RELATIVE_TO_SELF, 1f,
                TranslateAnimation.RELATIVE_TO_SELF, 0f,
                TranslateAnimation.RELATIVE_TO_SELF, 0f, TranslateAnimation.RELATIVE_TO_SELF, 0f);
        anim.setDuration(220);
        drawer.startAnimation(anim);
        ui.removeCallbacks(hideControlsRunnable);
        showControls();
        ui.removeCallbacks(hideControlsRunnable);
    }

    private void closeDrawer(boolean animate) {
        if (drawer == null || drawer.getVisibility() != View.VISIBLE) return;
        if (animate) {
            TranslateAnimation anim = new TranslateAnimation(TranslateAnimation.RELATIVE_TO_SELF, 0f,
                    TranslateAnimation.RELATIVE_TO_SELF, 1f,
                    TranslateAnimation.RELATIVE_TO_SELF, 0f, TranslateAnimation.RELATIVE_TO_SELF, 0f);
            anim.setDuration(180);
            drawer.startAnimation(anim);
        }
        drawer.setVisibility(View.GONE);
    }

    private int sourceCount() {
        if (maccms) return linesArr == null ? 0 : linesArr.length();
        return lineOptions == null ? 0 : lineOptions.size();
    }

    private String sourceLabel(int i) {
        if (maccms) {
            if (linesArr == null || i < 0 || i >= linesArr.length()) return "线路" + (i + 1);
            JSONObject lg = linesArr.optJSONObject(i);
            return lg == null ? "线路" + (i + 1) : lg.optString("name", "线路" + (i + 1));
        }
        if (lineOptions == null || i < 0 || i >= lineOptions.size()) return "线路" + (i + 1);
        return lineOptions.get(i).label;
    }

    private int selectedSourceIndex() {
        if (maccms) return lineIndex;
        if (lineOptions == null || currentLineId == null) return 0;
        for (int i = 0; i < lineOptions.size(); i++) {
            if (currentLineId.equals(lineOptions.get(i).id)) return i;
        }
        return 0;
    }

    /** Grid used by both the portrait tabs and the landscape drawer. */
    private View buildGridView(final int tab, final boolean inDrawer) {
        if (tab == TAB_INTRO) return buildIntroView();
        List<String> labels = new ArrayList<>();
        int selected = 0;
        int columns = 4;
        final int resumeIdx = resumeEpisodeIndex();
        int scrollToIdx = selected;
        if (tab == TAB_EPISODE) {
            columns = 4;
            for (int i = 0; i < eps.size(); i++) labels.add(eps.get(i).title);
            selected = epIndex;
            scrollToIdx = resumeIdx >= 0 ? resumeIdx : selected;
        } else if (tab == TAB_SOURCE) {
            columns = inDrawer ? 2 : 2;
            for (int i = 0; i < sourceCount(); i++) labels.add(sourceLabel(i));
            selected = selectedSourceIndex();
        } else if (tab == TAB_SPEED) {
            columns = 3;
            for (float s : SPEEDS) labels.add(formatSpeed(s) + "x");
            selected = speedIdx;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 16));
        if (labels.isEmpty()) {
            TextView empty = Ui.tv(this, tab == TAB_SOURCE ? "线路加载中…" : "暂无内容", 13f, Ui.TEXT2, false);
            empty.setPadding(Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16));
            box.addView(empty);
            return box;
        }
        for (int row = 0; row * columns < labels.size(); row++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lineLp.topMargin = Ui.dp(this, 8);
            box.addView(line, lineLp);
            for (int col = 0; col < columns; col++) {
                final int idx = row * columns + col;
                if (idx >= labels.size()) {
                    LinearLayout.LayoutParams emptyLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    emptyLp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
                    line.addView(new View(this), emptyLp);
                    continue;
                }
                boolean sel = idx == selected;
                boolean seen = tab == TAB_EPISODE && idx == resumeIdx;  // only last watched episode is red
                int textColor = seen ? Ui.RED : (sel ? Ui.ACCENT : Ui.TEXT);
                TextView cell = Ui.tv(this, labels.get(idx), tab == TAB_SOURCE ? 12.5f : 14f, textColor, sel || seen);
                cell.setGravity(Gravity.CENTER);
                cell.setSingleLine(true);
                cell.setEllipsize(TextUtils.TruncateAt.END);
                cell.setPadding(Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12));
                cell.setBackground(seen
                        ? Ui.roundStroke(Ui.SURFACE2, Ui.RED, Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 8))
                        : sel
                        ? Ui.roundStroke(Ui.SURFACE2, Ui.ACCENT, Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 8))
                        : Ui.round(Ui.SURFACE, Ui.dp(this, 8)));
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cellLp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
                cell.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onGridItemClick(tab, idx, inDrawer);
                    }
                });
                line.addView(cell, cellLp);
                if (tab == TAB_EPISODE && idx == scrollToIdx) box.setTag(cell);
            }
        }
        return box;
    }

    /** Intro tab content (shown by default, to the left of 选集). */
    private View buildIntroView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));

        TextView title = Ui.tv(this, movieTitle, 19f, Ui.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(title);

        if (!TextUtils.isEmpty(initMeta)) {
            TextView meta = Ui.tv(this, initMeta, 12.5f, Ui.TEXT2, false);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(this, 8);
            box.addView(meta, mlp);
        }

        TextView label = Ui.tv(this, "剧情简介", 14f, Ui.ACCENT, true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(this, 20);
        box.addView(label, llp);

        TextView desc = Ui.tv(this, TextUtils.isEmpty(initDesc) ? "暂无简介" : initDesc, 14f, Ui.TEXT2, false);
        desc.setLineSpacing(Ui.dp(this, 5), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(this, 8);
        box.addView(desc, dlp);

        TextView srcInfo = Ui.tv(this, "当前来源：" + src.name + " · 共 " + eps.size() + " 集", 12f, Ui.TEXT3, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 20);
        box.addView(srcInfo, slp);
        return box;
    }

    private void onGridItemClick(int tab, int idx, boolean inDrawer) {
        if (tab == TAB_EPISODE) {
            if (idx != epIndex) loadEpisode(idx);
        } else if (tab == TAB_SOURCE) {
            if (maccms) switchMaccmsLine(idx);
            else if (lineOptions != null && idx >= 0 && idx < lineOptions.size()) switchToLine(lineOptions.get(idx));
        } else if (tab == TAB_SPEED) {
            if (idx >= 0 && idx < SPEEDS.length) {
                speedIdx = idx;
                Prefs.setSpeedIndex(this, speedIdx);
                speedBtnRefresh();
                applySpeed();
            }
        }
        refreshTabContent();
        if (inDrawer && drawer != null && drawer.getVisibility() == View.VISIBLE) {
            drawerContentHost.removeAllViews();
            drawerContentHost.addView(buildGridView(drawerTab, true));
        }
    }

    private void speedBtnRefresh() {
        // Speed label is shown in the grid itself; nothing else needed.
    }

    // ---------------------------------------------------------------- gestures

    private void attachGestures(View layer) {
        final GestureDetector tapDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (drawer != null && drawer.getVisibility() == View.VISIBLE) closeDrawer(true);
                else toggleControls();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                toggleFullscreen(); // double tap enters / exits fullscreen
                return true;
            }
        });
        layer.setOnTouchListener(new View.OnTouchListener() {
            float startX, startY;
            long startPos;
            boolean swiping = false;
            boolean downHandled = false;
            float startBrightness;
            int startVolume;
            int maxVolume;
            int verticalMode = 0; // 0 none, 1 brightness (left), 2 volume (right)

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                tapDetector.onTouchEvent(event);
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        startPos = (prepared && mp != null) ? mp.getCurrentPosition() : 0;
                        swiping = false;
                        downHandled = false;
                        verticalMode = 0;
                        float sb = getWindow().getAttributes().screenBrightness;
                        startBrightness = sb > 0 ? sb : 0.5f;
                        try {
                            android.media.AudioManager am = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
                            startVolume = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
                            maxVolume = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
                        } catch (Exception e) {
                            startVolume = 0;
                            maxVolume = 15;
                        }
                        ui.removeCallbacks(longPressRunnable);
                        ui.postDelayed(longPressRunnable, 500);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getX() - startX;
                        float dy = event.getY() - startY;
                        boolean fullscreenGesture = currentMode == MODE_LANDSCAPE
                                || (currentMode == MODE_TABLET && tabletFullscreen);
                        if (!swiping && verticalMode == 0 && fullscreenGesture
                                && Math.abs(dy) > Ui.dp(PlayerActivity.this, 14) && Math.abs(dy) > Math.abs(dx)) {
                            verticalMode = startX < v.getWidth() / 2f ? 1 : 2;
                            ui.removeCallbacks(longPressRunnable);
                            endLongPressSpeed();
                            downHandled = true;
                        }
                        if (verticalMode != 0) {
                            float delta = (startY - event.getY()) / Math.max(1f, (float) v.getHeight());
                            if (verticalMode == 1) {
                                float b = Math.max(0.01f, Math.min(1f, startBrightness + delta));
                                android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                                lp.screenBrightness = b;
                                getWindow().setAttributes(lp);
                                showGestureHint("亮度 " + Math.round(b * 100) + "%");
                            } else {
                                int vol = Math.max(0, Math.min(maxVolume, startVolume + Math.round(delta * maxVolume)));
                                try {
                                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
                                    am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, vol, 0);
                                } catch (Exception ignored) {
                                }
                                showGestureHint("音量 " + Math.round(maxVolume == 0 ? 0 : vol * 100f / maxVolume) + "%");
                            }
                            return true;
                        }
                        if (!swiping && Math.abs(dx) > Ui.dp(PlayerActivity.this, 14) && Math.abs(dx) > Math.abs(dy)) {
                            swiping = true;
                            ui.removeCallbacks(longPressRunnable);
                            endLongPressSpeed();
                            downHandled = true;
                        }
                        if (swiping) {
                            long total = durationMs > 0 ? durationMs : 0;
                            long target = startPos + Math.round(dx / Math.max(1, v.getWidth()) * 90000L);
                            if (target < 0) target = 0;
                            if (total > 0 && target > total) target = total;
                            seekBar.setProgress((int) Math.min(Integer.MAX_VALUE, target));
                            timeNow.setText(Ui.fmtTime(target));
                            long delta = target - startPos;
                            String sign = delta >= 0 ? "+" : "";
                            seekIndicator.setText(Ui.fmtTime(target) + " / " + Ui.fmtTime(total) + "\n" + sign + (delta / 1000) + "s");
                            seekIndicator.setVisibility(View.VISIBLE);
                            ui.removeCallbacks(seekIndicatorHide);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        ui.removeCallbacks(longPressRunnable);
                        endLongPressSpeed();
                        if (verticalMode != 0) {
                            ui.postDelayed(seekIndicatorHide, 500);
                            verticalMode = 0;
                            downHandled = true;
                            return true;
                        }
                        if (swiping) {
                            int target = seekBar.getProgress();
                            if (prepared && mp != null) {
                                try {
                                    mp.seekTo(target);
                                    danmakuView.seekTo(target);
                                } catch (Exception ignored) {
                                }
                            }
                            ui.postDelayed(seekIndicatorHide, 500);
                            swiping = false;
                            downHandled = true;
                        }
                        return true;
                }
                return true;
            }
        });
    }

    private void showGestureHint(String text) {
        if (seekIndicator == null) return;
        seekIndicator.setText(text);
        seekIndicator.setVisibility(View.VISIBLE);
        ui.removeCallbacks(seekIndicatorHide);
    }

    private void startLongPressSpeed() {
        if (longPressing || !prepared || mp == null) return;
        try {
            if (!mp.isPlaying()) return;
        } catch (Exception e) {
            return;
        }
        longPressing = true;
        longPressPrevSpeed = SPEEDS[speedIdx];
        applySpeedValue(3.0f);
        showSpeedIndicator("3.0x 长按加速中");
        Log.e(TAG, "longPressSpeed ON 3.0x");
    }

    private void endLongPressSpeed() {
        if (!longPressing) return;
        longPressing = false;
        hideSpeedIndicator();
        applySpeedValue(longPressPrevSpeed);
        Log.e(TAG, "longPressSpeed OFF -> " + longPressPrevSpeed);
    }

    private void showSpeedIndicator(String text) {
        if (speedIndicator == null) return;
        speedIndicator.setText(text);
        speedIndicator.setVisibility(View.VISIBLE);
    }

    private void hideSpeedIndicator() {
        if (speedIndicator != null) speedIndicator.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------- loading / error UI

    private void showLoading(String text) {
        loadingBox.setVisibility(View.VISIBLE);
        loadingText.setText(text);
    }

    private void hideLoading() {
        loadingBox.setVisibility(View.GONE);
    }

    private void showError(String message) {
        hideLoading();
        errorView.setText(message + "\n（点击此处或换源重试）");
        errorView.setVisibility(View.VISIBLE);
        if (playBtn != null) playBtn.setPlaying(false);
        showControls();
    }

    private void hideError() {
        errorView.setVisibility(View.GONE);
    }

    private void onErrorTap() {
        if (maccms) {
            if (linesArr != null && linesArr.length() > 0) switchMaccmsLine((lineIndex + 1) % linesArr.length());
        } else if (lineOptions != null && !lineOptions.isEmpty()) {
            switchToLine(lineOptions.get(0));
        } else {
            loadEpisode(epIndex);
        }
    }

    // ---------------------------------------------------------------- loading an episode

    private void updateHeader() {
        if (titleView == null || eps.isEmpty()) return;
        Models.Episode ep = eps.get(epIndex);
        String prefix = TextUtils.isEmpty(movieTitle) ? "" : movieTitle + " · ";
        titleView.setText(prefix + ep.title);
    }

    private void loadEpisode(final int idx) {
        if (eps.isEmpty()) return;
        epIndex = Math.max(0, Math.min(idx, eps.size() - 1));
        final Models.Episode ep = eps.get(epIndex);
        triedIds.clear();
        updateHeader();
        wantPlaying = true;
        hideError();
        refreshTabContent();
        if (maccms) {
            lineOptions = null;
            currentLineId = null;
            danmakuView.clearAll();
            startPlaybackUi(ep.directUrl);
            return;
        }
        lineOptions = null;
        currentProvider = null;
        currentLineId = null;
        final int my = ++session;
        showLoading("正在解析播放线路…");
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject res = zj.resolve(ep.token);
                    final List<Models.LineOption> opts = parseOptions(res);
                    if (opts.isEmpty()) throw new IOException("没有可用播放线路");
                    final ResolvedLine rl = resolveAny(opts);
                    triedIds.add(rl.line.id);
                    markSelected(opts, rl.line);
                    final String furl = rl.url;
                    final String fprovider = rl.line.providerId;
                    final String flineId = rl.line.id;
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || my != session) return;
                            lineOptions = opts;
                            currentProvider = fprovider;
                            currentLineId = flineId;
                            if (fprovider != null && !fprovider.isEmpty()) {
                                Prefs.setProviderPref(PlayerActivity.this, host, fprovider);
                            }
                            refreshTabContent();
                            if (drawer != null && drawer.getVisibility() == View.VISIBLE) {
                                drawerContentHost.removeAllViews();
                                drawerContentHost.addView(buildGridView(drawerTab, true));
                            }
                            startPlaybackUi(furl);
                            loadDanmaku(ep);
                        }
                    });
                } catch (final Exception e) {
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || my != session) return;
                            showError("播放线路解析失败：" + msg(e));
                        }
                    });
                }
            }
        });
    }

    private List<Models.LineOption> parseOptions(JSONObject res) {
        List<Models.LineOption> out = new ArrayList<>();
        JSONArray arr = res.optJSONArray("line_options");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Models.LineOption l = Models.LineOption.fromJson(o);
                if (l.label != null && !l.label.isEmpty() && l.url != null && !l.url.isEmpty()) out.add(l);
            }
        }
        return out;
    }

    private static class ResolvedLine {
        final Models.LineOption line;
        final String url;

        ResolvedLine(Models.LineOption l, String u) {
            line = l;
            url = u;
        }
    }

    private List<Models.LineOption> orderLines(List<Models.LineOption> opts) {
        List<Models.LineOption> ordered = new ArrayList<>();
        String pref = Prefs.getProviderPref(this, host);
        if (pref != null && !pref.isEmpty()) {
            for (Models.LineOption o : opts) if (pref.equals(o.providerId) && !ordered.contains(o)) ordered.add(o);
        }
        for (Models.LineOption o : opts) if (o.selected && !ordered.contains(o)) ordered.add(o);
        for (Models.LineOption o : opts) if (!o.isTicket() && !ordered.contains(o)) ordered.add(o);
        for (Models.LineOption o : opts) if (!ordered.contains(o)) ordered.add(o);
        return ordered;
    }

    private ResolvedLine resolveAny(List<Models.LineOption> opts) throws IOException {
        Exception last = null;
        for (Models.LineOption o : orderLines(opts)) {
            if (triedIds.contains(o.id)) continue;
            try {
                String url = resolveUrl(o);
                if (url != null && !url.isEmpty()) return new ResolvedLine(o, url);
            } catch (Exception e) {
                last = e;
                Log.e(TAG, "resolveAny: line " + o.label + " failed: " + msg(e));
            }
        }
        throw new IOException("所有线路解析失败" + (last == null ? "" : "：" + msg(last)));
    }

    private Models.LineOption nextUntried() {
        List<Models.LineOption> opts = lineOptions;
        if (opts == null) return null;
        for (Models.LineOption o : orderLines(opts)) {
            if (!triedIds.contains(o.id)) return o;
        }
        return null;
    }

    private void markSelected(List<Models.LineOption> opts, Models.LineOption chosen) {
        for (Models.LineOption o : opts) o.selected = (o.id.equals(chosen.id));
    }

    private String resolveUrl(Models.LineOption o) throws Exception {
        if (o.isTicket()) {
            JSONObject r = zj.resolveLine(o.ticket());
            JSONObject line = r.optJSONObject("line");
            if (line == null) throw new IOException("线路解析无结果");
            String u = line.optString("url", "");
            if (u.isEmpty()) throw new IOException("线路地址为空");
            return u;
        }
        if (o.url == null || o.url.isEmpty()) throw new IOException("线路地址为空");
        return o.url;
    }

    // ---------------------------------------------------------------- playback engine

    private String sanitizeUrl(String url) {
        if (url == null) return "";
        url = url.trim();
        if (url.startsWith("//")) return "https:" + url;
        if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("rtmp")) return url;
        String base = zj != null ? zj.base() : (src.base == null ? "" : src.base.trim());
        if (url.startsWith("/")) return base + url;
        return base + "/" + url;
    }

    private void startPlaybackUi(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            showError("播放地址为空");
            return;
        }
        hideError();
        prepared = false;
        durationMs = 0;
        resumeSeekMs = pendingResumeMs;
        pendingResumeMs = 0;
        currentUrl = sanitizeUrl(rawUrl);
        seekBar.setProgress(0);
        seekBar.setMax(1000);
        timeNow.setText("00:00");
        timeTotal.setText("00:00");
        if (playBtn != null) playBtn.setPlaying(false);
        showLoading("正在缓冲…");
        if (surfaceReady && surface != null) openWithUrl(currentUrl);
        else pendingUrl = currentUrl;
    }

    private void openWithUrl(String url) {
        try {
            if (mp == null) {
                mp = new MediaPlayer();
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
                mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                    @Override
                    public void onPrepared(MediaPlayer mediaPlayer) {
                        onPlayerPrepared();
                    }
                });
                mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                    @Override
                    public void onCompletion(MediaPlayer mediaPlayer) {
                        onPlayerCompletion();
                    }
                });
                mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                    @Override
                    public boolean onError(MediaPlayer mediaPlayer, int what, int extra) {
                        if (isFinishing()) return true;
                        handlePlaybackError("播放出错（错误码 " + what + "/" + extra + "）");
                        return true;
                    }
                });
                mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                    @Override
                    public void onVideoSizeChanged(MediaPlayer mediaPlayer, int width, int height) {
                    if (width > 0 && height > 0) {
                        videoRatio = (float) width / (float) height;
                        textureView.setRatio(videoRatio);
                        textureView.post(centerVideo);
                    }
                    }
                });
            }
            mp.reset();
            Map<String, String> h = new HashMap<>();
            h.put("User-Agent", Zhaoju.userAgent());
            String base = zj != null ? zj.base() : (src.base == null ? "" : src.base.trim());
            h.put("Referer", base + "/");
            mp.setDataSource(this, Uri.parse(url), h);
            if (surface == null) throw new IOException("视频画布未就绪");
            mp.setSurface(surface);
            currentUrl = url;
            mp.prepareAsync();
        } catch (Exception e) {
            showError("无法打开视频：" + msg(e));
        }
    }

    private void onPlayerPrepared() {
        if (mp == null) return;
        if (needSurfaceRebind && surface != null) {
            try {
                mp.setSurface(surface);
                needSurfaceRebind = false;
            } catch (Exception ignored) {
            }
        }
        prepared = true;
        durationMs = mp.getDuration();
        if (durationMs < 0) durationMs = 0;
        seekBar.setMax((int) Math.max(1, Math.min(Integer.MAX_VALUE, durationMs)));
        hideLoading();
        hideError();
        int seekTarget = 0;
        if (resumeSeekMs > 500 && (durationMs == 0 || resumeSeekMs < durationMs - 1000)) seekTarget = (int) resumeSeekMs;
        resumeSeekMs = 0;
        if (seekTarget > 0) {
            try {
                mp.seekTo(seekTarget);
                danmakuView.seekTo(seekTarget);
            } catch (Exception ignored) {
            }
        }
        if (wantPlaying) {
            try {
                mp.start();
            } catch (Exception ignored) {
            }
            applySpeed();
        }
        timeTotal.setText(Ui.fmtTime(durationMs));
        if (playBtn != null) playBtn.setPlaying(wantPlaying);
        ui.removeCallbacks(ticker);
        ui.postDelayed(ticker, 200);
    }

    private void onPlayerCompletion() {
        prepared = false;
        if (epIndex + 1 < eps.size()) loadEpisode(epIndex + 1);
        else {
            wantPlaying = false;
        if (playBtn != null) playBtn.setPlaying(false);
            Ui.toast(this, "已播放完毕");
        }
    }

    private void handlePlaybackError(String why) {
        prepared = false;
        hideLoading();
        if (!maccms && lineOptions != null && !lineOptions.isEmpty()) {
            Models.LineOption next = nextUntried();
            if (next != null) {
                Ui.toast(this, "线路播放失败，自动切换：" + next.label);
                switchToLine(next);
                return;
            }
        }
        showError(why);
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            try {
                if (prepared && mp != null) {
                    int pos = mp.getCurrentPosition();
                    boolean playing = mp.isPlaying();
                    if (!dragging) seekBar.setProgress(Math.max(0, pos));
                    timeNow.setText(Ui.fmtTime(pos));
                    if (durationMs > 0) timeTotal.setText(Ui.fmtTime(durationMs));
                    danmakuView.setPlayback(pos, playing);
                    if (playBtn != null) playBtn.setPlaying(playing);
                }
            } catch (Exception ignored) {
            }
            ui.postDelayed(this, 200);
        }
    };

    private void togglePlay() {
        if (!prepared || mp == null) {
            if (currentUrl != null) startPlaybackUi(currentUrl);
            return;
        }
        try {
            if (mp.isPlaying()) {
                mp.pause();
                wantPlaying = false;
            } else {
                if (durationMs > 0 && mp.getCurrentPosition() >= durationMs - 300) {
                    mp.seekTo(0);
                    danmakuView.seekTo(0);
                }
                wantPlaying = true;
                mp.start();
                applySpeed();
            }
            if (playBtn != null) playBtn.setPlaying(mp.isPlaying());
        } catch (Exception e) {
            Ui.toast(this, "操作失败：" + msg(e));
        }
    }

    private void applySpeed() {
        if (mp == null) return;
        float s = SPEEDS[speedIdx];
        try {
            PlaybackParams pp = mp.getPlaybackParams();
            if (pp == null) pp = new PlaybackParams();
            pp.setSpeed(s).setPitch(1f);
            mp.setPlaybackParams(pp);
        } catch (Exception e) {
            if (s != 1.0f) Ui.toast(this, "当前设备不支持此倍速");
        }
    }

    private void applySpeedValue(float s) {
        if (mp == null) return;
        try {
            PlaybackParams pp = mp.getPlaybackParams();
            if (pp == null) pp = new PlaybackParams();
            pp.setSpeed(s).setPitch(1f);
            mp.setPlaybackParams(pp);
        } catch (Exception ignored) {
        }
    }

    private void seekBy(long delta) {
        if (!prepared || mp == null) return;
        try {
            long cur = mp.getCurrentPosition();
            long np = cur + delta;
            if (np < 0) np = 0;
            if (durationMs > 0 && np > durationMs) np = durationMs;
            mp.seekTo((int) np);
            danmakuView.seekTo(np);
            timeNow.setText(Ui.fmtTime(np));
        } catch (Exception ignored) {
        }
    }

    private void nextEpisode() {
        if (epIndex + 1 >= eps.size()) {
            Ui.toast(this, "已经是最后一集");
            return;
        }
        loadEpisode(epIndex + 1);
    }

    private void prevEpisode() {
        if (epIndex - 1 < 0) {
            Ui.toast(this, "已经是第一集");
            return;
        }
        loadEpisode(epIndex - 1);
    }

    // ---------------------------------------------------------------- line switching

    private void switchMaccmsLine(int idx) {
        if (linesArr == null || idx < 0 || idx >= linesArr.length()) return;
        lineIndex = idx;
        List<Models.Episode> newEps = episodeListOfLine(linesArr, idx);
        if (newEps.isEmpty()) {
            Ui.toast(this, "这个线路没有可用的剧集");
            return;
        }
        eps = newEps;
        if (epIndex >= eps.size()) epIndex = eps.size() - 1;
        if (epIndex < 0) epIndex = 0;
        loadEpisode(epIndex);
    }

    private void switchToLine(final Models.LineOption o) {
        hideError();
        showLoading("正在切换线路…");
        final int my = ++session;
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    final String url = resolveUrl(o);
                    final String prov = o.providerId;
                    final String lid = o.id;
                    final List<Models.LineOption> opts = lineOptions;
                    if (opts != null) markSelected(opts, o);
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || my != session) return;
                            currentProvider = prov;
                            currentLineId = lid;
                            triedIds.add(lid);
                            if (prov != null && !prov.isEmpty()) Prefs.setProviderPref(PlayerActivity.this, host, prov);
                            refreshTabContent();
                            if (drawer != null && drawer.getVisibility() == View.VISIBLE) {
                                drawerContentHost.removeAllViews();
                                drawerContentHost.addView(buildGridView(drawerTab, true));
                            }
                            startPlaybackUi(url);
                        }
                    });
                } catch (final Exception e) {
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || my != session) return;
                            hideLoading();
                            showError("线路「" + o.label + "」不可用：" + msg(e));
                        }
                    });
                }
            }
        });
    }

    // ---------------------------------------------------------------- danmaku settings

    private interface SliderListener {
        void onChange(int progress);
    }

    private void showDanmakuSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 24), Ui.dp(this, 8));

        final CheckBox enableCb = new CheckBox(this);
        enableCb.setText("显示弹幕");
        enableCb.setTextSize(15f);
        enableCb.setTextColor(Ui.TEXT);
        enableCb.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        enableCb.setChecked(danmakuOn);
        enableCb.setOnCheckedChangeListener((buttonView, isChecked) -> {
            danmakuOn = isChecked;
            Prefs.setDanmakuEnabled(PlayerActivity.this, isChecked);
            danmakuView.setDanmakuEnabled(isChecked);
            refreshDanmakuButtons();
        });
        panel.addView(enableCb);

        final float[] area = {Prefs.getDanmakuArea(this)};
        final float[] font = {Prefs.getDanmakuFont(this)};
        final float[] opacity = {Prefs.getDanmakuOpacity(this)};

        panel.addView(sliderRow("显示区域", 90, (int) (area[0] * 100 - 10), (p) -> {
            area[0] = (p + 10) / 100f;
            Prefs.setDanmakuArea(PlayerActivity.this, area[0]);
            danmakuView.setAreaRatio(area[0]);
        }));
        panel.addView(sliderRow("字体大小", 150, (int) (font[0] * 100 - 50), (p) -> {
            font[0] = (p + 50) / 100f;
            Prefs.setDanmakuFont(PlayerActivity.this, font[0]);
            danmakuView.setFontScale(font[0]);
        }));
        panel.addView(sliderRow("透明度", 90, (int) (opacity[0] * 100 - 10), (p) -> {
            opacity[0] = (p + 10) / 100f;
            Prefs.setDanmakuOpacity(PlayerActivity.this, opacity[0]);
            danmakuView.setOpacity(opacity[0]);
        }));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("弹幕设置")
                .setView(panel)
                .setPositiveButton("完成", null)
                .show();
        if (dialog.getWindow() != null) {
            int max = Math.min(Ui.dp(this, 340), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 40));
            dialog.getWindow().setLayout(max, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private LinearLayout sliderRow(String title, int max, int progress, final SliderListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(this, 14);
        box.setLayoutParams(blp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = Ui.tv(this, title, 14f, Ui.TEXT, false);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView value = Ui.tv(this, progress + "%", 14f, Ui.ACCENT, true);
        row.addView(value);
        box.addView(row);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(progress);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                value.setText(p + "%");
                if (fromUser) listener.onChange(p);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        box.addView(sb);
        return box;
    }

    private void loadDanmaku(final Models.Episode ep) {
        danmakuView.clearAll();
        if (maccms || ep == null || ep.id == null || ep.id.isEmpty()) return;
        final int my = ++danSession;
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject srcJ = zj.danmakuSource(ep.id);
                    if (!"ready".equals(srcJ.optString("status", ""))) return;
                    String manifestUrl = srcJ.optString("manifestUrl", "");
                    if (manifestUrl.isEmpty()) return;
                    byte[] mbytes = Http.bytes(manifestUrl, zj.extHeaders(), 15000);
                    JSONObject manifest = new JSONObject(new String(mbytes, StandardCharsets.UTF_8));
                    JSONArray segs = manifest.optJSONArray("segments");
                    if (segs == null) return;
                    List<Models.DanmakuItem> all = new ArrayList<>();
                    for (int i = 0; i < segs.length(); i++) {
                        if (my != danSession) return;
                        JSONObject seg = segs.optJSONObject(i);
                        if (seg == null) continue;
                        String su = seg.optString("url", "");
                        if (su.isEmpty()) continue;
                        String abs = new URL(new URL(manifestUrl), su).toString();
                        byte[] raw = Http.bytes(abs, zj.extHeaders(), 20000);
                        JSONObject sj = new JSONObject(new String(raw, StandardCharsets.UTF_8));
                        JSONArray its = sj.optJSONArray("items");
                        if (its == null) continue;
                        for (int k = 0; k < its.length(); k++) {
                            Models.DanmakuItem di = Models.parseDanmakuTuple(its.optJSONArray(k));
                            if (di != null) all.add(di);
                        }
                    }
                    if (all.isEmpty() || my != danSession) return;
                    Models.sortDanmaku(all);
                    final List<Models.DanmakuItem> fall = all;
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || my != danSession) return;
                            danmakuView.setItems(fall);
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        });
    }

    // ---------------------------------------------------------------- history

    private void recordHistory() {
        if (eps.isEmpty()) return;
        long pos = 0;
        try {
            if (prepared && mp != null) pos = Math.max(0, mp.getCurrentPosition());
        } catch (Exception ignored) {
        }
        if (pos < 1500) return;
        Models.Episode ep = eps.get(epIndex);
        JSONObject o = new JSONObject();
        try {
            o.put("sourceId", sourceId);
            o.put("movieId", variantId);
            o.put("title", movieTitle);
            o.put("poster", initPoster);
            o.put("epTitle", ep == null ? "" : ep.title);
            o.put("epIndex", epIndex);
            o.put("positionMs", pos);
            o.put("durationMs", durationMs);
            o.put("ts", System.currentTimeMillis());
        } catch (Exception ignored) {
        }
        Prefs.addHistory(this, o);
    }

    // ---------------------------------------------------------------- TextureView.SurfaceTextureListener

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        releaseSurface();
        surface = new Surface(st);
        surfaceReady = true;
        if (mp != null && prepared) {
            try {
                mp.setSurface(surface); // rebind only: keep playing, no re-prepare / re-buffer
                needSurfaceRebind = false;
            } catch (Exception ignored) {
                needSurfaceRebind = true;
            }
        }
        if (pendingUrl != null) {
            String u = pendingUrl;
            pendingUrl = null;
            openWithUrl(u);
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        surfaceReady = false;
        needSurfaceRebind = true;
        // Do NOT reset the MediaPlayer here: rotating must not reload the video.
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }

    // ---------------------------------------------------------------- custom texture view

    /** White play/pause icon drawn on canvas; avoids the emoji-coloured ⏸ glyph. */
    public static class PlayPauseView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean playing = false;

        public PlayPauseView(Context context) {
            super(context);
            paint.setColor(0xFFFFFFFF);
            paint.setStyle(Paint.Style.FILL);
        }

        public void setPlaying(boolean p) {
            if (playing == p) return;
            playing = p;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            float d = getResources().getDisplayMetrics().density;
            int defW = (int) (d * 34), defH = (int) (d * 34);
            int wm = MeasureSpec.getMode(widthMeasureSpec), hm = MeasureSpec.getMode(heightMeasureSpec);
            int w = wm == MeasureSpec.EXACTLY ? MeasureSpec.getSize(widthMeasureSpec)
                    : (wm == MeasureSpec.AT_MOST ? Math.min(defW, MeasureSpec.getSize(widthMeasureSpec)) : defW);
            int h = hm == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightMeasureSpec)
                    : (hm == MeasureSpec.AT_MOST ? Math.min(defH, MeasureSpec.getSize(heightMeasureSpec)) : defH);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float s = Math.min(w, h) * 0.24f;
            if (playing) {
                float barW = s * 0.55f, gap = s * 0.42f;
                canvas.drawRect(cx - gap - barW, cy - s, cx - gap, cy + s, paint);
                canvas.drawRect(cx + gap, cy - s, cx + gap + barW, cy + s, paint);
            } else {
                Path p = new Path();
                p.moveTo(cx - s * 0.8f, cy - s);
                p.lineTo(cx + s * 0.95f, cy);
                p.lineTo(cx - s * 0.8f, cy + s);
                p.close();
                canvas.drawPath(p, paint);
            }
        }
    }

    /** White "next episode" icon (two triangles + a bar), same size spec as PlayPauseView. */
    public static class NextIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public NextIconView(Context context) {
            super(context);
            paint.setColor(0xFFFFFFFF);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            float d = getResources().getDisplayMetrics().density;
            int defW = (int) (d * 34), defH = (int) (d * 34);
            int wm = MeasureSpec.getMode(widthMeasureSpec), hm = MeasureSpec.getMode(heightMeasureSpec);
            int w = wm == MeasureSpec.EXACTLY ? MeasureSpec.getSize(widthMeasureSpec)
                    : (wm == MeasureSpec.AT_MOST ? Math.min(defW, MeasureSpec.getSize(widthMeasureSpec)) : defW);
            int h = hm == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightMeasureSpec)
                    : (hm == MeasureSpec.AT_MOST ? Math.min(defH, MeasureSpec.getSize(heightMeasureSpec)) : defH);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float s = Math.min(w, h) * 0.24f;
            canvas.drawRect(cx + s * 0.72f, cy - s, cx + s * 0.95f, cy + s, paint);
            for (int i = 0; i < 2; i++) {
                float off = -s * 0.95f + i * s * 0.85f;
                Path p = new Path();
                p.moveTo(cx + off, cy - s);
                p.lineTo(cx + off + s * 0.8f, cy);
                p.lineTo(cx + off, cy + s);
                p.close();
                canvas.drawPath(p, paint);
            }
        }
    }

    public static class VideoTextureView extends TextureView {
        private float ratio = 16f / 9f;
        private boolean fill = false;
        private float scale = 1.0f;

        public VideoTextureView(Context context) {
            super(context);
        }

        public void setFill(boolean f) {
            fill = f;
            requestLayout();
        }

        public void setScale(float s) {
            scale = s > 0.5f && s <= 1.0f ? s : 1.0f;
            requestLayout();
        }

        public void setRatio(float r) {
            if (r > 0.1f && r < 10f) {
                ratio = r;
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            if (fill) {
                setMeasuredDimension(w, h);
                return;
            }
            int fw, fh;
            if (w <= 0 || h <= 0) {
                fw = w;
                fh = h;
            } else {
                int aw = Math.round(w * scale), ah = Math.round(h * scale);
                if ((float) aw / (float) ah > ratio) {
                    fh = ah;
                    fw = Math.round(ah * ratio);
                } else {
                    fw = aw;
                    fh = Math.round(aw / ratio);
                }
            }
            setMeasuredDimension(fw, fh);
        }
    }
}
