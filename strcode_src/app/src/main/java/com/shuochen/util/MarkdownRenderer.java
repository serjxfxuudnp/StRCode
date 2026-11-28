package com.shuochen.util;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.SuperscriptSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;


import com.shuochen.R;
import com.shuochen.util.Markdown.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Markdown Renderer：AST → 原生 Spannable UI。集中实现安全策略 / 白名单 / 增强降级，全部固定无开关。
 *
 * 安全说明：本渲染链路是纯 TextView + Spannable，没有任何 WebView / DOM / JS 执行面。
 *  Parser 对非白名单 HTML 保留原文为普通文本，本类直接以文本输出——尖括号不会被执行，
 *  天然无 XSS；白名单标签仅映射为样式 Span，属性在 Parser 阶段已全部剔除。
 */
final class MarkdownRenderer {
    private MarkdownRenderer() {}

    private static final int C_KEYWORD = 0xFF9B5DE5;
    private static final int C_STRING  = 0xFF2E9E5B;
    private static final int C_COMMENT = 0xFF94A0B0;
    private static final int C_NUMBER  = 0xFFC2691A;
    private static final int C_LINK    = 0xFF3B82F6;
    private static final int C_CODE    = 0xFFE5533D;
    private static final int C_QUOTE   = 0xFF8B93A3;
    private static final int C_RULE    = 0xFFB6BECB;
    private static final int C_TITLE   = 0xFF2F6FED;
    private static final int C_FONT    = 0xFF6B7785;
    private static final int CODE_BG       = 0x14A9B8CE;
    private static final int CODE_BG_STRONG = 0x1AA9B8CE;

    private static final Set<String> KEYWORDS = new HashSet<>(Arrays.asList(
            "public", "private", "protected", "class", "interface", "extends", "implements",
            "static", "final", "void", "int", "long", "double", "float", "boolean", "byte",
            "char", "short", "String", "new", "return", "if", "else", "for", "while", "do",
            "try", "catch", "finally", "throw", "throws", "import", "package", "this", "super",
            "abstract", "synchronized", "volatile", "enum", "switch", "case", "break", "continue",
            "default", "instanceof", "null", "true", "false", "fun", "val", "var", "when", "object",
            "data", "sealed", "override", "constructor", "init", "companion",
            "def", "lambda", "pass", "None", "True", "False", "and", "or", "not", "in", "is",
            "from", "as", "with", "yield", "async", "await", "print", "range", "self",
            "except", "raise", "elif",
            "function", "let", "const", "export", "require", "module", "typeof", "undefined",
            "NaN", "of", "delete", "interface", "type",
            "func", "struct", "map", "chan", "go", "defer", "select",
            "impl", "fn", "mut", "use", "pub", "match", "loop", "move", "ref", "trait",
            "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE", "CREATE", "TABLE", "ALTER",
            "DROP", "JOIN", "ON", "AND", "OR", "NOT", "NULL", "ORDER", "GROUP", "BY",
            "echo", "cd", "ls", "mkdir", "rm", "cp", "mv", "cat", "grep", "sed", "awk",
            "sudo", "apt", "npm", "git", "curl", "wget", "source"
    ));

