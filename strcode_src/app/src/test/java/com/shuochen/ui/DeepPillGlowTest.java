package com.shuochen.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * 验证“深度思考”激活边缘扫光是「从左扫入的动画」而非凭空闪现：
 *  · progress=0 光带还在按钮左外侧 → 不绘制任何东西（进场前不可见，杜绝凭空出现）
 *  · 中途只画一层横向 LinearGradient 描边光带，且渐变起点随 progress 单调递增（从左往右）
 *  · progress=1 光带移出按钮右侧 → 不再绘制（退场）
 *  · progress 越界钳制、alpha=0 不绘制
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DeepPillGlowTest {

    /** 记录 Canvas 上 drawRoundRect 的调用，用来断言“边缘被画了什么” */
    static class RecordingCanvas extends Canvas {
        final List<Shader> shaders = new ArrayList<>();
        int calls = 0;

        @Override
        public void drawRoundRect(RectF rect, float rx, float ry, Paint paint) {
            calls++;
            shaders.add(paint.getShader());
        }
    }

    private static DeepPillSweepDrawable newSweep() {
        DeepPillSweepDrawable d = new DeepPillSweepDrawable(0xFF4285F4, 3f);
        d.setBounds(0, 0, 200, 36);
        return d;
    }

    @Test
    public void 激活瞬间光带在按钮外_不凭空出现() {
        DeepPillSweepDrawable d = newSweep();
        d.setProgress(0f); // 激活起点
        RecordingCanvas c = new RecordingCanvas();
        d.draw(c);
        assertEquals("progress=0 时光带应完全在左外侧，按钮上不画任何光（不凭空闪现）", 0, c.calls);
    }

    @Test
    public void 扫过途中只画横向渐变光带_且从左往右移动() {
        DeepPillSweepDrawable early = newSweep();
        early.setProgress(0.3f);
        RecordingCanvas ce = new RecordingCanvas();
        early.draw(ce);
        assertEquals("途中只画一层光带（无整圈底光）", 1, ce.calls);
        assertTrue("光带必须是横向 LinearGradient", ce.shaders.get(0) instanceof LinearGradient);

        DeepPillSweepDrawable late = newSweep();
        late.setProgress(0.7f);
        RecordingCanvas cl = new RecordingCanvas();
        late.draw(cl);
        assertEquals(1, cl.calls);

        assertTrue("渐变起点应随 progress 右移（从左往右扫）",
                late.debugGradientStart > early.debugGradientStart);
    }

    @Test
    public void 光带移出右侧后不再绘制_退场() {
        DeepPillSweepDrawable d = newSweep();
        d.setProgress(1f);
        RecordingCanvas c = new RecordingCanvas();
        d.draw(c);
        assertEquals("progress=1 光带已移出右外侧，不应残留", 0, c.calls);
    }

    @Test
    public void progress越界被钳制到0到1() {
        DeepPillSweepDrawable d = newSweep();
        d.setProgress(-1f);
        assertEquals(0f, d.getProgress(), 0.0001f);
        d.setProgress(2f);
        assertEquals(1f, d.getProgress(), 0.0001f);
    }

    @Test
    public void alpha衰减到零后不再绘制() {
        DeepPillSweepDrawable d = newSweep();
        d.setProgress(0.5f);
        d.setAlpha(0);
        RecordingCanvas c = new RecordingCanvas();
        d.draw(c);
        assertEquals("全透明后不绘制", 0, c.calls);
    }
}
