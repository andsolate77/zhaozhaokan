package com.zhaoju.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String[] CH_KEYS = {"recommend", "series", "movie", "anime", "variety", "short_drama"};
    private static final String[] CH_LABELS = {"推荐", "电视剧", "电影", "动漫", "综艺", "短剧"};

    private Models.Source src;
    private String channel = "recommend";
    private int page = 1;
    private boolean hasMore = false;
    private boolean loading = false;

    private final List<Row> rows = new ArrayList<>();
    private final List<Models.Movie> kindMovies = new ArrayList<>();

    private LinearLayout channelBar;
    private TextView sourceChip;
    private ListView listView;
    private HomeAdapter adapter;
    private LinearLayout loadingBox;
    private LinearLayout messageBox;
    private TextView messageText;
    private int posterHeight;
    private boolean overlaysShown = false;

    static class Row {
        int type; // 0 header, 1 cards, 2 footer
        String title;
        String subtitle;
        List<Models.Movie> movies;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        src = Prefs.getActiveSource(this);
        int w = getResources().getDisplayMetrics().widthPixels;
        int cardW = (w - Ui.dp(this, 56)) / 3;
        posterHeight = Math.max(Ui.dp(this, 120), Math.round(cardW * 1.42f));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // ---------- top bar ----------
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 4));
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.addView(Ui.tv(this, "找剧", 22, Ui.TEXT, true));
        brand.addView(Ui.tv(this, "AI", 22, Ui.ACCENT, true));
        top.addView(brand);

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        sourceChip = Ui.tv(this, "源 · 找剧AI ▾", 12, Ui.ACCENT, true);
        sourceChip.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        sourceChip.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 16)));
        sourceChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSourcePicker();
            }
        });
        top.addView(sourceChip);

        TextView accountBtn = Ui.tv(this, "我的", 12, Ui.TEXT, true);
        accountBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        accountBtn.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 16)));
        LinearLayout.LayoutParams accLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accLp.setMargins(Ui.dp(this, 8), 0, 0, 0);
        accountBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AccountActivity.class));
            }
        });
        top.addView(accountBtn, accLp);
        root.addView(top);

        // ---------- channel chips ----------
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        channelBar = new LinearLayout(this);
        channelBar.setOrientation(LinearLayout.HORIZONTAL);
        channelBar.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 4));
        hs.addView(channelBar);
        root.addView(hs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---------- content ----------
        FrameLayout content = new FrameLayout(this);
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(content, contentLp);

        listView = new ListView(this);
        listView.setBackgroundColor(Ui.BG);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setVerticalScrollBarEnabled(false);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, Ui.dp(this, 10));
        listView.setSelector(android.R.color.transparent);
        adapter = new HomeAdapter();
        listView.setAdapter(adapter);
        content.addView(listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        loadingBox = new LinearLayout(this);
        loadingBox.setOrientation(LinearLayout.VERTICAL);
        loadingBox.setGravity(Gravity.CENTER);
        ProgressBar pb = new ProgressBar(this);
        loadingBox.addView(pb);
        TextView lt = Ui.tv(this, "加载中…", 13, Ui.TEXT2, false);
        LinearLayout.LayoutParams ltLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ltLp.topMargin = Ui.dp(this, 10);
        loadingBox.addView(lt, ltLp);
        loadingBox.setVisibility(View.GONE);
        content.addView(loadingBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        messageBox = new LinearLayout(this);
        messageBox.setOrientation(LinearLayout.VERTICAL);
        messageBox.setGravity(Gravity.CENTER);
        messageBox.setPadding(Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32));
        messageText = Ui.tv(this, "", 14, Ui.TEXT2, false);
        messageText.setGravity(Gravity.CENTER);
        messageBox.addView(messageText);
        TextView retry = Ui.button(this, "重试", Ui.ACCENT, Ui.ACCENT_DARK);
        LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(Ui.dp(this, 120), ViewGroup.LayoutParams.WRAP_CONTENT);
        retryLp.topMargin = Ui.dp(this, 16);
        messageBox.addView(retry, retryLp);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                load(true);
            }
        });
        messageBox.setVisibility(View.GONE);
        content.addView(messageBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---------- bottom nav ----------
        View line = new View(this);
        line.setBackgroundColor(Ui.SURFACE2);
        root.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 0.5f))));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackgroundColor(Ui.SURFACE);
        bottom.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        bottom.addView(navItem("首页", true, null), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(navItem("搜索", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SearchActivity.class));
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(navItem("我的", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AccountActivity.class));
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bottom);

        setContentView(root);
        updateChrome();
        load(true);
        UpdateChecker.check(this, true); // silent startup check via GitHub Releases
        UpdateDownloader.cleanupStale(this); // remove abandoned installers older than a day
    }

    private TextView navItem(String label, boolean active, View.OnClickListener l) {
        TextView t = Ui.tv(this, label, 14, active ? Ui.ACCENT : Ui.TEXT2, active);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        if (l != null) t.setOnClickListener(l);
        return t;
    }

    @Override
    protected void onResume() {
        super.onResume();
        Models.Source now = Prefs.getActiveSource(this);
        if (src == null || !src.id.equals(now.id) || !src.base.equals(now.base)) {
            src = now;
            channel = Repository.isMaccms(src) ? "latest" : "recommend";
            page = 1;
            kindMovies.clear();
            rows.clear();
            adapter.notifyDataSetChanged();
            updateChrome();
            load(true);
        }
    }

    private void updateChrome() {
        sourceChip.setText("源 · " + src.name + " ▾");
        channelBar.removeAllViews();
        if (Repository.isMaccms(src)) {
            channelBar.setVisibility(View.GONE);
            return;
        }
        channelBar.setVisibility(View.VISIBLE);
        for (int i = 0; i < CH_KEYS.length; i++) {
            final String key = CH_KEYS[i];
            boolean sel = key.equals(channel);
            TextView chip = Ui.chip(this, CH_LABELS[i], sel);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, Ui.dp(this, 8), 0);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!key.equals(channel)) {
                        channel = key;
                        updateChrome();
                        load(true);
                    }
                }
            });
            channelBar.addView(chip, lp);
        }
    }

    private void showSourcePicker() {
        final List<Models.Source> all = Prefs.getSources(this);
        String[] names = new String[all.size()];
        for (int i = 0; i < all.size(); i++) {
            Models.Source s = all.get(i);
            names[i] = (s.id.equals(src.id) ? "● " : "○ ") + s.name + "  (" + ("maccms".equals(s.type) ? "MacCMS" : "找剧引擎") + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("切换视频来源")
                .setItems(names, (d, which) -> {
                    Models.Source s = all.get(which);
                    if (!s.id.equals(src.id)) {
                        Prefs.setActiveSourceId(this, s.id);
                        src = s;
                        channel = Repository.isMaccms(src) ? "latest" : "recommend";
                        page = 1;
                        kindMovies.clear();
                        rows.clear();
                        adapter.notifyDataSetChanged();
                        updateChrome();
                        load(true);
                    }
                })
                .setNeutralButton("管理来源…", (d, w) -> startActivity(new Intent(MainActivity.this, SourcesActivity.class)))
                .setNegativeButton("取消", null)
                .show();
    }

    private void showLoading(boolean show) {
        overlaysShown = show;
        loadingBox.setVisibility(show ? View.VISIBLE : View.GONE);
        messageBox.setVisibility(View.GONE);
    }

    private void showMessage(String msg) {
        loadingBox.setVisibility(View.GONE);
        messageBox.setVisibility(View.VISIBLE);
        messageText.setText(msg == null ? "加载失败" : msg);
    }

    private void load(final boolean reset) {
        if (loading) return;
        loading = true;
        if (reset) {
            page = 1;
            hasMore = false;
            rows.clear();
            kindMovies.clear();
            adapter.notifyDataSetChanged();
        }
        if (rows.isEmpty()) showLoading(true);
        final Models.Source s = src;
        final String ch = channel;
        final int pg = page;
        Net.bg(() -> {
            try {
                final List<Models.HomeSection> secs = Repository.home(MainActivity.this, s, ch, pg);
                Net.ui(() -> {
                    if (isFinishing()) return;
                    loading = false;
                    loadingBox.setVisibility(View.GONE);
                    messageBox.setVisibility(View.GONE);
                    if (!s.id.equals(src.id) || !ch.equals(channel)) return;
                    applySections(secs, reset, pg);
                });
            } catch (final Exception e) {
                Net.ui(() -> {
                    if (isFinishing()) return;
                    loading = false;
                    if (!s.id.equals(src.id) || !ch.equals(channel)) return;
                    String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                    if (rows.isEmpty()) showMessage("加载失败：" + msg);
                    else {
                        Ui.toast(MainActivity.this, "加载更多失败：" + msg);
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        });
    }

    private void applySections(List<Models.HomeSection> secs, boolean reset, int pg) {
        if (reset) {
            rows.clear();
            kindMovies.clear();
        }
        int lastCount = 0;
        boolean singleFlow = Repository.isMaccms(src) || !"recommend".equals(channel);
        if (singleFlow) {
            if (reset) {
                String title = "最新资源";
                String sub = "";
                if (!secs.isEmpty()) {
                    title = secs.get(0).title;
                    sub = secs.get(0).subtitle;
                }
                Row h = new Row();
                h.type = 0;
                h.title = title;
                h.subtitle = sub;
                rows.add(h);
            }
            for (Models.HomeSection hs : secs) {
                kindMovies.addAll(hs.cards);
                lastCount = hs.cards.size();
            }
            // drop previous card rows, rebuild from the accumulated list
            for (int i = rows.size() - 1; i >= 0; i--) {
                if (rows.get(i).type == 1 || rows.get(i).type == 2) rows.remove(i);
            }
            for (int i = 0; i < kindMovies.size(); i += 3) {
                Row r = new Row();
                r.type = 1;
                r.movies = new ArrayList<>(kindMovies.subList(i, Math.min(i + 3, kindMovies.size())));
                rows.add(r);
            }
            hasMore = Repository.isMaccms(src) ? lastCount > 0 : lastCount >= 25;
            if (hasMore) {
                Row f = new Row();
                f.type = 2;
                rows.add(f);
            }
        } else {
            for (Models.HomeSection hs : secs) {
                Row h = new Row();
                h.type = 0;
                h.title = hs.title;
                h.subtitle = hs.subtitle;
                rows.add(h);
                for (int i = 0; i < hs.cards.size(); i += 3) {
                    Row r = new Row();
                    r.type = 1;
                    r.movies = new ArrayList<>(hs.cards.subList(i, Math.min(i + 3, hs.cards.size())));
                    rows.add(r);
                }
            }
            hasMore = false;
        }
        adapter.notifyDataSetChanged();
        if (rows.isEmpty()) showMessage("当前来源没有可展示的内容");
        if (!reset) listView.setSelection(Math.max(0, rows.size() - 3));
    }

    private void loadMore() {
        if (loading) return;
        if (!hasMore) {
            Ui.toast(this, "没有更多了");
            return;
        }
        page++;
        load(false);
    }

    private View cardView(final Models.Movie m) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);

        FrameLayout box = new FrameLayout(this);
        GradientDrawable bg = Ui.round(Ui.SURFACE2, Ui.dp(this, 10));
        box.setBackground(bg);
        box.setClipToOutline(true);
        box.setOutlineProvider(ViewOutlineProvider.BACKGROUND);

        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(Ui.SURFACE2);
        box.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageLoader.load(m.poster, iv);
        if (!TextUtils.isEmpty(m.remarks)) {
            TextView badge = Ui.tv(this, m.remarks, 9.5f, Ui.TEXT, false);
            badge.setPadding(Ui.dp(this, 5), Ui.dp(this, 2), Ui.dp(this, 5), Ui.dp(this, 2));
            badge.setBackground(Ui.round(0xB8000000, Ui.dp(this, 5)));
            badge.setMaxLines(1);
            badge.setEllipsize(TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
            blp.setMargins(Ui.dp(this, 5), 0, Ui.dp(this, 5), Ui.dp(this, 5));
            box.addView(badge, blp);
        }
        card.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, posterHeight));

        TextView title = Ui.tv(this, m.title, 13f, Ui.TEXT, false);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(Ui.dp(this, 1), 1f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 6);
        card.addView(title, tlp);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Repository.openDetail(MainActivity.this, m, m.groupsText);
            }
        });
        return card;
    }

    private class HomeAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public int getViewTypeCount() {
            return 3;
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Row row = rows.get(position);
            if (row.type == 0) {
                LinearLayout v = new LinearLayout(MainActivity.this);
                v.setOrientation(LinearLayout.VERTICAL);
                v.setPadding(Ui.dp(MainActivity.this, 16), Ui.dp(MainActivity.this, 14), Ui.dp(MainActivity.this, 16), Ui.dp(MainActivity.this, 8));
                v.addView(Ui.tv(MainActivity.this, row.title, 18f, Ui.TEXT, true));
                if (!TextUtils.isEmpty(row.subtitle)) {
                    TextView st = Ui.tv(MainActivity.this, row.subtitle, 12f, Ui.TEXT2, false);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    slp.topMargin = Ui.dp(MainActivity.this, 5);
                    v.addView(st, slp);
                }
                return v;
            }
            if (row.type == 2) {
                LinearLayout v = new LinearLayout(MainActivity.this);
                v.setPadding(Ui.dp(MainActivity.this, 14), Ui.dp(MainActivity.this, 8), Ui.dp(MainActivity.this, 14), Ui.dp(MainActivity.this, 12));
                TextView more = Ui.button(MainActivity.this, loading ? "加载中…" : "加载更多", Ui.SURFACE2, Ui.ACCENT);
                more.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v2) {
                        loadMore();
                    }
                });
                v.addView(more, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(MainActivity.this, 42)));
                return v;
            }
            LinearLayout rowView = new LinearLayout(MainActivity.this);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setPadding(Ui.dp(MainActivity.this, 12), Ui.dp(MainActivity.this, 2), Ui.dp(MainActivity.this, 12), Ui.dp(MainActivity.this, 8));
            for (int i = 0; i < 3; i++) {
                LinearLayout.LayoutParams slotLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                slotLp.setMargins(Ui.dp(MainActivity.this, 4), 0, Ui.dp(MainActivity.this, 4), 0);
                if (row.movies != null && i < row.movies.size()) {
                    rowView.addView(cardView(row.movies.get(i)), slotLp);
                } else {
                    rowView.addView(new View(MainActivity.this), slotLp);
                }
            }
            return rowView;
        }
    }
}
