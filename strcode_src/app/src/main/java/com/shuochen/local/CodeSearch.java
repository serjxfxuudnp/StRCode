package com.shuochen.local;

import com.shuochen.util.Tokenizer;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 语义检索：对 CodeIndexer 索引做轻量 BM25 变体打分。
 * 符号命中权重高；返回 TopN 文件 + 行级片段 + 相关符号。
 */
public final class CodeSearch {

    public static final class Item {
        public String path;       // 相对工作区根
        public int line;         // 命中行（1 起；0 表示文件级命中）
        public String snippet;
        public double score;
        public List<String> symbols = new ArrayList<>();
    }

    public static final class Result {
        public boolean ok;
        public String message;
        public List<Item> items = new ArrayList<>();
        public int totalFiles;
    }

    private CodeSearch() {}

    public static Result search(String query, File root, int topK) {
        Result r = new Result();
        if (query == null || query.trim().isEmpty()) {
            r.ok = false;
            r.message = "搜索关键词为空";
            return r;
        }
        if (root == null || !CodeIndexer.isReady()) {
            r.ok = false;
            r.message = CodeIndexer.isBuilding() ? "正在构建代码索引，请稍后重试" : "代码索引未就绪";
            return r;
        }
        List<String> tokens = Tokenizer.tokens(query);
        if (tokens.isEmpty()) {
            r.ok = false;
            r.message = "未识别到有效检索词";
            return r;
        }
        int k = topK <= 0 ? 10 : Math.min(topK, 50);

        List<Item> items = new ArrayList<>();
        for (Map.Entry<String, CodeIndexer.Doc> e : CodeIndexer.docs().entrySet()) {
            CodeIndexer.Doc doc = e.getValue();
            if (doc == null || doc.lineCount <= 0) continue;
            double score = 0.0;
            int bestLine = 1;
            String bestSnippet = "";
            Set<String> matched = new HashSet<>();
            // 文档长度归一（符号权重 + BM25 式 tf 衰减）
            double dl = doc.lineCount;
            double k1 = 1.2, b = 0.75, avgLen = 150.0;
            for (String tok : tokens) {
                List<CodeIndexer.Hit> hits = doc.hits.get(tok);
                if (hits == null || hits.isEmpty()) continue;
                matched.add(tok);
                boolean sym = false;
                for (CodeIndexer.Hit h : hits) {
                    if (h.sym) { sym = true; break; }
                }
                double tf = hits.size();
                double tfw = (tf * (k1 + 1)) / (tf + k1 * (1 - b + b * dl / avgLen));
                score += (sym ? 6.0 : 1.0) * tfw;
                CodeIndexer.Hit fh = hits.get(0);
                if (fh.line > bestLine || bestSnippet.isEmpty()) {
                    bestLine = fh.line;
                    bestSnippet = fh.text;
                }
            }
            if (matched.isEmpty()) continue;
            for (String s : doc.symbols) {
                for (String tok : tokens) {
                    if (s.contains(tok) || tok.contains(s)) { matched.add(s); break; }
                }
            }
            Item it = new Item();
            it.path = doc.rel;
            it.line = bestLine;
            it.snippet = (bestSnippet == null || bestSnippet.isEmpty()) ? "(无文本)" : bestSnippet;
            it.score = score;
            it.symbols.addAll(matched);
            items.add(it);
        }
        items.sort((a, b) -> Double.compare(b.score, a.score));
        r.totalFiles = items.size();
        if (items.size() > k) items = new ArrayList<>(items.subList(0, k));
        r.ok = true;
        r.message = "检索完成，共命中 " + r.totalFiles + " 个文件";
        r.items = items;
        return r;
    }
}