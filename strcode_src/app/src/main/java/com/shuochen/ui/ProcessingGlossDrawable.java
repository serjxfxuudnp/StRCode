package com.shuochen.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

import androidx.core.content.ContextCompat;

import com.shuochen.R;

/**
 * "正在处理"加载图标：主题色图标 + 一道横向拂过的白色高光带。
 *
 * 浅色模式：图标深色(text_primary)，白光拂过时局部提亮，对比明显。
 * 深色模式：图标基色用略暗的银白，纯白光带拂过时提亮，保证两种主题都看得见扫光。
 *
 * 光带用 LinearGradient + DST_IN 裁切在图标的非透明像素内，不溢出到图标外。
 */
public class ProcessingGlossDrawable extends Drawable {

    private final Bitmap src;
    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator anim;
    private float progress = 0f;

    public ProcessingGlossDrawable(Context c, int iconRes, boolean dark) {
        src = BitmapFactory.decodeResource(c.getResources(), iconRes);
        int base = baseColor(dark, ContextCompat.getColor(c, R.color.text_primary));
        basePaint.setColorFilter(new PorterDuffColorFilter(base, PorterDuff.Mode.SRC_IN));
    }

    /**
     * 图标基色：浅色模式用传入的深色文字色；深色模式用略暗银白，
     * 给纯白光带留出提亮空间，否则白底白光看不出扫光。
     */
    static int baseColor(boolean dark, int lightTextPrimary) {
        return dark ? 0xFFD0D0D8 : lightTextPrimary;
    }

    /** 光带中心 X：从左侧(-band)匀速扫到右侧(w+band)，progress∈[0,1] */
    static float sweepXFor(float progress, int w) {
        float band = Math.max(1f, w * 0.5f);
        return -band + progress * (w + 2 * band);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        if (w <= 0 || src == null) return;

        // 1. 画主题色图标本体
        canvas.drawBitmap(src, null, b, basePaint);

        // 2. 在独立图层画白色光带，再用 DST_IN 裁切到图标 alpha 内
        int layer = canvas.saveLayer(b.left, b.top, b.right, b.bottom, null, Canvas.ALL_SAVE_FLAG);
        float band = Math.max(1f, w * 0.5f);
        float cx = sweepXFor(progress, w);
        LinearGradient g = new LinearGradient(
                cx - band, b.top, cx + band, b.bottom,
                new int[]{0x00FFFFFF, 0xB3FFFFFF, 0xFFFFFFFF, 0xB3FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.35f, 0.5f, 0.65f, 1f},
                Shader.TileMode.CLAMP);
        glossPaint.setShader(g);
        canvas.drawRect(b, glossPaint);
        // 只保留图标形状内的光
        glossPaint.setShader(null);
        glossPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        canvas.drawBitmap(src, null, b, glossPaint);
        glossPaint.setXfermode(null);
        canvas.restoreToCount(layer);
    }

    /** 由 ImageView 的 attach/detach 驱动，避免动画泄漏 */
    void start() {
        stop();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1400L);
        anim.setInterpolator(new LinearInterpolator());
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidateSelf();
        });
        anim.start();
    }

    void stop() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
