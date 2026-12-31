package com.zhaoju.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;

/** Account screen: password login / register / logout against the active zhaoju host. */
public class AccountActivity extends Activity {

    private static final int MODE_LOGIN = 0;
    private static final int MODE_REGISTER = 1;

    private Models.Source src;
    private Zhaoju zj;
    private String host = "";
    private LinearLayout content;
    private boolean busy = false;
    private int mode = MODE_LOGIN;

    // form fields (login + register)
    private EditText accountInput;
    private EditText passwordInput;
    private EditText confirmInput;
    private EditText captchaInput;
    private ImageView captchaView;
    private TextView captchaBusy;
    private String captchaId = "";
    private TextView errorText;
    private TextView submitBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        src = Prefs.getActiveSource(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.addView(Ui.topBar(this, "我的账号", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 22), Ui.dp(this, 16), Ui.dp(this, 22), Ui.dp(this, 24));
        scroll.addView(content);
        setContentView(root);

        if (Repository.isMaccms(src)) {
            renderMaccms();
            return;
        }
        zj = new Zhaoju(this, src);
        host = zj.host();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (zj != null && !busy) render();
    }

    private void renderMaccms() {
        content.removeAllViews();
        content.addView(Ui.tv(this, "当前来源无需登录", 22f, Ui.TEXT, true));
        TextView t = Ui.tv(this, "你正在使用自定义采集源「" + src.name + "」，它没有账号体系。\n\n在首页顶部切换回「找剧AI」后，可使用账号登录、注册与弹幕发送。", 14f, Ui.TEXT2, false);
        t.setLineSpacing(Ui.dp(this, 5), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 14);
        content.addView(t, lp);
        buildHistorySection();
    }

    private void render() {
        if (busy) return;
        content.removeAllViews();
        JSONObject u = Prefs.getUser(this, host);
        if (u != null && u.optBoolean("authenticated", true)) {
            buildLoggedIn(u);
            return;
        }
        buildAuthForm();
    }

