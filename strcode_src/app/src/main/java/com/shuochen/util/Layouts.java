package com.shuochen.util;

import android.content.Context;
import android.content.res.Resources;

import com.shuochen.R;

/**
 * 手机 / 平板的布局度量。
 * 数值全部来自 res/values-w600dp、values-w960dp 变体（按“当前窗口宽度”匹配，
 * 自由窗口/分屏调整大小时自动切换），与网页版 CSS 断点一一对应：
 *   768~1023 → 侧栏 280px、.msg-col max-width min(70%,640px)、列表左右 padding 18px、.panel 380px
 *   ≥1024    → 侧栏 300px
 */
public final class Layouts {

    private Layouts() {}

    /** 当前窗口宽度（dp），随自由窗口 / 分屏尺寸实时变化，不依赖设备最小宽度 */
    public static int windowWidthDp(Context c) {
        return c.getResources().getConfiguration().screenWidthDp;
    }

    /** 当前窗口高度（dp） */
    public static int windowHeightDp(Context c) {
        return c.getResources().getConfiguration().screenHeightDp;
    }

    /**
     * 平板布局：窗口够宽（≥600dp）且横向（宽 > 高）才算——排除折叠屏展开、
     * 方形小窗等"宽度大但比例接近正方形"的情况，那种仍走手机抽屉式布局。
     */
    public static boolean pinNav(Context c) {
        android.content.res.Configuration cfg = c.getResources().getConfiguration();
        return cfg.screenWidthDp >= 600 && cfg.screenWidthDp > cfg.screenHeightDp;
    }

    /** 对话区可用宽度：手机 = 屏幕宽；平板 = 屏幕宽减去常驻侧栏（不居中、不额外缩进） */
    public static int contentAreaWidth(Context c) {
        Resources r = c.getResources();
        int screen = r.getDisplayMetrics().widthPixels;
        int w = pinNav(c) ? screen - r.getDimensionPixelSize(R.dimen.nav_width) : screen;
        return w > 0 ? w : screen;
    }

    /**
     * 气泡最大宽：网页版是 min(70%, 640px) —— 系数作用在对话区宽度上，平板再受
     * chat_column_max 上限；手机端该上限为 0dp，即只按系数，观感与改造前一致。
     */
    public static int bubbleMax(Context c, float ratio) {
        Resources r = c.getResources();
        int w = Math.round(contentAreaWidth(c) * ratio);
        int cap = r.getDimensionPixelSize(R.dimen.chat_column_max);
        return cap > 0 ? Math.min(w, cap) : w;
    }
}
