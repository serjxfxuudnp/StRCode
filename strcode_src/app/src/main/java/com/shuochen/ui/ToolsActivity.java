package com.shuochen.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.R;
import com.shuochen.util.Config;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToolGroups;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 工具管理页：按功能分组展示 AI 本地工具。
 * 主视图=分组小卡片，每张卡片外有分组总开关（一键停用整组），点卡片进入详情页单独控制组内每个工具。
 * 关闭的工具/分组不再注入给模型。开关即时生效并持久化，分组开关与单工具开关互不干扰。
 */
public class ToolsActivity extends AppCompatActivity {

    private boolean dark;
    private LinearLayout root;          // 内容容器（主视图/详情视图切换）
    private Set<String> knownTools;     // tools.json 中存在的工具名，用于过滤分组里已删除的工具

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dark = ThemeUtil.isDarkMode(ctx);
        knownTools = loadToolNames();
        setContentView(buildView());
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        ToolsActivity p = new ToolsActivity();
        p.ctx = host;
        p.closeAction = onClose;
        p.dark = ThemeUtil.isDarkMode(host);
        p.knownTools = p.loadToolNames();
        if (com.shuochen.util.DialogMode.isDialogMode(host)) {
            // 弹窗模式：根容器画圆角卡片（在 buildView 内通过 ctx 判断）
        }
        return p.buildView();
    }

    public View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
                sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));

        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(24));
        sv.addView(root);
        if (com.shuochen.util.DialogMode.isDialogMode(ctx)) {
            android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable();
            card.setColor(ContextCompat.getColor(ctx, R.color.surface));
            card.setCornerRadius(dp(24));
            card.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.border));
            sv.setBackground(card);
        }
        showGroupList();
        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    // ==================== 主视图：分组卡片 ====================

    private void showGroupList() {
        root.removeAllViews();
        root.addView(header(T.get(ctx, "settings_tools")));

        for (ToolGroups.Group g : ToolGroups.GROUPS) {
            root.addView(groupCard(g));
        }
    }

    /** 一张分组卡片：组名 + 工具数/启用数 + 分组总开关；点卡片进详情 */
    private View groupCard(ToolGroups.Group g) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(20));
        cardBg.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        cardBg.setStroke(dp(1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        card.setBackground(cardBg);
        card.setPadding(dp(16), dp(14), dp(14), dp(14));

        List<String> tools = availableTools(g);
        boolean groupOff = Config.isGroupDisabled(ctx, g.id);
        int enabled = 0;
        for (String t : tools) if (!Config.isToolDisabledBySelf(ctx, t)) enabled++;

        // 左侧文字区
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(ctx);
        name.setText(g.name);
        name.setTextSize(15);
        name.setTypeface(null, Typeface.BOLD);
        name.setTextColor(ContextCompat.getColor(ctx,
                groupOff ? R.color.text_secondary : R.color.text_primary));
        texts.addView(name);

        TextView sub = new TextView(ctx);
        if (groupOff) {
            sub.setText(T.get(ctx, "tools_group_all_off"));
        } else {
            sub.setText(T.fmt(ctx, "tools_group_count", tools.size(), enabled));
        }
        sub.setTextSize(12);
        sub.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        sub.setPadding(0, dp(3), 0, 0);
        texts.addView(sub);
        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 右侧分组总开关
        PillSwitch sw = new PillSwitch(ctx);
        sw.setChecked(!groupOff, false);
        sw.setOnSwitchListener(on -> {
            Config.setGroupDisabled(ctx, g.id, !on);
            showGroupList(); // 刷新卡片状态（灰化、启用数）
        });
        // PillSwitch 自带点击监听会消费事件，不会穿透到卡片的"进入详情"
        card.addView(sw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 点卡片其余区域进入详情
        card.setOnClickListener(v -> showGroupDetail(g));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    // ==================== 详情视图：组内工具逐个开关 ====================

    private void showGroupDetail(ToolGroups.Group g) {
        root.removeAllViews();
        root.addView(headerWithBack(T.get(ctx, "settings_tools"), v -> showGroupList()));

        TextView title = new TextView(ctx);
        title.setText(g.name);
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setPadding(dp(4), dp(8), dp(4), dp(4));
        root.addView(title);

        // 分组总开关（详情页也放一个，方便）
        LinearLayout groupRow = new LinearLayout(ctx);
        groupRow.setOrientation(LinearLayout.HORIZONTAL);
        groupRow.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable gb = new GradientDrawable();
        gb.setCornerRadius(dp(18));
        gb.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        gb.setStroke(dp(1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        groupRow.setBackground(gb);
        groupRow.setPadding(dp(16), dp(12), dp(14), dp(12));
        TextView gl = new TextView(ctx);
        gl.setText(T.get(ctx, "tools_group_master"));
        gl.setTextSize(14);
        gl.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        groupRow.addView(gl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        PillSwitch groupSw = new PillSwitch(ctx);
        boolean groupOff = Config.isGroupDisabled(ctx, g.id);
        groupSw.setChecked(!groupOff, false);
        groupSw.setOnSwitchListener(on -> {
            Config.setGroupDisabled(ctx, g.id, !on);
            showGroupDetail(g);
        });
        groupRow.addView(groupSw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams growLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        growLp.bottomMargin = dp(12);
        groupRow.setLayoutParams(growLp);
        root.addView(groupRow);

        // 组内工具卡片
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(20));
        cardBg.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        cardBg.setStroke(dp(1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        card.setBackground(cardBg);
        card.setPadding(dp(16), dp(6), dp(16), dp(6));

        List<String> tools = availableTools(g);
        for (int i = 0; i < tools.size(); i++) {
            String tool = tools.get(i);
            card.addView(toolRow(g, tool));
            if (i < tools.size() - 1) {
                View divider = new View(ctx);
                divider.setBackgroundColor(dark ? 0x14FFFFFF : 0x0F000000);
                card.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }
        root.addView(card);
    }

    private View toolRow(ToolGroups.Group g, String tool) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(11));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView lbl = new TextView(ctx);
        String label = toolLabel(tool);
        lbl.setText(label);
        lbl.setTextSize(14);
        lbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        lbl.setMaxLines(1);
        lbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(lbl);
        TextView sub = new TextView(ctx);
        sub.setText(tool);
        sub.setTextSize(11);
        sub.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        PillSwitch sw = new PillSwitch(ctx);
        // 用"自身"状态显示，不受分组总开关影响；分组关闭时置灰但仍可预设
        boolean selfDisabled = Config.isToolDisabledBySelf(ctx, tool);
        sw.setChecked(!selfDisabled, false);
        sw.setOnSwitchListener(on -> Config.setToolDisabled(ctx, tool, !on));
        row.addView(sw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    // ==================== 公共组件 / 数据 ====================

    /** 分组里实际存在的工具（过滤掉已从 tools.json 删除的） */
    private List<String> availableTools(ToolGroups.Group g) {
        List<String> out = new ArrayList<>();
        for (String t : g.tools) if (knownTools.contains(t)) out.add(t);
        return out;
    }

    private LinearLayout header(String text) {
        return headerWithBack(text, v -> closeAction.run());
    }

    private LinearLayout headerWithBack(String text, View.OnClickListener backAction) {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(8), 0, dp(8));
        ImageButton back = new ImageButton(ctx);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(ctx, R.drawable.icon_bg_solid));
        back.setOnClickListener(backAction);
        header.addView(back);
        TextView title = new TextView(ctx);
        title.setText(text);
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        return header;
    }

    /** 工具中文名：沿用 strings.xml 的 tool_* 文案，缺失则用英文工具名兜底 */
    private String toolLabel(String tool) {
        int id = ctx.getResources().getIdentifier("tool_" + tool, "string", ctx.getPackageName());
        if (id != 0) {
            String s = ctx.getString(id);
            if (s != null && !s.isEmpty()) return s;
        }
        return tool;
    }

    /** 读取 tools.json 中所有工具名 */
    private Set<String> loadToolNames() {
        Set<String> names = new HashSet<>();
        try (java.io.InputStream in = ctx.getResources().openRawResource(R.raw.tools)) {
            byte[] buf = new byte[in.available()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            JsonArray arr = JsonParser.parseString(new String(buf, 0, off, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray();
            for (JsonElement e : arr) {
                JsonObject o = e.getAsJsonObject();
                if (o.has("function") && o.getAsJsonObject("function").has("name")) {
                    names.add(o.getAsJsonObject("function").get("name").getAsString());
                }
            }
        } catch (Exception ignored) {
        }
        return names;
    }

    @Override public void onBackPressed() {
        // 详情页返回主视图由顶部返回按钮处理；这里保持默认（关闭页面）
        super.onBackPressed();
    }
}
