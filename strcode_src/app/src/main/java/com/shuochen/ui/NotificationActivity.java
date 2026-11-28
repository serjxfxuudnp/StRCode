package com.shuochen.ui;

import android.app.Activity;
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
import com.shuochen.util.Config;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;

/**
 * 通知设置页：管理任务进行时 / 任务完成后的通知开关。
 * 开关即时生效并持久化到 SharedPreferences。
 * UI 由 buildDialog 构建，手机端 Activity 与平板端真 Dialog 共用。
 */
public class NotificationActivity extends AppCompatActivity {

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildDialog(this, this::finish));
    }

    /** 平板端弹窗复用：构建页面 UI。onClose 用于关闭弹窗/Activity。 */
    public static View buildDialog(final Activity host, final Runnable onClose) {
        boolean dark = ThemeUtil.isDarkMode(host);
        ScrollView sv = new ScrollView(host);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
                sv.setBackgroundColor(ContextCompat.getColor(host, R.color.surface));
        if (com.shuochen.util.DialogMode.isDialogMode(host)) {
            android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable();
            card.setColor(ContextCompat.getColor(host, R.color.surface));
            card.setCornerRadius(dp(host, 24));
            card.setStroke(dp(host, 1), ContextCompat.getColor(host, R.color.border));
            sv.setBackground(card);
        }

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(host, 16), dp(host, 14), dp(host, 16), dp(host, 24));
        sv.addView(root);

        // 顶部标题栏
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(host, 8), 0, dp(host, 8));

        ImageButton back = new ImageButton(host);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(host, R.drawable.icon_bg_solid));
        back.setOnClickListener(v -> onClose.run());
        header.addView(back);

        TextView title = new TextView(host);
        title.setText(T.get(host, "settings_notification"));
        title.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(host, 10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 说明
        TextView desc = new TextView(host);
        desc.setText(T.get(host, "notification_desc"));
        desc.setTextColor(ContextCompat.getColor(host, R.color.text_secondary));
        desc.setTextSize(13);
        desc.setLineSpacing(dp(host, 4), 1.0f);
        desc.setPadding(dp(host, 4), dp(host, 10), dp(host, 4), dp(host, 4));
        root.addView(desc);

        // ---------- 任务进行时通知 ----------
        root.addView(switchRow(host,
                T.get(host, "notify_task_start"),
                T.get(host, "notify_task_start_desc"),
                Config.isNotifyTaskStart(host)),
                cardLp(host));
        // ---------- 任务完成后通知 ----------
        root.addView(switchRow(host,
                T.get(host, "notify_task_done"),
                T.get(host, "notify_task_done_desc"),
                Config.isNotifyTaskDone(host)),
                cardLp(host));

        com.shuochen.util.TopScrim.apply(host, sv);
        return sv;
    }

    private static int dp(Activity host, int v) {
        return Math.round(host.getResources().getDisplayMetrics().density * v);
    }

    /** 单行开关卡片：标题 + 说明 + 右侧 PillSwitch（即时生效） */
    private static LinearLayout switchRow(Activity host, String label, String descText, boolean initChecked) {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        boolean dark = ThemeUtil.isDarkMode(host);
        GradientDrawable bgs = new GradientDrawable();
        bgs.setCornerRadius(dp(host, 24));
        bgs.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        bgs.setStroke(dp(host, 1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        card.setBackground(bgs);
        card.setPadding(dp(host, 18), dp(host, 14), dp(host, 18), dp(host, 14));

        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView lbl = new TextView(host);
        lbl.setText(label);
        lbl.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        lbl.setTextSize(15);
        texts.addView(lbl);
        TextView subTv = new TextView(host);
        subTv.setText(descText);
        subTv.setTextColor(ContextCompat.getColor(host, R.color.text_secondary));
        subTv.setTextSize(12);
        subTv.setPadding(0, dp(host, 3), 0, 0);
        texts.addView(subTv);
        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        PillSwitch sw = new PillSwitch(host);
        sw.setChecked(initChecked, false);
        sw.setOnSwitchListener(on -> {
            if (label.equals(T.get(host, "notify_task_start"))) {
                Config.setNotifyTaskStart(host, on);
            } else if (label.equals(T.get(host, "notify_task_done"))) {
                Config.setNotifyTaskDone(host, on);
            }
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.leftMargin = dp(host, 12);
        card.addView(sw, swLp);
        return card;
    }

    private static LinearLayout.LayoutParams cardLp(Activity host) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(host, 12);
        return lp;
    }
}
