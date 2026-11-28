package com.shuochen.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.JobStore;
import com.shuochen.util.Motion;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;

/**
 * 定时任务新建 / 编辑页：
 * 名称 + 提示词 + 启用开关 + 三种触发模式（间隔 / 每天 / 每周，可组合多时刻），
 * 保存后立即重排精确闹钟。
 */
public class SchedulerEditActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private long jobId = -1;
    private JobStore.Job job;
    private EditText nameEt, msgEt, minuteEt, startEt, endEt, timesEt, daysEt, weekTimeEt;
    private PillSwitch enabledSw;
    private LinearLayout condBox;
    private String mode = "daily";
    private LinearLayout modeRow;
    private TextView saveBtn, delBtn;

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
        jobId = data != null ? data.getLongExtra("job_id", -1) : -1;
        job = jobId > 0 ? JobStore.find(ctx, jobId) : null;
        if (job == null) {
            job = new JobStore.Job();
            jobId = -1;
        }
    }

    /** 平板弹窗复用：构建定时任务编辑页 UI（需要 Intent 参数 job_id） */
    public static View buildDialog(final android.app.Activity host, final Runnable onClose, final Intent data) {
        SchedulerEditActivity p = new SchedulerEditActivity();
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
        title.setText(T.get(ctx, jobId > 0 ? "schedule_edit_title" : "schedule_new_title"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 名称
        addLabel(root, T.get(ctx, "schedule_name"));
        nameEt = input(job.name);
        root.addView(nameEt);

        // 提示词
        addLabel(root, T.get(ctx, "schedule_prompt"));
        msgEt = input(job.message);
        msgEt.setMinLines(3);
        msgEt.setGravity(Gravity.TOP | Gravity.START);
        root.addView(msgEt);

        // 启用开关
        LinearLayout swRow = new LinearLayout(ctx);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView swLbl = new TextView(ctx);
        swLbl.setText(T.get(ctx, "schedule_enabled"));
        swLbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        swLbl.setTextSize(15);
        swLbl.setTypeface(null, Typeface.BOLD);
        swRow.addView(swLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        enabledSw = new PillSwitch(ctx);
        enabledSw.setChecked(job.enabled, false);
        swRow.addView(enabledSw);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.topMargin = dp(6);
        root.addView(swRow, swLp);

        // 触发模式
        addLabel(root, T.get(ctx, "schedule_mode"));
        modeRow = new LinearLayout(ctx);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        addModeTab(modeRow, "interval", T.get(ctx, "schedule_mode_interval"));
        addModeTab(modeRow, "daily", T.get(ctx, "schedule_mode_daily"));
        addModeTab(modeRow, "weekly", T.get(ctx, "schedule_mode_weekly"));
        root.addView(modeRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 条件区
        condBox = new LinearLayout(ctx);
        condBox.setOrientation(LinearLayout.VERTICAL);
        condBox.setPadding(0, dp(4), 0, 0);
        root.addView(condBox);

        // 保存
        saveBtn = new TextView(ctx);
        saveBtn.setText(T.get(ctx, "schedule_save"));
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
        if (jobId > 0) {
            delBtn = new TextView(ctx);
            delBtn.setText(T.get(ctx, "schedule_delete"));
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

        renderMode(job.mode);
        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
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
        et.setTypeface(Typeface.DEFAULT);
        et.setSingleLine(true);
        et.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(dark() ? 0x26FFFFFF : 0x0F000000);
        bg.setStroke(dp(1), dark() ? 0x1FFFFFFF : 0x14000000);
        et.setBackground(bg);
        return et;
    }

    private void addModeTab(LinearLayout parent, String mode, String label) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(14);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(18), dp(9), dp(18), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(10);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> renderMode(mode));
        parent.addView(tv);
        tv.setTag(mode);
    }

    private void renderMode(String mode) {
        this.mode = mode;
        int primary = ContextCompat.getColor(ctx, R.color.primary);
        int onPrimary = ContextCompat.getColor(ctx, R.color.on_primary);
        int idleBg = dark() ? 0x26FFFFFF : 0x0F000000;
        int idleText = ContextCompat.getColor(ctx, R.color.text_secondary);
        for (int i = 0; i < modeRow.getChildCount(); i++) {
            View v = modeRow.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            TextView tv = (TextView) v;
            boolean sel = mode.equals(tv.getTag());
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(18));
            g.setColor(sel ? primary : idleBg());
            tv.setBackground(g);
            tv.setTextColor(sel ? onPrimary : idleText);
            tv.setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
        }
        condBox.removeAllViews();
        if ("interval".equals(mode)) {
            renderInterval();
        } else if ("weekly".equals(mode)) {
            renderWeekly();
        } else {
            renderDaily();
        }
    }

    private int idleBg() {
        return dark() ? 0x26FFFFFF : 0x0F000000;
    }

    private void renderInterval() {
        // 每多少分钟 + 开始/结束
        addLabel(condBox, T.get(ctx, "schedule_minutes"));
        minuteEt = input(String.valueOf(job.intervalMin));
        minuteEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        condBox.addView(minuteEt);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        addLabel(row, T.get(ctx, "schedule_start"));
        startEt = input(job.startTime);
        row.addView(startEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addLabel2(row, T.get(ctx, "schedule_end"));
        endEt = input(job.endTime);
        row.addView(endEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(8);
        condBox.addView(row, rlp);
    }

    private void addLabel2(LinearLayout parent, String text) {
        TextView lbl = new TextView(ctx);
        lbl.setText(text);
        lbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        lbl.setTextSize(12);
        lbl.setTypeface(null, Typeface.BOLD);
        lbl.setGravity(Gravity.END | Gravity.BOTTOM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(46), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(8);
        parent.addView(lbl, lp);
    }

    private void renderDaily() {
        addLabel(condBox, T.get(ctx, "schedule_daily_times"));
        timesEt = input(job.times);
        timesEt.setHint(T.get(ctx, "schedule_daily_times_hint"));
        condBox.addView(timesEt);
    }

    private void renderWeekly() {
        addLabel(condBox, T.get(ctx, "schedule_weekly_days"));
        daysEt = input(job.days);
        daysEt.setHint(T.get(ctx, "schedule_weekly_days_hint"));
        condBox.addView(daysEt);

        addLabel(condBox, T.get(ctx, "schedule_weekly_time"));
        weekTimeEt = input(job.weekTime);
        weekTimeEt.setHint("HH:mm");
        condBox.addView(weekTimeEt);
    }

    private boolean validHm(String s) {
        if (s == null) return false;
        for (String part : s.split("[,，]")) {
            String p = part.trim();
            if (!p.matches("^\\d{1,2}:\\d{2}$")) return false;
            try {
                String[] a = p.split(":");
                int h = Integer.parseInt(a[0]);
                int m = Integer.parseInt(a[1]);
                if (h > 23 || m > 59) return false;
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }

    private void save() {
        String name = nameEt.getText().toString().trim();
        if (name.isEmpty()) name = "定时任务";
        String msg = msgEt.getText().toString().trim();
        if (msg.isEmpty()) {
            ToastUtil.show(ctx, "schedule_prompt_empty");
            return;
        }
        job.name = name;
        job.message = msg;
        job.enabled = enabledSw.isChecked();
        job.mode = mode;
        if ("interval".equals(mode)) {
            int min = 1;
            try {
                min = Integer.parseInt(minuteEt.getText().toString().trim());
            } catch (Exception ignored) {
            }
            if (min < 1 || min > 1440) min = 1;
            job.intervalMin = min;
            job.startTime = startEt.getText().toString().trim();
            job.endTime = endEt.getText().toString().trim();
            if (!validHm(job.startTime) || !validHm(job.endTime)) {
                ToastUtil.show(ctx, "schedule_time_invalid");
                return;
            }
        } else if ("weekly".equals(mode)) {
            job.days = daysEt.getText().toString().trim();
            job.weekTime = weekTimeEt.getText().toString().trim();
            if (job.days.isEmpty() || !validHm(job.weekTime)) {
                ToastUtil.show(ctx, "schedule_time_invalid");
                return;
            }
        } else {
            job.times = timesEt.getText().toString().trim();
            if (job.times.isEmpty() || !validHm(job.times)) {
                ToastUtil.show(ctx, "schedule_time_invalid");
                return;
            }
        }

        if (jobId > 0) {
            JobStore.update(ctx, job);
        } else {
            jobId = JobStore.add(ctx, job);
            job.id = jobId;
        }
        JobStore.schedule(ctx, job);
        ToastUtil.show(ctx, "schedule_saved");
        closeAction.run();
    }

    private void confirmDelete() {
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(ContextCompat.getDrawable(ctx, R.drawable.menu_bg));
        content.setPadding(dp(20), dp(16), dp(20), dp(12));

        TextView title = new TextView(ctx);
        title.setText(T.get(ctx, "schedule_delete"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        content.addView(title);

        TextView msg = new TextView(ctx);
        msg.setText(T.get(ctx, "schedule_delete_confirm"));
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
            JobStore.remove(ctx, jobId);
            ToastUtil.show(ctx, "schedule_deleted");
            closeAction.run();
        });
        d.show();
    }
}