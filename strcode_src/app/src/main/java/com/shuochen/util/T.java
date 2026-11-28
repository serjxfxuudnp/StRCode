package com.shuochen.util;

import android.content.Context;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.google.android.material.textfield.TextInputLayout;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 全局文案（T = Text）：所有界面文字以标准 Android res 方式内置在 strings.xml，
 * 运行时从本地资源读取，彻底无网络依赖。
 * 布局里的 TextView 可写 android:tag="text:键名" / "hint:键名" / "desc:键名"，再调用 {@link #apply(View)}。
 */
public final class T {

    private static final Map<String, Integer> ids = new HashMap<>();
    private static volatile boolean ready = true;

    private T() {}

    /** 兼容旧调用：文案从 res 读取，无需加载；立即就绪 */
    public static void load(final Context c) {}

    public static boolean isLoaded() { return true; }

    /** 兼容旧调用：已就绪，立即回调 */
    public static void onReady(Runnable r) { if (r != null) r.run(); }

    /** 取文案：从 res 字符串读取；没有该资源时返回 key 本身（便于发现漏配的键） */
    public static String get(Context c, String key) {
        if (c == null || key == null) return "";
        int id;
        synchronized (ids) { id = ids.containsKey(key) ? ids.get(key) : 0; }
        if (id == 0) {
            id = c.getResources().getIdentifier(key, "string", c.getPackageName());
            synchronized (ids) { ids.put(key, id); }
        }
        return id == 0 ? key : c.getString(id);
    }

    /** 取带占位符的文案并格式化（占位符写错时原样返回，不崩溃） */
    public static String fmt(Context c, String key, Object... args) {
        String s = get(c, key);
        if (args == null || args.length == 0) return s;
        try {
            return String.format(Locale.CHINA, s, args);
        } catch (Exception e) {
            return s;
        }
    }

    /** 系统 API 要求“不能为空”的场合专用取值；回退到应用名 */
    public static String req(Context c, String key) {
        String v = get(c, key);
        if (v != null && !v.trim().isEmpty()) return v;
        v = get(c, "app_name");
        return (v != null && !v.trim().isEmpty()) ? v : key;
    }

    /** 内置默认值（与 get 相同，res 化后默认值即唯一值） */
    public static String defaultOf(Context c, String key) { return get(c, key); }

    // ==================== 应用名 ====================

    private static String appliedLabel = null;

    public static void applyAppLabel(Activity a) {
        String label = get(a, "app_name");
        a.setTitle(label);
        a.setTaskDescription(new android.app.ActivityManager.TaskDescription(label));
        appliedLabel = label;
    }

    public static String appLabel(Context c) {
        return appliedLabel != null ? appliedLabel : get(c, "app_name");
    }

    // ==================== 批量套用 ====================

    /** 递归套用 android:tag="text:键" / "hint:键" / "desc:键" */
    public static void apply(View root) {
        if (root == null) return;
        Object tag = root.getTag();
        if (tag instanceof String) {
            String t = (String) tag;
            if (t.startsWith("text:")) {
                if (root instanceof TextView) ((TextView) root).setText(get(root.getContext(), t.substring(5)));
            } else if (t.startsWith("hint:")) {
                String hint = get(root.getContext(), t.substring(5));
                if (root instanceof TextInputLayout) ((TextInputLayout) root).setHint(hint);
                else if (root instanceof TextView) ((TextView) root).setHint(hint);
            } else if (t.startsWith("desc:")) {
                root.setContentDescription(get(root.getContext(), t.substring(5)));
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) apply(g.getChildAt(i));
        }
    }

    /** 界面就绪：纯 res 已就绪，直接套用即可（保留旧语义） */
    public static void bind(final View root) { apply(root); }
}
