package com.shuochen.ui;

import android.content.Context;
import android.content.res.Configuration;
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

import com.shuochen.R;
import com.shuochen.util.T;

/**
 * 隐私政策页（本地内置文本，不跳转外部网站）。
 * 内容与 AboutActivity 同风格的 HyperOS 柔性玻璃卡片展示，
 * 支持暗色模式。
 */
public class PrivacyActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildView());
    }

    /** 平板弹窗复用：构建隐私政策页 UI */
    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        PrivacyActivity p = new PrivacyActivity();
        p.ctx = host;
        p.closeAction = onClose;
        View v = p.buildView();
        v.setTag(p);
        return v;
    }

    public View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        boolean dark = isDarkMode();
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
        title.setText(T.get(ctx, "about_privacy"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 内容卡片
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(24));
        cardBg.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        cardBg.setStroke(dp(1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        card.setBackground(cardBg);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        root.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String content = ctx.getString(R.string.privacy_content);
        String[] sections = content.split("\\n");
        for (int i = 0; i < sections.length; i++) {
            String sec = sections[i].trim();
            if (sec.isEmpty()) continue;
            TextView tv = new TextView(ctx);
            tv.setText(sec);
            tv.setTextSize(sec.startsWith("一、") || sec.startsWith("二、") || sec.startsWith("三、")
                    || sec.startsWith("四、") || sec.startsWith("五、") || sec.startsWith("六、")
                    || sec.startsWith("七、") ? 15 : 14);
            if (sec.startsWith("一、") || sec.startsWith("二、") || sec.startsWith("三、")
                    || sec.startsWith("四、") || sec.startsWith("五、") || sec.startsWith("六、")
                    || sec.startsWith("七、")) {
                tv.setTypeface(null, Typeface.BOLD);
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
            } else {
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            }
            tv.setLineSpacing(dp(5), 1.0f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            lp.bottomMargin = dp(2);
            card.addView(tv, lp);
        }

        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    private boolean isDarkMode() {
        return com.shuochen.util.ThemeUtil.isDarkMode(ctx);
    }
}