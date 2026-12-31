package com.zhaoju.player;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Low-level HTTP helper on top of HttpURLConnection (gzip aware, cookie output). */
public class Http {
    public static class Resp {
        public int code = -1;
        public String body = "";
        public Exception error;
        public List<String> setCookies = new ArrayList<>();

        public boolean ok() {
            return code >= 200 && code < 300;
        }

        public String errorText() {
            String msg = body == null ? "" : body.trim();
            try {
                JSONObject o = new JSONObject(msg);
                String m = o.optString("message", "");
                if (m.isEmpty()) m = o.optString("error", "");
                if (m.isEmpty()) m = o.optString("msg", "");
                if (m.isEmpty()) m = o.optString("detail", "");
                if (!m.isEmpty()) return m;
            } catch (Exception ignored) {
            }
            if (msg.startsWith("<")) msg = "";
            if (error != null && msg.isEmpty()) return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            if (msg.length() > 300) msg = msg.substring(0, 300);
            return msg.isEmpty() ? ("HTTP " + code) : msg;
        }
    }

    private static boolean hasHeader(Map<String, String> h, String name) {
        if (h == null) return false;
        for (String k : h.keySet()) if (k.equalsIgnoreCase(name)) return true;
        return false;
    }

    private static byte[] readAll(InputStream is) throws IOException {
        if (is == null) return new byte[0];
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return bos.toByteArray();
    }

    private static byte[] decodeMaybeGzip(byte[] raw, String contentEncoding) throws IOException {
        boolean headerGzip = contentEncoding != null && contentEncoding.toLowerCase().contains("gzip");
        boolean magicGzip = raw.length >= 2 && (raw[0] & 0xFF) == 0x1F && (raw[1] & 0xFF) == 0x8B;
        if (!headerGzip && !magicGzip) return raw;
        if (magicGzip) {
            GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(raw));
            return readAll(gz);
        }
        // header says gzip but body is already plain (some proxies decode transparently)
        return raw;
    }

    public static Resp request(String method, String url, Map<String, String> headers, String body, int timeoutMs) {
        Resp out = new Resp();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(Math.min(timeoutMs, 15000));
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept-Encoding", "gzip");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getValue() != null) conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            byte[] payload = body == null ? null : body.getBytes(StandardCharsets.UTF_8);
            if (payload != null) {
                conn.setDoOutput(true);
                if (!hasHeader(headers, "Content-Type")) conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(payload.length);
                java.io.OutputStream os = conn.getOutputStream();
                os.write(payload);
                os.flush();
                os.close();
            }
            out.code = conn.getResponseCode();
            Map<String, List<String>> hf = conn.getHeaderFields();
            if (hf != null) {
                for (Map.Entry<String, List<String>> e : hf.entrySet()) {
                    if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie") && e.getValue() != null) {
                        out.setCookies.addAll(e.getValue());
                    }
                }
            }
            InputStream is = out.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            byte[] raw = readAll(is);
            raw = decodeMaybeGzip(raw, conn.getHeaderField("Content-Encoding"));
            out.body = new String(raw, StandardCharsets.UTF_8);
        } catch (Exception e) {
            out.error = e;
            if (out.body == null) out.body = "";
        } finally {
            if (conn != null) conn.disconnect();
        }
        return out;
    }

    /** Fetch raw bytes (manifest / danmaku segments), transparently handling gzip. */
    public static byte[] bytes(String url, Map<String, String> headers, int timeoutMs) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(Math.min(timeoutMs, 15000));
            conn.setReadTimeout(timeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept-Encoding", "gzip");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if (e.getValue() != null) conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (code < 200 || code >= 300) {
                if (is != null) is.close();
                throw new IOException("HTTP " + code);
            }
            byte[] raw = readAll(is);
            return decodeMaybeGzip(raw, conn.getHeaderField("Content-Encoding"));
        } finally {
            conn.disconnect();
        }
    }

    public static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }
}
