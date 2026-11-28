package com.shuochen.ui;

import android.os.SystemClock;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/**
 * 验证「done 后不许提前消失」的优雅收尾：
 *  · done(markFinishing) 不清字符、不停动画——最后一笔继续沿原时间线淡入
 *  · 淡入未完成时 step 返回继续、Span 保留、收尾回调不触发
 *  · 最后一笔真正淡入完成(p>=1)后才清 Span、停动画、且只回调一次收尾
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class GlowFinishTest {

    private static ChatAdapter.StreamGlow glowing(String text) {
        TextView tv = new TextView(RuntimeEnvironment.getApplication());
        tv.setText(new SpannableStringBuilder(text), TextView.BufferType.SPANNABLE);
        ChatAdapter.StreamGlow g = new ChatAdapter.StreamGlow();
        g.attach(tv);
        g.running = true; // 直接置位，避免 start() 向 handler post tick 干扰单帧测试
        return g;
    }

    private static int glowSpans(ChatAdapter.StreamGlow g) {
        Spannable sp = (Spannable) g.target.getText();
        return sp.getSpans(0, sp.length(), ChatAdapter.StreamGlowSpan.class).length;
    }

    @Test
    public void done后淡入未完成时_不收尾不回调不消失() {
        ChatAdapter.StreamGlow g = glowing("你好世界");
        g.addChars(4);
        final boolean[] called = {false};
        g.markFinishing(() -> called[0] = true);

        assertTrue("done 后应进入收尾态", g.finishing);
        assertEquals("done 不得清空字符窗口", 4, g.chars.size());
        assertTrue("done 不得停止动画", g.running);

        long mid = SystemClock.uptimeMillis() + ChatAdapter.StreamGlow.FADE_MS / 2;
        boolean cont = g.step(mid);
        assertTrue("淡入未完成应继续下一帧", cont);
        assertFalse("淡入未完不得触发收尾回调（否则文字提前消失）", called[0]);
        assertTrue("淡入未完 Span 必须保留", glowSpans(g) > 0);
    }

    @Test
    public void 最后一笔淡入完成后_才清Span停动画并回调一次() {
        ChatAdapter.StreamGlow g = glowing("你好世界");
        g.addChars(4);
        final int[] called = {0};
        g.markFinishing(() -> called[0]++);

        long done = SystemClock.uptimeMillis() + ChatAdapter.StreamGlow.FADE_MS + 500L;
        boolean cont = g.step(done);
        assertFalse("淡入完成后应停止动画", cont);
        assertFalse("停止后应为非收尾态", g.finishing);
        assertEquals("收尾回调应恰好触发一次", 1, called[0]);
        assertNull("回调后应清空引用防重复", g.onFinish);
        assertEquals("收尾完成后才清除所有 Span", 0, glowSpans(g));
    }

    @Test
    public void 动画已自然结束时markFinishing立即回调() {
        ChatAdapter.StreamGlow g = glowing("你好");
        g.addChars(2);
        g.running = false; // 模拟最后一笔已完成、动画已停
        final boolean[] called = {false};
        g.markFinishing(() -> called[0] = true);
        assertTrue("未运行时应立刻收尾", called[0]);
        assertFalse("不应残留收尾态", g.finishing);
    }
}
