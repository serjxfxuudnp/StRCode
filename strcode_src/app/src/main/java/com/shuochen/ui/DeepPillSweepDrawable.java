package com.shuochen.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * “深度思考”按钮激活瞬间的边缘扫光效果。
 *
 * 作为一个 View 的 foreground 使用：只在胶囊边缘画一圈描边光，不遮挡中间的图标/文字。
 * 发光完全由一道横向高亮光带驱动——它从左边界之外渐进扫入、沿边缘向右、再从右侧退出；
 * 没有“整圈同时亮起”的底光层，因此不会出现凭空闪现，全程都是有方向感的扫过动画。
 *
 * 光带本身是一条 透明→蓝→白→蓝→透明 的渐变，两端透明保证进入/离开都是平滑的；
 * 叠加一条按 progress 变化的进入包络，使光带刚进入时从暗到亮、离开时从亮到暗。
 *
 * 用法：setProgress(0f→1f) 由 ValueAnimator 驱动；结束后调用方移除该 Drawable 即可。
 */
public class DeepPillSweepDrawable extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int glowColor;
    private final float stroke;      // 描边宽度(px)

    private float progress;          // 0..1
    private int alpha = 255;

    /** 本帧渐变起始 x（按钮局部坐标），仅用于测试断言光带确实在从左向右移动 */
    float debugGradientStart = Float.NaN;

    public DeepPillSweepDrawable(int glowColor, float stroke) {
        this.glowColor = glowColor;
        this.stroke = stroke;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
    }

    /** 由 ValueAnimator 驱动：0→1 表示光带从左外侧扫入、穿过、再从右外侧退出 */
    public void setProgress(float p) {
        progress = p < 0f ? 0f : (p > 1f ? 1f : p);
        invalidateSelf();
    }

    public float getProgress() {
        return progress;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        int h = b.height();
        if (w <= 4 || h <= 4) {
            debugGradientStart = Float.NaN;
            return;
        }

        float radius = h / 2f;                 // 胶囊圆角 = 高度一半
        float half = stroke / 2f;              // 描边内缩半笔宽，避免被裁切
        RectF rf = new RectF(b.left + half, b.top + half, b.right - half, b.bottom - half);

        // 光带几何：半宽 band，中心从「左边界-band」走到「右边界+band」。
        //   progress=0  → 光带整体位于按钮左侧之外，渐变最右端恰好=左边界 → 按钮上完全不可见；
        //   progress=1  → 光带整体位于按钮右侧之外 → 完全退出。
        // 因此 activating 的瞬间不会凭空出现，而是随 progress 从左侧“扫进来”。
        float band = Math.max(w * 0.42f, h * 1.2f);
        float cx = (b.left - band) + progress * (w + 2f * band);
        float start = cx - band;
        float end = cx + band;
        debugGradientStart = start;

        if (end <= b.left || start >= b.right) {
            return; // 光带仍在按钮外，本帧不画任何东西（进场前/退场后）
        }

        // 进入/退出包络：光带刚探入左边界时很暗，扫到中间最亮，离开右边界时渐暗。
        // 用 light 系数调制渐变两端之外的 alpha，使“出现”和“消失”都是渐进的，而非闪现。
        float fadeIn = Math.min(1f, Math.max(0f, (end - b.left) / band));       // 光带右缘进入深度
        float fadeOut = Math.min(1f, Math.max(0f, (b.right - start) / band));   // 光带左缘离开余量
        float envelope = Math.min(fadeIn, fadeOut) * (alpha / 255f);
        if (envelope <= 0f) return; // 全透明或光带尚未探入：不绘制
        int a = (int) (255 * envelope);

        LinearGradient g = new LinearGradient(
                start, 0, end, 0,
                new int[]{
                        withAlpha(glowColor, 0),
                        withAlpha(glowColor, a / 2),
                        withAlpha(Color.WHITE, a),
                        withAlpha(glowColor, a / 2),
                        withAlpha(glowColor, 0)},
                new float[]{0f, 0.32f, 0.5f, 0.68f, 1f},
                Shader.TileMode.CLAMP);
        paint.setShader(g);
        paint.setAlpha(255);
        canvas.drawRoundRect(rf, radius, radius, paint);
        paint.setShader(null); // 复位，避免影响下一帧
    }

    private static int withAlpha(int color, int a) {
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override
    public void setAlpha(int a) {
        alpha = a;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
