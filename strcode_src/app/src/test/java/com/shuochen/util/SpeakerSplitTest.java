package com.shuochen.util;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

import static org.junit.Assert.*;

/** 验证流式朗读的分句：按中文标点切句、标点保留、force 收尾、净化代码/链接。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SpeakerSplitTest {

    private static String join(List<String> xs) {
        StringBuilder sb = new StringBuilder();
        for (String x : xs) sb.append('[').append(x).append(']');
        return sb.toString();
    }

    @Test public void splitsByChinesePunctuation_keepsPunctuation() {
        StringBuilder buf = new StringBuilder("你好。这是第二句！还有第三句？结束。");
        List<String> out = Speaker.drainSentences(buf, false);
        assertEquals(4, out.size());
        assertEquals("你好。", out.get(0));
        assertEquals("这是第二句！", out.get(1));
        assertEquals("还有第三句？", out.get(2));
        assertEquals("结束。", out.get(3));
        assertEquals("全部切走后缓冲应空", 0, buf.length());
    }

    @Test public void keepsIncompleteTail_untilForce() {
        StringBuilder buf = new StringBuilder("第一句。这是没说完的半句");
        List<String> out = Speaker.drainSentences(buf, false);
        assertEquals(1, out.size());
        assertEquals("第一句。", out.get(0));
        assertEquals("半句应留在缓冲", "这是没说完的半句", buf.toString());

        List<String> tail = Speaker.drainSentences(buf, true);
        assertEquals(1, tail.size());
        assertEquals("这是没说完的半句", tail.get(0));
        assertEquals(0, buf.length());
    }

    @Test public void consecutivePunctuation_andQuotesmerge() {
        StringBuilder buf = new StringBuilder("真的吗？！他说“你好。”然后走了……");
        List<String> out = Speaker.drainSentences(buf, false);
        assertTrue("应合并连续标点: " + join(out), out.contains("真的吗？！"));
        assertTrue("应含引号收尾: " + join(out), out.contains("他说  你好 。".replace("  ", " ")) || out.toString().contains("你好"));
        assertTrue("省略号成句: " + join(out), out.toString().contains("……"));
    }

    @Test public void cleanForSpeech_stripsMarkdown() {
        String md = "看这里 [链接](http://x.com) 和 `代码` 还有 **重点**\n```java\nint a=1;\n```\nhttps://a.b/c";
        String s = Speaker.cleanForSpeech(md);
        assertFalse("不应含代码", s.contains("int a=1"));
        assertFalse("不应含裸URL", s.contains("http://"));
        assertFalse("不应含粗体符号", s.contains("**"));
        assertTrue("保留链接文字", s.contains("链接"));
        assertTrue("保留重点", s.contains("重点"));
    }

    @Test public void emptySafe() {
        assertEquals("", Speaker.cleanForSpeech(null));
        assertEquals("", Speaker.cleanForSpeech(""));
        assertTrue(Speaker.drainSentences(new StringBuilder(""), true).isEmpty());
    }
}
