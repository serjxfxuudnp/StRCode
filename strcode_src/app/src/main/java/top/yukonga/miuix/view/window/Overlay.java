package top.yukonga.miuix.view.window;

import android.content.Context;
import android.graphics.Color;
import top.yukonga.miuix.view.core.MiuixUtils;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;

/**
 * Miuix Overlay：通用浮层基类（PopupWindow 包装 + 弹入/弹退动画）。
 * 子类通过 buildContentView 提供内容 View，调用 show() 弹出。
 */
public abstract class Overlay {

    protected final Context context;
    protected PopupWindow popup;
    protected View contentView;
    protected int widthDp = 280;
    protected int heightDp = 220;
    protected boolean dimBackground = true;

    public Overlay(Context context) {
        this.context = context;
    }

    protected abstract View buildContentView();

    public void setSize(int widthDp, int heightDp) {
        this.widthDp = widthDp;
        this.heightDp = heightDp;
    }

    public void setDimEnabled(boolean dim) {
        this.dimBackground = dim;
    }

    public void show(View anchor) {
        contentView = buildContentView();
        popup = new PopupWindow(contentView, dp(widthDp), dp(heightDp), true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setElevation(dp(20));
        popup.setAnimationStyle(android.R.style.Animation_Dialog);
        anchor.post(() -> {
            popup.setFocusable(true);
            popup.showAtLocation(anchor, Gravity.CENTER, 0, 0);
            animateIn(contentView);
        });
    }

    public void showAtLocation(View root, int gravity, int x, int y) {
        contentView = buildContentView();
        popup = new PopupWindow(contentView, dp(widthDp), dp(heightDp), true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setTouchable(true);
        popup.setElevation(dp(20));
        popup.setAnimationStyle(android.R.style.Animation_Dialog);
        root.post(() -> {
            popup.showAtLocation(root, gravity, x, y);
            animateIn(contentView);
        });
    }

    protected void animateIn(View v) {
        v.setAlpha(0f);
        v.setScaleX(0.92f);
        v.setScaleY(0.92f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start();
    }

    public void dismiss() {
        if (popup != null) popup.dismiss();
    }

    public boolean isShowing() {
        return popup != null && popup.isShowing();
    }

    protected int dp(float v) {
        return MiuixUtils.dp(context, v);
    }
}
