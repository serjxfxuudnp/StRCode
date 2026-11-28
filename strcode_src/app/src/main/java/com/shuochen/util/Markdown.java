package com.shuochen.util;

import android.content.Context;
import android.text.Spanned;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Markdown → Spannable 渲染门面（固定渲染集，零 JS / 零 WebView，流式安全）。
 *
 * 架构（三层固定策略，见需求）：
 *  1) Parser  ({@link MarkdownParser})：把源码解析为标准 AST，识别 GFM/CommonMark 与增强语法节点；
 *  2) Renderer({@link MarkdownRenderer})：把 AST 渲染为原生 UI Span，集中实现白名单过滤 / 资源加载 / 降级；
 *  3) 本类仅做门面与 AST 节点定义，不掺入任何可配置开关。
 *
 * 固定策略（不可配置）：
 *  - GFM/CommonMark 标准语法（标题/列表/表格/代码块/删除线/任务列表/脚注）→ 标准 AST + 原生 UI；
 *  - 附加增强（公式/Mermaid → 源码文本）→ 内置识别，固定源码显示，零外部渲染依赖；
 *  - 内嵌 HTML → 固定白名单过滤（b/strong/i/em/br/u/s 去属性渲染，其余转义显示原文）；
 *  - 定义列表 `term : 释义` → 非标准，固定不识别，按普通段落处理；
 *  - 软换行 → 固定 CommonMark：普通换行合并为空格，仅行尾两空格或反斜杠触发硬换行。
 *
 * 返回可变 SpannableStringBuilder，兼容 ChatAdapter 流式流光 Span 挂接。
 */
public final class Markdown {
    private Markdown() {}

    public static final int SPAN = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;

    /** 完整渲染：流式结束后的终态文本。公式固定显示为源码文本（真渲染链路已彻底移除）。 */
    public static CharSequence render(Context c, String src) {
        if (src == null || src.isEmpty()) return "";
        String s = src.replace("\r\n", "\n").replace('\r', '\n');
        ParseResult parsed = MarkdownParser.parse(s);
        return MarkdownRenderer.render(c, parsed);
    }

    /** 流式渲染入口。与终态共用同一路径：公式始终为源码文本，零 TeX、零字体、不卡死。 */
    public static CharSequence renderStreaming(Context c, String src) {
        return render(c, src);
    }

    // =====================================================================
    // AST 节点定义（Parser 产出，Renderer 消费）
    // =====================================================================
    public static abstract class Block {}

    public static final class Heading extends Block {
        public final int level; public final List<Inline> inlines;
        public Heading(int level, List<Inline> inlines) { this.level = level; this.inlines = inlines; }
    }

    public static final class Para extends Block {
        public final List<Inline> inlines;
        public Para(List<Inline> inlines) { this.inlines = inlines; }
    }

    /** 围栏代码块；lang 原样保留（含 mermaid）。商业银行式降级由 Renderer 决定。 */
    public static final class Code extends Block {
        public final String lang; public final String text;
        public Code(String lang, String text) { this.lang = lang; this.text = text; }
    }

    public static final class Quote extends Block {
        public final List<Block> blocks;
        public Quote(List<Block> blocks) { this.blocks = blocks; }
    }

    public static final class ListItem {
        public final int indent; public final List<Inline> inlines;
        public ListItem(int indent, List<Inline> inlines) { this.indent = indent; this.inlines = inlines; }
    }

    /** 普通有序 / 无序列表（标准 AST 节点）。 */
    public static final class ListBlock extends Block {
        public final boolean ordered; public final int startNum; public final List<ListItem> items;
        public ListBlock(boolean ordered, int startNum, List<ListItem> items) {
            this.ordered = ordered; this.startNum = startNum; this.items = items;
        }
    }

    /** 任务列表项：checked 仅展示，不回写源码、不交互。 */
    public static final class TaskItem {
        public final int indent; public final boolean checked; public final List<Inline> inlines;
        public TaskItem(int indent, boolean checked, List<Inline> inlines) {
            this.indent = indent; this.checked = checked; this.inlines = inlines;
        }
    }

    /** GFM 任务列表独立 AST 节点（与普通无序列表可区分）。 */
    public static final class TaskList extends Block {
        public final List<TaskItem> items;
        public TaskList(List<TaskItem> items) { this.items = items; }
    }

    public static final class Hr extends Block {}

    public static final class Table extends Block {
        /** 每个表头 / 单元格是 inline 列表；一行是 cell 列表。 */
        public final List<List<Inline>> headers;
        public final List<List<List<Inline>>> rows;
        public final int[] aligns;
        public Table(List<List<Inline>> headers, List<List<List<Inline>>> rows, int[] aligns) {
            this.headers = headers; this.rows = rows; this.aligns = aligns;
        }
    }

    /** 块级公式 $$...$$（增强节点，渲染失败降级带 $ 原文）。 */
    public static final class MathBlock extends Block {
        public final String latex;
        public MathBlock(String latex) { this.latex = latex; }
    }

    // ---------------- 行内节点 ----------------
    public static abstract class Inline {}

    public static final class IText extends Inline {
        public final String text;
        public IText(String text) { this.text = text; }
    }

    public static final class IStrong extends Inline {
        public final List<Inline> children;
        public IStrong(List<Inline> children) { this.children = children; }
    }

    public static final class IEm extends Inline {
        public final List<Inline> children;
        public IEm(List<Inline> children) { this.children = children; }
    }

    public static final class IStrike extends Inline {
        public final List<Inline> children;
        public IStrike(List<Inline> children) { this.children = children; }
    }

    public static final class IUnderline extends Inline {
        public final List<Inline> children;
        public IUnderline(List<Inline> children) { this.children = children; }
    }

    public static final class ICode extends Inline {
        public final String text;
        public ICode(String text) { this.text = text; }
    }

    public static final class ILink extends Inline {
        public final List<Inline> children; public final String url;
        public ILink(List<Inline> children, String url) { this.children = children; this.url = url; }
    }

    public static final class IImage extends Inline {
        public final String alt; public final String url;
        public IImage(String alt, String url) { this.alt = alt; this.url = url; }
    }

    /** 脚注引用 [^id]：渲染为上标 + 点击查看脚注弹窗；缺失定义时降级为普通文本。 */
    public static final class IFootnoteRef extends Inline {
        public final String id;
        public IFootnoteRef(String id) { this.id = id; }
    }

    /** 行内公式 $...$（增强节点）。 */
    public static final class IMath extends Inline {
        public final String latex;
        public IMath(String latex) { this.latex = latex; }
    }

    /** 白名单 HTML 标签包裹的内容（属性已被 Parser 剔除）。tag ∈ {b,strong,i,em,u,s}。 */
    public static final class IHtml extends Inline {
        public final String tag; public final List<Inline> children;
        public IHtml(String tag, List<Inline> children) { this.tag = tag; this.children = children; }
    }

    /** 硬换行（行尾两空格 / 反斜杠 / HTML br）。 */
    public static final class IBreak extends Inline {}

    // =====================================================================
    // 解析结果：AST + 脚注定义表（Renderer 据此生成底部脚注区）
    // =====================================================================
    public static final class ParseResult {
        public final List<Block> blocks = new ArrayList<>();
        /** 脚注定义：id -> 定义内容（保留 Markdown 行内语法，由 Renderer 解析）。 */
        public final LinkedHashMap<String, String> footnotes = new LinkedHashMap<>();
    }
}
