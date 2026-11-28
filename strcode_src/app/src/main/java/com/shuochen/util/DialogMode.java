package com.shuochen.util;

import android.app.Activity;
import android.content.Context;

/**
 * 页面弹窗模式：已废弃 Activity 伪装弹窗的方案。
 *
 * 原因：启动一个新 Activity 再伪装成弹窗，会把宿主 MainActivity 压到后台并停止绘制，
 * 在 MIUI/HyperOS 上弹窗背后呈现纯黑。正确的做法是用真正的 Dialog（附着在宿主 Activity 上），
 * 宿主始终在前台，背后界面正常显示。
 *
 * 目前平板端设置页已改为由 MainActivity 直接弹出真 Dialog（见 MainActivity.showSettingsDialog）。
 * 这里保留为 no-op，使历史接入的页面恢复为普通全屏 Activity，避免出现黑屏弹窗。
 */
public final class DialogMode {
    private DialogMode() {}

    /** 是否处于宽屏（平板）布局，保留给需要的调用方 */
    public static boolean isDialogMode(Context c) {
        return Layouts.pinNav(c);
    }

    /** 不再切换主题，始终返回 false（页面走普通全屏） */
    public static boolean applyTheme(Activity a) {
        return false;
    }

    /** 不再设置弹窗窗口参数 */
    public static void setupWindow(Activity a, boolean dialog) {
        // no-op
    }
}
