package com.shuochen.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * 终端安装动画（外观严格参照提供的参考图）：
 * 深色圆角卡片内排布 8x8 共 64 个圆角小方块，方块颜色为淡黄绿→深墨绿。
 * 一条沿反对角线（row+col 相同）的明暗光带，周期性地从左上角向右下角推进：
 * 亮度 = 高斯(distance)，distance 是 (row+col) 到当前光带中心的反对角线距离（按周期 8 取最近）。
 * 因为网格对角线跨度 0..14 约等于两个周期，屏幕上会同时看到两条斜向亮带——与参考图一致。
 *
 * 绘制完全在 onDraw 按系统时间计算，只要可见就动；不持有线程，detach 后自然停。
 * 类名沿用历史命名，实际为 8x8 网格波光动画。
 */
public final class NineGridLoadingView extends View {

    private static final int GRID = 8;             // 8 x 8 = 64 个方块
    private static final long CYCLE_MS = 1700L;    // 光带从左上扫到右下再回到起点的周期
    private static final float PERIOD = 8f;        // 沿 row+col 方向的明暗周期（格）
    private static final float SIGMA = 1.5f;       // 光带宽度（高斯标准差，格）

    private static final int C_DARK = 0xFF0D1215;  // 暗块：深墨绿近黑
    private static final int C_LIGHT = 0xFFBFE4B2; // 亮块：淡黄绿
    private static final int C_BG = 0xFF131218;    // 卡片背景：近黑

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bgRect = new RectF();
    private final RectF tmp = new RectF();
    private final float density;
    private final long born = android.os.SystemClock.uptimeMillis();

    private int d(int v) { return Math.round(v * density); }

    public NineGridLoadingView(Context c) {
        super(c);
        this.density = c.getResources().getDisplayMetrics().density;
        bgPaint.setStyle(Paint.Style.FILL);
        bgPaint.setColor(C_BG);
        cellPaint.setStyle(Paint.Style.FILL);
        setClickable(false);
    }

    /** 线性插值两个 ARGB 颜色（忽略 alpha，二者均不透明） */
    private static int mix(int a, int b, float t) {
        if (t <= 0f) return a;
        if (t >= 1f) return b;
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    @Override protected void onDraw(Canvas cv) {
        super.onDraw(cv);
        int w = getWidth(), h = getHeight();
        if (w <= 8 || h <= 8) return;

        // 1) 深色圆角卡片背景（略小于 View，四周留边）
        int pad = d(4);
        int cardR = d(14);
        bgRect.set(pad, pad, w - pad, h - pad);
        cv.drawRoundRect(bgRect, cardR, cardR, bgPaint);

        // 2) 8x8 网格：方块边长约为步长的 0.72，其余为间距，整体居中
        float area = Math.min(bgRect.width(), bgRect.height()) - d(12);
        float step = area / GRID;
        float cell = step * 0.72f;
        float radius = cell * 0.22f;
        float ox = bgRect.left + (bgRect.width() - step * GRID) / 2f + (step - cell) / 2f;
        float oy = bgRect.top + (bgRect.height() - step * GRID) / 2f + (step - cell) / 2f;

        // 3) 光带相位：随时间的推进量（沿 row+col 方向，单位：格）
        long t = android.os.SystemClock.uptimeMillis() - born;
        float phase = (t % CYCLE_MS) / (float) CYCLE_MS * PERIOD;

        for (int r = 0; r < GRID; r++) {
            for (int c = 0; c < GRID; c++) {
                // 反对角线坐标 row+col；到最近光带中心的距离（按周期取最近）
                float diag = r + c;
                float dist = ((diag - phase + PERIOD / 2f) % PERIOD + PERIOD) % PERIOD - PERIOD / 2f;
                float glow = (float) Math.exp(-(dist * dist) / (2f * SIGMA * SIGMA));
                cellPaint.setColor(mix(C_DARK, C_LIGHT, glow));
                float x = ox + c * step;
                float y = oy + r * step;
                tmp.set(x, y, x + cell, y + cell);
                cv.drawRoundRect(tmp, radius, radius, cellPaint);
            }
        }

        postInvalidateOnAnimation();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postInvalidateOnAnimation();
    }
}
