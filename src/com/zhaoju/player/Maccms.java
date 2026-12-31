package com.zhaoju.player;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Adapter for classic MacCMS (苹果CMS v10 style) JSON resource APIs. */
public class Maccms {

    private static Map<String, String> headers() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Accept", "application/json, text/plain, */*");
        h.put("User-Agent", Zhaoju.userAgent());
        return h;
    }

    private static JSONObject api(Models.Source s, LinkedHashMap<String, String> params) throws IOException {
        String base = s.base.trim();
        StringBuilder sb = new StringBuilder(base);
        boolean first = base.indexOf('?') < 0;
        for (Map.Entry<String, String> e : params.entrySet()) {
            sb.append(first ? "?" : "&");
            first = false;
            sb.append(Http.enc(e.getKey())).append("=").append(Http.enc(e.getValue()));
        }
        Http.Resp r = Http.request("GET", sb.toString(), headers(), null, 20000);
        if (!r.ok()) throw new IOException(r.errorText());
        try {
            JSONObject j = new JSONObject(r.body);
            int code = j.optInt("code", 1);
            if (code != 1) throw new IOException(j.optString("msg", "资源站返回错误"));
            return j;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("MacCMS 返回的不是有效 JSON");
        }
    }

    private static String fixUrl(String u, String base) {
        if (u == null) return "";
        u = u.trim();
        if (u.isEmpty()) return "";
        if (u.startsWith("//")) return "https:" + u;
        if (u.startsWith("http://") || u.startsWith("https://")) return u;
        if (u.startsWith("/")) {
            String origin = Uri.parse(base).getScheme() + "://" + Uri.parse(base).getAuthority();
            return origin + u;
        }
        return u;
    }

    private static String stripHtml(String s) {
        if (s == null) return "";
        return s.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("(?i)<[^>]+>", "")
                .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").trim();
    }

    private static Models.Movie movie(Models.Source s, JSONObject o) {
        Models.Movie m = new Models.Movie();
        m.sourceId = s.id;
        m.id = String.valueOf(o.opt("vod_id"));
        m.title = o.optString("vod_name", "");
        m.poster = fixUrl(o.optString("vod_pic", ""), s.base);
        m.remarks = o.optString("vod_remarks", "");
        m.year = o.optString("vod_year", "");
        m.area = o.optString("vod_area", "");
        m.kind = o.optString("type_name", "");
        m.genres = m.kind;
        m.actors = o.optString("vod_actor", "");
        m.director = o.optString("vod_director", "");
        String from = o.optString("vod_play_from", "");
        if (!from.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String g : from.split("\\$\\$\\$")) {
                if (g.trim().isEmpty()) continue;
                if (sb.length() > 0) sb.append(" · ");
                sb.append(g.trim());
            }
            m.groupsText = sb.toString();
        }
        return m;
    }

    private static List<Models.Movie> parseList(Models.Source s, JSONObject j) {
        List<Models.Movie> out = new ArrayList<>();
        JSONArray arr = j.optJSONArray("list");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(movie(s, o));
            }
        }
        return out;
    }

    public static List<Models.HomeSection> home(Models.Source s, int page) throws IOException {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("ac", "videolist");
        p.put("pg", String.valueOf(page));
        JSONObject j = api(s, p);
        Models.HomeSection hs = new Models.HomeSection();
        hs.title = "最新资源";
        hs.subtitle = "MacCMS 采集源 · 第 " + page + " 页";
        hs.cards = parseList(s, j);
        return Collections.singletonList(hs);
    }

    public static List<Models.Movie> search(Models.Source s, String q, int page) throws IOException {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("ac", "videolist");
        p.put("wd", q);
        p.put("pg", String.valueOf(page));
        return parseList(s, api(s, p));
    }

    public static Models.DetailData detail(Models.Source s, Models.Movie stub) throws IOException {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("ac", "videolist");
        p.put("ids", stub.id);
        JSONObject j = api(s, p);
        JSONArray arr = j.optJSONArray("list");
        if (arr == null || arr.length() == 0 || arr.optJSONObject(0) == null) {
            throw new IOException("没有找到该影片的详情");
        }
        JSONObject o = arr.optJSONObject(0);
        Models.DetailData dd = new Models.DetailData();
        dd.maccms = true;
        dd.title = o.optString("vod_name", stub.title);
        dd.poster = fixUrl(o.optString("vod_pic", stub.poster), s.base);
        dd.desc = stripHtml(o.optString("vod_content", ""));
        dd.remarks = o.optString("vod_remarks", stub.remarks);
        String meta = "";
        for (String x : new String[]{o.optString("vod_year", ""), o.optString("vod_area", ""), o.optString("type_name", "")}) {
            if (!x.isEmpty()) meta = meta.isEmpty() ? x : meta + " · " + x;
        }
        dd.meta = meta;
        dd.genres = o.optString("vod_class", o.optString("type_name", ""));

        String fromsRaw = o.optString("vod_play_from", "");
        String urlsRaw = o.optString("vod_play_url", "");
        String[] froms = fromsRaw.split("\\$\\$\\$", -1);
        String[] groups = urlsRaw.split("\\$\\$\\$", -1);
        for (int gi = 0; gi < groups.length; gi++) {
            String g = groups[gi];
            if (g == null || g.trim().isEmpty()) continue;
            Models.LineGroup lg = new Models.LineGroup();
            lg.name = (gi < froms.length && !froms[gi].trim().isEmpty()) ? froms[gi].trim() : ("线路" + (gi + 1));
            String[] eps = g.split("#", -1);
            int n = 0;
            for (String seg : eps) {
                seg = seg.trim();
                if (seg.isEmpty()) continue;
                int idx = seg.indexOf('$');
                String title;
                String url;
                if (idx > 0) {
                    title = seg.substring(0, idx).trim();
                    url = seg.substring(idx + 1).trim();
                } else {
                    url = seg;
                    title = "第" + (n + 1) + "集";
                }
                if (url.isEmpty()) continue;
                n++;
                Models.Episode e = new Models.Episode();
                e.title = title.isEmpty() ? ("第" + n + "集") : title;
                e.number = n;
                e.directUrl = url;
                lg.episodes.add(e);
            }
            if (!lg.episodes.isEmpty()) dd.lines.add(lg);
        }
        if (!dd.lines.isEmpty()) {
            dd.episodes.addAll(dd.lines.get(0).episodes);
        }
        return dd;
    }

    /** JSON array of lines: [{name, episodes:[Episode...]}] for handing to the player. */
    public static String linesToJson(List<Models.LineGroup> lines) {
        JSONArray arr = new JSONArray();
        for (Models.LineGroup lg : lines) {
            JSONObject o = new JSONObject();
            try {
                o.put("name", lg.name);
                o.put("episodes", Models.Episode.listToJson(lg.episodes));
            } catch (Exception ignored) {
            }
            arr.put(o);
        }
        return arr.toString();
    }
}
