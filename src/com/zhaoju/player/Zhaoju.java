package com.zhaoju.player;

import android.content.Context;
import android.net.Uri;

import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Client for zhaoju1.com's public web API. Mirrors the same signed headers the
 * official web frontend sends (client identity + HMAC signature + site host)
 * and keeps the session cookie (ai_movie_session) per host.
 */
public class Zhaoju {
    private static final String SIGN_SECRET = "8f18c8e472a9fefbab7108f5c447f69b48a4b5d34f662ed83163167fc10fb3b8";
    private static final String CLIENT_NAME = "movie-search-frontend";
    private static final String CLIENT_VERSION = "1.0.0";
    private static final String BUILD_VERSION = "zhaoju-ai-v2026.12.30.1-fca53a41b-fca53a41b6be-web";
    private static final String PROTOCOL_VERSION = "2026-07-05.library-v2.playback-v1";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    private final Context ctx;
    private final Models.Source src;
    private final String base;
    private final String host;
    private final SecureRandom random = new SecureRandom();

    public Zhaoju(Context c, Models.Source s) {
        this.ctx = c.getApplicationContext();
        this.src = s;
        this.base = trimSlash(s.base);
        String h = Uri.parse(this.base).getHost();
        this.host = h == null ? "" : h;
    }

    public String host() {
        return host;
    }

    public String base() {
        return base;
    }

    public static String userAgent() {
        return UA;
    }

