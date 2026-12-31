package com.zhaoju.player;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Minimal SVG-to-Bitmap renderer for the site's captcha (only <path fill d>). */
public class Svg {

    private static final Pattern PATH_TAG = Pattern.compile("<path\\b([^>]*)>");
    private static final Pattern ATTR = Pattern.compile("(\\w+)\\s*=\\s*[\"']([^\"']*)[\"']");

    private static String attr(String tagAttrs, String name) {
        Matcher m = ATTR.matcher(tagAttrs);
        while (m.find()) {
            if (m.group(1).equals(name)) return m.group(2);
        }
        return null;
    }

    public static Bitmap renderCaptcha(String svg) {
        int width = 160, height = 56;
        try {
            Matcher wm = Pattern.compile("width=[\"']?(\\d+)").matcher(svg);
            Matcher hm = Pattern.compile("height=[\"']?(\\d+)").matcher(svg);
            if (wm.find()) width = Integer.parseInt(wm.group(1));
            if (hm.find()) height = Integer.parseInt(hm.group(1));
        } catch (Exception ignored) {
        }
        if (width <= 0 || height <= 0) {
            width = 160;
            height = 56;
        }
        int scale = 3;
        Bitmap bmp = Bitmap.createBitmap(width * scale, height * scale, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.scale(scale, scale);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        Matcher pm = PATH_TAG.matcher(svg);
        while (pm.find()) {
            String attrs = pm.group(1);
            String fill = attr(attrs, "fill");
            String d = attr(attrs, "d");
            if (d == null || d.isEmpty()) continue;
            Path path = pathFromD(d);
            if (fill == null || fill.isEmpty() || "none".equalsIgnoreCase(fill)) {
                paint.setColor(0xFF222222);
            } else {
                try {
                    paint.setColor(Color.parseColor(fill));
                } catch (Exception e) {
                    paint.setColor(0xFF222222);
                }
            }
            canvas.drawPath(path, paint);
        }
        return bmp;
    }

    public static Path pathFromD(String d) {
        Path path = new Path();
        if (d == null || d.isEmpty()) return path;
        List<Object> toks = new ArrayList<>();
        Matcher m = Pattern.compile("[a-zA-Z]|[-+]?(?:[0-9]*\\.)?[0-9]+(?:[eE][-+]?[0-9]+)?").matcher(d);
        while (m.find()) {
            String t = m.group();
            if (t.length() == 1 && Character.isLetter(t.charAt(0))) toks.add(Character.valueOf(t.charAt(0)));
            else toks.add(Float.valueOf(t));
        }
        int i = 0;
        char cmd = 'M';
        float cx = 0, cy = 0, sx = 0, sy = 0;
        while (i < toks.size()) {
            Object o = toks.get(i);
            if (o instanceof Character) {
                cmd = ((Character) o).charValue();
                i++;
                continue;
            }
            switch (cmd) {
                case 'M':
                case 'm': {
                    if (i + 1 >= toks.size()) return path;
                    float nx = ((Number) toks.get(i)).floatValue();
                    float ny = ((Number) toks.get(i + 1)).floatValue();
                    if (cmd == 'm') {
                        nx += cx;
                        ny += cy;
                    }
                    path.moveTo(nx, ny);
                    cx = sx = nx;
                    cy = sy = ny;
                    i += 2;
                    cmd = (cmd == 'M') ? 'L' : 'l';
                    break;
                }
                case 'L':
                case 'l': {
                    if (i + 1 >= toks.size()) return path;
                    float nx = ((Number) toks.get(i)).floatValue();
                    float ny = ((Number) toks.get(i + 1)).floatValue();
                    if (cmd == 'l') {
                        nx += cx;
                        ny += cy;
                    }
                    path.lineTo(nx, ny);
                    cx = nx;
                    cy = ny;
                    i += 2;
                    break;
                }
                case 'Q':
                case 'q': {
                    if (i + 3 >= toks.size()) return path;
                    float qx = ((Number) toks.get(i)).floatValue();
                    float qy = ((Number) toks.get(i + 1)).floatValue();
                    float nx = ((Number) toks.get(i + 2)).floatValue();
                    float ny = ((Number) toks.get(i + 3)).floatValue();
                    if (cmd == 'q') {
                        qx += cx;
                        qy += cy;
                        nx += cx;
                        ny += cy;
                    }
                    path.quadTo(qx, qy, nx, ny);
                    cx = nx;
                    cy = ny;
                    i += 4;
                    break;
                }
                case 'Z':
                case 'z': {
                    path.close();
                    cx = sx;
                    cy = sy;
                    i++;
                    break;
                }
                default:
                    i++;
            }
        }
        return path;
    }
}
