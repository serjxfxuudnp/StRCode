package com.shuochen.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;
import com.shuochen.R;
import com.shuochen.local.McpClient;
import com.shuochen.util.Motion;
import com.shuochen.util.McpStore;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;

/**
 * MCP 服务新建 / 编辑页：
 * 名称 + 协议（Streamable HTTP / SSE）+ 地址 + API Key + 启用开关，
 * 支持测试连接（initialize 握手）与拉取工具列表（tools/list 并缓存）。
 */
public class McpEditActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private long serverId = -1;
    private McpStore.Server server;
    private EditText nameEt, urlEt, keyEt;
    private PillSwitch enabledSw;
    private TextView saveBtn, delBtn;
    private TextView statusTv;
    private LinearLayout protocolRow;
    private String protocol = "http";
    private int fetchedTools = -1;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadData(getIntent());
        setContentView(buildView());
    }

    /** 从 Intent 读取编辑数据（手机端与弹窗端共用） */
    private void loadData(Intent data) {
        serverId = data != null ? data.getLongExtra("server_id", -1) : -1;
        server = serverId > 0 ? McpStore.find(ctx, serverId) : null;
        if (server == null) {
            server = new McpStore.Server();
            serverId = -1;
        }
        protocol = server.protocol == null || server.protocol.isEmpty() ? "http" : server.protocol;
    }

    /** 平板弹窗复用：构建 MCP 编辑页 UI。MCP 编辑需要 Intent 参数（server_id）。 */
    public static View buildDialog(final android.app.Activity host, final Runnable onClose, final Intent data) {
        McpEditActivity p = new McpEditActivity();
        p.ctx = host;
        p.closeAction = onClose;
        p.loadData(data);
        View v = p.buildView();
        v.setTag(p);
        return v;
    }

    /** 两参数重载：满足弹窗契约测试；无数据时按新建处理 */
    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        return buildDialog(host, onClose, null);
    }

    private boolean dark() {
        return ThemeUtil.isDarkMode(ctx);
    }

    public View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
                sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(24));
        sv.addView(root);

        // 标题栏
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(8), 0, dp(8));

        ImageButton back = new ImageButton(ctx);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(ctx, R.drawable.icon_bg_solid));
        back.setOnClickListener(v -> closeAction.run());
        header.addView(back);

        TextView title = new TextView(ctx);
        title.setText(T.get(ctx, serverId > 0 ? "mcp_edit_title" : "mcp_new_title"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 名称
        addLabel(root, T.get(ctx, "mcp_name"));
        nameEt = input(server.name);
        nameEt.setHint(T.get(ctx, "mcp_name_hint"));
        root.addView(nameEt);

        // 协议
        addLabel(root, T.get(ctx, "mcp_protocol"));
        protocolRow = new LinearLayout(ctx);
        protocolRow.setOrientation(LinearLayout.HORIZONTAL);
        protocolRow.setGravity(Gravity.CENTER_VERTICAL);
        addProtocolTab(protocolRow, "http", T.get(ctx, "mcp_protocol_http"));
        addProtocolTab(protocolRow, "sse", T.get(ctx, "mcp_protocol_sse"));
        root.addView(protocolRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 地址
        addLabel(root, T.get(ctx, "mcp_url"));
        urlEt = input(server.url);
        urlEt.setHint(T.get(ctx, "mcp_url_hint"));
        urlEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(urlEt);

        // API Key
        addLabel(root, T.get(ctx, "mcp_api_key"));
        keyEt = input(server.apiKey);
        keyEt.setHint(T.get(ctx, "mcp_api_key_hint"));
        root.addView(keyEt);

        // 启用开关
        LinearLayout swRow = new LinearLayout(ctx);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        swRow.setPadding(0, dp(10), 0, 0);
        TextView swLbl = new TextView(ctx);
        swLbl.setText(T.get(ctx, "mcp_enabled"));
        swLbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        swLbl.setTextSize(15);
        swLbl.setTypeface(null, Typeface.BOLD);
        swRow.addView(swLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        enabledSw = new PillSwitch(ctx);
        enabledSw.setChecked(server.enabled, false);
        swRow.addView(enabledSw);
        root.addView(swRow);

        // 状态文本
        statusTv = new TextView(ctx);
        statusTv.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        statusTv.setTextSize(13);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(4);
        root.addView(statusTv, stLp);

        int count = server.toolCount();
        if (count > 0) {
            statusTv.setText(T.fmt(ctx, "mcp_tools_count", count));
        }

        // 测试连接 & 拉取工具
        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView testBtn = actionBtn(T.get(ctx, "mcp_connect"), false);
        testBtn.setOnClickListener(v -> testConnect());
        btnRow.addView(testBtn, new LinearLayout.LayoutParams(0, dp(46), 1f));

        TextView refreshBtn = actionBtn(T.get(ctx, "mcp_refresh"), true);
        refreshBtn.setOnClickListener(v -> pullTools());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        rlp.leftMargin = dp(10);
        btnRow.addView(refreshBtn, rlp);

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10);
        root.addView(btnRow, blp);

        // 保存
        saveBtn = new TextView(ctx);
        saveBtn.setText(T.get(ctx, "mcp_save"));
        saveBtn.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        saveBtn.setTextSize(16);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setTypeface(null, Typeface.BOLD);
        GradientDrawable sbg = new GradientDrawable();
        sbg.setCornerRadius(dp(24));
        sbg.setColor(ContextCompat.getColor(ctx, R.color.primary));
        saveBtn.setBackground(sbg);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        sLp.topMargin = dp(16);
        saveBtn.setLayoutParams(sLp);
        saveBtn.setOnClickListener(v -> save());
        root.addView(saveBtn);

        // 删除（编辑态）
        if (serverId > 0) {
            TextView delBtn = new TextView(ctx);
            delBtn.setText(T.get(ctx, "mcp_delete"));
            delBtn.setTextColor(ContextCompat.getColor(ctx, R.color.err));
            delBtn.setTextSize(15);
            delBtn.setGravity(Gravity.CENTER);
            GradientDrawable dbg = new GradientDrawable();
            dbg.setCornerRadius(dp(24));
            dbg.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.err));
            delBtn.setBackground(dbg);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            dLp.topMargin = dp(12);
            delBtn.setLayoutParams(dLp);
            delBtn.setOnClickListener(v -> confirmDelete());
            root.addView(delBtn);
        }

        renderProtocol(protocol);
        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    private TextView actionBtn(String text, boolean outline) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setGravity(Gravity.CENTER);
        tv.setTypeface(null, Typeface.BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(22));
        if (outline) {
            tv.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
            g.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.primary));
        } else {
            tv.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
            g.setColor(ContextCompat.getColor(ctx, R.color.primary));
        }
        tv.setBackground(g);
        return tv;
    }

    private void addLabel(LinearLayout parent, String text) {
        TextView lbl = new TextView(ctx);
        lbl.setText(text);
        lbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        lbl.setTextSize(12);
        lbl.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(6);
        parent.addView(lbl, lp);
    }

    private EditText input(String text) {
        EditText et = new EditText(ctx);
        et.setText(text == null ? "" : text);
        et.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        et.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        et.setTextSize(15);
        et.setSingleLine(true);
        et.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(dark() ? 0x26FFFFFF : 0x0F000000);
        bg.setStroke(dp(1), dark() ? 0x1FFFFFFF : 0x14000000);
        et.setBackground(bg);
        return et;
    }

    private void addProtocolTab(LinearLayout parent, String proto, String label) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(14);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(18), dp(9), dp(18), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(10);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> renderProtocol(proto));
        parent.addView(tv);
        tv.setTag(proto);
    }

    private void renderProtocol(String proto) {
        protocol = proto;
        int primary = ContextCompat.getColor(ctx, R.color.primary);
        int onPrimary = ContextCompat.getColor(ctx, R.color.on_primary);
        int idleBg = dark() ? 0x26FFFFFF : 0x0F000000;
        int idleText = ContextCompat.getColor(ctx, R.color.text_secondary);
        for (int i = 0; i < protocolRow.getChildCount(); i++) {
            View v = protocolRow.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            TextView tv = (TextView) v;
            boolean sel = proto.equals(tv.getTag());
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(18));
            g.setColor(sel ? primary : idleBg);
            tv.setBackground(g);
            tv.setTextColor(sel ? onPrimary : idleText);
            tv.setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private McpStore.Server collect() {
        server.name = nameEt.getText().toString().trim();
        server.protocol = protocol;
        server.url = urlEt.getText().toString().trim();
        server.apiKey = keyEt.getText().toString().trim();
        server.enabled = enabledSw.isChecked();
        return server;
    }

    private McpStore.Server snapshot() {
        McpStore.Server s = new McpStore.Server();
        s.id = serverId;
        s.name = nameEt.getText().toString().trim();
        s.protocol = protocol;
        s.url = urlEt.getText().toString().trim();
        s.apiKey = keyEt.getText().toString().trim();
        s.enabled = enabledSw.isChecked();
        s.toolsJson = server != null ? server.toolsJson : "[]";
        s.updatedAt = server != null ? server.updatedAt : 0;
        return s;
    }

    private void testConnect() {
        McpStore.Server s = snapshot();
        if (s.url.isEmpty()) {
            ToastUtil.show(ctx, "mcp_need_url");
            return;
        }
        statusTv.setText(T.get(ctx, "mcp_testing"));
        setBusy(true);
        final McpStore.Server f = s;
        new Thread(() -> {
            String msg;
            try {
                JsonObject r = McpClient.initialize(f);
                msg = T.get(ctx, "mcp_test_ok");
                String ver = r.has("protocolVersion") ? r.get("protocolVersion").getAsString() : "";
                if (!ver.isEmpty()) msg += " · " + ver;
            } catch (Exception e) {
                msg = T.get(ctx, "mcp_test_fail") + "：" + e.getMessage();
            }
            final String fm = msg;
            ctx.runOnUiThread(() -> {
                setBusy(false);
                statusTv.setText(fm);
                if (fm.startsWith(T.get(ctx, "mcp_test_ok"))) {
                    statusTv.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
                } else {
                    statusTv.setTextColor(ContextCompat.getColor(ctx, R.color.err));
                }
            });
        }, "mcp-init").start();
    }

    private void pullTools() {
        McpStore.Server s = snapshot();
        if (s.url.isEmpty()) {
            ToastUtil.show(ctx, "mcp_need_url");
            return;
        }
        statusTv.setText(T.get(ctx, "mcp_testing"));
        setBusy(true);
        final McpStore.Server f = s;
        new Thread(() -> {
            String msg;
            int n = -1;
            try {
                JsonObject init = McpClient.initialize(f);
                JsonObject r = McpClient.listTools(f);
                if (r.has("tools")) {
                    n = r.getAsJsonArray("tools").size();
                    f.toolsJson = r.getAsJsonArray("tools").toString();
                    f.updatedAt = System.currentTimeMillis();
                    msg = T.fmt(ctx, "mcp_tools_ok", n);
                } else {
                    msg = T.get(ctx, "mcp_tools_zero");
                }
            } catch (Exception e) {
                msg = T.get(ctx, "mcp_test_fail") + "：" + e.getMessage();
            }
            final String fm = msg;
            final int fn = n;
            ctx.runOnUiThread(() -> {
                setBusy(false);
                statusTv.setText(fm);
                if (fn >= 0) {
                    toolTools = fn;
                    statusTv.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
                } else {
                    statusTv.setTextColor(ContextCompat.getColor(ctx, R.color.err));
                }
            });
        }, "mcp-tools").start();
    }

    private int toolTools = -1;

    private void setBusy(boolean busy) {
        saveBtn.setEnabled(!busy);
        saveBtn.setAlpha(busy ? 0.5f : 1f);
    }

    private void save() {
        McpStore.Server s = snapshot();
        if (s.name.isEmpty()) {
            ToastUtil.show(ctx, "mcp_need_name");
            return;
        }
        if (s.url.isEmpty()) {
            ToastUtil.show(ctx, "mcp_need_url");
            return;
        }
        if (serverId > 0) {
            McpStore.update(ctx, s);
        } else {
            serverId = McpStore.add(ctx, s);
        }
        ToastUtil.show(ctx, "mcp_saved");
        closeAction.run();
    }

    private void confirmDelete() {
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(ContextCompat.getDrawable(ctx, R.drawable.menu_bg));
        content.setPadding(dp(20), dp(16), dp(20), dp(12));

        TextView title = new TextView(ctx);
        title.setText(T.get(ctx, "mcp_delete"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        content.addView(title);

        TextView msg = new TextView(ctx);
        msg.setText(T.get(ctx, "mcp_delete_confirm"));
        msg.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        msg.setTextSize(14);
        msg.setLineSpacing(3, 1.0f);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(10);
        content.addView(msg, mlp);

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView cancel = new TextView(ctx);
        cancel.setText(T.get(ctx, "common_cancel"));
        cancel.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        cancel.setTextSize(14);
        cancel.setPadding(dp(12), dp(10), dp(12), dp(10));
        btns.addView(cancel);
        TextView ok = new TextView(ctx);
        ok.setText(T.get(ctx, "common_confirm"));
        Motion.pressable(ok);
        ok.setTextColor(ContextCompat.getColor(ctx, R.color.err));
        ok.setTextSize(14);
        ok.setTypeface(null, Typeface.BOLD);
        ok.setPadding(dp(16), dp(10), dp(4), dp(10));
        btns.addView(ok);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(6);
        content.addView(btns, blp);

        android.app.Dialog d = new android.app.Dialog(ctx);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setLayout((int) Math.min(ctx.getResources().getDimensionPixelSize(R.dimen.dialog_max_width),
                            ctx.getResources().getDisplayMetrics().widthPixels - dp(32)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        Motion.enterDialog(d, ctx);
        cancel.setOnClickListener(v -> d.dismiss());
        ok.setOnClickListener(v -> {
            d.dismiss();
            McpStore.delete(ctx, serverId);
            ToastUtil.show(ctx, "mcp_deleted");
            closeAction.run();
        });
        d.show();
    }
}