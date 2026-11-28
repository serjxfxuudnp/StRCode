package com.shuochen.util;

import android.content.Context;
import android.text.Spannable;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.SuperscriptSpan;
import android.text.style.TypefaceSpan;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

import static org.junit.Assert.*;

/** 验证固定渲染集：CommonMark/GFM 节点 + 白名单安全 + 增强降级 + 块间距折叠。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class MarkdownTest {

    private Context c;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
    }

    private static int maxRun(String s, char ch) {
        int max = 0, cur = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == ch) { cur++; max = Math.max(max, cur); }
            else cur = 0;
        }
        return max;
    }

    // ---------------- 间距 / 流式 ----------------

    @Test public void collapsesExcessiveBlankLines() {
        String out = Markdown.render(c, "第一段\n\n\n\n\n第二段\n\n\n第三段").toString();
        assertEquals("第一段\n\n第二段\n\n第三段", out);
        assertTrue("连续换行不应超过 2", maxRun(out, '\n') <= 2);
    }

    @Test public void codeBlock_noExtraBlankLine_andKeepsContent() {
        String out = Markdown.render(c, "前置\n```java\nint a = 1;\n```\n后置").toString();
        assertTrue("代码块后不应多出空行: " + out, maxRun(out, '\n') <= 2);
        assertTrue(out.contains("java"));
        assertTrue(out.contains("int a = 1;"));
        assertTrue(out.contains("后置"));
    }

    @Test public void returnsMutableSpannable_forStreamingGlow() {
        assertTrue(Markdown.render(c, "hello") instanceof Spannable);
    }

    @Test public void emptyAndNull_safe() {
        assertEquals("", Markdown.render(c, null).toString());
        assertEquals("", Markdown.render(c, "").toString());
    }

    // ---------------- 基础语法 ----------------

    @Test public void inlineStyles_produceSpans() {
        Spanned out = (Spanned) Markdown.render(c, "**粗** *斜* ~~删~~ `码` [链](http://x)");
        assertEquals("粗 斜 删 码 链", out.toString());
        assertTrue(out.getSpans(0, out.length(), StyleSpan.class).length >= 2);
        assertTrue(out.getSpans(0, out.length(), StrikethroughSpan.class).length >= 1);
        assertTrue(out.getSpans(0, out.length(), TypefaceSpan.class).length >= 1);
    }

    @Test public void headings_quote_hr_setext_render() {
        String out = Markdown.render(c, "# 标题\n===\n> 引用\n\n---\n末尾").toString();
        assertTrue(out.contains("标题"));
        assertTrue(out.contains("▌ 引用"));
        assertTrue(out.contains("────"));
        assertTrue(out.contains("末尾"));
    }

    @Test public void table_rendersBorders() {
        String out = Markdown.render(c, "| 列A | 列B |\n| --- | ---: |\n| a | 1 |\n| b | 2 |").toString();
        assertTrue(out.contains("列A"));
        assertTrue(out.contains("│"));
        assertTrue(out.contains("─"));
        assertTrue(out.contains("b"));
    }

    // ---------------- AST 验收 ----------------

    @Test public void ast_taskList_isDedicatedNode() {
        Markdown.ParseResult r = MarkdownParser.parse("- [x] 完成\n- [ ] 待办");
        assertEquals(1, r.blocks.size());
        assertTrue(r.blocks.get(0) instanceof Markdown.TaskList);
        Markdown.TaskList tl = (Markdown.TaskList) r.blocks.get(0);
        assertEquals(2, tl.items.size());
        assertTrue(tl.items.get(0).checked);
        assertFalse(tl.items.get(1).checked);
    }

    @Test public void ast_normalList_and_taskList_separated() {
        Markdown.ParseResult r = MarkdownParser.parse("- 甲\n- 乙\n1. 一");
        assertEquals(2, r.blocks.size());
        assertTrue(r.blocks.get(0) instanceof Markdown.ListBlock);
        assertTrue(r.blocks.get(1) instanceof Markdown.ListBlock);
    }

    @Test public void ast_footnote_isRefNode_andDefCollected() {
        Markdown.ParseResult r = MarkdownParser.parse("正文[^a]与[^b]。\n\n[^a]: 定义甲\n[^b]: 定义乙");
        assertEquals(2, r.footnotes.size());
        assertTrue(r.footnotes.containsKey("a"));
        assertTrue(r.footnotes.containsKey("b"));
    }

    @Test public void ast_math_and_mermaid_recognized() {
        Markdown.ParseResult r = MarkdownParser.parse("行内 $x^2$ 结束\n\n$$\nx+1\n$$\n\n```mermaid\nA-->B\n```");
        boolean mathBlock = false, mermaid = false;
        for (Markdown.Block b : r.blocks) {
            if (b instanceof Markdown.MathBlock) mathBlock = true;
            if (b instanceof Markdown.Code && "mermaid".equals(((Markdown.Code) b).lang)) mermaid = true;
        }
        assertTrue("应识别块级公式", mathBlock);
        assertTrue("应识别 mermaid 代码块的 lang", mermaid);
    }

    @Test public void ast_definitionList_notRecognized_asSpecial() {
        // term : 释义 非标准，固定按普通段落处理，不产生列表节点
        Markdown.ParseResult r = MarkdownParser.parse("苹果 : 一种水果\n香蕉 : 另一种");
        assertEquals(1, r.blocks.size());
        assertTrue(r.blocks.get(0) instanceof Markdown.Para);
    }

    // ---------------- GFM 任务列表渲染 ----------------

    @Test public void taskList_rendersTextWithoutRawMarkers() {
        String out = Markdown.render(c, "- [x] 完成\n- [ ] 待办").toString();
        assertTrue(out.contains("完成"));
        assertTrue(out.contains("待办"));
        assertFalse("源码 [x] 不应残留", out.contains("[x]"));
        assertFalse("源码 [ ] 不应残留", out.contains("[ ]"));
    }

    @Test public void taskList_checked_hasStrikethrough() {
        Spanned out = (Spanned) Markdown.render(c, "- [x] 完成");
        assertTrue(out.getSpans(0, out.length(), StrikethroughSpan.class).length >= 1);
    }

    // ---------------- 脚注 ----------------

    @Test public void footnote_ref_superscript_and_clickable() {
        Spanned out = (Spanned) Markdown.render(c, "正文[^a]。\n\n[^a]: 定义甲");
        assertTrue(out.getSpans(0, out.length(), SuperscriptSpan.class).length >= 1);
        assertTrue(out.getSpans(0, out.length(), RelativeSizeSpan.class).length >= 1);
        assertTrue(out.getSpans(0, out.length(), ClickableSpan.class).length >= 1);
        assertTrue(out.toString().contains("定义甲"));   // 底部脚注区
    }

    @Test public void footnote_missingDef_degradesToPlainText() {
        String out = Markdown.render(c, "正文[^缺失]。").toString();
        assertTrue(out.contains("[^缺失]"));
    }

    // ---------------- HTML 白名单 ----------------

    @Test public void html_whitelist_stripsAttributes_andAppliesStyle() {
        Spanned out = (Spanned) Markdown.render(c, "<b class=\"x\">粗</b> <i>斜</i>");
        assertTrue("属性 class 不应显示", !out.toString().contains("class"));
        assertTrue("标签尖括号不应显示", !out.toString().contains("<b"));
        assertTrue(out.getSpans(0, out.length(), StyleSpan.class).length >= 2);
    }

    @Test public void html_dangerous_tags_escapedAsPlainText() {
        String src = "<script>alert(1)</script> <div>x</div> <span onclick=\"x\">y</span>";
        String out = Markdown.render(c, src).toString();
        assertTrue("危险标签应转义显示原文", out.contains("<script>"));
        assertTrue(out.contains("<div>"));
        assertTrue(out.contains("<span"));
    }

    @Test public void html_br_isHardBreak() {
        String out = Markdown.render(c, "甲<br>乙").toString();
        assertEquals("甲\n乙", out);
    }

    // ---------------- CommonMark 换行 ----------------

    @Test public void softBreak_mergedToSpace() {
        String out = Markdown.render(c, "第一行\n第二行").toString();
        assertEquals("第一行 第二行", out);
    }

    @Test public void hardBreak_twoSpaces_and_backslash() {
        assertEquals("甲\n乙", Markdown.render(c, "甲  \n乙").toString());
        assertEquals("甲\n乙", Markdown.render(c, "甲\\\n乙").toString());
    }

    // ---------------- 增强降级 ----------------

    @Test public void mermaid_degradesToSource() {
        String out = Markdown.render(c, "```mermaid\nA-->B\n```").toString();
        assertTrue(out.contains("Mermaid"));
        assertTrue(out.contains("A-->B"));   // 源码保留可读
    }

    @Test public void math_inline_alwaysSourceText() {
        // 固定策略：行内公式永远是带 $ 的源码文本，绝不产生 ImageSpan（不卡、不空白）
        String out = Markdown.render(c, "公式 $x^2$ 结束").toString();
        assertTrue(out.contains("公式"));
        assertTrue(out.contains("$x^2$"));
        assertTrue(out.contains("结束"));
    }

    @Test public void math_neverProducesImageSpan() {
        // 核心不变量：任何公式都不走 TeX 光栅化，因此任何阶段都不产生 ImageSpan。
        // 这是"输出不卡死 + 不空白 + 重启也稳定"的根治保证。
        Spanned done = (Spanned) Markdown.render(c, "质能公式 $E=mc^2$ 结束");
        assertEquals("终态也绝不应产生 ImageSpan",
                0, done.getSpans(0, done.length(), android.text.style.ImageSpan.class).length);
        Spanned stream = (Spanned) Markdown.renderStreaming(c, "$E=mc^2$");
        assertEquals("流式也不应产生 ImageSpan",
                0, stream.getSpans(0, stream.length(), android.text.style.ImageSpan.class).length);
    }

    @Test public void streamingRender_degradesFormulaToSource() {
        Spanned stream = (Spanned) Markdown.renderStreaming(c, "质能公式 $E=mc^2$ 结束");
        assertTrue(stream.toString().contains("$E=mc^2$"));
        assertEquals(0, stream.getSpans(0, stream.length(), android.text.style.ImageSpan.class).length);
    }

    @Test public void streamingRender_blockFormulaDegrades() {
        Spanned stream = (Spanned) Markdown.renderStreaming(c, "$$\nx+1\n$$");
        assertTrue(stream.toString().contains("$$"));
        assertEquals(0, stream.getSpans(0, stream.length(), android.text.style.ImageSpan.class).length);
        Spanned done = (Spanned) Markdown.render(c, "$$\nx+1\n$$");
        assertTrue("块级公式终态也应是源码文本", done.toString().contains("$$"));
        assertEquals(0, done.getSpans(0, done.length(), android.text.style.ImageSpan.class).length);
    }

    @Test public void math_escapedDollarStaysLiteral() {
        // 转义的 \$ 不应被当成公式定界符：\$100 与 \$200 原样保留为文本
        String out = Markdown.render(c, "价格 \\$100 到 \\$200").toString();
        assertTrue(out.contains("$100"));
        assertTrue(out.contains("$200"));
    }
}
