package com.zhaoju.player;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Persistent local state: sources, cookies, login info, search history. */
public class Prefs {
    private static final String FILE = "zhaoju_player";

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // ---------------- sources ----------------

    public static synchronized List<Models.Source> getSources(Context c) {
        List<Models.Source> out = new ArrayList<>();
        String raw = sp(c).getString("sources", null);
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) out.add(Models.Source.from(o));
                }
            } catch (Exception ignored) {
            }
        }
        boolean hasBuiltin = false;
        for (Models.Source s : out) if ("zhaoju".equals(s.id)) hasBuiltin = true;
        if (!hasBuiltin) out.add(0, Models.Source.builtin());
        boolean dirty = raw == null || !hasBuiltin;
        if (!sp(c).getBoolean("sources_v2", false)) {
            boolean hasSample = false;
            for (Models.Source s : out) if ("zuida".equals(s.id)) hasSample = true;
            if (!hasSample) {
                out.add(Models.Source.zuida());
                dirty = true;
            }
            sp(c).edit().putBoolean("sources_v2", true).apply();
        }
        if (dirty) saveSources(c, out);
        return out;
    }

    public static synchronized void saveSources(Context c, List<Models.Source> list) {
        JSONArray arr = new JSONArray();
        for (Models.Source s : list) arr.put(s.toJson());
        sp(c).edit().putString("sources", arr.toString()).apply();
    }

    public static synchronized Models.Source getActiveSource(Context c) {
        List<Models.Source> all = getSources(c);
        String id = sp(c).getString("active_source", "zhaoju");
        for (Models.Source s : all) if (s.id.equals(id)) return s;
        return all.get(0);
    }

    public static synchronized Models.Source findSource(Context c, String id) {
        for (Models.Source s : getSources(c)) if (s.id.equals(id)) return s;
        return Models.Source.builtin();
    }

    public static void setActiveSourceId(Context c, String id) {
        sp(c).edit().putString("active_source", id).apply();
    }

    // ---------------- cookies ----------------

    public static String getCookie(Context c, String host) {
        return sp(c).getString("cookie_" + host, "");
    }

    public static void setCookie(Context c, String host, String value) {
        sp(c).edit().putString("cookie_" + host, value).apply();
    }

    public static void clearCookie(Context c, String host) {
        sp(c).edit().remove("cookie_" + host).apply();
    }

    public static String anonymousId(Context c, String host) {
        String key = "anon_" + host;
        String v = sp(c).getString(key, null);
        if (v == null || v.isEmpty()) {
            v = "web_" + UUID.randomUUID().toString();
            sp(c).edit().putString(key, v).apply();
        }
        return v;
    }

    // ---------------- user (per host) ----------------

    public static JSONObject getUser(Context c, String host) {
        String raw = sp(c).getString("user_" + host, null);
        if (raw == null) return null;
        try {
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    public static void setUser(Context c, String host, JSONObject o) {
        sp(c).edit().putString("user_" + host, o.toString()).apply();
    }

    public static void clearUser(Context c, String host) {
        sp(c).edit().remove("user_" + host).apply();
    }

    public static boolean isLoggedIn(Context c, String host) {
        JSONObject u = getUser(c, host);
        if (u == null) return false;
        return u.optBoolean("authenticated", true);
    }

    // ---------------- preferred playback provider ----------------

    public static String getProviderPref(Context c, String host) {
        return sp(c).getString("provider_pref_" + host, "");
    }

    public static void setProviderPref(Context c, String host, String providerId) {
        sp(c).edit().putString("provider_pref_" + host, providerId == null ? "" : providerId).apply();
    }

    // ---------------- playback speed ----------------

    public static int getSpeedIndex(Context c) {
        return sp(c).getInt("speed_index", 0);
    }

    public static void setSpeedIndex(Context c, int idx) {
        sp(c).edit().putInt("speed_index", idx).apply();
    }

    // ---------------- search history ----------------

    public static List<String> getSearchHistory(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString("search_history", "[]"));
            for (int i = 0; i < arr.length(); i++) out.add(arr.optString(i, ""));
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void addSearchHistory(Context c, String q) {
        String s = q == null ? "" : q.trim();
        if (s.isEmpty()) return;
        List<String> list = getSearchHistory(c);
        list.remove(s);
        list.add(0, s);
        while (list.size() > 12) list.remove(list.size() - 1);
        JSONArray arr = new JSONArray();
        for (String x : list) arr.put(x);
        sp(c).edit().putString("search_history", arr.toString()).apply();
    }

    public static void clearSearchHistory(Context c) {
        sp(c).edit().remove("search_history").apply();
    }

    // ---------------- watch history ----------------

    public static synchronized List<JSONObject> getHistory(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString("history", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(o);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Insert or move an item to the front; dedupe by movieId+sourceId. Cap at 60. */
    public static synchronized void addHistory(Context c, JSONObject item) {
        List<JSONObject> list = getHistory(c);
        String sid = item.optString("sourceId", "");
        String mid = item.optString("movieId", "");
        for (int i = list.size() - 1; i >= 0; i--) {
            JSONObject o = list.get(i);
            if (sid.equals(o.optString("sourceId", "")) && mid.equals(o.optString("movieId", ""))) {
                list.remove(i);
            }
        }
        list.add(0, item);
        while (list.size() > 60) list.remove(list.size() - 1);
        JSONArray arr = new JSONArray();
        for (JSONObject o : list) arr.put(o);
        sp(c).edit().putString("history", arr.toString()).apply();
    }

    public static synchronized void clearHistory(Context c) {
        sp(c).edit().remove("history").apply();
    }

    // ---------------- watched episodes (per movie, all episodes ever played) ----------------

    private static String watchedKey(String sourceId, String movieId) {
        return "watched_" + sourceId + "_" + movieId;
    }

    public static synchronized List<Integer> getWatchedEpisodes(Context c, String sourceId, String movieId) {
        List<Integer> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString(watchedKey(sourceId, movieId), "[]"));
            for (int i = 0; i < arr.length(); i++) {
                int v = arr.optInt(i, -1);
                if (v >= 0 && !out.contains(v)) out.add(v);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** Mark an episode as watched; append order keeps the most recently played episode last. */
    public static synchronized void markEpisodeWatched(Context c, String sourceId, String movieId, int epIndex) {
        if (epIndex < 0) return;
        List<Integer> list = getWatchedEpisodes(c, sourceId, movieId);
        list.remove(Integer.valueOf(epIndex));
        list.add(epIndex);
        JSONArray arr = new JSONArray();
        for (Integer i : list) arr.put(i);
        sp(c).edit().putString(watchedKey(sourceId, movieId), arr.toString()).apply();
    }

    /** Last played episode, or -1 if this movie has never been played. */
    public static int getLastWatchedEpisode(Context c, String sourceId, String movieId) {
        List<Integer> list = getWatchedEpisodes(c, sourceId, movieId);
        return list.isEmpty() ? -1 : list.get(list.size() - 1);
    }

    // ---------------- danmaku settings (persisted) ----------------

    public static float getDanmakuArea(Context c) {
        return sp(c).getFloat("dm_area", 0.84f);
    }

    public static void setDanmakuArea(Context c, float v) {
        sp(c).edit().putFloat("dm_area", v).apply();
    }

    public static float getDanmakuFont(Context c) {
        return sp(c).getFloat("dm_font", 1.0f);
    }

    public static void setDanmakuFont(Context c, float v) {
        sp(c).edit().putFloat("dm_font", v).apply();
    }

    public static float getDanmakuOpacity(Context c) {
        return sp(c).getFloat("dm_opacity", 1.0f);
    }

    public static void setDanmakuOpacity(Context c, float v) {
        sp(c).edit().putFloat("dm_opacity", v).apply();
    }

    public static float getDanmakuSpeed(Context c) {
        return sp(c).getFloat("dm_speed", 1.0f);
    }

    public static void setDanmakuSpeed(Context c, float v) {
        sp(c).edit().putFloat("dm_speed", v).apply();
    }

    public static boolean getDanmakuEnabled(Context c) {
        return sp(c).getBoolean("dm_enabled", true);
    }

    public static void setDanmakuEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("dm_enabled", v).apply();
    }
}
