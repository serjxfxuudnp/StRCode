package com.shuochen.ui;

import android.content.Context;
import android.graphics.Color;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/**
 * 用真实 Android 框架类验证「流光渐变」Span 确实挂得上、颜色确实被改写。
 * 之前两轮只做纯 Java 状态机推演，从未在真 Android 类上执行 updateDrawState，
 * 导致「特效完全没生效」却误判为通过。本测试填补这个空洞。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class GlowRuntimeTest {

    private TextView newTv() {
        Context ctx = RuntimeEnvironment.getApplication();
        TextView tv = new TextView(ctx);
        tv.setTextColor(Color.rgb(0x1A, 0x1A, 0x1A));
        return tv;
    }

    @Test
    public void setText传md结果后_getText仍是可变Spannable() {
        // 复刻修复后的 appendSeg：setText(md(...), BufferType.SPANNABLE)。
        // 回归门禁：默认 NORMAL 会产出不可变 SpannedString，导致流光 Span 永远挂不上（特效全无）。
        TextView tv = newTv();
        CharSequence md = new SpannableStringBuilder("你好，这是一段普通文本");
        tv.setText(md, TextView.BufferType.SPANNABLE);
        CharSequence got = tv.getText();
        assertTrue("setText(md(...)) 后 getText 必须是 Spannable，实际类型=" +
                (got == null ? "null" : got.getClass().getName()),
                got instanceof android.text.Spannable);
        // 进一步验证真的能 setSpan（用唯一类型过滤掉 TextView 内部 ChangeWatcher）
        android.text.Spannable sp = (android.text.Spannable) got;
        final class Marker {}
        Marker marker = new Marker();
        sp.setSpan(marker, 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Marker[] found = sp.getSpans(0, 1, Marker.class);
        assertEquals("Span 应成功挂上", 1, found.length);
        assertSame(marker, found[0]);
    }

    @Test
    public void 对照_默认BufferType会产出不可变SpannedString() {
        // 固化根因证据：不指定 BufferType 时 getText() 是 SpannedString（不可变），
        // instanceof Spannable == false，这正是旧代码特效全无的原因。
        TextView tv = newTv();
        tv.setText(new SpannableStringBuilder("默认buffer"));
        CharSequence got = tv.getText();
        assertFalse("默认 NORMAL 应产出不可变 SpannedString（非 Spannable），" +
                "实际类型=" + got.getClass().getName(),
                got instanceof android.text.Spannable);
    }

    @Test
    public void applyGlow_在Spannable上挂上流光Span() {
        ChatAdapter.StreamGlow glow = new ChatAdapter.StreamGlow();
        glow.attach(newTv());          // 关键：applyGlow 依赖 target 取颜色/Context
        glow.addChars(5);
        SpannableStringBuilder sp = new SpannableStringBuilder("你好世界啊");
        ChatAdapter.applyGlow(sp, glow, SystemClock.uptimeMillis());
        ChatAdapter.StreamGlowSpan[] spans =
                sp.getSpans(0, sp.length(), ChatAdapter.StreamGlowSpan.class);
        assertTrue("末尾窗口应挂上流光 Span，实际=" + spans.length, spans.length > 0);
        assertTrue("Span 数量不应超过窗口", spans.length <= ChatAdapter.StreamGlow.WINDOW);
    }

    @Test
    public void 新字符p0时染成高亮色_老字符p1时恢复正文色() {
        int base = Color.rgb(0x1A, 0x1A, 0x1A);
        int glowColor = Color.rgb(0x25, 0x63, 0xEB);
        long now = SystemClock.uptimeMillis();

        // 新字符：born≈now → p=0（高亮）
        ChatAdapter.StreamGlow fresh = new ChatAdapter.StreamGlow();
        fresh.addChars(1);
        ChatAdapter.StreamGlowSpan freshSpan =
                new ChatAdapter.StreamGlowSpan(fresh, 0, base, glowColor);
        TextPaint p1 = new TextPaint();
        freshSpan.updateDrawState(p1);
        assertNotEquals("新字符应被染成高亮色而非正文色", base, p1.getColor());

        // 老字符：born 提前到 FADE_MS 之前 → p=1（正文色）
        ChatAdapter.StreamGlow old = new ChatAdapter.StreamGlow();
        old.addChars(1);
        ChatAdapter.StreamGlow.Character oldChar = old.chars.peekLast();
        oldChar.born = now - ChatAdapter.StreamGlow.FADE_MS - 1000L;
        ChatAdapter.StreamGlowSpan oldSpan =
                new ChatAdapter.StreamGlowSpan(old, 0, base, glowColor);
        TextPaint p2 = new TextPaint();
        oldSpan.updateDrawState(p2);
        assertEquals("淡入完成的字符应恢复正文色", base, p2.getColor());
    }

    @Test
    public void 流光是多彩渐变_不是单一蓝色() {
        // 需求还原：像 YOYO 那样输出文字呈彩色渐变，而非清一色蓝。
        ChatAdapter.StreamGlow glow = new ChatAdapter.StreamGlow();
        glow.attach(newTv());
        glow.addChars(ChatAdapter.StreamGlow.WINDOW);
        SpannableStringBuilder sp = new SpannableStringBuilder("这是一段足够长的流式输出文本用于验证多彩渐变效果啊");
        ChatAdapter.applyGlow(sp, glow, SystemClock.uptimeMillis());
        ChatAdapter.StreamGlowSpan[] spans =
                sp.getSpans(0, sp.length(), ChatAdapter.StreamGlowSpan.class);

        java.util.Set<Integer> distinct = new java.util.HashSet<>();
        for (ChatAdapter.StreamGlowSpan s : spans) distinct.add(s.glowColor);
        assertTrue("流光窗口内应出现多种颜色（彩色渐变），实际颜色数=" + distinct.size(),
                distinct.size() >= 3);
    }

    @Test
    public void 停止条件用最新字符_而非最老字符() {
        ChatAdapter.StreamGlow glow = new ChatAdapter.StreamGlow();
        long now = SystemClock.uptimeMillis();
        // 老字符 born 提前完成；新字符 born≈now 刚开始
        glow.addChars(1);
        ChatAdapter.StreamGlow.Character oldChar = glow.chars.peekLast();
        oldChar.born = now - ChatAdapter.StreamGlow.FADE_MS - 1000L;
        glow.addChars(1);

        float newest = glow.progress(0, now);
        assertTrue("最新字符 p 应接近0（动画需继续），实际=" + newest, newest < 0.2f);

        float oldest = glow.progress(glow.chars.size() - 1, now);
        assertTrue("最老字符 p 应=1（这正是旧代码错误停动画的依据）", oldest >= 1f);
    }
}
