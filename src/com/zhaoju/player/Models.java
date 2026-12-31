package com.zhaoju.player;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Plain data models shared by both source engines. */
public class Models {

    public static class Source {
        public String id = "";
        public String name = "";
        public String type = "zhaoju"; // zhaoju | maccms
        public String base = "";

        public static Source builtin() {
            Source s = new Source();
            s.id = "zhaoju";
            s.name = "找剧AI";
            s.type = "zhaoju";
            s.base = "https://zhaoju1.com";
            return s;
        }

        public static Source zuida() {
            Source s = new Source();
            s.id = "zuida";
            s.name = "最大资源（MacCMS）";
            s.type = "maccms";
            s.base = "https://api.zuidapi.com/api.php/provide/vod/";
            return s;
        }

        public static Source from(JSONObject o) {
            Source s = new Source();
            s.id = o.optString("id", "");
            s.name = o.optString("name", "来源");
            s.type = o.optString("type", "zhaoju");
            s.base = o.optString("base", "");
            return s;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", name);
                o.put("type", type);
                o.put("base", base);
            } catch (Exception ignored) {
            }
            return o;
        }
    }

    public static class Movie {
        public String sourceId = "";
        public String id = "";
        public String title = "";
        public String poster = "";
        public String remarks = "";
        public String year = "";
        public String area = "";
        public String kind = "";
        public String genres = "";
        public String actors = "";
        public String director = "";
        public String groupsText = "";
    }

    public static class Episode {
        public String id = "";
        public String token = "";
        public String title = "";
        public String directUrl = "";
        public int number = 0;

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("token", token);
                o.put("title", title);
                o.put("number", number);
                o.put("url", directUrl);
            } catch (Exception ignored) {
            }
            return o;
        }

        public static Episode fromJson(JSONObject o) {
            Episode e = new Episode();
            e.id = o.optString("id", "");
            e.token = o.optString("token", "");
            e.title = o.optString("title", "");
            e.number = o.optInt("number", 0);
            e.directUrl = o.optString("url", "");
            return e;
        }

        public static JSONArray listToJson(List<Episode> list) {
            JSONArray arr = new JSONArray();
            for (Episode e : list) arr.put(e.toJson());
            return arr;
        }

        public static List<Episode> listFromJson(String raw) {
            List<Episode> out = new ArrayList<>();
            if (raw == null) return out;
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) out.add(fromJson(o));
                }
            } catch (Exception ignored) {
            }
            return out;
        }
    }

    public static class LineOption {
        public String id = "";
        public String providerId = "";
        public String playFrom = "";
        public String sourceVodId = "";
        public String label = "";
        public String url = "";
        public String urlKind = "";
        public boolean selected = false;
        public boolean resolved = false;

        public boolean isTicket() {
            return "resolve_ticket".equals(urlKind) || (url != null && url.startsWith("resolve://"));
        }

        public String ticket() {
            if (url != null && url.startsWith("resolve://")) return url.substring("resolve://".length()).trim();
            if ("resolve_ticket".equals(urlKind)) return url.trim();
            return "";
        }

        public static LineOption fromJson(JSONObject o) {
            LineOption l = new LineOption();
            l.id = o.optString("id", "");
            l.providerId = o.optString("provider_id", "");
            l.playFrom = o.optString("play_from", "");
            l.sourceVodId = o.optString("source_vod_id", "");
            l.label = o.optString("label", "线路");
            l.url = o.optString("url", "");
            l.urlKind = o.optString("url_kind", "");
            l.selected = o.optBoolean("selected", false);
            l.resolved = o.optBoolean("resolved", false);
            return l;
        }
    }

    public static class HomeSection {
        public String title = "";
        public String subtitle = "";
        public List<Movie> cards = new ArrayList<>();
    }

    public static class LineGroup {
        public String name = "";
        public List<Episode> episodes = new ArrayList<>();
    }

    public static class DetailData {
        public String title = "";
        public String poster = "";
        public String desc = "";
        public String remarks = "";
        public String meta = "";
        public String genres = "";
        public List<Episode> episodes = new ArrayList<>();
        public List<LineGroup> lines = new ArrayList<>();
        public boolean maccms = false;
    }

    public static class DanmakuItem {
        public long timeMs;
        public int mode;
        public int color;
        public int fontSize;
        public String content;

        public DanmakuItem(long timeMs, int mode, int color, int fontSize, String content) {
            this.timeMs = timeMs;
            this.mode = mode;
            this.color = color;
            this.fontSize = fontSize;
            this.content = content;
        }
    }

    public static void sortDanmaku(List<DanmakuItem> list) {
        Collections.sort(list, new Comparator<DanmakuItem>() {
            @Override
            public int compare(DanmakuItem a, DanmakuItem b) {
                return Long.compare(a.timeMs, b.timeMs);
            }
        });
    }

    public static DanmakuItem parseDanmakuTuple(JSONArray it) {
        if (it == null || it.length() < 5) return null;
        String content = it.optString(4, "");
        if (content.trim().isEmpty()) return null;
        return new DanmakuItem(it.optLong(0, 0), it.optInt(1, 1), it.optInt(2, 0xFFFFFF), it.optInt(3, 25), content);
    }
}
