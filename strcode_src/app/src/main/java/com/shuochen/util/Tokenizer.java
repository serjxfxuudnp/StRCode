package com.shuochen.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 轻量分词器（本地语义检索用，不依赖第三方库）。
 * 英文/下划线词按字母数字拆分；中文按二元组 + 末位单字回退；过滤常见停用词。
 */
public final class Tokenizer {
    private static final Pattern WORD = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{1,}");
    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fa5]");
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "the", "and", "for", "with", "this", "that", "from", "into", "class", "public", "private",
            "static", "void", "int", "long", "string", "boolean", "double", "float", "return", "new",
            "null", "true", "false", "import", "package", "java", "android", "com", "shuochen",
            "final", "extends", "implements", "interface", "throws", "try", "catch", "finally",
            "while", "for", "if", "else", "switch", "case", "break", "continue", "do", "override"));

    private Tokenizer() {}

    /** 对文本做轻量分词，返回 token 列表 */
    public static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        String lower = s.toLowerCase();
        Matcher m = WORD.matcher(lower);
        while (m.find()) {
            String w = m.group();
            if (!STOP.contains(w) && w.length() > 1) out.add(w);
        }
        Matcher cm = CJK.matcher(lower);
        StringBuilder cjk = new StringBuilder();
        while (cm.find()) cjk.append(cm.group());
        String cs = cjk.toString();
        for (int i = 0; i < cs.length(); i++) {
            if (i + 1 < cs.length()) out.add(cs.substring(i, i + 2));
            else out.add(cs.substring(i, i + 1));
        }
        return out;
    }

    /** 估算文本 token 数：中文按 0.6 字/token、英文按 0.25 字符/token 粗估 */
    public static long estimateTokens(String s) {
        if (s == null || s.isEmpty()) return 0;
        long t = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= 0x4E00 && ch <= 0x9FFF) t += 6;      // 中文 10/6 缩放
            else if (ch < 128) t += 2;                      // ASCII 4 字符/token 的倒数
            else t += 4;
        }
        return t / 10;
    }
}