    public Map<String, String> extHeaders() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("User-Agent", UA);
        h.put("Referer", base + "/");
        h.put("Accept", "*/*");
        return h;
    }

    private static String trimSlash(String s) {
        if (s == null) return "";
        s = s.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x & 0xFF));
        return sb.toString();
    }

    private String nonce() {
        byte[] b = new byte[16];
        random.nextBytes(b);
        return hex(b);
    }

    private String sign(String method, String pathWithQuery, String ts, String nonce) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SIGN_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String msg = method.toUpperCase() + "\n" + pathWithQuery + "\n" + ts + "\n" + nonce;
            return hex(mac.doFinal(msg.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return "";
        }
    }

    private Map<String, String> headers(String method, String pathWithQuery, boolean jsonBody) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Accept", "application/json");
        h.put("Accept-Language", "zh-CN,zh;q=0.9");
        h.put("User-Agent", UA);
        h.put("Origin", base);
        h.put("Referer", base + "/");
        String ts = String.valueOf(System.currentTimeMillis());
        String nc = nonce();
        h.put("X-AI-Movie-Site-Host", host);
        h.put("x-ai-movie-timestamp", ts);
        h.put("x-ai-movie-nonce", nc);
        h.put("x-ai-movie-signature", sign(method, pathWithQuery, ts, nc));
        h.put("x-ai-movie-client-name", CLIENT_NAME);
        h.put("x-ai-movie-client-version", CLIENT_VERSION);
        h.put("x-ai-movie-build-version", BUILD_VERSION);
        h.put("x-ai-movie-protocol-version", PROTOCOL_VERSION);
        if (jsonBody) h.put("Content-Type", "application/json; charset=utf-8");
        String cookie = Prefs.getCookie(ctx, host);
        if (cookie != null && !cookie.isEmpty()) h.put("Cookie", cookie);
        return h;
    }

    private static Map<String, String> parseCookieHeader(String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        if (raw == null) return map;
        for (String part : raw.split(";")) {
            int idx = part.indexOf('=');
            if (idx <= 0) continue;
            map.put(part.substring(0, idx).trim(), part.substring(idx + 1).trim());
        }
        return map;
    }

    private void applyCookies(List<String> setCookies) {
        if (setCookies == null || setCookies.isEmpty()) return;
        Map<String, String> map = parseCookieHeader(Prefs.getCookie(ctx, host));
        boolean changed = false;
        for (String sc : setCookies) {
            if (sc == null || sc.isEmpty()) continue;
            String first = sc.split(";", 2)[0];
            int idx = first.indexOf('=');
            if (idx <= 0) continue;
            String name = first.substring(0, idx).trim();
            String val = first.substring(idx + 1).trim();
            String lower = sc.toLowerCase();
            boolean expired = val.isEmpty() || lower.contains("max-age=0") || lower.contains("expires=thu, 01 jan 1970");
            if (expired) {
                if (map.remove(name) != null) changed = true;
            } else {
                map.put(name, val);
                changed = true;
            }
        }
        if (changed) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : map.entrySet()) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(e.getKey()).append("=").append(e.getValue());
            }
            Prefs.setCookie(ctx, host, sb.toString());
        }
    }

    private Http.Resp raw(String method, String pathWithQuery, String body) {
        Map<String, String> h = headers(method, pathWithQuery, body != null);
        Http.Resp r = Http.request(method, base + pathWithQuery, h, body, 30000);
        applyCookies(r.setCookies);
        return r;
    }

    private JSONObject expect(Http.Resp r) throws IOException {
        if (!r.ok()) throw new IOException(r.errorText());
        String b = r.body == null ? "" : r.body.trim();
        if (b.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(b);
        } catch (Exception e) {
            throw new IOException("返回数据格式异常");
        }
    }

    public synchronized void ensureAnonymous() {
        String cookie = Prefs.getCookie(ctx, host);
        if (cookie != null && cookie.contains("ai_movie_session=")) return;
        try {
            JSONObject body = new JSONObject();
            body.put("anonymous_id", Prefs.anonymousId(ctx, host));
            Http.Resp r = raw("POST", "/v1/users/anonymous", body.toString());
            if (!r.ok()) throw new IOException(r.errorText());
        } catch (Exception e) {
            // Keep the original error for the next real call; anonymous failures surface there.
        }
    }

    public void renewAnonymous() {
        Prefs.clearCookie(ctx, host);
        ensureAnonymous();
    }

    public JSONObject me() throws IOException {
        ensureAnonymous();
        return expect(raw("GET", "/v1/users/me", null));
    }

    public JSONObject login(String account, String password) throws IOException {
        ensureAnonymous();
        try {
            JSONObject body = new JSONObject();
            body.put("account", account);
            body.put("password", password);
            JSONObject res = expect(raw("POST", "/v1/users/password/login", body.toString()));
            JSONObject u = me();
            if (!u.optBoolean("authenticated", false)) {
                String dn = u.optString("display_name", "");
                if (dn.isEmpty()) throw new IOException("登录成功但会话尚未生效，请重试");
            }
            return u;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? "登录失败" : e.getMessage());
        }
    }

    public void logout() throws IOException {
        Http.Resp r = raw("POST", "/v1/users/logout", "{}");
        if (!r.ok()) throw new IOException(r.errorText());
        Prefs.clearUser(ctx, host);
        // After logout the server session is revoked; start a fresh anonymous session.
        Prefs.clearCookie(ctx, host);
        ensureAnonymous();
    }

    /** Fetch a registration captcha: { challenge_id, image_svg, expires_at }. */
    public JSONObject captcha() throws IOException {
        ensureAnonymous();
        return expect(raw("POST", "/v1/users/captcha", "{}"));
    }

    /** Register a new account. On success the server sets the session cookie (auto sign-in). */
    public JSONObject register(String account, String password, String challengeId, String answer) throws IOException {
        ensureAnonymous();
        JSONObject body = new JSONObject();
        try {
            body.put("account", account);
            body.put("password", password);
            JSONObject cap = new JSONObject();
            cap.put("challenge_id", challengeId == null ? "" : challengeId);
            cap.put("answer", answer == null ? "" : answer.trim());
            body.put("captcha", cap);
        } catch (Exception e) {
            throw new IOException(e.getMessage() == null ? "注册请求构造失败" : e.getMessage());
        }
        JSONObject res = expect(raw("POST", "/v1/users/password/register", body.toString()));
        // After a successful register the site auto-authenticates: refresh the profile.
        JSONObject u = me();
        if (u != null && u.optBoolean("authenticated", false)) {
            return u;
        }
        return res;
    }

    public JSONObject feedHome(int sections, int cards) throws IOException {
        ensureAnonymous();
        String path = "/v1/feed/home?scope=public&mode=preview&sections=" + sections + "&cards=" + cards;
        return expect(raw("GET", path, null));
    }

    public JSONObject browse(Map<String, String> params) throws IOException {
        ensureAnonymous();
        StringBuilder sb = new StringBuilder("/v1/browse/catalog");
        boolean first = true;
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            sb.append(first ? "?" : "&");
            first = false;
            sb.append(Http.enc(e.getKey())).append("=").append(Http.enc(e.getValue()));
        }
        return expect(raw("GET", sb.toString(), null));
    }

    public JSONObject suggest(String q) throws IOException {
        ensureAnonymous();
        String path;
        if (q == null || q.trim().isEmpty()) {
            path = "/v1/suggest?q=&mode=home&scope=public&limit=12";
        } else {
            path = "/v1/suggest?q=" + Http.enc(q.trim()) + "&mode=thread&limit=10";
        }
        return expect(raw("GET", path, null));
    }

    public JSONObject catalog(String id) throws IOException {
        ensureAnonymous();
        return expect(raw("GET", "/v1/catalog/" + Http.enc(id) + "?episodes=window&episode_limit=1", null));
    }

    public JSONObject episodes(String id, int limit) throws IOException {
        ensureAnonymous();
        return expect(raw("GET", "/v1/catalog/" + Http.enc(id) + "/episodes?offset=0&limit=" + limit, null));
    }

    public JSONObject resolve(String episodeToken) throws IOException {
        ensureAnonymous();
        return expect(raw("GET", "/v1/playback/resolve/" + Http.enc(episodeToken) + "?view=compact", null));
    }

    public JSONObject resolveLine(String ticket) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("ticket", ticket);
        } catch (Exception ignored) {
        }
        return expect(raw("POST", "/v1/playback/resolve-line?view=compact", body.toString()));
    }

    public JSONObject danmakuSource(String episodeId) throws IOException {
        ensureAnonymous();
        return expect(raw("GET", "/v1/danmuku/episodes/" + Http.enc(episodeId) + "/source", null));
    }

    public JSONObject danmakuSend(String episodeId, JSONObject payload) throws IOException {
        return expect(raw("POST", "/v1/danmuku/episodes/" + Http.enc(episodeId) + "/items", payload.toString()));
    }
}
