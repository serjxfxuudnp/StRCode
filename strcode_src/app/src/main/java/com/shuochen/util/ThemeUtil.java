package com.shuochen.util;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * 主题工具：支持「跟随系统 / 浅色 / 深色」三种模式。
 * 通过 AppCompatDelegate.setDefaultNightMode 全局生效（工程主题为 DayNight，资源自动适配），
 * 手动判断暗色的页面统一走 isDark()，保证与用户选择一致。
 */
public final class ThemeUtil {

    private ThemeUtil() {}

    /** 应用当前保存的主题模式（App 启动与切换时调用） */
    public static void apply(Context c) {
        String mode = Config.getThemeMode(c);
        int night;
        if ("dark".equals(mode)) {
            night = AppCompatDelegate.MODE_NIGHT_YES;
        } else if ("light".equals(mode)) {
            night = AppCompatDelegate.MODE_NIGHT_NO;
        } else {
            night = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        AppCompatDelegate.setDefaultNightMode(night);
    }

    /** 当前是否深色（手动模式下与用户选择一致，跟随模式下读系统） */
    public static boolean isDarkMode(Context c) {
        String mode = Config.getThemeMode(c);
        if ("dark".equals(mode)) return true;
        if ("light".equals(mode)) return false;
        Configuration cfg = c.getResources().getConfiguration();
        int uiMode = cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (Build.VERSION.SDK_INT >= 29) {
            return uiMode == Configuration.UI_MODE_NIGHT_YES;
        }
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }
}