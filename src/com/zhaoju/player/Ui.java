package com.zhaoju.player;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Small programmatic-UI helper set (dark theme mirroring the site's #151618 look). */
public class Ui {
    public static final int BG = 0xFF151618;
    public static final int SURFACE = 0xFF1D1F23;
    public static final int SURFACE2 = 0xFF26292E;
    public static final int SURFACE3 = 0xFF30343A;
    public static final int ACCENT = 0xFFFB7299;      // bilibili pink
    public static final int ACCENT_DARK = 0xFFFFFFFF; // text on pink
    public static final int TEXT = 0xFFF3F4F6;
    public static final int TEXT2 = 0xFF9CA3AF;
    public static final int TEXT3 = 0xFF6B7280;
    public static final int RED = 0xFFF87171;
    public static final int BLACK = 0xFF000000;

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static int sp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable roundStroke(int color, int strokeColor, int strokeWidthPx, float radiusPx) {
        GradientDrawable g = round(color, radiusPx);
        g.setStroke(strokeWidthPx, strokeColor);
        return g;
    }

    public static TextView tv(Context c, String text, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView chip(Context c, String text, boolean selected) {
        TextView t = tv(c, text, 13f, selected ? ACCENT_DARK : TEXT2, selected);
        t.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        t.setBackground(selected ? round(ACCENT, dp(c, 18)) : round(SURFACE2, dp(c, 18)));
        return t;
    }

    public static TextView button(Context c, String text, int bgColor, int textColor) {
        TextView t = tv(c, text, 14f, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        t.setBackground(round(bgColor, dp(c, 10)));
        return t;
    }

    public static LinearLayout topBar(Context c, String title, View.OnClickListener back) {
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BG);
        bar.setPadding(dp(c, 6), dp(c, 8), dp(c, 12), dp(c, 8));
        if (back != null) {
            TextView b = tv(c, "‹", 30f, TEXT, false);
            b.setPadding(dp(c, 12), 0, dp(c, 12), dp(c, 2));
            b.setOnClickListener(back);
            bar.addView(b);
        }
        TextView t = tv(c, title, 18f, TEXT, true);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(c, 4), 0, 0, 0);
        bar.addView(t, lp);
        return bar;
    }

    public static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }

    public static String fmtTime(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return String.format("%d:%02d:%02d", h, m, sec);
        return String.format("%02d:%02d", m, sec);
    }
}
