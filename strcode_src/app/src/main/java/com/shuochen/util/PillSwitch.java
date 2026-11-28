package com.shuochen.util;

import android.animation.ValueAnimator;
import android.animation.ArgbEvaluator;
import android.view.animation.DecelerateInterpolator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.core.content.ContextCompat;

import com.shuochen.R;

/**
 * 自绘胶囊开关：滑块滑过 + 颜色渐变（浅色时关闭态=浅灰，开启态=主题紫；
 * 深色时关闭态=深灰，开启态=主题紫）。供定时任务列表/编辑页复用。
 */
public class PillSwitch extends FrameLayout {

    public interface OnSwitchListener {
        void onSwitch(boolean on);
    }

    private boolean checked = false;
    private float anim = 0f; // 0=关 1=开
    private ValueAnimator animator;
    private OnSwitchListener listener;
    private final int onColorDark, onColorLight, offColorDark, offColorLight;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public PillSwitch(Context context) {
        super(context);
        // 开启态用专用品牌蓝：深浅模式统一，绝不跟随 primary（深色下 primary 是近白，
        // 会让"蓝轨道+白滑块"变成"白轨道+白滑块"，开关整个糊成白色看不出状态）。
        int accent = ContextCompat.getColor(context, R.color.switch_on);
        onColorDark = accent;
        onColorLight = accent;
        offColorDark = 0xFF4A505A;
        offColorLight = 0xFFBDBDBD;
        setWillNotDraw(false);
        setOnClickListener(v -> setChecked(!checked, true));
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean c, boolean animate) {
        if (checked == c && (animator == null || !animator.isRunning())) {
            checked = c;
            anim = c ? 1f : 0f;
            invalidate();
            return;
        }
        boolean changed = checked != c;
        checked = c;
        if (!animate || getVisibility() != View.VISIBLE) {
            anim = c ? 1f : 0f;
            invalidate();
            if (changed && listener != null) listener.onSwitch(checked);
            return;
        }
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(anim, c ? 1f : 0f);
        animator.setDuration(180);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            anim = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
        if (changed && listener != null) listener.onSwitch(checked);
    }

    public void setOnSwitchListener(OnSwitchListener l) {
        this.listener = l;
    }

    public void setCheckedNoCallback(boolean c) {
        OnSwitchListener tmp = listener;
        listener = null;
        setChecked(c, true);
        listener = tmp;
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int h = Math.round(getResources().getDisplayMetrics().density * 30);
        int w = Math.round(getResources().getDisplayMetrics().density * 54);
        setMeasuredDimension(w, h);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean dark = isDarkMode();
        int off = dark ? offColorDark : offColorLight;
        int on = dark ? onColorDark : onColorLight;
        int color = (int) new ArgbEvaluator().evaluate(anim, off, on);
        RectF track = new RectF(0, 0, w, h);
        paint.setColor(color);
        canvas.drawRoundRect(track, h / 2f, h / 2f, paint);
        // 滑块
        float pad = h * 0.14f;
        float r = (h - pad * 2) / 2f;
        float cx = pad + r + (w - pad * 2 - r * 2) * anim;
        float cy = h / 2f;
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, r, paint);
        // 阴影细线
        if (!dark) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f);
            paint.setColor(0x14000000);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private boolean isDarkMode() {
        int ui = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return ui == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}