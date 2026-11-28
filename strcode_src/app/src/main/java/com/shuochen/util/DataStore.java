package com.shuochen.util;

import android.content.Context;

import com.shuochen.api.Models;
import com.shuochen.local.LocalStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 数据管理数据源：缓存扫描/清理、会话记录、工作区文件。
 * 纯数据操作，不含 UI。供 DataManagerActivity 调用。
 */
public final class DataStore {

    public static class Entry {
        public String key;        // 唯一标识：路径或 conv id
        public String name;       // 显示名
        public String detail;     // 副标题（大小/条数/路径）
        public long size;         // 字节数（用于排序/展示）
        public long convId = -1;  // 会话条目对应的 id（仅聊天记录用）
        public File file;         // 文件条目对应路径（仅文件用）
        public boolean selected;  // 勾选态
    }

    /** 缓存条目：一组可独立清理的目录 */
    public static class CacheItem {
        public String name;
        public String path;
        public File[] dirs;
        public long size;
        public boolean selected;
        CacheItem(String name, File... dirs) {
            this.name = name;
            this.dirs = dirs;
            StringBuilder sb = new StringBuilder();
            for (File d : dirs) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(d.getAbsolutePath());
            }
            this.path = sb.toString();
        }
    }

    // ==================== 缓存 ====================

    /** 扫描可清理的缓存目录，返回各项及大小 */
    public static List<CacheItem> scanCaches(Context c) {
        List<CacheItem> list = new ArrayList<>();
        addCache(list, "应用缓存", new File(c.getCacheDir(), "tts_stream"),
                new File(c.getCacheDir(), "image_cache"));
        addCache(list, "代码缓存", c.getCodeCacheDir());
        addCache(list, "外部缓存", c.getExternalCacheDir());
        // 内部 cache 根目录本身（含上面子目录，展示给人看总的；去重由清理逻辑承担）
        addCache(list, "临时文件", new File(c.getCacheDir(), "tmp"));
        return list;
    }

    private static void addCache(List<CacheItem> list, String name, File... dirs) {
        List<File> valid = new ArrayList<>();
        long total = 0;
        for (File d : dirs) {
            if (d != null && d.exists()) {
                valid.add(d);
                total += dirSize(d);
            }
        }
        if (!valid.isEmpty()) {
            CacheItem it = new CacheItem(name, valid.toArray(new File[0]));
            it.size = total;
            list.add(it);
        }
    }

    /** 清理选中的缓存项，返回释放字节数 */
    public static long clearCaches(List<CacheItem> items) {
        long freed = 0;
        for (CacheItem it : items) {
            if (!it.selected || it.dirs == null) continue;
            for (File d : it.dirs) {
                long before = dirSize(d);
                deleteRecursively(d);
                freed += before;
            }
        }
        return freed;
    }

    // ==================== 聊天记录 ====================

    public static List<Entry> scanConversations(Context c) {
        List<Entry> list = new ArrayList<>();
        List<Models.Conversation> convs = LocalStore.get(c).listConversations();
        for (Models.Conversation cv : convs) {
            Entry e = new Entry();
            e.key = "conv_" + cv.id;
            e.convId = cv.id;
            String title = cv.title == null || cv.title.trim().isEmpty() ? "未命名对话" : cv.title.trim();
            e.name = title;
            int msgs = LocalStore.get(c).countMessagesOfConversation(cv.id);
            e.detail = msgs + " 条消息";
            e.size = msgs;
            list.add(e);
        }
        return list;
    }

    /** 删除选中的会话，返回删除条数 */
    public static int deleteConversations(Context c, List<Entry> items) {
        int n = 0;
        for (Entry e : items) {
            if (!e.selected || e.convId < 0) continue;
            LocalStore.get(c).deleteConversation(e.convId);
            n++;
        }
        return n;
    }

    /** 清空全部会话/聊天记录 */
    public static int clearAllConversations(Context c) {
        List<Entry> all = scanConversations(c);
        for (Entry e : all) e.selected = true;
        return deleteConversations(c, all);
    }

    // ==================== 文件 ====================

    /** 扫描工作区与生成图片目录下的文件（递归，按大小降序） */
    public static List<Entry> scanFiles(Context c) {
        List<Entry> list = new ArrayList<>();
        File workspace = StoragePaths.workspaceRoot();
        File png = StoragePaths.pngDir();
        collectFiles(workspace, workspace, list, "工作区");
        collectFiles(png, png, list, "生成图片");
        Collections.sort(list, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) {
                return Long.compare(b.size, a.size);
            }
        });
        return list;
    }

    private static void collectFiles(File root, File dir, List<Entry> out, String category) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory()) {
                collectFiles(root, f, out, category);
            } else if (f.isFile()) {
                Entry e = new Entry();
                e.key = f.getAbsolutePath();
                e.file = f;
                e.size = f.length();
                e.name = f.getName();
                String rel = f.getAbsolutePath();
                if (rel.startsWith(root.getAbsolutePath())) {
                    rel = rel.substring(root.getAbsolutePath().length());
                    if (rel.startsWith("/")) rel = rel.substring(1);
                }
                e.detail = category + " · " + rel + " · " + formatSize(f.length());
                out.add(e);
            }
        }
    }

    /** 删除选中的文件，返回成功删除数 */
    public static int deleteFiles(List<Entry> items) {
        int n = 0;
        for (Entry e : items) {
            if (!e.selected || e.file == null) continue;
            if (e.file.delete()) n++;
        }
        return n;
    }

    // ==================== 工具 ====================

    public static long dirSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] kids = f.listFiles();
        if (kids == null) return 0;
        for (File k : kids) total += dirSize(k);
        return total;
    }

    public static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursively(k);
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
