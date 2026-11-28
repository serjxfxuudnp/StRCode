package com.shuochen.util;

import com.shuochen.util.Markdown.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown Parser：源码 → 标准 AST。职责单一，不含任何渲染 / 安全 / 降级逻辑。
 *
 * 固定语法集：
 *  - CommonMark：ATX/Setext 标题、段落、围栏代码、引用、有序/无序列表、分割线、行内样式、链接图片；
 *  - GFM：删除线、表格、任务列表（独立 {@link TaskList} 节点）、脚注（{@link IFootnoteRef} + 定义表）；
 *  - 附加增强：行内/块级公式（{@link IMath}/{@link MathBlock}）、白名单 HTML 标签（{@link IHtml}）；
 *  - 明确不识别：定义列表 `term : 释义`（按普通段落）、危险 HTML（按普通文本，交由 Renderer 转义显示）。
 *
 * 换行：固定 CommonMark 规则。普通换行在段落内合并为空格；行尾两空格或反斜杠生成 {@link IBreak}。
 */
final class MarkdownParser {
    private MarkdownParser() {}

    /** 硬换行占位符：段落合并时写入，行内阶段转成 IBreak。 */
    private static final char HARD_BREAK = '\u0001';

    private static final Pattern ATX = Pattern.compile("^(#{1,6})\\s+(.*)$");
    private static final Pattern HEAD_SEP = Pattern.compile("^(=+|-+)$");
    private static final Pattern FOOT_DEF = Pattern.compile("^\\[\\^([^\\]]+)\\]:\\s*(.*)$");
    private static final Pattern HTML_TAG = Pattern.compile("^<(/?)([a-zA-Z][a-zA-Z0-9]*)\\b([^>]*)>$");

    /** 固定白名单：仅这些标签走 IHtml；其余 HTML 一律留作普通文本（Renderer 转义显示原文）。 */
    private static final Set<String> HTML_WHITELIST = new HashSet<>(Arrays.asList(
            "b", "strong", "i", "em", "br", "u", "s"));

    static ParseResult parse(String s) {
        ParseResult r = new ParseResult();
        String[] lines = s.split("\n", -1);
        // 1) 抽取脚注定义（含缩进行续行），从正文行中抹除
        String[] cleaned = extractFootnotes(lines, r.footnotes);
        // 2) 块解析
        r.blocks.addAll(parseBlocks(cleaned));
        return r;
    }

    // =====================================================================
    // 脚注定义抽取
    // =====================================================================
    private static String[] extractFootnotes(String[] lines, LinkedHashMap<String, String> defs) {
        List<String> out = new ArrayList<>();
        String curId = null;
        StringBuilder cur = new StringBuilder();
        for (String line : lines) {
            Matcher m = FOOT_DEF.matcher(line.trim());
            if (m.matches()) {
                if (curId != null) defs.put(curId, cur.toString().trim());
                curId = m.group(1).trim();
                cur = new StringBuilder(m.group(2));
                continue;
            }
            if (curId != null && (line.startsWith("    ") || line.startsWith("\t"))) {
                if (cur.length() > 0) cur.append('\n');
                cur.append(line.trim());
                continue;
            }
            if (curId != null) { defs.put(curId, cur.toString().trim()); curId = null; cur = new StringBuilder(); }
            out.add(line);
        }
        if (curId != null) defs.put(curId, cur.toString().trim());
        return out.toArray(new String[0]);
    }

