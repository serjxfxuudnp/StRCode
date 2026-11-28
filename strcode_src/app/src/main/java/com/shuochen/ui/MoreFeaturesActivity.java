package com.shuochen.ui;

import android.app.Activity;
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
import com.shuochen.local.QqBot;
import com.shuochen.util.Config;
import com.shuochen.util.QqBotStore;
import com.shuochen.util.RemoteAssets;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;

/**
 * 更多功能页：把设置页收起的 8 个进阶入口集中到一个独立页面展示。
 * 手机端为全屏 Activity；平板端由 MainActivity 通过 buildDialog 压入设置弹窗页面栈。
 */
public class MoreFeaturesActivity extends AppCompatActivity {

    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildView());
    }

    /** 平板弹窗模式入口（由 MainActivity.pushSettingsPage 反射调用） */
    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        MoreFeaturesActivity p = new MoreFeaturesActivity();
        p.ctx = host;
        p.closeAction = onClose;
        return p.buildView();
    }

    public View buildView() {
        boolean dialogMode = ctx instanceof MainActivity
                || com.shuochen.util.Layouts.pinNav(ctx);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.settings_bg));
        if (dialogMode) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(ContextCompat.getColor(ctx, R.color.settings_bg));
            bg.setCornerRadius(dp(24));
            sv.setBackground(bg);
        }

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
        title.setText(T.get(ctx, "settings_more_features"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 8 个进阶入口
        card(root, "ic_knowledge", T.get(ctx, "settings_knowledge"),
                T.get(ctx, "settings_knowledge_val"), KnowledgeActivity.class);
        card(root, "ic_memory", T.get(ctx, "settings_memory"),
                T.get(ctx, "settings_memory_val"), MemoryActivity.class);
        card(root, "ic_mcp", T.get(ctx, "settings_mcp"),
                T.get(ctx, "settings_mcp_val"), McpListActivity.class);
        card(root, "ic_qqbot", T.get(ctx, "settings_qqbot"), qqbotValue(), QqBotActivity.class);
        card(root, "ic_voice", T.get(ctx, "settings_voice"), voiceValue(), VoiceActivity.class);
        card(root, "ic_personal", T.get(ctx, "settings_personal"),
                T.get(ctx, "settings_personal_val"), PersonalizeActivity.class);
        card(root, "ic_schedule", T.get(ctx, "settings_schedule"),
                T.get(ctx, "settings_schedule_val"), SchedulerActivity.class);
        card(root, "ic_tools", T.get(ctx, "settings_tools"),
                T.get(ctx, "settings_tools_val"), ToolsActivity.class);

        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    /** 与设置页一致的白底圆角可点击卡片 */
    private void card(LinearLayout body, String iconName, String title, String value, Class<?> target) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(ContextCompat.getColor(ctx, R.color.settings_card));
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(10);
        body.addView(c, clp);

        ImageView icon = new ImageView(ctx);
        RemoteAssets.get().into(icon, iconName);
        c.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));

        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        tv.setTextSize(15);
        tv.setPadding(dp(12), 0, 0, 0);
        c.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView val = new TextView(ctx);
        val.setText(value);
        val.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        val.setTextSize(14);
        c.addView(val);

        c.setClickable(true);
        c.setOnClickListener(v -> open(target));
    }

    private void open(Class<?> target) {
        Intent i = new Intent(ctx, target);
        if (ctx != this && ctx instanceof MainActivity) {
            // 平板弹窗模式：再压一层真 Dialog，返回后回到本页
            ((MainActivity) ctx).showDeepPageDialog(i, null);
        } else {
            ctx.startActivity(i);
        }
    }

    private String voiceValue() {
        if (!Config.isVoiceEnabled(ctx)) return T.get(ctx, "settings_voice_off");
        if ("model".equals(Config.getVoiceMode(ctx))) return T.get(ctx, "settings_voice_model");
        return T.get(ctx, "settings_voice_system");
    }

    private String qqbotValue() {
        if (!QqBotStore.isEnabled(ctx)) return T.get(ctx, "settings_qqbot_off");
        String st = QqBot.state();
        if (QqBot.ST_ONLINE.equals(st)) return T.get(ctx, "settings_qqbot_on");
        if (QqBot.ST_ERROR.equals(st)) return T.get(ctx, "settings_qqbot_err");
        return T.get(ctx, "settings_qqbot_ing");
    }
}
