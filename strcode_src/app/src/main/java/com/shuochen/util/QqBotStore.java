package com.shuochen.util;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * QQ 机器人配置存储：AppID / AppSecret / 启用开关。
 * 默认关闭，仅在用户手动开启并填全参数后才建立长连接。
 */
public final class QqBotStore {

    private static final String SP = "qqbot";

    private QqBotStore() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(SP, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) {
        return sp(c).getBoolean("enabled", false);
    }

    public static void setEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("enabled", v).apply();
    }

    public static String getAppId(Context c) {
        String v = sp(c).getString("app_id", "");
        return v == null ? "" : v;
    }

    public static void setAppId(Context c, String v) {
        sp(c).edit().putString("app_id", v == null ? "" : v.trim()).apply();
    }

    public static String getSecret(Context c) {
        String v = sp(c).getString("app_secret", "");
        return v == null ? "" : v;
    }

    public static void setSecret(Context c, String v) {
        sp(c).edit().putString("app_secret", v == null ? "" : v.trim()).apply();
    }

    public static long getConvId(Context c, String key) { return sp(c).getLong("conv_" + key, 0L); } public static void setConvId(Context c, String key, long convId) { sp(c).edit().putLong("conv_" + key, convId).apply(); } public static void clearConvId(Context c, String key) { sp(c).edit().remove("conv_" + key).apply(); } public static boolean isSandbox(Context c) { return sp(c).getBoolean("sandbox", true); } public static void setSandbox(Context c, boolean v) { sp(c).edit().putBoolean("sandbox", v).apply(); }
    public static boolean isAutoAllow(Context c) { return sp(c).getBoolean("auto_allow", false); } public static void setAutoAllow(Context c, boolean v) { sp(c).edit().putBoolean("auto_allow", v).apply(); } public static boolean isConfigured(Context c) {
        return !getAppId(c).isEmpty() && !getSecret(c).isEmpty();
    }
}