    // =====================================================================
    // 块解析
    // =====================================================================
    private static List<Block> parseBlocks(String[] lines) {
        List<Block> blocks = new ArrayList<>();
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            String t = line.trim();
            if (t.isEmpty()) { i++; continue; }

            // 围栏代码块（含 mermaid）——保留 lang，Renderer 决定真渲染/降级
            if (t.startsWith("```") || t.startsWith("~~~")) {
                String fence = t.substring(0, 3);
                String lang = t.substring(3).trim();
                StringBuilder code = new StringBuilder();
                i++;
                while (i < lines.length) {
                    String cl = lines[i];
                    if (cl.trim().startsWith(fence)) { i++; break; }
                    if (code.length() > 0) code.append('\n');
                    code.append(cl);
                    i++;
                }
                blocks.add(new Code(lang, code.toString()));
                continue;
            }

            // 块级公式 $$...$$
            if (t.startsWith("$$")) {
                StringBuilder math = new StringBuilder();
                String first = t.substring(2);
                if (first.trim().endsWith("$$") && first.trim().length() > 2) {
                    String inner = first.trim();
                    math.append(inner, 0, inner.length() - 2);
                    i++;
                } else {
                    if (!first.trim().isEmpty()) math.append(first);
                    i++;
                    while (i < lines.length) {
                        String ml = lines[i].trim();
                        if (ml.endsWith("$$")) {
                            String before = ml.substring(0, ml.length() - 2);
                            if (math.length() > 0 && before.length() > 0) math.append('\n');
                            math.append(before);
                            i++;
                            break;
                        }
                        if (math.length() > 0) math.append('\n');
                        math.append(ml);
                        i++;
                    }
                }
                blocks.add(new MathBlock(math.toString().trim()));
                continue;
            }

            // ATX 标题
            Matcher hm = ATX.matcher(t);
            if (hm.matches()) {
                String body = stripClosingHashes(hm.group(2).trim());
                blocks.add(new Heading(hm.group(1).length(), parseInline(body)));
                i++;
                continue;
            }

            // 分割线（在 Setext 之前，避免 --- 被误判为下划线标题）
            if (isHr(t)) { blocks.add(new Hr()); i++; continue; }

            // Setext 标题
            if (i + 1 < lines.length && HEAD_SEP.matcher(lines[i + 1].trim()).matches()) {
                char mark = lines[i + 1].trim().charAt(0);
                blocks.add(new Heading(mark == '=' ? 1 : 2, parseInline(t)));
                i += 2;
                continue;
            }

            // 引用块（递归解析内部块）
            if (t.startsWith(">")) {
                List<String> ql = new ArrayList<>();
                while (i < lines.length && lines[i].trim().startsWith(">")) {
                    String q = lines[i].trim().substring(1);
                    if (q.startsWith(" ")) q = q.substring(1);
                    ql.add(q);
                    i++;
                }
                blocks.add(new Quote(parseBlocks(ql.toArray(new String[0]))));
                continue;
            }

            // 列表（任务列表拆分为独立节点）
            if (isListLine(t)) {
                ListResult lr = parseList(lines, i);
                blocks.addAll(lr.blocks);
                i = lr.next;
                continue;
            }

            // GFM 表格
            if (t.startsWith("|") && i + 1 < lines.length && isTableSep(lines[i + 1].trim())) {
                TableResult tr = parseTable(lines, i);
                blocks.add(tr.block);
                i = tr.next;
                continue;
            }

            // 段落：固定 CommonMark 软/硬换行合并
            ParagraphResult pr = parseParagraph(lines, i);
            blocks.add(new Para(parseInline(pr.text)));
            i = pr.next;
        }
        return blocks;
    }

    private static String stripClosingHashes(String body) {
        int end = body.length();
        while (end > 0 && body.charAt(end - 1) == '#') end--;
        if (end < body.length() && end > 0 && body.charAt(end - 1) == ' ') end--;
        return body.substring(0, end);
    }

    private static boolean startsBlock(String t) {
        if (t.isEmpty()) return false;
        if (t.startsWith("```") || t.startsWith("~~~") || t.startsWith(">") || t.startsWith("|")
                || t.startsWith("$$")) return true;
        if (ATX.matcher(t).matches() || isListLine(t) || isHr(t)) return true;
        return false;
    }

    private static boolean isHr(String t) {
        if (t.length() < 3) return false;
        char c = t.charAt(0);
        if (c != '-' && c != '*' && c != '_') return false;
        int count = 0;
        for (int k = 0; k < t.length(); k++) {
            char x = t.charAt(k);
            if (x == c) count++;
            else if (x != ' ' && x != '\t') return false;
        }
        return count >= 3;
    }

    private static boolean isListLine(String t) {
        return LIST.matcher(t).matches();
    }

    private static final Pattern LIST = Pattern.compile("^([-*+]|\\d+\\.)\\s+(.*)$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])\\]\\s*(.*)$");

    private static final class ListResult { final List<Block> blocks; final int next; ListResult(List<Block> b, int n) { blocks = b; next = n; } }

    /** 解析连续列表，并把任务项切成 TaskList、普通项切成 ListBlock（同一列表内可切换）。 */
    private static ListResult parseList(String[] lines, int start) {
        List<Block> blocks = new ArrayList<>();
        int i = start;
        while (i < lines.length) {
            String line = lines[i];
            String t = line.trim();
            if (t.isEmpty()) {
                int k = i + 1;
                while (k < lines.length && lines[k].trim().isEmpty()) k++;
                if (k < lines.length && isListLine(lines[k].trim())) { i = k; continue; }
                break;
            }
            Matcher m = LIST.matcher(t);
            if (!m.matches()) break;

            // 探测本段是任务列表还是普通列表
            Matcher tm0 = TASK.matcher(m.group(2));
            boolean taskRun = tm0.matches();
            boolean ordered = m.group(1).endsWith(".");
            int startNum = 1;
            if (ordered && !taskRun) {
                try { startNum = Integer.parseInt(m.group(1).substring(0, m.group(1).length() - 1)); }
                catch (Exception ignored) { startNum = 1; }
            }

            if (taskRun) {
                List<TaskItem> items = new ArrayList<>();
                while (i < lines.length) {
                    String ln = lines[i];
                    String lt = ln.trim();
                    Matcher lm = LIST.matcher(lt);
                    if (!lm.matches()) break;
                    Matcher tm = TASK.matcher(lm.group(2));
                    if (!tm.matches()) break;
                    items.add(new TaskItem(leadingSpaces(ln), "x".equalsIgnoreCase(tm.group(1)),
                            parseInline(tm.group(2))));
                    i++;
                }
                blocks.add(new TaskList(items));
            } else {
                List<ListItem> items = new ArrayList<>();
                while (i < lines.length) {
                    String ln = lines[i];
                    String lt = ln.trim();
                    Matcher lm = LIST.matcher(lt);
                    if (!lm.matches()) break;
                    if (TASK.matcher(lm.group(2)).matches()) break;
                    // 有序/无序切换：拆成不同列表块，避免序号前缀错乱
                    if (lm.group(1).endsWith(".") != ordered) break;
                    items.add(new ListItem(leadingSpaces(ln), parseInline(lm.group(2))));
                    i++;
                }
                blocks.add(new ListBlock(ordered, startNum, items));
            }
        }
        return new ListResult(blocks, i);
    }

    private static int leadingSpaces(String s) {
        int n = 0;
        for (int k = 0; k < s.length(); k++) {
            char ch = s.charAt(k);
            if (ch == ' ') n++;
            else if (ch == '\t') n += 4;
            else break;
        }
        return n;
    }

    private static final class TableResult { final Table block; final int next; TableResult(Table b, int n) { block = b; next = n; } }

    private static boolean isTableSep(String t) {
        if (t.indexOf('|') < 0 || t.indexOf('-') < 0) return false;
        return t.replaceAll("[:\\-|\\s]", "").isEmpty();
    }

    private static TableResult parseTable(String[] lines, int start) {
        List<List<Inline>> headers = new ArrayList<>();
        for (String h : splitRow(lines[start])) headers.add(parseInline(h));
        int[] aligns = parseAligns(lines[start + 1].trim());
        List<List<List<Inline>>> rows = new ArrayList<>();
        int i = start + 2;
        while (i < lines.length) {
            String t = lines[i].trim();
            if (t.isEmpty() || !t.startsWith("|")) break;
            List<List<Inline>> row = new ArrayList<>();
            for (String cell : splitRow(lines[i])) row.add(parseInline(cell));
            rows.add(row);
            i++;
        }
        return new TableResult(new Table(headers, rows, aligns), i);
    }

    private static String[] splitRow(String line) {
        String t = line.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] parts = t.split("\\|", -1);
        for (int k = 0; k < parts.length; k++) parts[k] = parts[k].trim();
        return parts;
    }

    private static int[] parseAligns(String sep) {
        String t = sep;
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] parts = t.split("\\|", -1);
        int[] a = new int[parts.length];
        for (int k = 0; k < parts.length; k++) {
            String p = parts[k].trim();
            boolean left = p.startsWith(":"), right = p.endsWith(":");
            a[k] = (left && right) ? 1 : right ? 2 : 0;
        }
        return a;
    }

    /** 段落合并：普通换行→空格；行尾两空格或反斜杠→HARD_BREAK 占位符。 */
    private static final class ParagraphResult { final String text; final int next; ParagraphResult(String t, int n) { text = t; next = n; } }

    private static ParagraphResult parseParagraph(String[] lines, int start) {
        StringBuilder sb = new StringBuilder();
        int i = start;
        boolean first = true;
        while (i < lines.length) {
            String line = lines[i];
            String t = line.trim();
            if (t.isEmpty() || startsBlock(t)) break;
            String content = t;
            boolean hard = false;
            if (endsWithTwoSpaces(line)) {
                hard = true;
                content = rtrim(line).trim();
            } else if (endsWithSingleBackslash(line)) {
                hard = true;
                content = line.trim();
                content = content.substring(0, content.length() - 1);
            }
            if (!first) sb.append(hardOfPrevious(lines, i) ? HARD_BREAK : ' ');
            sb.append(content);
            // 硬换行标记由“下一行前导”逻辑处理，这里记录到末尾：用前一行判定
            first = false;
            i++;
        }
        return new ParagraphResult(sb.toString(), i);
    }

    /** 判断上一行（lines[index-1]）是否是硬换行结尾。 */
    private static boolean hardOfPrevious(String[] lines, int index) {
        if (index - 1 < 0) return false;
        String prev = lines[index - 1];
        return endsWithTwoSpaces(prev) || endsWithSingleBackslash(prev);
    }

    private static boolean endsWithTwoSpaces(String line) {
        int n = 0;
        for (int k = line.length() - 1; k >= 0 && line.charAt(k) == ' '; k--) n++;
        return n >= 2;
    }

    private static boolean endsWithSingleBackslash(String line) {
        String t = rtrim(line);
        if (!t.endsWith("\\")) return false;
        int bs = 0;
        for (int k = t.length() - 1; k >= 0 && t.charAt(k) == '\\'; k--) bs++;
        return bs % 2 == 1;
    }

    private static String rtrim(String s) {
        int end = s.length();
        while (end > 0 && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) == '\t')) end--;
        return s.substring(0, end);
    }

    // =====================================================================
    // 行内解析 → List<Inline>
    // =====================================================================
    static List<Inline> parseInline(String s) {
        List<Inline> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        StringBuilder text = new StringBuilder();
        int i = 0, n = s.length();
        while (i < n) {
            char ch = s.charAt(i);

            // 硬换行占位符
            if (ch == HARD_BREAK) {
                flush(out, text);
                out.add(new IBreak());
                i++;
                continue;
            }

            // 转义
            if (ch == '\\' && i + 1 < n && "\\`*_{}[]()#+-.!~|>".indexOf(s.charAt(i + 1)) >= 0) {
                text.append(s.charAt(i + 1));
                i += 2;
                continue;
            }

            // 图片 ![alt](url)
            if (ch == '!' && i + 1 < n && s.charAt(i + 1) == '[') {
                int close = indexOfUnescaped(s, ']', i + 2);
                if (close > i + 2 && close + 1 < n && s.charAt(close + 1) == '(') {
                    int end = s.indexOf(')', close + 2);
                    if (end > close) {
                        flush(out, text);
                        out.add(new IImage(s.substring(i + 2, close), s.substring(close + 2, end)));
                        i = end + 1;
                        continue;
                    }
                }
            }

            // 脚注引用 [^id]（须在普通链接之前）
            if (ch == '[' && i + 1 < n && s.charAt(i + 1) == '^') {
                int close = s.indexOf(']', i + 2);
                if (close > i + 2) {
                    String id = s.substring(i + 2, close).trim();
                    if (!id.isEmpty()) {
                        flush(out, text);
                        out.add(new IFootnoteRef(id));
                        i = close + 1;
                        continue;
                    }
                }
            }

            // 链接 [text](url)
            if (ch == '[') {
                int close = indexOfUnescaped(s, ']', i + 1);
                if (close > i + 1 && close + 1 < n && s.charAt(close + 1) == '(') {
                    int end = s.indexOf(')', close + 2);
                    if (end > close) {
                        flush(out, text);
                        out.add(new ILink(parseInline(s.substring(i + 1, close)), s.substring(close + 2, end)));
                        i = end + 1;
                        continue;
                    }
                }
            }

            // 行内公式 $...$（单个 $，非 $$；要求两端非空白）
            if (ch == '$' && (i + 1 < n) && !Character.isWhitespace(s.charAt(i + 1))) {
                int j = i + 1;
                while (j < n && s.charAt(j) != '$') j++;
                if (j > i + 1 && j < n && !Character.isWhitespace(s.charAt(j - 1))) {
                    flush(out, text);
                    out.add(new IMath(s.substring(i + 1, j)));
                    i = j + 1;
                    continue;
                }
            }

            // HTML 标签：白名单→IHtml / IBreak；危险或非白名单→原文文本
            if (ch == '<') {
                int gt = s.indexOf('>', i + 1);
                if (gt > i) {
                    Matcher tag = HTML_TAG.matcher(s.substring(i, gt + 1));
                    if (tag.matches()) {
                        String name = tag.group(2).toLowerCase();
                        boolean closing = "/".equals(tag.group(1));
                        if (HTML_WHITELIST.contains(name)) {
                            if ("br".equals(name)) {
                                flush(out, text);
                                out.add(new IBreak());
                                i = gt + 1;
                                continue;
                            }
                            if (!closing) {
                                int endTag = findClosingTag(s, name, gt + 1);
                                if (endTag >= 0) {
                                    flush(out, text);
                                    List<Inline> children = parseInline(s.substring(gt + 1, endTag));
                                    out.add(new IHtml(name, children));
                                    i = endTag + name.length() + 3; // </name>
                                    continue;
                                }
                            }
                        }
                        // 非白名单或孤立闭合标签：原文显示（Renderer 会转义显示）
                        text.append(s, i, gt + 1);
                        i = gt + 1;
                        continue;
                    }
                }
            }

            // 行内代码 `code`（支持多反引号）
            if (ch == '`') {
                int ticks = 1;
                while (i + ticks < n && s.charAt(i + ticks) == '`') ticks++;
                String fence = s.substring(i, i + ticks);
                int j = s.indexOf(fence, i + ticks);
                if (j > i + ticks) {
                    flush(out, text);
                    out.add(new ICode(s.substring(i + ticks, j).replace("\n", " ")));
                    i = j + ticks;
                    continue;
                }
            }

            // 粗斜体 ***
            if (ch == '*' && i + 2 < n && s.charAt(i + 1) == '*' && s.charAt(i + 2) == '*') {
                int j = s.indexOf("***", i + 3);
                if (j > i + 3) {
                    flush(out, text);
                    List<Inline> inner = parseInline(s.substring(i + 3, j));
                    out.add(new IStrong(new ArrayList<Inline>(java.util.Collections.singletonList(new IEm(inner)))));
                    i = j + 3;
                    continue;
                }
            }

            // 粗体 ** / __
            if (i + 1 < n && ((ch == '*' && s.charAt(i + 1) == '*') || (ch == '_' && s.charAt(i + 1) == '_'))) {
                String f = String.valueOf(ch) + ch;
                int j = s.indexOf(f, i + 2);
                if (j > i + 2) {
                    flush(out, text);
                    out.add(new IStrong(parseInline(s.substring(i + 2, j))));
                    i = j + 2;
                    continue;
                }
            }

            // 删除线 ~~
            if (ch == '~' && i + 1 < n && s.charAt(i + 1) == '~') {
                int j = s.indexOf("~~", i + 2);
                if (j > i + 2) {
                    flush(out, text);
                    out.add(new IStrike(parseInline(s.substring(i + 2, j))));
                    i = j + 2;
                    continue;
                }
            }

            // 斜体 * / _
            if (ch == '*' || ch == '_') {
                int j = indexOfUnescaped(s, ch, i + 1);
                if (j > i + 1 && !Character.isWhitespace(s.charAt(i + 1))) {
                    flush(out, text);
                    out.add(new IEm(parseInline(s.substring(i + 1, j))));
                    i = j + 1;
                    continue;
                }
            }

            text.append(ch);
            i++;
        }
        flush(out, text);
        return out;
    }

    private static void flush(List<Inline> out, StringBuilder text) {
        if (text.length() > 0) { out.add(new IText(text.toString())); text.setLength(0); }
    }

    private static int indexOfUnescaped(String s, char target, int from) {
        for (int k = from; k < s.length(); k++) {
            if (s.charAt(k) == '\\') { k++; continue; }
            if (s.charAt(k) == target) return k;
        }
        return -1;
    }

    /** 查找 </name> 的起始位置；考虑同名标签简单嵌套。 */
    private static int findClosingTag(String s, String name, int from) {
        String open = "<" + name, close = "</" + name + ">";
        int depth = 0;
        int i = from;
        while (i < s.length()) {
            int lt = s.indexOf('<', i);
            if (lt < 0) return -1;
            int gt = s.indexOf('>', lt);
            if (gt < 0) return -1;
            String tag = s.substring(lt, gt + 1);
            if (tag.startsWith(close)) {
                if (depth == 0) return lt;
                depth--;
            } else if (tag.startsWith(open) && (tag.length() == open.length()
                    || !Character.isLetterOrDigit(tag.charAt(open.length())))) {
                depth++;
            }
            i = gt + 1;
        }
        return -1;
    }
}
