package com.zhaoju.player;

import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Unified data access across the built-in zhaoju engine and custom sources. */
public class Repository {

    public static boolean isMaccms(Models.Source s) {
        return "maccms".equals(s.type);
    }

    public static String channelLabel(String kind) {
        if ("movie".equals(kind)) return "电影";
        if ("series".equals(kind)) return "电视剧";
        if ("short_drama".equals(kind)) return "短剧";
        if ("anime".equals(kind)) return "动漫";
        if ("variety".equals(kind)) return "综艺";
        if ("documentary".equals(kind)) return "纪录片";
        if ("sports".equals(kind)) return "体育";
        return "推荐";
    }

    public static String kindLabel(String kind) {
        if ("movie".equals(kind)) return "电影";
        if ("series".equals(kind)) return "剧集";
        if ("short_drama".equals(kind)) return "短剧";
        if ("anime".equals(kind)) return "动漫";
        if ("variety".equals(kind)) return "综艺";
        if ("documentary".equals(kind)) return "纪录片";
        if ("sports".equals(kind)) return "体育";
        return kind == null ? "" : kind;
    }

    private static String joinArray(JSONArray arr, String sep) {
        if (arr == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "");
            if (s == null || s.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(sep);
            sb.append(s.trim());
        }
        return sb.toString();
    }

