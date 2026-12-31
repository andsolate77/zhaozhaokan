package com.zhaoju.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Video source (数据源) management: switch among sources, add/delete custom ones. */
public class SourcesActivity extends Activity {

    private LinearLayout listBox;
    private EditText nameInput;
    private EditText urlInput;
    private String selectedType = "zhaoju";
    private TextView chipZhaoju;
    private TextView chipMaccms;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.addView(Ui.topBar(this, "视频来源管理", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 28));
        scroll.addView(content);

        TextView intro = Ui.tv(this, "顶部「源」按钮可随时手动切换来源。内置「找剧AI」使用官方公开接口；也可添加同款找剧引擎域名，或任意 MacCMS 采集接口。", 13f, Ui.TEXT2, false);
        intro.setLineSpacing(Ui.dp(this, 4), 1f);
        content.addView(intro);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(this, 14);
        content.addView(listBox, llp);

        TextView addTitle = Ui.tv(this, "添加来源", 18f, Ui.TEXT, true);
        LinearLayout.LayoutParams atlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atlp.topMargin = Ui.dp(this, 24);
        content.addView(addTitle, atlp);

        LinearLayout typeRow = new LinearLayout(this);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trlp.topMargin = Ui.dp(this, 12);
        content.addView(typeRow, trlp);
        chipZhaoju = Ui.chip(this, "找剧AI兼容引擎", true);
        chipMaccms = Ui.chip(this, "MacCMS 采集接口", false);
        LinearLayout.LayoutParams c1lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c1lp.rightMargin = Ui.dp(this, 8);
        typeRow.addView(chipZhaoju, c1lp);
        typeRow.addView(chipMaccms);
        chipZhaoju.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedType = "zhaoju";
                updateTypeChips();
                urlInput.setHint("找剧引擎地址，如 https://zhaoju1.com");
            }
        });
        chipMaccms.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedType = "maccms";
                updateTypeChips();
                urlInput.setHint("采集接口，如 https://example.com/api.php/provide/vod/");
            }
        });

        nameInput = field("来源名称（如：我的资源站）");
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(this, 14);
        content.addView(nameInput, nlp);

        urlInput = field("找剧引擎地址，如 https://zhaoju1.com");
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = Ui.dp(this, 10);
        content.addView(urlInput, ulp);

        TextView addBtn = Ui.button(this, "添加并设为当前来源", Ui.ACCENT, Ui.ACCENT_DARK);
        addBtn.setTextSize(15f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46));
        blp.topMargin = Ui.dp(this, 16);
        content.addView(addBtn, blp);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addSource();
            }
        });

        TextView tip = Ui.tv(this, "说明：\n• 找剧引擎：目标站点需使用与 zhaoju1.com 相同的 /v1 签名接口，可填镜像域名。\n• MacCMS：目标接口需返回标准 JSON（code=1，含 list/vod_play_url 等字段）。\n• 长按自定义来源可删除。", 12f, Ui.TEXT3, false);
        tip.setLineSpacing(Ui.dp(this, 4), 1f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 18);
        content.addView(tip, tlp);

        setContentView(root);
        renderSources();
    }

    private void updateTypeChips() {
        boolean zj = "zhaoju".equals(selectedType);
        chipZhaoju.setBackground(zj ? Ui.round(Ui.ACCENT, Ui.dp(this, 18)) : Ui.round(Ui.SURFACE2, Ui.dp(this, 18)));
        chipZhaoju.setTextColor(zj ? Ui.ACCENT_DARK : Ui.TEXT2);
        chipMaccms.setBackground(!zj ? Ui.round(Ui.ACCENT, Ui.dp(this, 18)) : Ui.round(Ui.SURFACE2, Ui.dp(this, 18)));
        chipMaccms.setTextColor(!zj ? Ui.ACCENT_DARK : Ui.TEXT2);
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Ui.TEXT2);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(13.5f);
        e.setSingleLine(true);
        e.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        e.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 12)));
        return e;
    }

    private void renderSources() {
        listBox.removeAllViews();
        List<Models.Source> sources = Prefs.getSources(this);
        String activeId = Prefs.getActiveSource(this).id;
        for (int i = 0; i < sources.size(); i++) {
            final Models.Source s = sources.get(i);
            boolean active = s.id.equals(activeId);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(active ? Ui.roundStroke(Ui.SURFACE, Ui.ACCENT, Math.max(1, Ui.dp(this, 1)), Ui.dp(this, 12)) : Ui.round(Ui.SURFACE, Ui.dp(this, 12)));
            card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = Ui.dp(this, 10);
            listBox.addView(card, cardLp);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = Ui.tv(this, s.name, 16f, Ui.TEXT, true);
            topRow.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView state = Ui.tv(this, active ? "● 使用中" : "设为当前", 12f, active ? Ui.ACCENT : Ui.TEXT2, true);
            state.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
            state.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 8)));
            topRow.addView(state);
            card.addView(topRow);

            TextView url = Ui.tv(this, s.base, 12f, Ui.TEXT2, false);
            url.setSingleLine(true);
            url.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            urlLp.topMargin = Ui.dp(this, 6);
            card.addView(url, urlLp);

            LinearLayout bottomRow = new LinearLayout(this);
            bottomRow.setOrientation(LinearLayout.HORIZONTAL);
            bottomRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            brlp.topMargin = Ui.dp(this, 8);
            card.addView(bottomRow, brlp);
            TextView type = Ui.tv(this, "maccms".equals(s.type) ? "MacCMS 采集源" : "找剧AI 引擎", 11.5f, Ui.ACCENT, false);
            bottomRow.addView(type, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (!"zhaoju".equals(s.id)) {
                TextView del = Ui.tv(this, "删除", 12f, Ui.RED, true);
                del.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), 0, Ui.dp(this, 4));
                del.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDelete(s);
                    }
                });
                bottomRow.addView(del);
            }

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!s.id.equals(Prefs.getActiveSource(SourcesActivity.this).id)) {
                        Prefs.setActiveSourceId(SourcesActivity.this, s.id);
                        Ui.toast(SourcesActivity.this, "已切换到：" + s.name);
                        renderSources();
                    }
                }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (!"zhaoju".equals(s.id)) confirmDelete(s);
                    return true;
                }
            });
        }
    }

    private void addSource() {
        String name = nameInput.getText().toString().trim();
        String url = urlInput.getText().toString().trim();
        if (url.isEmpty()) {
            Ui.toast(this, "请填写来源地址");
            return;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            Ui.toast(this, "地址需以 http:// 或 https:// 开头");
            return;
        }
        if ("zhaoju".equals(selectedType)) {
            while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        }
        String type = selectedType;
        final List<Models.Source> sources = new ArrayList<>(Prefs.getSources(this));
        for (Models.Source s : sources) {
            if (s.type.equals(type) && s.base.equalsIgnoreCase(url)) {
                Ui.toast(this, "这个来源已经存在");
                return;
            }
        }
        if (name.isEmpty()) {
            try {
                name = android.net.Uri.parse(url).getHost();
            } catch (Exception e) {
                name = "自定义来源";
            }
            if (name == null || name.isEmpty()) name = "自定义来源";
        }
        Models.Source s = new Models.Source();
        s.id = "custom_" + System.currentTimeMillis();
        s.name = name;
        s.type = type;
        s.base = url;
        sources.add(s);
        Prefs.saveSources(this, sources);
        Prefs.setActiveSourceId(this, s.id);
        nameInput.setText("");
        urlInput.setText("");
        Ui.toast(this, "已添加并设为当前来源：" + s.name);
        renderSources();
    }

    private void confirmDelete(final Models.Source s) {
        new AlertDialog.Builder(this)
                .setTitle("删除来源")
                .setMessage("确定删除「" + s.name + "」吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, which) -> {
                    List<Models.Source> sources = new ArrayList<>(Prefs.getSources(SourcesActivity.this));
                    for (int i = sources.size() - 1; i >= 0; i--) {
                        if (sources.get(i).id.equals(s.id)) sources.remove(i);
                    }
                    Prefs.saveSources(SourcesActivity.this, sources);
                    if (s.id.equals(Prefs.getActiveSource(SourcesActivity.this).id)) {
                        Prefs.setActiveSourceId(SourcesActivity.this, "zhaoju");
                    }
                    Ui.toast(SourcesActivity.this, "已删除：" + s.name);
                    renderSources();
                })
                .show();
    }
}
