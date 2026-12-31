package com.zhaoju.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight danmaku renderer layered over the video surface.
 * Input items use the site's tuple order: [timeMs, mode, color, fontSize, content].
 * mode 1 (and others except 4/5) scroll right-to-left; 4 = bottom, 5 = top fixed.
 */
public class DanmakuView extends View {

    private static class Item {
        long timeMs;
        int mode;
        int color;
        int fontSize;
        String content;

        Item(long timeMs, int mode, int color, int fontSize, String content) {
            this.timeMs = timeMs;
            this.mode = mode;
            this.color = color;
            this.fontSize = fontSize;
            this.content = content;
        }
    }

    private static class Active {
        Item it;
        float x, y, w, size, speed;
        boolean fixed;
        long expireMs;
        int lane;
    }

    private final List<Item> items = new ArrayList<>();
    private int cursor = 0;
    private final List<Active> active = new ArrayList<>();
    private Active[] lastInLane = new Active[0];
    private int laneCount = 1;
    private float laneHeight = 40f;
    private final float density;
    private float areaRatio = 0.84f;
    private float fontScale = 1.0f;
    private float opacity = 1.0f;
    private float speedScale = 1.0f;

    private long posMs = 0;
    private long lastPos = 0;
    private long lastFrameNs = 0;
    private boolean playing = false;
    private boolean enabled = true;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            step();
            postOnAnimation(this);
        }
    };

    public DanmakuView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        fillPaint.setTypeface(Typeface.DEFAULT_BOLD);
        strokePaint.setTypeface(Typeface.DEFAULT_BOLD);
        strokePaint.setStyle(Paint.Style.STROKE);
        setClickable(true);
    }

    public void setItems(List<Models.DanmakuItem> src) {
        items.clear();
        if (src != null) {
            for (Models.DanmakuItem d : src) {
                items.add(new Item(d.timeMs, d.mode, d.color, d.fontSize, d.content));
            }
        }
        active.clear();
        for (int i = 0; i < lastInLane.length; i++) lastInLane[i] = null;
        cursor = lowerBound(posMs);
        invalidate();
    }

    public void clearAll() {
        items.clear();
        active.clear();
        cursor = 0;
        invalidate();
    }

    public void seekTo(long pos) {
        posMs = pos;
        lastPos = pos;
        active.clear();
        for (int i = 0; i < lastInLane.length; i++) lastInLane[i] = null;
        cursor = lowerBound(pos);
        invalidate();
    }

    public void setPlayback(long pos, boolean isPlaying) {
        this.posMs = pos;
        this.playing = isPlaying;
    }

    public void setDanmakuEnabled(boolean b) {
        this.enabled = b;
        invalidate();
    }

    public void setAreaRatio(float r) {
        areaRatio = r < 0.1f ? 0.1f : (r > 1.0f ? 1.0f : r);
        rebuildLanes();
        invalidate();
    }

    public void setFontScale(float s) {
        fontScale = s < 0.5f ? 0.5f : (s > 2.0f ? 2.0f : s);
        invalidate();
    }

    public void setOpacity(float o) {
        opacity = o < 0.1f ? 0.1f : (o > 1.0f ? 1.0f : o);
        invalidate();
    }

    public void setSpeedScale(float s) {
        speedScale = s < 0.5f ? 0.5f : (s > 2.0f ? 2.0f : s);
    }

    /** Immediately show a newly sent danmaku without waiting for the timeline. */
    public void addLive(Models.DanmakuItem d) {
        activeSpawn(new Item(d.timeMs, d.mode, d.color, d.fontSize, d.content), true);
    }

    private int lowerBound(long t) {
        int lo = 0, hi = items.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (items.get(mid).timeMs < t) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private void step() {
        if (getWidth() == 0 || getHeight() == 0) return;
        long now = System.nanoTime();
        float dt = lastFrameNs == 0 ? 0f : (now - lastFrameNs) / 1e9f;
        if (dt > 0.1f) dt = 0.1f;
        lastFrameNs = now;
        if (!playing) return;

        boolean spawned = false;
        if (posMs + 400 < lastPos) {
            // Big backward jump: rebuild actives from the new timeline position.
            active.clear();
            for (int i = 0; i < lastInLane.length; i++) lastInLane[i] = null;
            cursor = lowerBound(posMs);
        }
        while (cursor < items.size() && items.get(cursor).timeMs <= posMs) {
            Item it = items.get(cursor++);
            if (posMs - it.timeMs <= 5000) {
                boolean ok = activeSpawn(it, false);
                if (ok) spawned = true;
            }
        }
        if (!active.isEmpty()) {
            for (int i = active.size() - 1; i >= 0; i--) {
                Active a = active.get(i);
                if (a.fixed) {
                    if (posMs > a.expireMs) active.remove(i);
                } else {
                    a.x -= a.speed * dt;
                    if (a.x + a.w < -30) active.remove(i);
                }
            }
        }
        lastPos = posMs;
        if (enabled && (spawned || !active.isEmpty())) invalidate();
    }

    private boolean activeSpawn(Item it, boolean force) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return false;
        if (it.content == null || it.content.trim().isEmpty()) return false;
        float size = it.fontSize * h / 720f * fontScale;
        float minSize = 11f * density, maxSize = 38f * density;
        if (size < minSize) size = minSize;
        if (size > maxSize) size = maxSize;
        fillPaint.setTextSize(size);
        float tw = fillPaint.measureText(it.content);

        if (it.mode == 4 || it.mode == 5) {
            Active a = new Active();
            a.it = it;
            a.fixed = true;
            a.size = size;
            a.w = tw;
            a.x = (w - tw) / 2f;
            a.y = it.mode == 5 ? laneHeight * 0.95f : h - laneHeight * 0.55f;
            a.expireMs = (force ? posMs : it.timeMs) + 4000;
            active.add(a);
            return true;
        }

        int best = -1;
        float bestGap = -1e9f;
        for (int l = 0; l < laneCount; l++) {
            Active last = lastInLane[l];
            float edge = last == null ? -1e9f : last.x + last.w;
            float gap = w - edge;
            if (gap > bestGap) {
                bestGap = gap;
                best = l;
            }
        }
        if (!force && bestGap < 16f * density) return false;
        if (best < 0) best = 0;

        Active a = new Active();
        a.it = it;
        a.size = size;
        a.w = tw;
        a.lane = best;
        a.x = w;
        a.y = laneHeight * best + laneHeight * 0.78f;
        a.speed = (w + tw) / (5.5f / speedScale);
        if (a.speed < 80f) a.speed = 80f;
        active.add(a);
        lastInLane[best] = a;
        return true;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildLanes();
    }

    private void rebuildLanes() {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        laneHeight = 30f * density;
        laneCount = Math.max(1, (int) ((getHeight() * areaRatio) / laneHeight));
        lastInLane = new Active[laneCount];
        active.clear();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!enabled || active.isEmpty()) return;
        for (int i = 0; i < active.size(); i++) {
            Active a = active.get(i);
            float x = a.x, y = a.y;
            if (x > getWidth() || x + a.w < 0) continue;
            int color = 0xFF000000 | (a.it.color & 0xFFFFFF);
            fillPaint.setColor(color);
            fillPaint.setAlpha((int) (opacity * 255));
            fillPaint.setTextSize(a.size);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setColor(0xCC000000);
            strokePaint.setAlpha((int) (opacity * 0xCC));
            strokePaint.setTextSize(a.size);
            strokePaint.setStrokeWidth(Math.max(2f, a.size * 0.09f));
            canvas.drawText(a.it.content, x, y, strokePaint);
            canvas.drawText(a.it.content, x, y, fillPaint);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastFrameNs = 0;
        postOnAnimation(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        super.onDetachedFromWindow();
    }
}