    private EditText field(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Ui.TEXT2);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(14f);
        e.setSingleLine(true);
        e.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        e.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 12)));
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    private LinearLayout.LayoutParams fieldLp(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, top);
        return lp;
    }

    private void buildAuthForm() {
        boolean register = mode == MODE_REGISTER;

        // mode tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 14)));
        tabs.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        content.addView(tabs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 46)));

        final TextView loginTab = Ui.tv(this, "登录", 15f, !register ? Ui.ACCENT_DARK : Ui.TEXT2, true);
        loginTab.setGravity(Gravity.CENTER);
        loginTab.setBackground(Ui.round(!register ? Ui.ACCENT : 0x00000000, Ui.dp(this, 10)));
        tabs.addView(loginTab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final TextView regTab = Ui.tv(this, "注册", 15f, register ? Ui.ACCENT_DARK : Ui.TEXT2, true);
        regTab.setGravity(Gravity.CENTER);
        regTab.setBackground(Ui.round(register ? Ui.ACCENT : 0x00000000, Ui.dp(this, 10)));
        tabs.addView(regTab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        loginTab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mode != MODE_LOGIN) {
                    mode = MODE_LOGIN;
                    render();
                }
            }
        });
        regTab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mode != MODE_REGISTER) {
                    mode = MODE_REGISTER;
                    render();
                }
            }
        });

        TextView sub = Ui.tv(this, register ? "注册一个找剧账号。账号用于登录、发弹幕与同步收藏。" : "登录后可发送弹幕、同步收藏与播放记录。", 13f, Ui.TEXT2, false);
        sub.setLineSpacing(Ui.dp(this, 4), 1f);
        content.addView(sub, fieldLp(16));

        accountInput = field("账号（3 位以上，字母 / 数字 / 邮箱）", false);
        content.addView(accountInput, fieldLp(20));

        passwordInput = field("密码（至少 8 位）", true);
        content.addView(passwordInput, fieldLp(12));

        if (register) {
            confirmInput = field("再次输入密码", true);
            content.addView(confirmInput, fieldLp(12));

            // captcha row
            LinearLayout capRow = new LinearLayout(this);
            capRow.setOrientation(LinearLayout.HORIZONTAL);
            capRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams crlp = fieldLp(16);
            content.addView(capRow, crlp);

            captchaInput = new EditText(this);
            captchaInput.setHint("验证码（4 位）");
            captchaInput.setHintTextColor(Ui.TEXT2);
            captchaInput.setTextColor(Ui.TEXT);
            captchaInput.setTextSize(14f);
            captchaInput.setSingleLine(true);
            captchaInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            captchaInput.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
            captchaInput.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 12)));
            capRow.addView(captchaInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout capBox = new LinearLayout(this);
            capBox.setOrientation(LinearLayout.VERTICAL);
            capBox.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(Ui.dp(this, 150), ViewGroup.LayoutParams.WRAP_CONTENT);
            cblp.leftMargin = Ui.dp(this, 10);
            capRow.addView(capBox, cblp);

            captchaView = new ImageView(this);
            captchaView.setScaleType(ImageView.ScaleType.FIT_XY);
            captchaView.setBackground(Ui.roundStroke(0xFFFFFFFF, Ui.SURFACE3, 1, Ui.dp(this, 6)));
            capBox.addView(captchaView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44)));

            captchaBusy = Ui.tv(this, "点击刷新", 10f, Ui.TEXT2, false);
            captchaBusy.setGravity(Gravity.CENTER);
            captchaBusy.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
            LinearLayout.LayoutParams cbtlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cbtlp.topMargin = Ui.dp(this, 3);
            capBox.addView(captchaBusy, cbtlp);

            captchaView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    loadCaptcha();
                }
            });
        }

        errorText = Ui.tv(this, "", 12.5f, Ui.RED, false);
        errorText.setVisibility(View.GONE);
        content.addView(errorText, fieldLp(12));

        submitBtn = Ui.button(this, register ? "注册并登录" : "登 录", Ui.ACCENT, Ui.ACCENT_DARK);
        submitBtn.setTextSize(15f);
        content.addView(submitBtn, fieldLp(16));
        submitBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submit();
            }
        });

        TextView tip = Ui.tv(this,
                register ? "注册需要图形验证码（区分大小写）。注册成功后会自动登录。"
                        : "还没有账号？点击上方「注册」，或先在浏览器打开 zhaoju1.com 注册。",
                12f, Ui.TEXT3, false);
        tip.setLineSpacing(Ui.dp(this, 4), 1f);
        content.addView(tip, fieldLp(18));

        TextView note = Ui.tv(this, "当前来源：" + src.name + "（" + host + "）", 11.5f, Ui.TEXT3, false);
        content.addView(note, fieldLp(12));

        if (register) loadCaptcha();
        buildHistorySection();
    }

    private void loadCaptcha() {
        if (captchaView == null) return;
        captchaBusy.setText("加载中…");
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject j = zj.captcha();
                    final String id = j.optString("challenge_id", "");
                    final String svg = j.optString("image_svg", "");
                    final Bitmap bmp = Svg.renderCaptcha(svg);
                    Log.e("ZJAccount", "captcha loaded id=" + id + " svgLen=" + svg.length() + " bmp=" + (bmp != null ? bmp.getWidth() + "x" + bmp.getHeight() : "null"));
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || captchaView == null) return;
                            captchaId = id;
                            captchaBusy.setText("点击刷新");
                            if (bmp != null) captchaView.setImageBitmap(bmp);
                        }
                    });
                } catch (final Exception e) {
                    Log.e("ZJAccount", "captcha load failed: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || captchaView == null) return;
                            captchaBusy.setText("刷新失败");
                        }
                    });
                }
            }
        });
    }

    private void buildLoggedIn(JSONObject u) {
        String name = u.optString("display_name", "用户");

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView avatar = Ui.tv(this, name.isEmpty() ? "友" : name.substring(0, 1), 28f, Ui.ACCENT_DARK, true);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(Ui.ACCENT);
        avatar.setBackground(oval);
        head.addView(avatar, new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(this, 16);
        head.addView(col, clp);

        // Account name and logout share one row: logout sits on the right, aligned with the name.
        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        col.addView(nameRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        nameRow.addView(Ui.tv(this, name, 21f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView logoutBtn = Ui.button(this, "退出登录", Ui.SURFACE2, Ui.RED);
        logoutBtn.setTextSize(13f);
        logoutBtn.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
        nameRow.addView(logoutBtn);

        TextView status = Ui.tv(this, "● 已登录 · 会话有效", 12.5f, Ui.ACCENT, true);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 6);
        col.addView(status, stlp);
        content.addView(head);

        logoutBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (busy) return;
                busy = true;
                logoutBtn.setText("退出中…");
                Net.bg(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            zj.logout();
                        } catch (Exception ignored) {
                        }
                        Prefs.clearUser(AccountActivity.this, host);
                        Net.ui(new Runnable() {
                            @Override
                            public void run() {
                                busy = false;
                                if (isFinishing()) return;
                                Ui.toast(AccountActivity.this, "已退出登录");
                                render();
                            }
                        });
                    }
                });
            }
        });
        buildHistorySection();
    }

    private void error(String msg) {
        if (errorText == null) return;
        errorText.setText(msg);
        errorText.setVisibility(View.VISIBLE);
    }

    private void clearError() {
        if (errorText != null) errorText.setVisibility(View.GONE);
    }

    private void submit() {
        if (busy) return;
        final String account = accountInput.getText().toString().trim();
        final String password = passwordInput.getText().toString();
        clearError();
        if (account.length() < 3) {
            error("账号至少 3 位");
            return;
        }
        if (password.length() < 8) {
            error("密码至少 8 位");
            return;
        }
        if (mode == MODE_REGISTER) {
            String confirm = confirmInput.getText().toString();
            if (!confirm.equals(password)) {
                error("两次输入的密码不一致");
                return;
            }
            String answer = captchaInput.getText().toString().trim();
            if (answer.isEmpty()) {
                error("请输入图形验证码");
                return;
            }
            if (captchaId.isEmpty()) {
                error("验证码尚未加载，请点击验证码图片刷新");
                return;
            }
        }
        busy = true;
        submitBtn.setText(mode == MODE_REGISTER ? "注册中…" : "登录中…");
        submitBtn.setEnabled(false);
        final String answer = mode == MODE_REGISTER ? captchaInput.getText().toString().trim() : null;
        final String cid = captchaId;
        Net.bg(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject me;
                    if (mode == MODE_REGISTER) {
                        JSONObject reg = zj.register(account, password, cid, answer);
                        if (reg != null && reg.optBoolean("authenticated", false)) {
                            me = reg;
                        } else {
                            me = zj.login(account, password);
                        }
                    } else {
                        me = zj.login(account, password);
                    }
                    Prefs.setUser(AccountActivity.this, host, me);
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            if (isFinishing()) return;
                            Ui.toast(AccountActivity.this, "成功：" + me.optString("display_name", "欢迎回来"));
                            render();
                        }
                    });
                } catch (final Exception e) {
                    Net.ui(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            if (isFinishing()) return;
                            if (submitBtn != null) {
                                submitBtn.setText(mode == MODE_REGISTER ? "注册并登录" : "登 录");
                                submitBtn.setEnabled(true);
                            }
                            if (mode == MODE_REGISTER) loadCaptcha();
                            String raw = e.getMessage() == null ? e.toString() : e.getMessage();
                            error(friendlyError(raw));
                        }
                    });
                }
            }
        });
    }

    private String friendlyError(String raw) {
        if (raw == null) return "操作失败";
        String r = raw;
        if (r.toLowerCase().contains("account or password is invalid")) {
            return "账号或密码不正确（若还没注册，请切到「注册」先创建账号）";
        }
        if (r.toLowerCase().contains("already registered") || r.contains("already registered")) {
            return "这个账号已经注册过了，请直接登录";
        }
        if (r.toLowerCase().contains("captcha") || r.contains("验证码")) {
            return "验证码不正确或已过期，请刷新后重试";
        }
        if (r.toLowerCase().contains("invite")) {
            return "邀请码无效或已过期";
        }
        if (r.toLowerCase().contains("too many") || r.contains("429")) {
            return "操作太频繁，请稍后再试";
        }
        if (r.length() > 200) r = r.substring(0, 200);
        return "操作失败：" + r;
    }

    private void buildHistorySection() {
        final List<JSONObject> hist = Prefs.getHistory(this);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(this, 28);
        content.addView(header, hlp);
        header.addView(Ui.tv(this, "观看历史", 18f, Ui.TEXT, true));
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        if (!hist.isEmpty()) {
            TextView clear = Ui.tv(this, "清空", 12f, Ui.ACCENT, false);
            clear.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), 0, Ui.dp(this, 6));
            clear.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.clearHistory(AccountActivity.this);
                    render();
                }
            });
            header.addView(clear);
        }

        if (hist.isEmpty()) {
            TextView empty = Ui.tv(this, "暂无观看记录，开始播放后会自动记录在这里。", 13f, Ui.TEXT3, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = Ui.dp(this, 12);
            content.addView(empty, elp);
        } else {
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            hsv.addView(strip, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(this, 12);
            content.addView(hsv, slp);
            for (int i = 0; i < hist.size(); i++) buildHistoryCard(strip, hist.get(i));
        }

        addActionRow("当前版本 v" + UpdateChecker.currentVersion(this), "检查更新", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                UpdateChecker.check(AccountActivity.this, false);
            }
        });
        addActionRow("缓存占用 " + CacheCleaner.fmt(CacheCleaner.size(this)), "清理缓存", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClearCache();
            }
        });
    }

    private void addActionRow(String label, String btnText, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(this, 24);
        content.addView(row, rlp);
        row.addView(Ui.tv(this, label, 13f, Ui.TEXT2, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView btn = Ui.button(this, btnText, Ui.ACCENT, Ui.ACCENT_DARK);
        btn.setTextSize(13f);
        btn.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        btn.setOnClickListener(l);
        row.addView(btn);
    }

    private void confirmClearCache() {
        final long sz = CacheCleaner.size(this);
        if (sz <= 0) {
            Ui.toast(this, "暂无缓存可清理");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("清理缓存")
                .setMessage("将清理海报缓存、临时文件与更新包残留（约 " + CacheCleaner.fmt(sz)
                        + "）。\n观看历史、登录状态与设置不会删除。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清理", (d, w) -> {
                    long freed = CacheCleaner.clear(this);
                    Ui.toast(AccountActivity.this, "已清理 " + CacheCleaner.fmt(freed));
                    render();
                })
                .show();
    }

    /** One horizontally scrollable history card: poster + title + episode + progress. */
    private void buildHistoryCard(LinearLayout strip, JSONObject h) {
        final String mid = h.optString("movieId", "");
        final String sid = h.optString("sourceId", "zhaoju");
        final String title = h.optString("title", "");
        final String poster = h.optString("poster", "");
        final String epTitle = h.optString("epTitle", "");
        final long pos = h.optLong("positionMs", 0);
        final long dur = h.optLong("durationMs", 0);
        if (mid.isEmpty() || title.isEmpty()) return;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.SURFACE, Ui.dp(this, 10)));
        card.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 10));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(this, 132), ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.rightMargin = Ui.dp(this, 10);
        strip.addView(card, clp);

        FrameLayout posterBox = new FrameLayout(this);
        posterBox.setBackground(Ui.round(Ui.SURFACE2, Ui.dp(this, 6)));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        posterBox.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageLoader.load(poster, iv);
        card.addView(posterBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 104)));

        TextView t = Ui.tv(this, title, 14f, Ui.TEXT, true);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 8);
        card.addView(t, tlp);

        TextView ep = Ui.tv(this, epTitle, 11.5f, Ui.TEXT2, false);
        ep.setMaxLines(1);
        ep.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams eplp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eplp.topMargin = Ui.dp(this, 4);
        card.addView(ep, eplp);

        String prog;
        if (dur > 0) {
            int pct = (int) Math.min(100, Math.max(0, pos * 100 / dur));
            prog = "已看 " + pct + "% · " + Ui.fmtTime(pos);
        } else {
            prog = "看到 " + Ui.fmtTime(pos);
        }
        TextView pt = Ui.tv(this, prog, 11f, Ui.TEXT3, false);
        pt.setMaxLines(1);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(this, 4);
        card.addView(pt, plp);

        final Models.Movie m = new Models.Movie();
        m.sourceId = sid;
        m.id = mid;
        m.title = title;
        m.poster = poster;
        m.remarks = epTitle;
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Repository.openDetail(AccountActivity.this, m, "");
            }
        });
    }
}
