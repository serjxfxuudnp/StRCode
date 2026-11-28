package com.shuochen.ui;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.McpStore;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.RemoteAssets;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * MCP 服务列表页：查看所有已配置的 MCP 服务、开关启用状态、工具数量，
 * 点击卡片进入新建/编辑页。
 * 界面风格与设置子页一致（浅色纯白 / 深色柔性玻璃渐变）。
 */
public class McpListActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private LinearLayout listRoot;
    private LinearLayout emptyBox;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(buildView());
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        McpListActivity p = new McpListActivity();
        p.ctx = host;
        p.closeAction = onClose;

        return p.buildView();
    }

    public View buildView() {

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        boolean dark = ThemeUtil.isDarkMode(ctx);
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
        title.setText(T.get(ctx, "mcp_title"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);

        TextView addBtn = new TextView(ctx);
        addBtn.setText("＋  " + T.get(ctx, "mcp_new"));
        addBtn.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        addBtn.setTextSize(15);
        addBtn.setGravity(Gravity.CENTER_VERTICAL);
        addBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        addBtn.setTypeface(null, Typeface.BOLD);
        addBtn.setOnClickListener(v -> openEdit(-1));
        header.addView(addBtn);
        root.addView(header);

        // 列表容器
        listRoot = new LinearLayout(ctx);
        listRoot.setOrientation(LinearLayout.VERTICAL);
        root.addView(listRoot);

        // 空态
        emptyBox = new LinearLayout(ctx);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyBox.setPadding(0, dp(60), 0, dp(40));
        ImageView emptyIcon = new ImageView(ctx);
        RemoteAssets.get().into(emptyIcon, "ic_mcp");
        emptyBox.addView(emptyIcon, new LinearLayout.LayoutParams(dp(72), dp(72)));
        LinearLayout.LayoutParams eTlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eTlp.topMargin = dp(16);
        TextView emptyTxt = new TextView(ctx);
        emptyTxt.setText(T.get(ctx, "mcp_empty"));
        emptyTxt.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        emptyTxt.setTextSize(14);
        emptyTxt.setGravity(Gravity.CENTER);
        emptyBox.addView(emptyTxt, eTlp);
        TextView newBtn = new TextView(ctx);
        newBtn.setText("＋  " + T.get(ctx, "mcp_new"));
        newBtn.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        newBtn.setTextSize(15);
        newBtn.setTypeface(null, Typeface.BOLD);
        newBtn.setGravity(Gravity.CENTER);
        newBtn.setPadding(dp(24), dp(10), dp(24), dp(10));
        LinearLayout.LayoutParams nBlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nBlp.topMargin = dp(20);
        GradientDrawable newBg = new GradientDrawable();
        newBg.setCornerRadius(dp(20));
        newBg.setColor(dark ? 0x2EFFFFFF : 0x14000000);
        newBtn.setBackground(newBg);
        newBtn.setOnClickListener(v -> openEdit(-1));
        emptyBox.addView(newBtn, nBlp);
        root.addView(emptyBox);

        reload();
        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(0x14FFFFFF);
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private View buildServerCard(final McpStore.Server s) {
        LinearLayout card = card();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        // 名称 + 描述
        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView nm = new TextView(ctx);
        nm.setText(s.name == null || s.name.trim().isEmpty() ? "MCP" : s.name.trim());
        nm.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        nm.setTextSize(15);
        nm.setTypeface(null, Typeface.BOLD);
        nm.setSingleLine(true);
        info.addView(nm);
        TextView desc = new TextView(ctx);
        desc.setText(s.describe());
        desc.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        desc.setTextSize(12);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(4);
        info.addView(desc, dlp);

        // 工具数 / 更新时间：状态文案以开关为准——开启显示“已开启”，关闭显示“已关闭”
        String extra;
        if (s.enabled) {
            extra = s.toolCount() > 0
                    ? T.fmt(ctx, "mcp_tools_count", s.toolCount())
                    : T.get(ctx, "mcp_on");
        } else {
            extra = T.get(ctx, "mcp_off");
        }
        if (s.updatedAt > 0) {
            String t = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(s.updatedAt));
            extra += " · " + t;
        }
        TextView nx = new TextView(ctx);
        int extraCol = s.enabled ? ContextCompat.getColor(ctx, R.color.ok)
                : ContextCompat.getColor(ctx, R.color.text_secondary);
        nx.setTextColor(extraCol);
        nx.setTextSize(11);
        nx.setText(extra);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(4);
        info.addView(nx, nlp);

        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 启用开关
        final PillSwitch sw = new PillSwitch(ctx);
        sw.setChecked(s.enabled, false);
        sw.setOnSwitchListener(on -> {
            s.enabled = on;
            McpStore.update(ctx, s);
        });
        row.addView(sw);

        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.setClickable(true);
        card.setOnClickListener(v -> openEdit(s.id));
        return card;
    }

    private void openEdit(long id) {
        Intent i = new Intent(ctx, McpEditActivity.class);
        i.putExtra("server_id", id);
        if (ctx != this && ctx instanceof MainActivity) {
            // 平板弹窗模式：宿主再弹一层真 Dialog，关闭后刷新本页列表
            ((MainActivity) ctx).showDeepPageDialog(i, this::reload);
        } else {
            ctx.startActivity(i);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        reload();
    }

    private void reload() {
        List<McpStore.Server> servers = McpStore.list(ctx);
        listRoot.removeAllViews();
        for (McpStore.Server s : servers) {
            listRoot.addView(buildServerCard(s));
        }
        boolean empty = servers.isEmpty();
        listRoot.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

}