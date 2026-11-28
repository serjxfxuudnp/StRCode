package com.shuochen.util;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.content.ContextCompat;

import com.shuochen.R;

/**
 * 顶部渐变蒙层（top scrim）。
 *
 * 复用对话区顶部的 top_gradient_overlay：从半透明色往下渐隐到全透明。
 * 用 View 的 foreground 叠加，不新增子 View、不改变层级，
 * 因此不影响返回按钮层级、页面 setTag 的后台清理、以及弹窗的圆角裁剪。
 */
public final class TopScrim {
    private TopScrim() {}

    /** 给页面根 View 叠加顶部渐变蒙层；高度 96dp，顶部对齐，不拦截点击。 */
    public static void apply(Context c, View v) {
        if (v == null) return;
        int h = Math.round(c.getResources().getDisplayMetrics().density * 96);
        Drawable raw = ContextCompat.getDrawable(c, R.drawable.top_gradient_overlay);
        if (raw == null) return;
        Drawable d = raw.mutate();
        LayerDrawable ld = new LayerDrawable(new Drawable[]{d});
        ld.setLayerGravity(0, Gravity.TOP);
        ld.setLayerSize(0, ViewGroup.LayoutParams.MATCH_PARENT, h);
        v.setForeground(ld);
    }
}
