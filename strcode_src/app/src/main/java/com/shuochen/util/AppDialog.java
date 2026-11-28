package com.shuochen.util;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.shuochen.R;

/**
 * App 统一风格弹窗：圆角纯色卡片（menu_bg）+ 自定义标题/正文/按钮 + 居中 + 淡入 + 黑色遮罩。
 * 禁止再直接使用 android.app.AlertDialog / MaterialAlertDialogBuilder，避免出现安卓原生样式。
 */
public final class AppDialog {

    /** 提交回调：返回 true 表示校验通过并关闭弹窗，false 保持打开 */
    public interface OnSubmit {
        boolean onSubmit(Dialog d);
    }

    private AppDialog() {}

    private static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    /** 确认框：标题 + 正文 + 取消/确定 */
    public static Dialog confirm(Activity a, String title, CharSequence message,
                                 String cancelText, String okText, boolean danger, Runnable onOk) {
        return form(a, title, message, null, cancelText, okText, danger, d -> {
            if (onOk != null) onOk.run();
            return true;
        });
    }

    /** 表单框：标题 + 正文 + 自定义内容 + 取消/确定；onSubmit 返回 false 时弹窗不关闭 */
    public static Dialog form(Activity a, String title, CharSequence message, View content,
                              String cancelText, String okText, boolean danger, OnSubmit onSubmit) {
        return form(a, title, message, content, cancelText, null, okText, danger, onSubmit);
    }

    /** 确认框：副按钮可带自定义动作（如“复制”） */
    public static Dialog confirm(Activity a, String title, CharSequence message,
                                 String cancelText, Runnable onCancel,
                                 String okText, boolean danger, Runnable onOk) {
        return form(a, title, message, null, cancelText, onCancel, okText, danger, d -> {
            if (onOk != null) onOk.run();
            return true;
        });
    }

    /** 表单框完整形态：cancelAction 不为空时点副按钮先执行动作再关闭 */
    public static Dialog form(Activity a, String title, CharSequence message, View content,
                              String cancelText, Runnable cancelAction,
                              String okText, boolean danger, OnSubmit onSubmit) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.menu_bg);
        root.setPadding(dp(a, 20), dp(a, 18), dp(a, 20), dp(a, 10));

        if (!TextUtils.isEmpty(title)) {
            TextView t = new TextView(a);
            t.setText(title);
            t.setTextSize(16);
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            t.setTextColor(ContextCompat.getColor(a, R.color.text_primary));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(a, 8);
            root.addView(t, lp);
        }

        if (!TextUtils.isEmpty(message)) {
            TextView m = new TextView(a);
            m.setText(message);
            m.setTextSize(14);
            m.setLineSpacing(dp(a, 3), 1f);
            m.setTextColor(ContextCompat.getColor(a, R.color.text_secondary));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(a, 6);
            root.addView(m, lp);
        }

        if (content != null) {
            if (content.getParent() != null) {
                ((ViewGroup) content.getParent()).removeView(content);
            }
            root.addView(content, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = dp(a, 8);
        root.addView(bar, barLp);

        final Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        if (!TextUtils.isEmpty(cancelText)) {
            TextView cancel = new TextView(a);
            cancel.setText(cancelText);
            cancel.setTextSize(14);
            cancel.setTextColor(ContextCompat.getColor(a, R.color.text_secondary));
            cancel.setGravity(Gravity.CENTER);
            cancel.setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10));
            pressable(cancel);
            cancel.setOnClickListener(v -> {
                if (cancelAction != null) cancelAction.run();
                dlg.dismiss();
            });
            bar.addView(cancel);
        }

        TextView ok = new TextView(a);
        ok.setText(TextUtils.isEmpty(okText) ? "确定" : okText);
        ok.setTextSize(15);
        ok.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        ok.setTextColor(ContextCompat.getColor(a, danger ? R.color.err : R.color.primary));
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(dp(a, 14), dp(a, 10), dp(a, 4), dp(a, 10));
        pressable(ok);
        ok.setOnClickListener(v -> {
            if (onSubmit == null || onSubmit.onSubmit(dlg)) dlg.dismiss();
        });
        bar.addView(ok);

        dlg.setContentView(root);
        dlg.setCanceledOnTouchOutside(true);

        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int max = a.getResources().getDimensionPixelSize(R.dimen.dialog_max_width);
            int width = Math.min(max,
                    Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.88f));
            w.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }

        Motion.enterDialog(dlg, a);
        dlg.show();
        return dlg;
    }

    /** 轻微按压反馈，避免按钮点击像原生系统控件 */
    private static void pressable(final View v) {
        v.setOnTouchListener((view, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            return false;
        });
    }
}
