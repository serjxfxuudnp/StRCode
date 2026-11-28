package com.shuochen.ui;

import android.graphics.Color;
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
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.Config;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;

/**
 * 主题页：选择界面显示模式（跟随系统 / 浅色 / 深色）。
 * 通过 AppCompatDelegate 全局生效（主题为 DayNight，资源自动适配），
 * 手动判断暗色的页面统一走 ThemeUtil.isDark，保证选择一致。
 */
public class ThemeActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    private TextView followVal, lightVal, darkVal;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(buildView());
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        ThemeActivity p = new ThemeActivity();
        p.ctx = host;
        p.closeAction = onClose;

        return p.buildView();
    }

    public View buildView() {
        boolean dark = ThemeUtil.isDarkMode(ctx);
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
                sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(24));
        sv.addView(root);

        // 顶部标题栏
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
        title.setText(T.get(ctx, "settings_theme"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 说明
        TextView desc = new TextView(ctx);
        desc.setText(T.get(ctx, "theme_desc"));
        desc.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        desc.setTextSize(13);
        desc.setLineSpacing(dp(4), 1.0f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(8);
        dlp.bottomMargin = dp(4);
        root.addView(desc, dlp);

        // 三个选项卡片
        root.addView(optionCard(dark, T.get(ctx, "theme_follow"), "system"));
        root.addView(optionCard(dark, T.get(ctx, "theme_light"), "light"));
        root.addView(optionCard(dark, T.get(ctx, "theme_dark"), "dark"));

        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    /** 返回选项行（点击切换并立即生效） */
    private LinearLayout optionCard(boolean dark, String label, String mode) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(18), dp(14));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(18));
        cardBg.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        cardBg.setStroke(dp(1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        row.setBackground(cardBg);

        TextView lv = new TextView(ctx);
        lv.setText(label);
        lv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        lv.setTextSize(15);
        row.addView(lv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView mark = new TextView(ctx);
        mark.setText("○");
        mark.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        mark.setTextSize(18);
        row.addView(mark);
        refreshMark(mark, mode);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);

        row.setOnClickListener(v -> {
            String cur = Config.getThemeMode(ctx);
            if (cur.equals(mode)) return;
            Config.setThemeMode(ctx, mode);
            ThemeUtil.apply(ctx);
            // 手机端重建页面应用新主题；弹窗端关闭弹窗（下次打开即为新主题）
            if (ctx == this) recreate(); else closeAction.run();
            ToastUtil.show(ctx, "theme_changed");
        });
        return row;
    }

    private void refreshMark(TextView mark, String mode) {
        boolean selected = Config.getThemeMode(ctx).equals(mode);
        mark.setText(selected ? "●" : "○");
        mark.setTextColor(ContextCompat.getColor(ctx,
                selected ? R.color.primary : R.color.text_secondary));
    }
}