package com.shuochen.util;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;

/**
 * 子页面弹窗承载工具（真 Dialog）。
 *
 * 关键点：真 Dialog 附着在宿主 Activity（MainActivity）上，宿主始终在前台，
 * 因此弹窗背后能正常显示主界面，不会出现"Activity 伪装弹窗"的纯黑背景问题。
 *
 * 内容 View 由各页面自带的 build(host, close) 构建，dialogMode=true 时内容会画圆角卡片背景。
 */
public final class PageDialog {
    private PageDialog() {}

    /**
     * 在宿主 Activity 上弹出一个居中真 Dialog。
     *
     * @param host    宿主 Activity（一般为主界面）
     * @param content 页面内容 View（请传 build(..., true, ...) 的结果）
     * @param widthDp 弹窗宽度 dp
     * @param heightRatio 弹窗高度占屏高比例
     * @return 已 show 的 Dialog
     */
    public static Dialog show(Activity host, View content, int widthDp, float heightRatio) {
        // 统一圆角裁剪：不管页面内部背景色，都裁成 24dp 圆角卡片
        final float radius = Math.round(host.getResources().getDisplayMetrics().density * 24);
        content.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        content.setClipToOutline(true);

        Dialog d = new Dialog(host, android.R.style.Theme_Material_Dialog_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        Window w = d.getWindow();
        if (w != null) {
            // window 背景透明，圆角卡片由内容 View 自己画，四周透出下层主界面
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.CENTER);
            int widthPx = Math.min(host.getResources().getDisplayMetrics().widthPixels,
                    Math.round(host.getResources().getDisplayMetrics().density * widthDp));
            int heightPx = Math.round(host.getResources().getDisplayMetrics().heightPixels * heightRatio);
            w.setLayout(widthPx, heightPx);
        }
        Motion.enterDialog(d, host);   // 统一 dim 遮罩 + 弹出动画
        d.show();
        return d;
    }

    /** 默认尺寸：宽 600dp、高 86% 屏高 */
    public static Dialog show(Activity host, View content) {
        return show(host, content, 600, 0.86f);
    }
}