    private static Models.Movie zhaojuCard(String sourceId, JSONObject co) {
        Models.Movie m = new Models.Movie();
        m.sourceId = sourceId;
        m.id = co.optString("id", "");
        if (m.id.isEmpty()) m.id = co.optString("selected_variant_id", co.optString("variant_id", ""));
        m.title = co.optString("title", "");
        m.poster = co.optString("poster_url", "");
        if (m.poster.isEmpty()) m.poster = co.optString("carousel_url", co.optString("backdrop_url", ""));
        m.remarks = co.optString("remarks", "");
        m.year = co.optString("year", "");
        m.area = co.optString("area", "");
        m.kind = co.optString("content_kind", "");
        m.genres = joinArray(co.optJSONArray("genres"), " / ");
        m.actors = joinArray(co.optJSONArray("actors"), " / ");
        m.director = joinArray(co.optJSONArray("directors"), " / ");
        JSONArray pg = co.optJSONArray("playback_groups");
        if (pg != null) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < pg.length(); i++) {
                JSONObject g = pg.optJSONObject(i);
                if (g == null) continue;
                String label = g.optString("label", g.optString("id", ""));
                if (label.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" · ");
                sb.append(label);
            }
            m.groupsText = sb.toString();
        }
        return m;
    }

    public static List<Models.HomeSection> home(Context c, Models.Source s, String channel, int page) throws Exception {
        if (isMaccms(s)) return Maccms.home(s, page);
        Zhaoju z = new Zhaoju(c, s);
        List<Models.HomeSection> out = new ArrayList<>();
        if (channel == null || "recommend".equals(channel)) {
            JSONObject j = z.feedHome(6, 12);
            JSONArray secs = j.optJSONArray("sections");
            if (secs != null) {
                for (int i = 0; i < secs.length(); i++) {
                    JSONObject so = secs.optJSONObject(i);
                    if (so == null) continue;
                    Models.HomeSection hs = new Models.HomeSection();
                    hs.title = so.optString("title", "推荐");
                    hs.subtitle = so.optString("subtitle", "");
                    JSONArray cards = so.optJSONArray("cards");
                    if (cards != null) {
                        for (int k = 0; k < cards.length(); k++) {
                            JSONObject co = cards.optJSONObject(k);
                            if (co != null) {
                                Models.Movie m = zhaojuCard(s.id, co);
                                if (!m.id.isEmpty() && !m.title.isEmpty()) hs.cards.add(m);
                            }
                        }
                    }
                    if (!hs.cards.isEmpty()) out.add(hs);
                }
            }
        } else {
            LinkedHashMap<String, String> p = new LinkedHashMap<>();
            p.put("kind", channel);
            p.put("sort", "heat_desc");
            p.put("limit", "30");
            p.put("page", String.valueOf(page));
            p.put("offset", String.valueOf((page - 1) * 30));
            JSONObject j = z.browse(p);
            Models.HomeSection hs = new Models.HomeSection();
            hs.title = channelLabel(channel) + " · 热门";
            hs.subtitle = "来自找剧AI片库";
            JSONArray cards = j.optJSONArray("cards");
            if (cards != null) {
                for (int k = 0; k < cards.length(); k++) {
                    JSONObject co = cards.optJSONObject(k);
                    if (co != null) {
                        Models.Movie m = zhaojuCard(s.id, co);
                        if (!m.id.isEmpty() && !m.title.isEmpty()) hs.cards.add(m);
                    }
                }
                if (hs.cards.isEmpty()) {
                    // Some catalog pages expose items under "movies" instead.
                    JSONArray alt = j.optJSONArray("movies");
                    if (alt != null) {
                        for (int k = 0; k < alt.length(); k++) {
                            JSONObject co = alt.optJSONObject(k);
                            if (co != null) {
                                Models.Movie m = zhaojuCard(s.id, co);
                                if (!m.id.isEmpty() && !m.title.isEmpty()) hs.cards.add(m);
                            }
                        }
                    }
                }
            }
            out.add(hs);
        }
        return out;
    }

    public static List<Models.Movie> search(Context c, Models.Source s, String q, int page) throws Exception {
        if (isMaccms(s)) return Maccms.search(s, q, page);
        Zhaoju z = new Zhaoju(c, s);
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("q", q);
        p.put("limit", "24");
        p.put("page", String.valueOf(page));
        p.put("offset", String.valueOf((page - 1) * 24));
        JSONObject j = z.browse(p);
        List<Models.Movie> out = new ArrayList<>();
        JSONArray cards = j.optJSONArray("cards");
        if (cards != null) {
            for (int k = 0; k < cards.length(); k++) {
                JSONObject co = cards.optJSONObject(k);
                if (co != null) {
                    Models.Movie m = zhaojuCard(s.id, co);
                    if (!m.id.isEmpty() && !m.title.isEmpty()) out.add(m);
                }
            }
        }
        return out;
    }

    public static Models.DetailData detail(Context c, Models.Source s, Models.Movie stub) throws Exception {
        if (isMaccms(s)) return Maccms.detail(s, stub);
        Zhaoju z = new Zhaoju(c, s);
        JSONObject d = z.catalog(stub.id);
        Models.DetailData dd = new Models.DetailData();
        dd.title = d.optString("title", stub.title);
        dd.poster = d.optString("poster_url", stub.poster);
        if (dd.poster.isEmpty()) dd.poster = stub.poster;
        dd.desc = d.optString("description", "");
        dd.remarks = d.optString("episode_progress_text", stub.remarks);
        StringBuilder meta = new StringBuilder();
        String[] bits = {d.optString("year", stub.year), d.optString("area", stub.area), d.optString("language", ""), kindLabel(d.optString("content_kind", stub.kind))};
        for (String b : bits) {
            if (b == null || b.isEmpty()) continue;
            if (meta.length() > 0) meta.append(" · ");
            meta.append(b);
        }
        dd.meta = meta.toString();
        dd.genres = joinArray(d.optJSONArray("genres"), " / ");
        JSONObject ep = z.episodes(stub.id, 100);
        JSONArray eps = ep.optJSONArray("episodes");
        if (eps != null) {
            for (int i = 0; i < eps.length(); i++) {
                JSONObject eo = eps.optJSONObject(i);
                if (eo == null) continue;
                Models.Episode e = new Models.Episode();
                e.id = eo.optString("id", "");
                e.token = eo.optString("token", "");
                e.title = eo.optString("title", "第" + (i + 1) + "集");
                e.number = eo.optInt("number", i + 1);
                dd.episodes.add(e);
            }
        }
        dd.maccms = false;
        return dd;
    }

    /** Launch the player directly for a card (no detail page). */
    public static void openDetail(Context c, Models.Movie m, String groupsText) {
        String meta = (m.year == null ? "" : m.year) + (m.area != null && !m.area.isEmpty() ? " · " + m.area : "");
        PlayerActivity.start(c, m.sourceId, m.id, m.title, m.poster, meta);
    }
}
