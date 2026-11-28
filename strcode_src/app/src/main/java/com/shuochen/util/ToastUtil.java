package com.shuochen.util;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 统一 Toast 入口：全应用固定样式（浅色白底深字 / 深色深底白字），不提供自定义。
 * 所有业务代码通过此类发提示，不要再直接调用 Toast.makeText。
 */
public final class ToastUtil {

    /** 按 strings 资源 key 显示 */
    public static void show(Context c, String key) {
        showFmt(c, key);
    }

    /** 带格式化参数的显示 */
    public static void showFmt(Context c, String key, Object... args) {
        if (c == null || key == null) return;
        String base = T.get(c, key);
        String text = base;
        if (args != null && args.length > 0) {
            try {
                text = String.format(java.util.Locale.CHINA, base, args);
            } catch (Exception ignored) {
                text = base;
            }
        }
        showInternal(c, text);
    }

    /** 直接显示一段文案（key 仅为兼容调用点，实际不使用） */
    public static void showText(Context c, String key, String literal) {
        if (c == null) return;
        showInternal(c, literal);
    }

    private static void showInternal(Context c, String text) {
        if (text == null) text = "";
        boolean dark = ThemeUtil.isDarkMode(c);
        int bg = dark ? 0xFF2A2E35 : 0xFFFFFFFF;
        int fg = dark ? 0xFFFFFFFF : 0xFF1A1A1A;

        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int padV = dp(c, 10);
        int padH = dp(c, 16);
        box.setPadding(padH, padV, padH, padV);

        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius(dp(c, 12));
        shape.setColor(bg);
        shape.setStroke(dp(c, 1), adjustAlpha(fg, 0x26));
        box.setBackground(shape);

        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(14);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(tv, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Toast toast = new Toast(c.getApplicationContext());
        toast.setView(box);
        toast.setDuration(Toast.LENGTH_SHORT);
        toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, dp(c, 96));
        try {
            toast.show();
        } catch (Throwable ignored) {
            // 极端环境（如后台无 Looper）降级：不抛出，保证业务流程不中断
        }
    }

    private static int adjustAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0x00FFFFFF);
    }

    private static int dp(Context c, int v) {
        return Math.round(c.getResources().getDisplayMetrics().density * v);
    }

    private ToastUtil() {}
}