    /** 脚注 id → 显示序号（按定义顺序固定）。 */
    private static final class Ctx {
        final Context c;
        final LinkedHashMap<String, String> defs;
        final Map<String, Integer> footNum = new HashMap<>();
        final float textSizePx;
        Ctx(Context c, ParseResult r) {
            this.c = c;
            this.defs = r.footnotes;
            int k = 1;
            for (String id : defs.keySet()) footNum.put(id, k++);
            this.textSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15,
                    c.getResources().getDisplayMetrics());
        }
    }

    static CharSequence render(Context c, ParseResult r) {
        Ctx ctx = new Ctx(c, r);
        SpannableStringBuilder out = new SpannableStringBuilder();
        renderBlocks(ctx, out, r.blocks);
        // 底部脚注区域：集中展示所有定义，点击条目可回到正文首个引用
        if (!r.footnotes.isEmpty()) renderFootnoteArea(ctx, out);
        return out;
    }

    // =====================================================================
    // 块渲染
    // =====================================================================
    private static void renderBlocks(Ctx ctx, SpannableStringBuilder out, List<Block> blocks) {
        for (int i = 0; i < blocks.size(); i++) {
            if (i > 0) out.append("\n\n");  // 唯一间距来源
            renderBlock(ctx, out, blocks.get(i));
        }
    }

    private static void renderBlock(Ctx ctx, SpannableStringBuilder out, Block b) {
        if (b instanceof Heading) renderHeading(ctx, out, (Heading) b);
        else if (b instanceof Para) inlines(ctx, out, ((Para) b).inlines);
        else if (b instanceof Code) renderCode(ctx, out, (Code) b);
        else if (b instanceof Quote) renderQuote(ctx, out, (Quote) b);
        else if (b instanceof ListBlock) renderList(ctx, out, (ListBlock) b);
        else if (b instanceof TaskList) renderTaskList(ctx, out, (TaskList) b);
        else if (b instanceof Hr) renderHr(ctx, out);
        else if (b instanceof Table) renderTable(ctx, out, (Table) b);
        else if (b instanceof MathBlock) renderMathBlock(ctx, out, (MathBlock) b);
    }

    private static void renderHeading(Ctx ctx, SpannableStringBuilder out, Heading h) {
        int st = out.length();
        inlines(ctx, out, h.inlines);
        int en = out.length();
        float size = h.level == 1 ? 1.35f : h.level == 2 ? 1.20f : h.level == 3 ? 1.10f : 1.04f;
        out.setSpan(new RelativeSizeSpan(size), st, en, Markdown.SPAN);
        out.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), st, en, Markdown.SPAN);
        out.setSpan(new ForegroundColorSpan(C_TITLE), st, en, Markdown.SPAN);
    }

    private static void renderCode(Ctx ctx, SpannableStringBuilder out, Code code) {
        boolean mermaid = code.lang != null && "mermaid".equalsIgnoreCase(code.lang.trim());
        int blockStart = out.length();
        if (mermaid) {
            // 附加增强降级：环境不支持 Mermaid.js → 以可读源码展示，并给出明确标识
            int ms = out.length();
            out.append("◇ Mermaid 图表（源码）");
            out.setSpan(new ForegroundColorSpan(C_QUOTE), ms, out.length(), Markdown.SPAN);
            out.setSpan(new RelativeSizeSpan(0.82f), ms, out.length(), Markdown.SPAN);
            out.append('\n');
        } else if (code.lang != null && !code.lang.isEmpty()) {
            int st = out.length();
            out.append(code.lang);
            out.setSpan(new ForegroundColorSpan(C_QUOTE), st, out.length(), Markdown.SPAN);
            out.setSpan(new RelativeSizeSpan(0.82f), st, out.length(), Markdown.SPAN);
            out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Markdown.SPAN);
            out.append('\n');
        }
        String[] lines = code.text.split("\n", -1);
        for (int k = 0; k < lines.length; k++) {
            int st = out.length();
            if (mermaid) out.append(lines[k]);           // 源码原样，保持可读
            else highlight(out, lines[k], code.lang);
            out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Markdown.SPAN);
            if (k < lines.length - 1) out.append('\n');
        }
        out.setSpan(new BackgroundColorSpan(CODE_BG_STRONG), blockStart, out.length(), Markdown.SPAN);
        int pad = dp(ctx.c, 8);
        out.setSpan(new LeadingMarginSpan.Standard(pad, pad), blockStart, out.length(), Markdown.SPAN);
    }

    private static void renderQuote(Ctx ctx, SpannableStringBuilder out, Quote q) {
        int st = out.length();
        for (int i = 0; i < q.blocks.size(); i++) {
            if (i > 0) out.append('\n');
            int ls = out.length();
            out.append("▌ ");
            renderBlock(ctx, out, q.blocks.get(i));
            out.setSpan(new ForegroundColorSpan(C_QUOTE), ls, out.length(), Markdown.SPAN);
        }
        out.setSpan(new StyleSpan(android.graphics.Typeface.ITALIC), st, out.length(), Markdown.SPAN);
        int pad = dp(ctx.c, 8);
        out.setSpan(new LeadingMarginSpan.Standard(pad, pad), st, out.length(), Markdown.SPAN);
    }

    private static void renderList(Ctx ctx, SpannableStringBuilder out, ListBlock lb) {
        for (int i = 0; i < lb.items.size(); i++) {
            if (i > 0) out.append('\n');
            ListItem item = lb.items.get(i);
            StringBuilder prefix = new StringBuilder();
            for (int k = 0; k < item.indent / 2; k++) prefix.append("    ");
            prefix.append(lb.ordered ? (lb.startNum + i) + ". " : "• ");
            int ps = out.length();
            out.append(prefix);
            out.setSpan(new ForegroundColorSpan(C_TITLE), ps, out.length(), Markdown.SPAN);
            inlines(ctx, out, item.inlines);
        }
    }

    /** 任务列表：原生只读复选框 ReplacementSpan，与普通列表明显可区分；勾选态自动加删除线。 */
    private static void renderTaskList(Ctx ctx, SpannableStringBuilder out, TaskList tl) {
        int boxPx = Math.max(12, Math.round(ctx.textSizePx * 0.82f));
        for (int i = 0; i < tl.items.size(); i++) {
            if (i > 0) out.append('\n');
            TaskItem item = tl.items.get(i);
            for (int k = 0; k < item.indent / 2; k++) out.append("    ");
            int bs = out.length();
            out.append('\u2009'); // 窄空格作为 ReplacementSpan 占位
            out.setSpan(new CheckboxSpan(item.checked, C_TITLE, boxPx), bs, out.length(), Markdown.SPAN);
            out.append(' ');
            int ts = out.length();
            inlines(ctx, out, item.inlines);
            if (item.checked) out.setSpan(new StrikethroughSpan(), ts, out.length(), Markdown.SPAN);
        }
    }

    private static void renderHr(Ctx ctx, SpannableStringBuilder out) {
        int st = out.length();
        out.append("────────────────────");
        out.setSpan(new ForegroundColorSpan(C_RULE), st, out.length(), Markdown.SPAN);
        out.setSpan(new RelativeSizeSpan(0.9f), st, out.length(), Markdown.SPAN);
    }

    private static void renderTable(Ctx ctx, SpannableStringBuilder out, Table tb) {
        int cols = tb.headers.size();
        if (cols == 0) return;
        int[] w = new int[cols];
        for (int k = 0; k < cols; k++) w[k] = Math.max(3, dispW(plain(tb.headers.get(k))));
        for (List<List<Inline>> row : tb.rows)
            for (int j = 0; j < cols && j < row.size(); j++) w[j] = Math.max(w[j], dispW(plain(row.get(j))));

        int st = out.length();
        appendRow(ctx, out, tb.headers, w, tb.aligns);
        int headerEnd = out.length();
        out.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), st, headerEnd, Markdown.SPAN);
        out.setSpan(new BackgroundColorSpan(CODE_BG), st, headerEnd, Markdown.SPAN);

        out.append('\n');
        int sepStart = out.length();
        for (int j = 0; j < cols; j++) {
            if (j > 0) out.append('┼');
            char[] dashes = new char[w[j]];
            Arrays.fill(dashes, '─');
            out.append(new String(dashes));
        }
        out.setSpan(new ForegroundColorSpan(C_RULE), sepStart, out.length(), Markdown.SPAN);

        for (List<List<Inline>> row : tb.rows) {
            out.append('\n');
            appendRow(ctx, out, row, w, tb.aligns);
        }
        out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Markdown.SPAN);
    }

    private static void appendRow(Ctx ctx, SpannableStringBuilder out, List<List<Inline>> cells, int[] w, int[] aligns) {
        for (int j = 0; j < w.length; j++) {
            if (j > 0) {
                out.append('│');
                out.setSpan(new ForegroundColorSpan(C_RULE), out.length() - 1, out.length(), Markdown.SPAN);
            }
            List<Inline> cell = j < cells.size() ? cells.get(j) : new ArrayList<Inline>();
            String pl = plain(cell);
            int gap = Math.max(0, w[j] - dispW(pl));
            int align = j < aligns.length ? aligns[j] : 0;
            int leftPad = align == 1 ? gap / 2 : align == 2 ? gap : 0;
            appendSpaces(out, leftPad);
            inlines(ctx, out, cell);
            appendSpaces(out, gap - leftPad);
        }
    }

    private static void appendSpaces(SpannableStringBuilder out, int n) {
        for (int k = 0; k < n; k++) out.append(' ');
    }

    // =====================================================================
    // 公式：固定显示为源码文本。已彻底移除 KaTeX/WebView 真渲染链路（反复出现卡死/空白），
    // 零 WebView、零字体加载、零异步渲染，绝对不会卡死或空白。
    // =====================================================================
    private static void renderMathBlock(Ctx ctx, SpannableStringBuilder out, MathBlock mb) {
        int st = out.length();
        out.append("  $$ ").append(mb.latex).append(" $$  ");
        out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Markdown.SPAN);
        out.setSpan(new ForegroundColorSpan(C_KEYWORD), st, out.length(), Markdown.SPAN);
        out.setSpan(new BackgroundColorSpan(CODE_BG_STRONG), st, out.length(), Markdown.SPAN);
        out.setSpan(new RelativeSizeSpan(0.96f), st, out.length(), Markdown.SPAN);
    }

    // =====================================================================
    // 行内渲染
    // =====================================================================
    private static void inlines(Ctx ctx, SpannableStringBuilder out, List<Inline> list) {
        if (list == null) return;
        for (Inline in : list) inline(ctx, out, in);
    }

    private static void inline(Ctx ctx, SpannableStringBuilder out, Inline in) {
        if (in instanceof IText) {
            out.append(((IText) in).text);
        } else if (in instanceof IStrong) {
            spanChildren(ctx, out, ((IStrong) in).children,
                    new StyleSpan(android.graphics.Typeface.BOLD));
        } else if (in instanceof IEm) {
            spanChildren(ctx, out, ((IEm) in).children,
                    new StyleSpan(android.graphics.Typeface.ITALIC));
        } else if (in instanceof IStrike) {
            spanChildren(ctx, out, ((IStrike) in).children, new StrikethroughSpan());
        } else if (in instanceof IUnderline) {
            spanChildren(ctx, out, ((IUnderline) in).children, new UnderlineSpan());
        } else if (in instanceof ICode) {
            int st = out.length();
            out.append(((ICode) in).text);
            out.setSpan(new ForegroundColorSpan(C_CODE), st, out.length(), Markdown.SPAN);
            out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Markdown.SPAN);
            out.setSpan(new BackgroundColorSpan(CODE_BG), st, out.length(), Markdown.SPAN);
            out.setSpan(new RelativeSizeSpan(0.94f), st, out.length(), Markdown.SPAN);
        } else if (in instanceof ILink) {
            ILink l = (ILink) in;
            int st = out.length();
            inlines(ctx, out, l.children);
            out.setSpan(new ForegroundColorSpan(C_LINK), st, out.length(), Markdown.SPAN);
            out.setSpan(new UnderlineSpan(), st, out.length(), Markdown.SPAN);
        } else if (in instanceof IImage) {
            IImage img = (IImage) in;
            int st = out.length();
            out.append("[图] ").append(img.alt == null || img.alt.isEmpty() ? "图片" : img.alt);
            out.setSpan(new ForegroundColorSpan(C_LINK), st, out.length(), Markdown.SPAN);
            out.setSpan(new UnderlineSpan(), st, out.length(), Markdown.SPAN);
        } else if (in instanceof IHtml) {
            // 白名单 HTML：属性已在 Parser 剔除，这里仅映射样式
            IHtml h = (IHtml) in;
            Object style = "b".equals(h.tag) || "strong".equals(h.tag)
                    ? new StyleSpan(android.graphics.Typeface.BOLD)
                    : "i".equals(h.tag) || "em".equals(h.tag)
                    ? new StyleSpan(android.graphics.Typeface.ITALIC)
                    : "u".equals(h.tag) ? new UnderlineSpan() : new StrikethroughSpan();
            spanChildren(ctx, out, h.children, style);
        } else if (in instanceof IBreak) {
            out.append('\n');
        } else if (in instanceof IMath) {
            renderMathInline(ctx, out, (IMath) in);
        } else if (in instanceof IFootnoteRef) {
            renderFootnoteRef(ctx, out, (IFootnoteRef) in);
        }
    }

    private static void spanChildren(Ctx ctx, SpannableStringBuilder out, List<Inline> children, Object span) {
        int st = out.length();
        inlines(ctx, out, children);
        if (out.length() > st) out.setSpan(span, st, out.length(), Markdown.SPAN);
    }

    private static void renderMathInline(Ctx ctx, SpannableStringBuilder out, IMath im) {
        int st = out.length();
        out.append('$').append(im.latex).append('$');
        out.setSpan(new TypefaceSpan("monospace"), st, out.length(), Markdown.SPAN);
        out.setSpan(new ForegroundColorSpan(C_CODE), st, out.length(), Markdown.SPAN);
        out.setSpan(new BackgroundColorSpan(CODE_BG), st, out.length(), Markdown.SPAN);
    }

    /** 脚注引用：有定义→上标+点击弹窗；缺失定义→稳定降级为普通文本 [^id]。 */
    private static void renderFootnoteRef(Ctx ctx, SpannableStringBuilder out, IFootnoteRef ref) {
        Integer num = ctx.footNum.get(ref.id);
        if (num == null) {
            out.append("[^").append(ref.id).append(']');
            return;
        }
        int st = out.length();
        out.append('[').append(String.valueOf(num)).append(']');
        out.setSpan(new RelativeSizeSpan(0.70f), st, out.length(), Markdown.SPAN);
        out.setSpan(new SuperscriptSpan(), st, out.length(), Markdown.SPAN);
        out.setSpan(new ForegroundColorSpan(C_LINK), st, out.length(), Markdown.SPAN);
        final String defText = ctx.defs.get(ref.id);
        final Context act = ctx.c;
        out.setSpan(new ClickableSpan() {
            @Override public void onClick(View widget) {
                try {
                    CharSequence body = Markdown.render(act, defText == null ? "" : defText);
                    SpannableStringBuilder msg = new SpannableStringBuilder();
                    msg.append("脚注 ").append(String.valueOf(num)).append('\n');
                    msg.append(body);
                    new AlertDialog.Builder(act)
                            .setTitle("脚注")
                            .setMessage(msg)
                            .setPositiveButton("关闭", null)
                            .show();
                } catch (Throwable ignored) { }
            }
            @Override public void updateDrawState(android.text.TextPaint ds) {
                ds.setColor(C_LINK); ds.setUnderlineText(false);
            }
        }, st, out.length(), Markdown.SPAN);
    }

    /** 底部脚注区：分割线 + 编号定义；点击条目回到正文首个同 id 上标。 */
    private static void renderFootnoteArea(Ctx ctx, SpannableStringBuilder out) {
        out.append("\n\n");
        renderHr(ctx, out);
        int k = 1;
        for (Map.Entry<String, String> e : ctx.defs.entrySet()) {
            out.append('\n');
            int st = out.length();
            out.append('[').append(String.valueOf(k)).append("] ");
            out.setSpan(new ForegroundColorSpan(C_LINK), st, out.length(), Markdown.SPAN);
            out.setSpan(new RelativeSizeSpan(0.82f), st, out.length(), Markdown.SPAN);
            inlines(ctx, out, MarkdownParser.parseInline(e.getValue() == null ? "" : e.getValue()));
            k++;
        }
    }

    // =====================================================================
    // 原生只读复选框
    // =====================================================================
    private static final class CheckboxSpan extends ReplacementSpan {
        private final boolean checked;
        private final int color;
        private final int size;
        CheckboxSpan(boolean checked, int color, int size) {
            this.checked = checked; this.color = color; this.size = size;
        }
        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            if (fm != null) {
                fm.ascent = -size;
                fm.descent = 0;
                fm.top = fm.ascent;
                fm.bottom = fm.descent;
            }
            return size + Math.round(paint.getTextSize() * 0.18f);
        }
        @Override public void draw(Canvas canvas, CharSequence text, int start, int end,
                                   float x, int top, int y, int bottom, Paint paint) {
            int cy = (top + bottom) / 2;
            float half = size / 2f;
            RectF rect = new RectF(x, cy - half, x + size, cy + half);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.6f, size * 0.10f));
            p.setColor(checked ? color : C_FONT);
            float r = size * 0.20f;
            canvas.drawRoundRect(rect, r, r, p);
            if (checked) {
                p.setStyle(Paint.Style.FILL);
                float l = x + size * 0.22f, t = cy - size * 0.04f;
                float m = x + size * 0.46f, mm = cy + size * 0.20f;
                float rr = x + size * 0.80f, rt = cy - size * 0.22f;
                Path path = new Path();
                path.moveTo(l, t); path.lineTo(m, mm); path.lineTo(rr, rt);
                path.lineTo(rr - size * 0.16f, rt - size * 0.03f);
                path.lineTo(m, mm - size * 0.16f);
                path.lineTo(l + size * 0.14f, t - size * 0.02f);
                path.close();
                canvas.drawPath(path, p);
            }
        }
    }

    // =====================================================================
    // 工具
    // =====================================================================
    private static void highlight(SpannableStringBuilder out, String line, String lang) {
        int i = 0, n = line.length();
        boolean hashComment = lang != null && ("python".equalsIgnoreCase(lang) || "py".equalsIgnoreCase(lang)
                || "bash".equalsIgnoreCase(lang) || "sh".equalsIgnoreCase(lang) || "shell".equalsIgnoreCase(lang)
                || "yaml".equalsIgnoreCase(lang) || "yml".equalsIgnoreCase(lang) || "ini".equalsIgnoreCase(lang));
        while (i < n) {
            char ch = line.charAt(i);
            if (ch == '"' || ch == '\'' || ch == '`') {
                int j = i + 1;
                while (j < n) {
                    if (line.charAt(j) == ch && line.charAt(j - 1) != '\\') { j++; break; }
                    j++;
                }
                int st = out.length();
                out.append(line, i, Math.min(j, n));
                out.setSpan(new ForegroundColorSpan(C_STRING), st, out.length(), Markdown.SPAN);
                i = Math.min(j, n);
                continue;
            }
            if (ch == '/' && i + 1 < n && line.charAt(i + 1) == '/') {
                int st = out.length();
                out.append(line, i, n);
                out.setSpan(new ForegroundColorSpan(C_COMMENT), st, out.length(), Markdown.SPAN);
                return;
            }
            if (ch == '#' && hashComment) {
                int st = out.length();
                out.append(line, i, n);
                out.setSpan(new ForegroundColorSpan(C_COMMENT), st, out.length(), Markdown.SPAN);
                return;
            }
            if (Character.isDigit(ch)) {
                int j = i + 1;
                while (j < n && (Character.isDigit(line.charAt(j)) || line.charAt(j) == '.' || line.charAt(j) == '_')) j++;
                int st = out.length();
                out.append(line, i, j);
                out.setSpan(new ForegroundColorSpan(C_NUMBER), st, out.length(), Markdown.SPAN);
                i = j;
                continue;
            }
            if (Character.isLetter(ch) || ch == '_' || ch == '$') {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '_' || line.charAt(j) == '$')) j++;
                String word = line.substring(i, j);
                int st = out.length();
                out.append(word);
                if (KEYWORDS.contains(word) || KEYWORDS.contains(word.toLowerCase()))
                    out.setSpan(new ForegroundColorSpan(C_KEYWORD), st, out.length(), Markdown.SPAN);
                i = j;
                continue;
            }
            out.append(ch);
            i++;
        }
    }

    private static String plain(List<Inline> list) {
        StringBuilder sb = new StringBuilder();
        for (Inline in : list) plainOf(in, sb);
        return sb.toString();
    }

    private static void plainOf(Inline in, StringBuilder sb) {
        if (in instanceof IText) sb.append(((IText) in).text);
        else if (in instanceof IStrong) for (Inline x : ((IStrong) in).children) plainOf(x, sb);
        else if (in instanceof IEm) for (Inline x : ((IEm) in).children) plainOf(x, sb);
        else if (in instanceof IStrike) for (Inline x : ((IStrike) in).children) plainOf(x, sb);
        else if (in instanceof IUnderline) for (Inline x : ((IUnderline) in).children) plainOf(x, sb);
        else if (in instanceof IHtml) for (Inline x : ((IHtml) in).children) plainOf(x, sb);
        else if (in instanceof ILink) for (Inline x : ((ILink) in).children) plainOf(x, sb);
        else if (in instanceof ICode) sb.append(((ICode) in).text);
        else if (in instanceof IFootnoteRef) sb.append("[^").append(((IFootnoteRef) in).id).append(']');
        else if (in instanceof IMath) sb.append('$').append(((IMath) in).latex).append('$');
    }

    private static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    private static int dispW(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            w += isWide(cp) ? 2 : 1;
        }
        return w;
    }

    private static boolean isWide(int cp) {
        return (cp >= 0x1100 && cp <= 0x115F)
                || cp == 0x2329 || cp == 0x232A
                || (cp >= 0x2E80 && cp <= 0xA4CF && cp != 0x303F)
                || (cp >= 0xAC00 && cp <= 0xD7A3)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0xFE10 && cp <= 0xFE19)
                || (cp >= 0xFE30 && cp <= 0xFE6F)
                || (cp >= 0xFF00 && cp <= 0xFF60)
                || (cp >= 0xFFE0 && cp <= 0xFFE6)
                || (cp >= 0x1F300 && cp <= 0x1FAFF);
    }
}
