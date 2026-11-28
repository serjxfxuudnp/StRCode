package com.shuochen.util;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

/**
 * 全站统一动效：同一套时长与缓动曲线，避免各处 dur/曲线不一造成的跳变与割裂感。
 * 曲线取 Material 标准缓动（FastOutSlowIn / LinearOutSlowIn），只做位移、缩放与透明度过渡，
 * 不用回弹，观感稳定不怪异。
 */
public final class Motion {

    /** 快出慢入：元素入场 */
    public static final PathInterpolator EASE_OUT = new PathInterpolator(0f, 0f, 0.2f, 1f);
    /** 慢出快入：元素离场 */
    public static final PathInterpolator EASE_IN = new PathInterpolator(0.4f, 0f, 1f, 1f);
    /** 常规移动：两端都收 */
    public static final PathInterpolator EASE_IN_OUT = new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    public static final long DIALOG_MS = 220;
    public static final long PANEL_MS = 260;
    public static final long ITEM_MS = 240;
    public static final long PRESS_MS = 110;
    /** 折叠块展开/收起：比普通条目略长一点，高度变化大，太快会看不清中间过程 */
    public static final long COLLAPSE_MS = 260;
    /** 逐项入场的最大 staggering 数，条数很多时后面不再等，避免“等半天才出现”的怪异感 */
    private static final int MAX_STAGGER = 6;

    private Motion() {}

    /** 弹窗/面板入场：轻微放大 + 淡入 */
    public static void enterPop(View v) {
        if (v == null) return;
        v.setAlpha(0f);
        v.setScaleX(0.95f);
        v.setScaleY(0.95f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(DIALOG_MS).setInterpolator(EASE_OUT).start();
    }

    /** 从下方滑入 + 淡入（聊天条目、面板内条目） */
    public static void enterRise(View v, int offsetPx) {
        if (v == null) return;
        v.setAlpha(0f);
        v.setTranslationY(offsetPx);
        v.animate().alpha(1f).translationY(0f)
                .setDuration(ITEM_MS).setInterpolator(EASE_OUT).start();
    }

    /** 列表条目逐个入场：淡入 + 轻微上移，前MAX_STAGGER个错开出现（文件/云盘/终端列表加载用） */
    public static void enterItem(View v, int index, int offsetPx) {
        if (v == null) return;
        long delay = Math.min(index, MAX_STAGGER) * 45L;
        v.setAlpha(0f);
        v.setTranslationY(offsetPx);
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(delay).setDuration(ITEM_MS).setInterpolator(EASE_OUT).start();
    }

    /** 容器内子View依次入场（前 6 个 stagger，之后同时出现） */
    public static void enterChildren(ViewGroup group, int stepMs, int offsetPx) {
        if (group == null) return;
        for (int i = 0; i < group.getChildCount(); i++) {
            View c = group.getChildAt(i);
            c.setAlpha(0f);
            c.setTranslationY(offsetPx);
            long delay = Math.min(i, MAX_STAGGER) * (long) stepMs;
            c.animate().alpha(1f).translationY(0f)
                    .setStartDelay(delay).setDuration(ITEM_MS).setInterpolator(EASE_OUT).start();
        }
    }

    /** 弹窗统一黑色遮罩强度（0.6 = 系统默认 dialog dim） */
    private static final float DIALOG_DIM = 0.6f;

    /** 对话框/弹窗：内容淡入 + 轻微放大；无背景模糊，背后统一加半透明黑色遮罩（如有已加黑罩的窗口不重复加） */
    public static void enterDialog(final android.app.Dialog d, final android.app.Activity a) {
        if (d == null) return;
        d.setOnShowListener(sd -> {
            android.app.Dialog dialog = (android.app.Dialog) sd;
            android.view.Window w = dialog.getWindow();
            if (w == null) return;
            // 弹窗背景：不做背景模糊；加回黑色遮罩（dim），每个窗口独立、不会叠加
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(DIALOG_DIM);
            enterPop(w.findViewById(android.R.id.content));
        });
    }

    /** 兜底屏宽（首次布局前拿不到父容器宽度时用） */
    public static int screenWidth(android.content.Context c) {
        return c.getResources().getDisplayMetrics().widthPixels;
    }

    /** 是否平板：窗口够宽（≥600dp）且横向（宽>高，排除折叠屏/方形窗口）；随自由窗口实时变化 */
    public static boolean isTablet(android.content.Context c) {
        android.content.res.Configuration cfg = c.getResources().getConfiguration();
        return cfg.screenWidthDp >= 600 && cfg.screenWidthDp > cfg.screenHeightDp;
    }

    /** 按下轻微内缩：统一点按反馈；返回 false 不拦截事件，点击仍由 OnClickListener 处理 */
    public static void pressable(final View v) {
        if (v == null) return;
        v.setOnTouchListener((v1, ev) -> {
            switch (ev.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(PRESS_MS)
                            .setInterpolator(EASE_OUT).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(PRESS_MS + 40)
                            .setInterpolator(EASE_OUT).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }
}
