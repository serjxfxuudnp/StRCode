package com.shuochen.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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

import com.shuochen.R;
import com.shuochen.util.Config;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;

/**
 * 个性化页：自定义 AI 提示词（system prompt）。
 * 保存后作为全局提示注入对话（LocalEngine 中置于最前）；留空保存恢复默认。
 */
public class PersonalizeActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private final java.util.concurrent.atomic.AtomicReference<EditText> promptRef = new java.util.concurrent.atomic.AtomicReference<>();

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(buildView());
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        PersonalizeActivity p = new PersonalizeActivity();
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
        title.setText(T.get(ctx, "settings_personal"));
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
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        root.addView(card, cardLp());

        TextView desc = new TextView(ctx);
        desc.setText(T.get(ctx, "personal_desc"));
        desc.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        desc.setTextSize(13);
        desc.setLineSpacing(dp(4), 1.0f);
        card.addView(desc);

        EditText prompt = new EditText(ctx);
        prompt.setBackground(ContextCompat.getDrawable(ctx, R.drawable.menu_bg));
        prompt.setPadding(dp(14), dp(12), dp(14), dp(12));
        prompt.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        prompt.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        prompt.setTextSize(14);
        prompt.setMinLines(6);
        prompt.setGravity(Gravity.TOP | Gravity.START);
        prompt.setText(Config.getSystemPrompt(ctx));
        promptRef.set(prompt);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(14);
        card.addView(prompt, plp);

        // 保存按钮
        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        TextView save = new TextView(ctx);
        save.setText(T.get(ctx, "personal_save"));
        save.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        save.setTextSize(15);
        save.setTypeface(null, Typeface.BOLD);
        save.setPadding(dp(28), dp(10), dp(28), dp(10));
        GradientDrawable saveBg = new GradientDrawable();
        saveBg.setCornerRadius(dp(20));
        saveBg.setColor(ContextCompat.getColor(ctx, R.color.primary));
        save.setBackground(saveBg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(14);
        btns.addView(save, slp);
        card.addView(btns);

        save.setOnClickListener(v -> {
            String text = promptRef.get() == null ? "" : promptRef.get().getText().toString().trim();
            Config.setSystemPrompt(ctx, text);
            if (text.isEmpty()) {
                ToastUtil.show(ctx, "personal_cleared");
            } else {
                ToastUtil.show(ctx, "personal_saved");
            }
            closeAction.run();
        });

        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        return lp;
    }
}