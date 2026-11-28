package com.shuochen.local;

import com.shuochen.util.Tokenizer;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地代码语义索引（无外部依赖、无服务端）。
 * 扫描工作区源码目录，提取符号名（类/方法/成员/import）+ 注释 + 字符串字面量，
 * 构建单词级倒排索引；按文件 mtime 增量更新。
 */
public final class CodeIndexer {
    private static final Set<String> EXTS = new HashSet<>(Arrays.asList(
            "java", "kt", "py", "js", "ts", "xml", "json", "md", "txt", "sh", "gradle", "yaml", "yml", "html", "css"));
    private static final Set<String> SKIP_DIRS = new HashSet<>(Arrays.asList(
            "build", ".gradle", ".git", ".idea", ".settings", "node_modules", "output", "temp", "arch"));
    private static final Pattern SYM = Pattern.compile(
            "(?:class|interface|enum|record|extends|implements|function|fun|def|func)\\s+([A-Za-z_][A-Za-z0-9_]{1,})"
                    + "|(?:public|private|protected|static|final|synchronized|abstract|open|override|suspend|async|let|var|val)"
                    + "\\s+([A-Za-z_][A-Za-z0-9_]{2,})\\s*\\("
                    + "|^\\s*(?:public|private|protected|static|final|internal|open|abstract|override|suspend)\\s+"
                    + "[^=;\\n]{0,40}([A-Za-z_][A-Za-z0-9_]{2,})\\s*\\(");
    private static final Pattern IMPT = Pattern.compile("(?:import|from|require)\\s+([A-Za-z0-9_.$]{3,})");

    /** 行级命中：行号（1 起）+ 行文本 + 是否符号命中 */
    public static final class Hit {
        public final int line;
        public final String text;
        public final boolean sym;
        public Hit(int line, String text, boolean sym) {
            this.line = line;
            this.text = text;
            this.sym = sym;
        }
    }

    /** 单文件文档元数据 */
    public static final class Doc {
        public String path;            // 绝对路径
        public String rel;             // 相对工作区根
        public long mtime;
        public long size;
        public int lineCount;
        public Set<String> symbols = new HashSet<>();
        /** token -> 命中行列表（行号 1 起） */
        public Map<String, List<Hit>> hits = new HashMap<>();
    }

    private static final Map<String, Doc> DOCS = new HashMap<>();              // rel -> doc
    private static final AtomicBoolean BUILDING = new AtomicBoolean(false);
    private static volatile long lastScanMtime = 0L;
    private static volatile boolean READY = false;
    private static volatile String ROOT = "";

    private CodeIndexer() {}

    public static boolean isReady() { return built && !BUILDING.get(); }
    private static boolean built = false;

    public static boolean isBuilding() { return BUILDING.get(); }

    /** 确保索引可用：首次全量构建，此后按 mtime 增量刷新。线程池串行执行。 */
    public static synchronized void ensureIndex(File root) {
        if (root == null || !root.isDirectory()) return;
        String rp = root.getAbsolutePath();
        if (BUILDING.get()) return;
        if (ROOT.equals(rp) && built) {
            refresh(root);           // 增量
            return;
        }
        ROOT = rp;
        built = false;
        BUILDING.set(true);
        try {
            List<File> files = new ArrayList<>();
            collect(root, files);
            DOCS.clear();
            for (File f : files) {
                String rel = relPath(root, f);
                if (rel == null) continue;
                indexFile(root, f, rel, true);
            }
            built = true;
        } finally {
            BUILDING.set(false);
        }
    }

    private static void refresh(File root) {
        List<File> files = new ArrayList<>();
        collect(root, files);
        for (File f : files) {
            String rel = relPath(root, f);
            if (rel == null) continue;
            Doc old = DOCS.get(rel);
            if (old == null || old.mtime != f.lastModified() || old.size != f.length()) {
                indexFile(root, f, rel, true);
            }
        }
        lastScanMtime = System.currentTimeMillis();
    }

    private static void collect(File dir, List<File> out) {
        File[] cs = dir.listFiles();
        if (cs == null) return;
        for (File c : cs) {
            if (c.isDirectory()) {
                if (SKIP_DIRS.contains(c.getName())) continue;
                collect(c, out);
            } else if (c.isFile() && EXTS.contains(ext(c.getName()))) {
                out.add(c);
            }
        }
    }

    private static void indexFile(File root, File f, String rel, boolean replace) {
        if (!replace) return;
        Doc doc = new Doc();
        doc.rel = rel;
        doc.mtime = f.lastModified();
        doc.size = f.length();
        try {
            List<String> lines = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
            doc.lineCount = lines.size();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line == null || line.trim().isEmpty()) continue;
                boolean sym = markSymbol(line, doc);
                for (String t : Tokenizer.tokens(line)) {
                    List<Hit> hs = doc.hits.get(t);
                    if (hs == null) { hs = new ArrayList<>(); doc.hits.put(t, hs); }
                    if (hs.size() < 200) hs.add(new Hit(i + 1, line.trim().length() > 160 ? line.trim().substring(0, 160) : line.trim(), sym));
                }
            }
            DOCS.put(rel, doc);
        } catch (Exception ignored) {
            // 二进制/读失败跳过
        }
    }

    private static boolean markSymbol(String line, Doc doc) {
        boolean hit = false;
        Matcher m = SYM.matcher(line);
        while (m.find()) {
            for (int g = 1; g <= m.groupCount(); g++) {
                String s = m.group(g);
                if (s != null) { doc.symbols.add(s.toLowerCase()); hit = true; }
            }
        }
        Matcher im = IMPT.matcher(line);
        while (im.find()) {
            if (im.group(1) != null) doc.symbols.add(im.group(1).toLowerCase());
        }
        return hit;
    }

    private static String ext(String n) {
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase();
    }

    private static String relPath(File root, File f) {
        String r = root.getAbsolutePath();
        String p = f.getAbsolutePath();
        if (p.startsWith(r)) return p.substring(r.length() + 1).replace('\\', '/');
        return null;
    }

    // ============ 检索（由 CodeSearch 使用） ============

    public static Map<String, Doc> docs() { return DOCS; }

    /** 全量重建（路径变更后） */
    public static synchronized void rebuild(File root) {
        ROOT = root == null ? "" : root.getAbsolutePath();
        DOCS.clear();
        built = false;
        if (root != null && root.isDirectory()) {
            BUILDING.set(true);
            try {
                List<File> files = new ArrayList<>();
                collect(root, files);
                for (File f : files) {
                    String rel = relPath(root, f);
                    if (rel != null) indexFile(root, f, rel, true);
                }
                built = true;
            } finally {
                BUILDING.set(false);
            }
        }
    }

    public static List<File> collectFiles(File root) {
        List<File> out = new ArrayList<>();
        collect(root, out);
        return out;
    }
}