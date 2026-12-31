package com.zhaoju.player;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class SearchActivity extends Activity {

    private Models.Source src;
    private EditText input;
    private ListView listView;
    private SearchAdapter adapter;
    private final List<Models.Movie> movies = new ArrayList<>();
    private HorizontalScrollView historyScroll;
    private LinearLayout historyRow;
    private HorizontalScrollView suggestScroll;
    private LinearLayout suggestRow;
    private LinearLayout suggestBox;
    private LinearLayout statusBox;
    private TextView statusText;
    private ProgressBar progress;
    private boolean loading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        src = Prefs.getActiveSource(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.addView(Ui.topBar(this, "搜索", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }));

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 10));

        input = new EditText(this);
        input.setHint(Repository.isMaccms(src) ? "搜索资源站片名" : "搜索片名 / 演员 / 导演");
        input.setTextSize(14f);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.TEXT2);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        input.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        input.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 20)));
        searchRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    doSearch();
                    return true;
                }
                return false;
            }
        });

        TextView searchBtn = Ui.button(this, "搜索", Ui.ACCENT, Ui.ACCENT_DARK);
        searchBtn.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.leftMargin = Ui.dp(this, 8);
        searchRow.addView(searchBtn, sblp);
        searchBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doSearch();
            }
        });
        root.addView(searchRow);

        // history
        LinearLayout histHeader = new LinearLayout(this);
        histHeader.setOrientation(LinearLayout.HORIZONTAL);
        histHeader.setGravity(Gravity.CENTER_VERTICAL);
        histHeader.setPadding(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 16), Ui.dp(this, 2));
        TextView histTitle = Ui.tv(this, "搜索历史", 12f, Ui.TEXT2, false);
        histHeader.addView(histTitle);
        View hs = new View(this);
        histHeader.addView(hs, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView clear = Ui.tv(this, "清空", 12f, Ui.ACCENT, false);
        clear.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), 0, Ui.dp(this, 4));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.clearSearchHistory(SearchActivity.this);
                refreshHistory();
            }
        });
        histHeader.addView(clear);
        root.addView(histHeader);

        historyScroll = new HorizontalScrollView(this);
        historyScroll.setHorizontalScrollBarEnabled(false);
        historyRow = new LinearLayout(this);
        historyRow.setOrientation(LinearLayout.HORIZONTAL);
        historyRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 6));
        historyScroll.addView(historyRow);
        root.addView(historyScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // recommendations (zhaoju engine only): tap a chip to search directly
        suggestBox = new LinearLayout(this);
        suggestBox.setOrientation(LinearLayout.VERTICAL);
        TextView sugTitle = Ui.tv(this, "推荐搜索", 12f, Ui.TEXT2, false);
        sugTitle.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 2));
        suggestBox.addView(sugTitle);
        suggestScroll = new HorizontalScrollView(this);
        suggestScroll.setHorizontalScrollBarEnabled(false);
        suggestRow = new LinearLayout(this);
        suggestRow.setOrientation(LinearLayout.HORIZONTAL);
        suggestRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 6));
        suggestScroll.addView(suggestRow);
        suggestBox.addView(suggestScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        suggestBox.setVisibility(View.GONE);
        root.addView(suggestBox);

        // content
        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        listView = new ListView(this);
        listView.setBackgroundColor(Ui.BG);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setVerticalScrollBarEnabled(false);
        listView.setSelector(android.R.color.transparent);
        listView.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 16));
        listView.setClipToPadding(false);
        adapter = new SearchAdapter();
        listView.setAdapter(adapter);
        content.addView(listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        progress = new ProgressBar(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER;
        content.addView(progress, plp);
        progress.setVisibility(View.GONE);

        statusBox = new LinearLayout(this);
        statusBox.setOrientation(LinearLayout.VERTICAL);
        statusBox.setGravity(Gravity.CENTER);
        statusBox.setPadding(Ui.dp(this, 32), Ui.dp(this, 48), Ui.dp(this, 32), Ui.dp(this, 32));
        statusText = Ui.tv(this, "", 14f, Ui.TEXT2, false);
        statusText.setGravity(Gravity.CENTER);
        statusBox.addView(statusText);
        content.addView(statusBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        statusBox.setVisibility(View.GONE);

        setContentView(root);
        refreshHistory();
        if (!Repository.isMaccms(src)) loadSuggestions();
    }

    private void loadSuggestions() {
        final Models.Source s = src;
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Repository.isMaccms(s)) return;
                    org.json.JSONObject j = new Zhaoju(SearchActivity.this, s).suggest("");
                    final org.json.JSONArray arr = j.optJSONArray("suggestions");
                    if (arr == null || arr.length() == 0) return;
                    final List<String> labels = new ArrayList<>();
                    for (int i = 0; i < arr.length() && labels.size() < 12; i++) {
                        org.json.JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        String label = o.optString("label", o.optString("prompt", "")).trim();
                        if (!label.isEmpty() && !labels.contains(label)) labels.add(label);
                    }
                    if (labels.isEmpty()) return;
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            suggestRow.removeAllViews();
                            for (int i = 0; i < labels.size(); i++) {
                                final String label = labels.get(i);
                                TextView chip = Ui.chip(SearchActivity.this, label, false);
                                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                                lp.setMargins(0, 0, Ui.dp(SearchActivity.this, 8), 0);
                                chip.setOnClickListener(new View.OnClickListener() {
                                    @Override
                                    public void onClick(View v) {
                                        input.setText(label);
                                        input.setSelection(input.getText().length());
                                        doSearch();
                                    }
                                });
                                suggestRow.addView(chip, lp);
                            }
                            suggestBox.setVisibility(View.VISIBLE);
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }

    private void refreshHistory() {
        List<String> hist = Prefs.getSearchHistory(this);
        historyRow.removeAllViews();
        if (hist.isEmpty()) {
            historyScroll.setVisibility(View.GONE);
            return;
        }
        historyScroll.setVisibility(View.VISIBLE);
        for (int i = 0; i < hist.size(); i++) {
            final String h = hist.get(i);
            TextView chip = Ui.chip(this, h, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, Ui.dp(this, 8), 0);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    input.setText(h);
                    input.setSelection(input.getText().length());
                    doSearch();
                }
            });
            historyRow.addView(chip, lp);
        }
    }

    private void doSearch() {
        String q = input.getText().toString().trim();
        if (q.isEmpty()) {
            Ui.toast(this, "请输入要搜索的内容");
            return;
        }
        hideKeyboard();
        Prefs.addSearchHistory(this, q);
        refreshHistory();
        final String query = q;
        final Models.Source s = src;
        if (loading) return;
        loading = true;
        movies.clear();
        adapter.notifyDataSetChanged();
        statusBox.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<Models.Movie> res = Repository.search(SearchActivity.this, s, query, 1);
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            loading = false;
                            progress.setVisibility(View.GONE);
                            movies.clear();
                            movies.addAll(res);
                            adapter.notifyDataSetChanged();
                            if (movies.isEmpty()) showStatus("没有找到「" + query + "」相关内容\n换个关键词试试");
                        }
                    });
                } catch (final Exception e) {
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            loading = false;
                            progress.setVisibility(View.GONE);
                            showStatus("搜索失败：" + (e.getMessage() == null ? e.toString() : e.getMessage()));
                        }
                    });
                }
            }
        });
    }

    private void showStatus(String s) {
        statusText.setText(s);
        statusBox.setVisibility(View.VISIBLE);
    }

    private class SearchAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return movies.size();
        }

        @Override
        public Object getItem(int position) {
            return movies.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final Models.Movie m = movies.get(position);
            LinearLayout row = new LinearLayout(SearchActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(Ui.dp(SearchActivity.this, 16), Ui.dp(SearchActivity.this, 8), Ui.dp(SearchActivity.this, 16), Ui.dp(SearchActivity.this, 8));
            row.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout posterBox = new FrameLayout(SearchActivity.this);
            posterBox.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(SearchActivity.this, 8)));
            posterBox.setClipToOutline(true);
            posterBox.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            ImageView iv = new ImageView(SearchActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            posterBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ImageLoader.load(m.poster, iv);
            row.addView(posterBox, new LinearLayout.LayoutParams(Ui.dp(SearchActivity.this, 64), Ui.dp(SearchActivity.this, 90)));

            LinearLayout col = new LinearLayout(SearchActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = Ui.dp(SearchActivity.this, 12);
            row.addView(col, clp);

            TextView title = Ui.tv(SearchActivity.this, m.title, 16f, Ui.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(title);

            StringBuilder meta = new StringBuilder();
            if (m.year != null && !m.year.isEmpty()) meta.append(m.year);
            if (m.area != null && !m.area.isEmpty()) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(m.area);
            }
            if (m.kind != null && !m.kind.isEmpty()) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(Repository.kindLabel(m.kind));
            }
            if (meta.length() > 0) {
                TextView mv = Ui.tv(SearchActivity.this, meta.toString(), 12f, Ui.TEXT2, false);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.topMargin = Ui.dp(SearchActivity.this, 5);
                col.addView(mv, mlp);
            }
            if (!TextUtils.isEmpty(m.remarks)) {
                TextView rv = Ui.tv(SearchActivity.this, m.remarks, 12f, Ui.ACCENT, true);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = Ui.dp(SearchActivity.this, 5);
                col.addView(rv, rlp);
            }
            if (!TextUtils.isEmpty(m.genres)) {
                TextView gv = Ui.tv(SearchActivity.this, m.genres, 11.5f, Ui.TEXT3, false);
                gv.setSingleLine(true);
                gv.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                glp.topMargin = Ui.dp(SearchActivity.this, 5);
                col.addView(gv, glp);
            }

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Repository.openDetail(SearchActivity.this, m, m.groupsText);
                }
            });
            return row;
        }
    }
}
