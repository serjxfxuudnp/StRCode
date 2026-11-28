package com.shuochen.util;

import android.app.Activity;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * 平板全屏：隐藏状态栏与导航栏，覆盖所有页面；窗口宽度不足 600dp（手机/小窗）恢复系统栏。
 * 判定与常驻侧栏共用同一个开关（窗口宽度 ≥600dp 判定），保持"平板=全屏"一致行为。
 */
public final class Fullscreen {

    private Fullscreen() {}

    /** 在 Activity 的 onCreate / onResume / onConfigurationChanged 里调用 */
    public static void applyIfTablet(Activity a) {
        WindowInsetsControllerCompat ctl =
                WindowCompat.getInsetsController(a.getWindow(), a.getWindow().getDecorView());
        if (!Layouts.pinNav(a)) {
            // 小窗口 / 手机：恢复系统栏（从平板窗口缩小时）
            WindowCompat.setDecorFitsSystemWindows(a.getWindow(), true);
            ctl.show(WindowInsetsCompat.Type.systemBars());
            ctl.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT);
            return;
        }
        WindowCompat.setDecorFitsSystemWindows(a.getWindow(), false);
        ctl.hide(WindowInsetsCompat.Type.systemBars());
        ctl.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }
}
