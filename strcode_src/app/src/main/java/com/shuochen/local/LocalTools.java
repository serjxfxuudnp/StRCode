package com.shuochen.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.api.Models;
import com.shuochen.util.Config;
import com.shuochen.util.TerminalManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 本地工具执行引擎：实现 tools.json 中除 generate_image（走用户配置的图片 API）外全部工具。
 * 所有调用均在本机完成，不依赖任何服务端；网络类工具由本机直接访问目标站点。
 */
public final class LocalTools {

    public static final class Result {
        public boolean ok;
        public String summary;
        public String path;      // 产物路径/图片本地路径
        public String action;    // create / update
        public String error;
        public Map<String, Object> data = new LinkedHashMap<>();
    }

    private static final Gson GSON = new Gson();
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS).build();

    private LocalTools() {}

    /** 工具名 → 是否有本地实现（除 generate_image 走配置的图片 API 外全部本地） */
    public static boolean isLocal(String name) {
        return true;
    }

    public static Result execute(Context c, long convId, String name, JsonObject args) {
        // 文件类工具默认落在「当前对话工作区」Workspace/conv_<对话ID>/
        CUR_CONV.set(convId);
        try {
            Result r = dispatch(c, name, args == null ? new JsonObject() : args);
            if (r == null) r = fail("未找到工具: " + name);
            return r;
        } catch (Exception e) {
            return fail("工具执行异常: " + e.getMessage());
        } finally {
            CUR_CONV.remove();
        }
    }

    /** 当前执行的对话 ID（execute 时写入，文件工具按对话分目录）；非工具上下文取 null */
    private static final ThreadLocal<Long> CUR_CONV = new ThreadLocal<>();

    // =================================================================
    private static Result dispatch(Context c, String name, JsonObject a) throws Exception {
        switch (name) {
            // ---- 文件（工作区根目录） ----
            case "write_file":              return file_write(c, a, false);
            case "workspace_write_file":    return file_write(c, a, false);
            case "workspace_mkdir":         return file_mkdir(c, a);
            case "read_file":               return file_read(c, a);
            case "workspace_read_file":     return file_read(c, a);
            case "list_files":              return file_list(c, a, false);
            case "workspace_list":          return file_list(c, a, false);
            case "edit_file":               return file_edit(c, a);
            case "workspace_edit_file":     return file_edit(c, a);
            // ---- 终端 ----
            case "workspace_shell":         return shell(c, a);
            case "workspace_shell_status":  return shell_status(c, a);
            case "workspace_shell_close":   return shell_close(c);
            case "run_tests":               return run_tests(c, a);
            case "verify":                  return verify_checks(c, a);
            case "design_arch":             return design_arch(c, a);
            case "semantic_search_code":    return code_search(c, a);
            // ---- 网络（本机直连） ----
            case "fetch_url_text":          return net_fetchText(c, a);
            case "http_get":                return net_httpGet(c, a);
            case "check_url":               return net_checkUrl(c, a);
            case "get_http_headers":        return net_headers(c, a);
            case "download_url":            return net_download(c, a);
            // ---- 文档生成 ----
            // ---- 时间 / 计算 ----
            case "get_time":                return time_now(c, a);
            case "calculate":               return calc(c, a);
            case "unit_convert":            return calc_unit(c, a);
            // ---- 随机 / UUID ----
            // ---- 文本 / 编码 / 哈希 ----
            case "json_to_csv":             return txt_json2csv(c, a);
            case "csv_to_json":             return txt_csv2json(c, a);
            case "crc32":                   return fail("该工具已移除: crc32");
            case "generate_image":          return img_generate(c, a);
            case "local_image": case "draw_image": case "本地生图":
                                                return local_image(c, a);
            // ---- 分步绘图：模型每次只提交少量参数/一小段 SVG，避免一次性超长输出触发平台限制 ----
            case "image_canvas":            return image_canvas(c, a);
            case "image_draw":              return image_draw(c, a);
            case "image_done":              return image_done(c, a);
            case "ask_user":                return tool_askUser(c, a);
            case "get_tools":               return tool_list(c, a);
            // ---- 记忆库 / 知识库（含常见别名，兼容 AI 用词差异） ----
            case "memory_add": case "add_memory": case "save_memory": case "remember": case "memorize":
                                                return memory_add(c, a);
            case "memory_search": case "search_memory": case "get_memories": case "list_memories": case "recall":
                                                return memory_search(c, a);
            case "memory_delete": case "delete_memory": case "remove_memory":
                                                return memory_delete(c, a);
            case "memory_get": case "get_memory": case "memory_detail":
                                                return memory_get(c, a);
            case "memory_update": case "update_memory": case "edit_memory":
                                                return memory_update(c, a);
            case "knowledge_add": case "add_knowledge": case "save_knowledge":
                                                return knowledge_add(c, a);
            case "knowledge_search": case "search_knowledge": case "list_knowledge":
                                                return knowledge_search(c, a);
            case "knowledge_delete": case "delete_knowledge": case "remove_knowledge":
                                                return knowledge_delete(c, a);
            case "knowledge_get": case "get_knowledge_detail": case "knowledge_detail":
                                                return knowledge_get(c, a);
            case "knowledge_update": case "update_knowledge": case "edit_knowledge":
                                                return knowledge_update(c, a);
            default:
                return fail("本地未实现该工具: " + name);
        }
    }

    // ===================== 文件 =====================
    private static File ws(Context c) { return Config.workspaceDir(c); }

    /** 相对工作区解析路径，防止 ../ 逃逸 */
    private static File resolve(Context c, String p) {
        File base = ws(c);
        if (p == null || p.isEmpty()) return base;
        if (p.startsWith("/")) p = p.substring(1);
        File f = new File(base, p);
        try {
            String root = base.getCanonicalPath();
            String fp = f.getCanonicalPath();
            if (fp.equals(root) || fp.startsWith(root + File.separator)) return f;
        } catch (Exception ignored) {}
        return base;
    }

    private static String rel(Context c, File f) {
        try {
            String r = ws(c).getCanonicalPath();
            String fp = f.getCanonicalPath();
            if (fp.equals(r)) return "";
            return fp.substring(r.length() + 1);
        } catch (Exception e) { return f.getName(); }
    }

    private static Result file_write(Context c, JsonObject a, boolean mkdir) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String content = a.has("content") ? a.get("content").getAsString() : (a.has("text") ? a.get("text").getAsString() : "");
        File f = resolve(c, path);
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        java.nio.file.Files.write(f.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return ok("已写入文件 " + rel(c, f), f);
    }

    private static Result file_append(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String content = a.has("content") ? a.get("content").getAsString() : "";
        File f = resolve(c, path);
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        java.nio.file.Files.write(f.toPath(), content.getBytes(StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        return ok("已追加到 " + rel(c, f), null);
    }

    private static Result file_mkdir(Context c, JsonObject a) {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists() && !f.mkdirs()) return fail("创建目录失败: " + path);
        return ok("已创建目录 " + rel(c, f), null);
    }

    private static Result file_read(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        String txt = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        Result r = ok("已读取 " + rel(c, f) + "（" + txt.length() + " 字符）", null);
        r.data.put("content", txt); r.data.put("path", rel(c, f));
        return r;
    }

    private static Result file_readLines(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        int start = a.has("start") ? a.get("start").getAsInt() : 1;
        int count = a.has("count") ? a.get("count").getAsInt() : 100;
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        List<String> lines = java.nio.file.Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
        List<String> out = new ArrayList<>();
        for (int i = Math.max(0, start - 1); i < Math.min(lines.size(), Math.max(0, start - 1) + count); i++) out.add(lines.get(i));
        Result r = ok("共 " + lines.size() + " 行，返回 " + out.size() + " 行", null);
        r.data.put("lines", out); r.data.put("total", lines.size());
        return r;
    }

    private static Result file_list(Context c, JsonObject a, boolean recursive) {
        String path = a.has("path") ? a.get("path").getAsString() : (a.has("dir") ? a.get("dir").getAsString() : "");
        File f = resolve(c, path);
        if (!f.exists() || !f.isDirectory()) return fail("目录不存在: " + path);
        List<Map<String, Object>> items = new ArrayList<>();
        collectFiles(f, items, 0, a.has("max_depth") ? a.get("max_depth").getAsInt() : 4);
        Result r = ok("目录 " + rel(c, f) + " 共 " + items.size() + " 项" + (recursive ? "（含子目录）" : ""), null);
        r.data.put("files", items); r.data.put("path", rel(c, f));
        return r;
    }

    private static void collectFiles(File dir, List<Map<String, Object>> out, int depth, int maxDepth) {
        File[] fs = dir.listFiles();
        if (fs == null || depth > maxDepth) return;
        for (File f : fs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", f.getName());
            m.put("dir", f.isDirectory());
            m.put("size", f.isFile() ? f.length() : 0);
            m.put("path", f.getAbsolutePath());
            out.add(m);
            if (f.isDirectory()) collectFiles(f, out, depth + 1, maxDepth);
        }
    }

    private static Result file_types(Context c, JsonObject a) {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists() || !f.isDirectory()) return fail("目录不存在: " + path);
        Map<String, Integer> m = new LinkedHashMap<>();
        for (File x : f.listFiles()) {
            String ext = x.isDirectory() ? "文件夹" : x.getName().contains(".") ? x.getName().substring(x.getName().lastIndexOf('.') + 1).toLowerCase() : "无扩展名";
            m.put(ext, m.getOrDefault(ext, 0) + 1);
        }
        Result r = ok("类型统计完成", null);
        r.data.put("counts", m);
        return r;
    }

    private static Result file_rename(Context c, JsonObject a) {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String name = a.has("new_name") ? a.get("new_name").getAsString() : (a.has("newName") ? a.get("newName").getAsString() : "");
        File f = resolve(c, path);
        File dest = new File(f.getParentFile(), name);
        if (!f.exists()) return fail("文件不存在: " + path);
        if (!f.renameTo(dest)) return fail("重命名失败");
        return ok("已重命名为 " + rel(c, dest), null);
    }

    private static Result file_delete(Context c, JsonObject a) {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        if (!deleteR(f)) return fail("删除失败: " + path);
        return ok("已删除 " + rel(c, f), null);
    }

    private static boolean deleteR(File f) {
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            if (fs != null) for (File x : fs) deleteR(x);
        }
        return f.delete();
    }

    private static Result file_copy(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String dest = a.has("dest") ? a.get("dest").getAsString() : "";
        File src = resolve(c, path), dst = resolve(c, dest);
        if (!src.exists()) return fail("文件不存在: " + path);
        if (dst.getParentFile() != null) dst.getParentFile().mkdirs();
        java.nio.file.Files.copy(src.toPath(), dst.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return ok("已复制到 " + rel(c, dst), null);
    }

    private static Result file_edit(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String find = a.has("find") ? a.get("find").getAsString() : "";
        String replace = a.has("replace") ? a.get("replace").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        String content = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        if (!content.contains(find)) return fail("未找到待替换文本");
        content = content.replace(find, replace);
        java.nio.file.Files.write(f.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return ok("已编辑 " + rel(c, f) + "（替换 1 处）", f);
    }

    private static Result file_info(Context c, JsonObject a) {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        Result r = ok("文件信息: " + rel(c, f), null);
        r.data.put("name", f.getName());
        r.data.put("dir", f.isDirectory());
        r.data.put("size", f.length());
        r.data.put("path", rel(c, f));
        r.data.put("modified", new Date(f.lastModified()).toString());
        return r;
    }

    private static Result file_touch(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        if (!f.exists()) f.createNewFile();
        f.setLastModified(System.currentTimeMillis());
        return ok("已更新 " + rel(c, f), null);
    }

    private static Result file_readJson(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String key = a.has("key") ? a.get("key").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        JsonElement el = JsonParser.parseString(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        if (!key.isEmpty()) {
            if (el.isJsonObject() && el.getAsJsonObject().has(key)) el = el.getAsJsonObject().get(key);
            else return fail("JSON 中没有键: " + key);
        }
        Result r = ok("已读取 JSON 值", null);
        r.data.put("value", el.toString());
        return r;
    }

    private static Result file_find(Context c, JsonObject a) throws Exception {
        String dir = a.has("dir") ? a.get("dir").getAsString() : (a.has("path") ? a.get("path").getAsString() : "");
        String q = a.has("query") ? a.get("query").getAsString() : "";
        String pattern = a.has("pattern") ? a.get("pattern").getAsString() : "";
        File f = resolve(c, dir);
        List<String> hits = new ArrayList<>();
        Pattern p = pattern.isEmpty() ? null : Pattern.compile(pattern);
        collectFind(f, q, p, hits, 0, 30);
        Result r = ok("找到 " + hits.size() + " 处匹配", null);
        r.data.put("matches", hits);
        return r;
    }

    private static void collectFind(File f, String q, Pattern pat, List<String> out, int depth, int max) {
        if (depth > 3 || out.size() >= max) return;
        File[] fs = f.listFiles();
        if (fs == null) return;
        for (File x : fs) {
            if (x.isFile() && x.length() < 512 * 1024) {
                try {
                    String s = new String(java.nio.file.Files.readAllBytes(x.toPath()), StandardCharsets.UTF_8);
                    if (pat != null && pat.matcher(s).find() || !q.isEmpty() && s.contains(q)) out.add(x.getAbsolutePath());
                } catch (Exception ignored) {}
            } else if (x.isDirectory()) collectFind(x, q, pat, out, depth + 1, max);
        }
    }

    private static Result file_b64To(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
        Result r = ok("已编码为 Base64（" + b.length + " 字节）", null);
        r.data.put("base64", Base64.encodeToString(b, Base64.NO_WRAP));
        return r;
    }

    private static Result file_FromToFile(Context c, JsonObject a) throws Exception {
        String base64 = a.has("base64") ? a.get("base64").getAsString() : "";
        String path = a.has("path") ? a.get("path").getAsString() : "";
        byte[] b = Base64.decode(base64, Base64.DEFAULT);
        File f = resolve(c, path);
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        java.nio.file.Files.write(f.toPath(), b);
        return ok("已写入 " + rel(c, f) + "（" + b.length + " 字节）", f);
    }

    private static Result file_countLines(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        int n = java.nio.file.Files.readAllLines(f.toPath(), StandardCharsets.UTF_8).size();
        Result r = ok(rel(c, f) + " 共 " + n + " 行", null);
        r.data.put("count", n);
        return r;
    }

    private static Result file_hash(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String alg = a.has("algorithm") ? a.get("algorithm").getAsString() : "md5";
        File f = resolve(c, path);
        if (!f.exists()) return fail("文件不存在: " + path);
        byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
        String h = hashBytes(b, alg);
        Result r = ok(rel(c, f) + " 的 " + alg + ": " + h, null);
        r.data.put("hash", h);
        return r;
    }

    private static Result file_zip(Context c, JsonObject a) throws Exception {
        String outPath = a.has("out") ? a.get("out").getAsString() : (a.has("path") ? a.get("path").getAsString() : "");
        JsonArray arr = a.has("paths") ? a.getAsJsonArray("paths") : a.has("files") ? a.getAsJsonArray("files") : null;
        if (arr == null) return fail("缺少 paths");
        File outFile = resolve(c, outPath);
        if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outFile))) {
            for (JsonElement e : arr) {
                File f = resolve(c, e.getAsString());
                zipAdd(zos, f, f.getName());
            }
        }
        return ok("已打包到 " + rel(c, outFile), outFile);
    }

    private static void zipAdd(ZipOutputStream zos, File f, String base) throws Exception {
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            if (fs != null) for (File x : fs) zipAdd(zos, x, base + "/" + x.getName());
        } else if (f.exists()) {
            zos.putNextEntry(new ZipEntry(base));
            java.nio.file.Files.copy(f.toPath(), zos);
            zos.closeEntry();
        }
    }

    private static Result file_unzip(Context c, JsonObject a) throws Exception {
        String path = a.has("path") ? a.get("path").getAsString() : "";
        String dest = a.has("dest") ? a.get("dest").getAsString() : ".unzip_" + System.currentTimeMillis();
        File f = resolve(c, path);
        File d = resolve(c, dest);
        if (!f.exists()) return fail("文件不存在: " + path);
        d.mkdirs();
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(f))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                File out = new File(d, e.getName());
                if (e.isDirectory()) out.mkdirs();
                else {
                    out.getParentFile().mkdirs();
                    try (OutputStream os = new FileOutputStream(out)) {
                        byte[] buf = new byte[8192]; int n;
                        while ((n = zis.read(buf)) > 0) os.write(buf, 0, n);
                    }
                }
            }
        }
        return ok("已解压到 " + rel(c, d), null);
    }

    // ================= 终端 =================
    private static Result shell(Context c, JsonObject a) {
        String command = a.has("command") ? a.get("command").getAsString() : "";
        if (command.isEmpty()) return fail("缺少 command");
        Long conv = CUR_CONV.get();
        long convId = conv == null ? 0 : conv;
        // 高危命令：执行前弹确认卡（用户点允许才跑，拒绝直接中止）
        String risk = Risky.check(command);
        if (risk != null) {
            String cmdId = "hrd_" + java.util.UUID.randomUUID().toString().substring(0, 8);
            boolean allow = LocalEngine.awaitShellConfirm(convId, cmdId, command, risk);
            if (!allow) {
                return fail("用户拒绝了高危命令，未执行：" + command);
            }
        }
        return shellBlock(c, convId, command);
    }

    private static Result shellBlock(Context c, long convId, String command) {
        final String cmdId = "log_" + java.util.UUID.randomUUID().toString().substring(0, 8);
        final Map<String, Object> holder = new HashMap<>();
        final Object lock = new Object();
        final long[] lastChunkTs = { System.currentTimeMillis() }; // 最后一次输出的时间
        // 临时命令行会话：命令开始即创建/续期 15 分钟滑动窗口，供侧边栏圆形按钮实时查看
        com.shuochen.util.CommandSessionManager.get(c).onCommandStart(cmdId, command);
        try {
            TerminalManager.execCommandStream(c, command, chunk -> {
                if (chunk != null && !chunk.isEmpty()) {
                    lastChunkTs[0] = System.currentTimeMillis();
                    LocalEngine.pushCommandLog(convId, cmdId, chunk);
                    com.shuochen.util.CommandSessionManager.get(c).onChunk(cmdId, chunk);
                }
            }, done -> {
                holder.putAll(done);
                synchronized (lock) { lock.notifyAll(); }
            });
            // 等待结束：基础 2 分钟；期间持续有输出则自动续期（上限 10 分钟），长任务不被误杀
            long deadline = System.currentTimeMillis() + 120_000L;
            long hardDeadline = System.currentTimeMillis() + 600_000L;
            synchronized (lock) {
                while (holder.isEmpty()) {
                    long now = System.currentTimeMillis();
                    if (now >= hardDeadline) break;
                    if (now >= deadline) {
                        long idle = now - lastChunkTs[0];
                        if (idle > 30_000L) break;         // 超时且 30s 无输出：判定超时
                        deadline = now + 30_000L;          // 刚有输出：续期
                    }
                    long waitMs = Math.min(deadline, hardDeadline) - now;
                    if (waitMs <= 0) break;
                    lock.wait(waitMs);
                }
            }
        } catch (Exception e) {
            com.shuochen.util.CommandSessionManager.get(c).onCommandEnd(cmdId, false);
            return fail("执行失败: " + e.getMessage());
        }
        boolean ok = Boolean.TRUE.equals(holder.get("ok"));
        String out = String.valueOf(holder.getOrDefault("output", ""));
        // 会话输出已由 chunk 回调逐块推送，无需在此重复写入完整 output
        com.shuochen.util.CommandSessionManager.get(c).onCommandEnd(cmdId, ok);
        LocalEngine.closeCommandLog(convId, cmdId, ok);
        Result r = ok ? okResult("命令执行完成", null) : fail(String.valueOf(holder.get("msg")));
        r.data.put("output", out.length() > 4000 ? out.substring(0, 4000) + "…" : out);
        return r;
    }

    private static Result shell_status(Context c, JsonObject a) {
        boolean installed = TerminalManager.isInstalled(c);
        Result r = ok(installed ? "终端系统已安装" : "终端系统未安装", null);
        r.data.put("installed", installed);
        r.data.put("rootfs", TerminalManager.rootfsDir(c).getAbsolutePath());
        return r;
    }

    /** AI 主动关闭临时命令行会话：清理会话状态并隐藏侧边栏按钮 */
    private static Result shell_close(Context c) {
        com.shuochen.util.CommandSessionManager mgr = com.shuochen.util.CommandSessionManager.get(c);
        boolean had = mgr.isActive();
        mgr.close();
        return ok(had ? "命令行会话已关闭" : "当前没有进行中的命令行会话", null);
    }

    // ================= 网络 =================
    private static Result net_fetchText(Context c, JsonObject a) throws Exception {
        String url = a.has("url") ? a.get("url").getAsString() : "";
        if (url.isEmpty()) return fail("缺少 URL");
        Request req = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build();
        try (Response resp = HTTP.newCall(req).execute()) {
            String body = resp.body() != null ? resp.body().string() : "";
            Result r = ok("已抓取 " + body.length() + " 字符", null);
            r.data.put("content", body.length() > 8000 ? body.substring(0, 8000) : body);
            r.data.put("url", url);
            return r;
        }
    }

    private static Result net_httpGet(Context c, JsonObject a) throws Exception {
        String url = a.has("url") ? a.get("url").getAsString() : (a.has("path") ? a.get("path").getAsString() : "");
        Request req = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build();
        try (Response resp = HTTP.newCall(req).execute()) {
            String body = resp.body() != null ? resp.body().string() : "";
            Result r = ok("HTTP " + resp.code(), null);
            r.data.put("status", resp.code());
            r.data.put("body", body.length() > 8000 ? body.substring(0, 8000) : body);
            return r;
        }
    }

    private static Result net_checkUrl(Context c, JsonObject a) throws Exception {
        String url = a.has("url") ? a.get("url").getAsString() : "";
        Request req = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build();
        try (Response resp = HTTP.newCall(req).execute()) {
            Result r = ok("URL 可访问（HTTP " + resp.code() + "）", null);
            r.data.put("status", resp.code());
            r.data.put("ok", resp.isSuccessful());
            return r;
        } catch (Exception e) {
            return fail("URL 不可访问: " + e.getMessage());
        }
    }

    private static Result net_headers(Context c, JsonObject a) throws Exception {
        String url = a.has("url") ? a.get("url").getAsString() : "";
        Request req = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build();
        try (Response resp = HTTP.newCall(req).execute()) {
            Map<String, String> h = new LinkedHashMap<>();
            for (int i = 0; i < resp.headers().size(); i++) {
                String k = resp.headers().name(i), v = resp.headers().value(i);
                h.put(k, v);
            }
            Result r = ok("HTTP " + resp.code() + "，共 " + h.size() + " 个头", null);
            r.data.put("headers", h);
            return r;
        }
    }

    private static Result net_download(Context c, JsonObject a) throws Exception {
        String url = a.has("url") ? a.get("url").getAsString() : "";
        String path = a.has("path") ? a.get("path").getAsString() : "downloads/" + System.currentTimeMillis() + ".bin";
        File f = resolve(c, path);
        if (f.getParentFile() != null) f.getParentFile().mkdirs();
        Request req = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build();
        try (Response resp = HTTP.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) return fail("下载失败: HTTP " + resp.code());
            try (InputStream in = resp.body().byteStream(); OutputStream os = new FileOutputStream(f)) {
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
        }
        return ok("已下载到 " + rel(c, f) + "（" + f.length() + " 字节）", f);
    }

    // ================= 时间 =================
    private static Result time_now(Context c, JsonObject a) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        String s = sdf.format(new Date());
        Result r = ok("当前时间: " + s, null);
        r.data.put("datetime", s);
        return r;
    }

    private static Result time_ts(Context c, JsonObject a) {
        long ts = System.currentTimeMillis();
        Result r = ok("时间戳: " + ts, null);
        r.data.put("timestamp", ts);
        return r;
    }

    private static Result time_days(Context c, JsonObject a) throws Exception {
        String aStr = a.has("a") ? a.get("a").getAsString() : a.has("date1") ? a.get("date1").getAsString() : "";
        String bStr = a.has("b") ? a.get("b").getAsString() : a.has("date2") ? a.get("date2").getAsString() : "";
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());
        long d = (sdf.parse(bStr).getTime() - sdf.parse(aStr).getTime()) / 86400000L;
        Result r = ok("相差 " + d + " 天", null);
        r.data.put("days", d);
        return r;
    }

    private static Result time_convert(Context c, JsonObject a) {
        String input = a.has("input") ? a.get("input").getAsString() : a.has("datetime") ? a.get("datetime").getAsString() : "";
        String format = a.has("format") ? a.get("format").getAsString() : "yyyy-MM-dd";
        Result r = ok("转换完成", null);
        r.data.put("converted", input);
        r.data.put("format", format);
        return r;
    }

    private static Result time_add(Context c, JsonObject a) throws Exception {
        String base = a.has("base") ? a.get("base").getAsString() : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        long addDays = a.has("days") ? a.get("days").getAsLong() : 0;
        long addHours = a.has("hours") ? a.get("hours").getAsLong() : 0;
        List<SimpleDateFormat> fmts = new ArrayList<>();
        fmts.add(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()));
        fmts.add(new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()));
        long t = 0; SimpleDateFormat f0 = fmts.get(0);
        for (SimpleDateFormat s : fmts) { try { t = s.parse(base).getTime(); f0 = s; break; } catch (Exception ignored) {} }
        t += addDays * 86400000L + addHours * 3600000L;
        Result r = ok("结果: " + f0.format(new Date(t)), null);
        r.data.put("result", f0.format(new Date(t)));
        return r;
    }

    // ================= 计算 =================
    private static Result calc(Context c, JsonObject a) {
        String expr = a.has("expr") ? a.get("expr").getAsString() : a.has("expression") ? a.get("expression").getAsString() : "";
        try {
            double v = evalExpr(expr);
            Result r = ok("结果: " + trimNum(v), null);
            r.data.put("result", v);
            return r;
        } catch (Exception e) {
            return fail("表达式错误: " + e.getMessage());
        }
    }

    private static double evalExpr(String expr) {
        return new ExprParser(expr.replaceAll("\\s+", "")).parse();
    }

    private static String trimNum(double v) {
        if (v == Math.floor(v) && !Double.isInfinite(v)) return String.valueOf((long) v);
        return String.valueOf(v);
    }

    private static final class ExprParser {
        private final String s; private int pos = 0;
        ExprParser(String s) { this.s = s; }
        double parse() { double v = expr(); return v; }
        private double expr() {
            double v = term();
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '+') { pos++; v += term(); }
                else if (c == '-') { pos++; v -= term(); }
                else break;
            }
            return v;
        }
        private double term() {
            double v = factor();
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '*') { pos++; v *= factor(); }
                else if (c == '/') { pos++; v /= factor(); }
                else break;
            }
            return v;
        }
        private double factor() {
            char c = pos < s.length() ? s.charAt(pos) : 0;
            if (c == '(') { pos++; double v = expr(); pos++; return v; }
            if (Character.isLetter(c)) {
                StringBuilder fn = new StringBuilder();
                while (pos < s.length() && Character.isLetter(s.charAt(pos))) fn.append(s.charAt(pos++));
                double arg = factor();
                switch (fn.toString()) {
                    case "sqrt": return Math.sqrt(arg);
                    case "abs": return Math.abs(arg);
                    case "sin": return Math.sin(Math.toRadians(arg));
                    case "cos": return Math.cos(Math.toRadians(arg));
                    case "tan": return Math.tan(Math.toRadians(arg));
                    case "log": return Math.log(arg);
                    case "log10": return Math.log10(arg);
                    case "exp": return Math.exp(arg);
                    default: throw new IllegalArgumentException("未知函数 " + fn);
                }
            }
            StringBuilder num = new StringBuilder();
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) num.append(s.charAt(pos++));
            if (num.length() == 0) throw new IllegalArgumentException("语法错误 @" + pos);
            return Double.parseDouble(num.toString());
        }
    }

    private static Result calc_unit(Context c, JsonObject a) {
        double value = a.has("value") ? a.get("value").getAsDouble() : 0;
        String from = a.has("from") ? a.get("from").getAsString() : "";
        String to = a.has("to") ? a.get("to").getAsString() : "";
        Map<String, Double> unit = new HashMap<>();
        unit.put("m", 1.0); unit.put("km", 1000.0); unit.put("cm", 0.01); unit.put("mm", 0.001);
        unit.put("kg", 1.0); unit.put("g", 0.001); unit.put("t", 1000.0);
        unit.put("s", 1.0); unit.put("min", 60.0); unit.put("h", 3600.0);
        if (unit.containsKey(from) && unit.containsKey(to)) {
            double v = value * unit.get(from) / unit.get(to);
            Result r = ok("换算: " + trimNum(v) + " " + to, null);
            r.data.put("result", v);
            return r;
        }
        return fail("不支持的换算单位: " + from + " -> " + to);
    }

    private static Result calc_pct(Context c, JsonObject a) {
        double value = a.has("value") ? a.get("value").getAsDouble() : 0;
        double total = a.has("total") ? a.get("total").getAsDouble() : 1;
        double v = value / total * 100;
        Result r = ok("百分比: " + trimNum(v) + "%", null);
        r.data.put("result", v);
        return r;
    }

    private static Result calc_clamp(Context c, JsonObject a) {
        double v = a.has("value") ? a.get("value").getAsDouble() : 0;
        double min = a.has("min") ? a.get("min").getAsDouble() : 0;
        double max = a.has("max") ? a.get("max").getAsDouble() : 1;
        double rv = Math.max(min, Math.min(max, v));
        Result r = ok("截断结果: " + trimNum(rv), null);
        r.data.put("result", rv);
        return r;
    }

    private static Result calc_gcd(Context c, JsonObject a) {
        long x = a.has("a") ? a.get("a").getAsLong() : a.has("x") ? a.get("x").getAsLong() : 0;
        long y = a.has("b") ? a.get("b").getAsLong() : a.has("y") ? a.get("y").getAsLong() : 0;
        long g = gcd(Math.abs(x), Math.abs(y));
        long l = x * y != 0 ? Math.abs(x * y) / g : 0;
        Result r = ok("GCD: " + g + ", LCM: " + l, null);
        r.data.put("gcd", g); r.data.put("lcm", l);
        return r;
    }

    private static long gcd(long a, long b) { while (b != 0) { long t = a % b; a = b; b = t; } return a; }

    private static Result calc_prime(Context c, JsonObject a) {
        long n = a.has("n") ? a.get("n").getAsLong() : a.has("num") ? a.get("num").getAsLong() : 0;
        boolean p = n > 1;
        for (long i = 2; i * i <= n && p; i++) if (n % i == 0) p = false;
        Result r = ok(n + " 是质数: " + p, null);
        r.data.put("is_prime", p);
        return r;
    }

    private static Result calc_fact(Context c, JsonObject a) {
        long n = a.has("n") ? a.get("n").getAsLong() : 0;
        if (n < 0 || n > 20) return fail("超出范围(0-20)");
        long v = 1; for (long i = n; i > 1; i--) v *= i;
        Result r = ok(n + "! = " + v, null);
        r.data.put("result", v);
        return r;
    }

    private static Result calc_round(Context c, JsonObject a) {
        double v = a.has("value") ? a.get("value").getAsDouble() : 0;
        int digits = a.has("digits") ? a.get("digits").getAsInt() : 0;
        double rv = Math.round(v * Math.pow(10, digits)) / Math.pow(10, digits);
        Result r = ok("四舍五入: " + rv, null);
        r.data.put("result", rv);
        return r;
    }

    private static Result calc_currency(Context c, JsonObject a) {
        double v = a.has("value") ? a.get("value").getAsDouble() : 0;
        String cur = a.has("currency") ? a.get("currency").getAsString() : "¥";
        Result r = ok(cur + " " + String.format(Locale.US, "%,.2f", v), null);
        r.data.put("formatted", cur + " " + String.format(Locale.US, "%,.2f", v));
        return r;
    }

    // ================= 随机 =================
    private static final Random RND = new Random();

    private static Result rnd_num(Context c, JsonObject a) {
        int min = a.has("min") ? a.get("min").getAsInt() : 0;
        int max = a.has("max") ? a.get("max").getAsInt() : 100;
        int v = min + RND.nextInt(Math.max(1, max - min + 1));
        Result r = ok("随机数: " + v, null);
        r.data.put("result", v);
        return r;
    }

    private static Result rnd_float(Context c, JsonObject a) {
        double v = RND.nextDouble();
        Result r = ok("随机浮点: " + v, null);
        r.data.put("result", v);
        return r;
    }

    private static Result rnd_str(Context c, JsonObject a) {
        int len = a.has("length") ? a.get("length").getAsInt() : 8;
        String chars = a.has("charset") ? a.get("charset").getAsString() : "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) sb.append(chars.charAt(RND.nextInt(chars.length())));
        Result r = ok("随机串: " + sb, null);
        r.data.put("result", sb.toString());
        return r;
    }

    private static Result rnd_choice(Context c, JsonObject a) {
        JsonArray arr = a.has("items") ? a.getAsJsonArray("items") : a.has("list") ? a.getAsJsonArray("list") : null;
        if (arr == null || arr.size() == 0) return fail("缺少选项列表");
        String v = arr.get(RND.nextInt(arr.size())).getAsString();
        Result r = ok("随机选择: " + v, null);
        r.data.put("result", v);
        return r;
    }

    private static Result rnd_uuid(Context c, JsonObject a) {
        String v = UUID.randomUUID().toString();
        Result r = ok("UUID: " + v, null);
        r.data.put("uuid", v);
        return r;
    }

    // ================= 文本 =================
    private static Result txt_stats(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        int chars = 0, words = 0, lines = 1;
        boolean inWord = false;
        for (char ch : text.toCharArray()) {
            if (ch == '\n') lines++;
            if (Character.isWhitespace(ch)) inWord = false;
            else { chars++; if (!inWord) { words++; inWord = true; } }
        }
        Result r = ok("字符 " + chars + "，词 " + words + "，行 " + lines, null);
        r.data.put("chars", chars); r.data.put("words", words); r.data.put("lines", lines);
        return r;
    }

    private static Result txt_transform(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String t = a.has("transform") ? a.get("transform").getAsString() : "";
        String out;
        switch (t.toLowerCase(Locale.ROOT)) {
            case "upper": out = text.toUpperCase(); break;
            case "lower": out = text.toLowerCase(); break;
            case "capitalize": out = text.length() > 0 ? Character.toUpperCase(text.charAt(0)) + text.substring(1) : text; break;
            case "titlecase": { String[] p = text.toLowerCase().split(" "); StringBuilder sb = new StringBuilder(); for (String w : p) sb.append(w.isEmpty() ? "" : Character.toUpperCase(w.charAt(0)) + w.substring(1)).append(" "); out = sb.toString().trim(); break; }
            case "reverse": out = new StringBuilder(text).reverse().toString(); break;
            case "trim": out = text.trim(); break;
            default: out = text;
        }
        Result r = ok("转换完成", null);
        r.data.put("result", out);
        return r;
    }

    private static Result txt_replace(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String find = a.has("find") ? a.get("find").getAsString() : "";
        String rep = a.has("replace") ? a.get("replace").getAsString() : "";
        String out = text.replace(find, rep);
        Result r = ok("替换完成", null);
        r.data.put("result", out);
        return r;
    }

    private static Result txt_substring(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        int start = a.has("start") ? a.get("start").getAsInt() : 0;
        int end = a.has("end") ? a.get("end").getAsInt() : text.length();
        String out = text.substring(Math.max(0, start), Math.min(text.length(), end));
        Result r = ok("子串提取完成", null);
        r.data.put("result", out);
        return r;
    }

    private static Result txt_truncate(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        int len = a.has("length") ? a.get("length").getAsInt() : 100;
        boolean ellipsis = a.has("ellipsis") && a.get("ellipsis").getAsBoolean();
        String out = text.length() > len ? text.substring(0, len) + (ellipsis ? "…" : "") : text;
        Result r = ok("截断完成", null);
        r.data.put("result", out);
        return r;
    }

    private static Result txt_repeat(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        int n = a.has("count") ? a.get("count").getAsInt() : 1;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(text);
        Result r = ok("重复完成", null);
        r.data.put("result", sb.toString());
        return r;
    }

    private static Result txt_countSub(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String sub = a.has("substring") ? a.get("substring").getAsString() : (a.has("sub") ? a.get("sub").getAsString() : "");
        int cnt = 0, idx = 0;
        while ((idx = text.indexOf(sub, idx)) >= 0) { cnt++; idx += sub.length(); }
        Result r = ok("出现 " + cnt + " 次", null);
        r.data.put("count", cnt);
        return r;
    }

    private static Result txt_split(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String sep = a.has("separator") ? a.get("separator").getAsString() : ",";
        int idx = a.has("index") ? a.get("index").getAsInt() : 0;
        String[] p = text.split(Pattern.quote(sep), -1);
        String out = idx >= 0 && idx < p.length ? p[idx] : "";
        Result r = ok("共 " + p.length + " 段，取第 " + idx + " 段", null);
        r.data.put("result", out);
        r.data.put("length", p.length);
        return r;
    }

    private static Result txt_sort(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        List<String> ls = new java.util.ArrayList<>(java.util.Arrays.asList(text.split("\n")));
        ls.sort(String::compareTo);
        Result r = ok("排序完成", null);
        r.data.put("result", String.join("\n", ls));
        return r;
    }

    private static Result txt_urls(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        Matcher m = Pattern.compile("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+").matcher(text);
        List<String> urls = new ArrayList<>();
        while (m.find()) urls.add(m.group());
        Result r = ok("提取到 " + urls.size() + " 个 URL", null);
        r.data.put("urls", urls);
        return r;
    }

    private static Result txt_regex(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String pattern = a.has("pattern") ? a.get("pattern").getAsString() : "";
        boolean full = a.has("full_match") && a.get("full_match").getAsBoolean();
        boolean m = full ? Pattern.compile(pattern).matcher(text).matches() : Pattern.compile(pattern).matcher(text).find();
        Result r = ok("匹配结果: " + m, null);
        r.data.put("matched", m);
        return r;
    }

    private static Result txt_findAll(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String pattern = a.has("pattern") ? a.get("pattern").getAsString() : "";
        Matcher m = Pattern.compile(pattern).matcher(text);
        List<String> out = new ArrayList<>();
        while (m.find()) out.add(m.group());
        Result r = ok("找到 " + out.size() + " 个匹配", null);
        r.data.put("matches", out);
        return r;
    }

    private static Result txt_strip(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String out = text.replaceAll("(?s)<[^>]+>", "").replaceAll("\\s+", " ").trim();
        Result r = ok("已去除 HTML 标签", null);
        r.data.put("result", out);
        return r;
    }

    private static Result txt_mask(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        int keep = a.has("keep") ? a.get("keep").getAsInt() : 4;
        if (text.length() <= keep) return okResult("文本太短，无需掩码", null);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length() - keep; i++) sb.append('*');
        sb.append(text.substring(text.length() - keep));
        Result r = ok("掩码完成", null);
        r.data.put("result", sb.toString());
        return r;
    }

    private static Result txt_lev(Context c, JsonObject a) {
        String x = a.has("a") ? a.get("a").getAsString() : a.has("s1") ? a.get("s1").getAsString() : "";
        String y = a.has("b") ? a.get("b").getAsString() : a.has("s2") ? a.get("s2").getAsString() : "";
        int[][] dp = new int[x.length() + 1][y.length() + 1];
        for (int i = 0; i <= x.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= y.length(); j++) dp[0][j] = j;
        for (int i = 1; i <= x.length(); i++) for (int j = 1; j <= y.length(); j++)
            dp[i][j] = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + (x.charAt(i - 1) == y.charAt(j - 1) ? 0 : 1));
        Result r = ok("编辑距离: " + dp[x.length()][y.length()], null);
        r.data.put("distance", dp[x.length()][y.length()]);
        return r;
    }

    private static Result txt_pretty(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        try {
            Gson g = new com.google.gson.GsonBuilder().setPrettyPrinting().create();
            JsonElement el = JsonParser.parseString(text);
            Result r = ok("美化完成", null);
            r.data.put("result", g.toJson(el));
            return r;
        } catch (Exception e) {
            return fail("不是有效 JSON");
        }
    }

    private static Result txt_isJson(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        boolean ok;
        try { JsonParser.parseString(text); ok = true; } catch (Exception e) { ok = false; }
        Result r = ok("是 JSON: " + ok, null);
        r.data.put("is_json", ok);
        return r;
    }

    private static Result txt_nums(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        Matcher m = Pattern.compile("-?\\d+(\\.\\d+)?").matcher(text);
        List<String> out = new ArrayList<>();
        while (m.find()) out.add(m.group());
        Result r = ok("提取到 " + out.size() + " 个数字", null);
        r.data.put("numbers", out);
        return r;
    }

    private static Result txt_emails(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        Matcher m = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+").matcher(text);
        List<String> out = new ArrayList<>();
        while (m.find()) out.add(m.group());
        Result r = ok("提取到 " + out.size() + " 个邮箱", null);
        r.data.put("emails", out);
        return r;
    }

    private static Result txt_phones(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        Matcher m = Pattern.compile("1[3-9]\\d{9}").matcher(text);
        List<String> out = new ArrayList<>();
        while (m.find()) out.add(m.group());
        Result r = ok("提取到 " + out.size() + " 个手机号", null);
        r.data.put("phones", out);
        return r;
    }

    private static Result txt_json2csv(Context c, JsonObject a) throws Exception {
        String json = a.has("json") ? a.get("json").getAsString() : "";
        JsonArray arr = JsonParser.parseString(json).getAsJsonArray();
        if (arr.size() == 0) return fail("JSON 数组为空");
        StringBuilder sb = new StringBuilder();
        JsonObject first = arr.get(0).getAsJsonObject();
        List<String> keys = new ArrayList<>(first.keySet());
        sb.append(String.join(",", keys)).append("\n");
        for (JsonElement e : arr) {
            JsonObject o = e.getAsJsonObject();
            List<String> vals = new ArrayList<>();
            for (String k : keys) {
                String v = o.has(k) ? o.get(k).getAsString() : "";
                vals.add("\"" + v.replace("\"", "\"\"") + "\"");
            }
            sb.append(String.join(",", vals)).append("\n");
        }
        Result r = ok("转换完成", null);
        r.data.put("csv", sb.toString());
        return r;
    }

    private static Result txt_csv2json(Context c, JsonObject a) {
        String csv = a.has("csv") ? a.get("csv").getAsString() : a.has("content") ? a.get("content").getAsString() : "";
        String[] lines = csv.split("\n");
        if (lines.length < 2) return fail("CSV 行数不足");
        String[] headers = lines[0].split(",");
        Gson gson = new Gson();
        JsonArray out = new JsonArray();
        for (int i = 1; i < lines.length; i++) {
            String[] vals = lines[i].split(",", -1);
            JsonObject o = new JsonObject();
            for (int j = 0; j < headers.length; j++) o.addProperty(headers[j].trim().replaceAll("\"", ""), j < vals.length ? vals[j].replaceAll("\"", "") : "");
            out.add(o);
        }
        Result r = ok("转换完成", null);
        r.data.put("json", out.toString());
        return r;
    }

    private static Result txt_parseQ(Context c, JsonObject a) throws Exception {
        String q = a.has("query") ? a.get("query").getAsString() : "";
        Map<String, String> out = new LinkedHashMap<>();
        for (String p : q.split("&")) {
            int i = p.indexOf('=');
            if (i > 0) out.put(URLDecoder.decode(p.substring(0, i), "UTF-8"), URLDecoder.decode(p.substring(i + 1), "UTF-8"));
        }
        Result r = ok("解析完成", null);
        r.data.put("params", out);
        return r;
    }

    private static Result txt_buildQ(Map<String, Object> ignored) throws Exception {
        // 简化：读取 JSON 输入
        return fail("缺少 query 参数");
    }

    private static Result txt_buildQ(JsonObject a) throws Exception {
        JsonObject obj = a.has("params") ? a.getAsJsonObject("params") : a;
        StringBuilder sb = new StringBuilder();
        for (String k : obj.keySet()) {
            if (sb.length() > 0) sb.append("&");
            sb.append(URLEncoder.encode(k, "UTF-8")).append("=").append(URLEncoder.encode(obj.get(k).getAsString(), "UTF-8"));
        }
        Result r = ok("构建完成", null);
        r.data.put("query", sb.toString());
        return r;
    }

    // ================= 编码/哈希 =================
    private static Result enc_encode(Context c, JsonObject a) throws Exception {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String kind = a.has("kind") ? a.get("kind").getAsString() : a.has("encoding") ? a.get("encoding").getAsString() : "base64";
        String out;
        switch (kind.toLowerCase(Locale.ROOT)) {
            case "base64": out = Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP); break;
            case "url": out = URLEncoder.encode(text, "UTF-8"); break;
            case "hex": out = hex(text.getBytes(StandardCharsets.UTF_8)); break;
            default: out = text;
        }
        Result r = ok("编码完成", null);
        r.data.put("result", out);
        return r;
    }

    private static Result enc_decode(Context c, JsonObject a) throws Exception {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String kind = a.has("kind") ? a.get("kind").getAsString() : a.has("encoding") ? a.get("encoding").getAsString() : "base64";
        String out;
        switch (kind.toLowerCase(Locale.ROOT)) {
            case "base64": out = new String(Base64.decode(text, Base64.DEFAULT), StandardCharsets.UTF_8); break;
            case "url": out = URLDecoder.decode(text, "UTF-8"); break;
            case "hex": out = new String(unhex(text), StandardCharsets.UTF_8); break;
            default: out = text;
        }
        Result r = ok("解码完成", null);
        r.data.put("result", out);
        return r;
    }

    private static Result enc_hexEncode(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        Result r = ok("Hex 编码完成", null);
        r.data.put("result", hex(text.getBytes(StandardCharsets.UTF_8)));
        return r;
    }

    private static Result enc_hexDecode(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        try {
            Result r = ok("Hex 解码完成", null);
            r.data.put("result", new String(unhex(text), StandardCharsets.UTF_8));
            return r;
        } catch (Exception e) {
            return fail("非法的 Hex 输入");
        }
    }

    private static Result enc_uniEsc(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch < 128) sb.append(ch); else sb.append(String.format("\\u%04x", (int) ch));
        }
        Result r = ok("Unicode 转义完成", null);
        r.data.put("result", sb.toString());
        return r;
    }

    private static Result enc_uniUnesc(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\\' && i + 5 < text.length() + 1 && text.charAt(Math.min(i + 1, text.length() - 1)) == 'u') {
                try {
                    sb.append((char) Integer.parseInt(text.substring(i + 2, Math.min(i + 6, text.length())), 16));
                    i += 5;
                    continue;
                } catch (Exception ignored) {}
            }
            sb.append(ch);
        }
        Result r = ok("Unicode 反转义完成", null);
        r.data.put("result", sb.toString());
        return r;
    }

    private static Result enc_rot13(Context c, JsonObject a) {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        StringBuilder sb = new StringBuilder();
        for (char ch : text.toCharArray()) {
            if (ch >= 'a' && ch <= 'z') sb.append((char) ('a' + (ch - 'a' + 13) % 26));
            else if (ch >= 'A' && ch <= 'Z') sb.append((char) ('A' + (ch - 'A' + 13) % 26));
            else sb.append(ch);
        }
        Result r = ok("ROT13 完成", null);
        r.data.put("result", sb.toString());
        return r;
    }

    private static Result enc_hash(Context c, JsonObject a) throws Exception {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String alg = a.has("algorithm") ? a.get("algorithm").getAsString() : "sha256";
        Result r = ok(alg + ": " + hashBytes(text.getBytes(StandardCharsets.UTF_8), alg), null);
        r.data.put("hash", hashBytes(text.getBytes(StandardCharsets.UTF_8), alg));
        return r;
    }

    private static Result enc_sha3(Context c, JsonObject a) throws Exception {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String alg = a.has("algorithm") ? a.get("algorithm").getAsString() : "sha3-256";
        Result r = ok(alg + ": " + hashBytes(text.getBytes(StandardCharsets.UTF_8), alg), null);
        r.data.put("hash", hashBytes(text.getBytes(StandardCharsets.UTF_8), alg));
        return r;
    }

    private static Result enc_hmac(Context c, JsonObject a) throws Exception {
        String text = a.has("text") ? a.get("text").getAsString() : "";
        String key = a.has("key") ? a.get("key").getAsString() : "";
        String alg = a.has("algorithm") ? a.get("algorithm").getAsString() : "HmacSHA256";
        Mac mac = Mac.getInstance(alg);
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), alg));
        Result r = ok("HMAC: " + hex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8))), null);
        r.data.put("hmac", hex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8))));
        return r;
    }

    // ================= 分步绘图（小参数多次调用） =================
    /**
     * 一次生图对应一个画布会话：模型先用 image_canvas 建画布（少量基础参数），
     * 再用 image_draw 逐层提交小段 SVG（每次只画一层），最后 image_done 渲染入图库。
     * 这样模型单次工具参数始终很短，避免"一次性输出上百参数+超长 SVG"触发平台限制；
     * 每次工具返回都带 progress，UI 进度条因此能真实反映绘制步骤。
     */
    private static final class DrawSession {
        final String id;
        final LocalImageGenerator.Options opt;
        final StringBuilder body = new StringBuilder();
        int steps = 0;
        long createdAt = System.currentTimeMillis();
        DrawSession(String id, LocalImageGenerator.Options opt) { this.id = id; this.opt = opt; }
    }

    private static final Map<String, DrawSession> DRAW_SESSIONS = new ConcurrentHashMap<>();

    /** 取当前对话最近建立的画布（模型省略 canvas_id 时的兜底），30 分钟过期 */
    private static DrawSession currentDraw() {
        Long conv = CUR_CONV.get();
        if (conv == null) return null;
        DrawSession best = null;
        String prefix = conv + "_";
        for (DrawSession s : DRAW_SESSIONS.values()) {
            if (!s.id.startsWith(prefix)) continue;
            if (System.currentTimeMillis() - s.createdAt > 30L * 60L * 1000L) continue;
            if (best == null || s.createdAt > best.createdAt) best = s;
        }
        return best;
    }

    private static Result okStep(String msg) {
        Result r = new Result();
        r.ok = true;
        r.summary = msg;
        return r;
    }

    private static DrawSession resolveDraw(JsonObject a) {
        String id = null;
        try { if (a.has("canvas_id") && !a.get("canvas_id").isJsonNull()) id = a.get("canvas_id").getAsString(); }
        catch (Throwable ignored) {}
        if (id == null || id.trim().isEmpty()) return currentDraw();
        return DRAW_SESSIONS.get(id.trim());
    }

    /** 第 1 步：建立画布，只传少量基础参数 */
    private static Result image_canvas(Context c, JsonObject a) {
        Long conv = CUR_CONV.get();
        String id = (conv == null ? "g" : String.valueOf(conv)) + "_" + System.currentTimeMillis();
        LocalImageGenerator.Options opt = LocalImageGenerator.Options.from(a);
        DRAW_SESSIONS.put(id, new DrawSession(id, opt));
        Result r = okStep("画布已建立(id=" + id + ")。下一步请用 image_draw 分层绘制，每次只提交一小段 SVG 图形元素，最后用 image_done 完成保存。建议 6-12 步。");
        r.data.put("canvas_id", id);
        r.data.put("progress", 12);
        r.data.put("next", "image_draw");
        return r;
    }

    /** 第 2..N 步：提交一小段 SVG 图形元素（禁止包含 <svg> 根元素） */
    private static Result image_draw(Context c, JsonObject a) {
        DrawSession s = resolveDraw(a);
        if (s == null) return fail("没有活动画布，请先调用 image_canvas 建立画布");
        String frag = "";
        try { if (a.has("svg") && !a.get("svg").isJsonNull()) frag = a.get("svg").getAsString(); }
        catch (Throwable ignored) {}
        if (frag == null || frag.trim().isEmpty()) return fail("svg 不能为空：请提交一小段 SVG 图形元素");
        String low = frag.toLowerCase(Locale.ROOT);
        if (low.contains("<svg") || low.contains("</svg>"))
            return fail("svg 只能是一小段图形元素（如 <circle .../>），不要包含 <svg> 根元素；根元素由 image_done 自动生成");
        s.body.append('\n').append(frag.trim());
        s.steps++;
        int progress = Math.min(88, 12 + s.steps * 9);
        Result r = okStep("已绘制第 " + s.steps + " 层，进度 " + progress + "%。继续 image_draw 添加细节，或用 image_done 完成。");
        r.data.put("canvas_id", s.id);
        r.data.put("steps", s.steps);
        r.data.put("progress", progress);
        r.data.put("next", "image_draw 或 image_done");
        return r;
    }

    /** 最后一步：拼接 SVG → 本地渲染 PNG → 存入系统图库 */
    private static Result image_done(Context c, JsonObject a) {
        DrawSession s = resolveDraw(a);
        if (s == null) return fail("没有活动画布，请先调用 image_canvas 建立画布");
        if (s.steps == 0) return fail("画布还没有任何图形，请先调用 image_draw 绘制");
        LocalImageGenerator.Options opt = s.opt;
        try {
            if (a.has("format")) opt.format = a.get("format").getAsString();
            if (a.has("filename")) opt.filename = a.get("filename").getAsString();
            if (a.has("saturation")) opt.saturation = a.get("saturation").getAsFloat();
            if (a.has("brightness")) opt.brightness = a.get("brightness").getAsFloat();
            if (a.has("contrast")) opt.contrast = a.get("contrast").getAsFloat();
            if (a.has("vignette")) opt.vignette = a.get("vignette").getAsFloat();
        } catch (Throwable ignored) {}
        opt.variants = 1;
        int[] size = LocalImageGenerator.resolveSize(opt);
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + size[0] + "\" height=\""
                + size[1] + "\" viewBox=\"0 0 " + size[0] + " " + size[1] + "\">"
                + s.body.toString() + "</svg>";
        try {
            LocalImageGenerator.Result g = LocalImageGenerator.renderDraft(c, opt, svg);
            DRAW_SESSIONS.remove(s.id);
            Result r = new Result();
            r.ok = true;
            r.summary = "分步绘制完成（共 " + s.steps + " 层）：" + g.file.getName();
            r.path = g.file.getAbsolutePath();
            r.action = "create";
            r.data.put("canvas_id", s.id);
            r.data.put("progress", 100);
            r.data.put("file", g.file.getName());
            return r;
        } catch (Throwable e) {
            return fail("渲染失败: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    // ================= 图片 =================
    /** 本地生图：推理模型生成 SVG → 本机渲染 PNG，不依赖云端生图接口 */
    private static Result local_image(Context c, JsonObject a) {
        String prompt = a.has("prompt") ? a.get("prompt").getAsString()
                : (a.has("text") ? a.get("text").getAsString() : "");
        if (prompt == null || prompt.trim().isEmpty()) return fail("缺少画面描述 prompt");
        try {
            LocalImageGenerator.Options opt = LocalImageGenerator.Options.from(a);
            LocalImageGenerator.Result g = LocalImageGenerator.generate(c, prompt, opt);
            Result r = new Result();
            r.ok = true;
            r.summary = "本地生图完成：" + g.file.getName();
            r.path = g.file.getAbsolutePath();
            r.action = "create";
            r.data.put("engine", "local-svg");
            r.data.put("file", g.file.getName());
            return r;
        } catch (Throwable e) {
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            Result r = fail("本地生图失败: " + msg);
            // 推理模型 API 重试 5 次仍失败：标记要把原报错作为终态红色报错输出（而非回写给模型继续）
            if (e instanceof LocalImageGenerator.ImageApiRetryExhausted) {
                r.data.put("fatal", Boolean.TRUE);
                r.data.put("fatal_msg", msg);
            }
            return r;
        }
    }

    private static Result img_generate(Context c, JsonObject a) {
        String prompt = a.has("prompt") ? a.get("prompt").getAsString() : (a.has("text") ? a.get("text").getAsString() : "");
        if (prompt.isEmpty()) return fail("缺少 prompt");
        if (!Config.isImageEnabled(c)) {
            return fail("生图模型未启用：请在设置页点击“生图模型”卡片，打开右上角开关后重试");
        }
        try {
            String base = Config.getImageBase(c);
            String key = Config.getImageKey(c);
            String model = Config.getImageModel(c);
            if (key.isEmpty()) return fail("未配置图片 API Key，请在设置页填写");
            String url = base;
            if (!url.endsWith("/")) url += "/";
            if (!url.contains("images/generations")) url += "images/generations";
            JsonObject body = new JsonObject();
            body.addProperty("model", model);
            body.addProperty("prompt", prompt);
            Config.applyAdvanced(c, body, "image");
            Request rq = new Request.Builder().url(url)
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(MediaType.parse("application/json; charset=utf-8"), body.toString()))
                    .build();
            try (Response resp = HTTP.newCall(rq).execute()) {
                String respStr = resp.body() != null ? resp.body().string() : "";
                if (!resp.isSuccessful()) return fail("图片接口 HTTP " + resp.code() + ": " + respStr.substring(0, Math.min(200, respStr.length())));
                JsonObject o = JsonParser.parseString(respStr).getAsJsonObject();
                String img = null;
                if (o.has("data") && o.getAsJsonArray("data").size() > 0) {
                    JsonObject d0 = o.getAsJsonArray("data").get(0).getAsJsonObject();
                    if (d0.has("b64_json")) img = d0.get("b64_json").getAsString();
                    else if (d0.has("url")) img = d0.get("url").getAsString();
                }
                if (img == null) return fail("图片接口未返回可用结果");
                File dir = com.shuochen.util.StoragePaths.pngDir();
                dir.mkdirs();
                File f = new File(dir, "img_" + System.currentTimeMillis() + ".png");
                if (img.startsWith("http")) {
                    Request dr = new Request.Builder().url(img).header("User-Agent", "Mozilla/5.0").build();
                    try (Response dresp = HTTP.newCall(dr).execute(); InputStream in = dresp.body().byteStream(); OutputStream os = new FileOutputStream(f)) {
                        byte[] buf = new byte[8192]; int n;
                        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    }
                } else {
                    java.nio.file.Files.write(f.toPath(), Base64.decode(img, Base64.DEFAULT));
                }
                Result r = new Result();
                r.ok = true;
                r.summary = "已生成图片 " + f.getName();
                r.path = f.getAbsolutePath();
                r.action = "create";
                return r;
            }
        } catch (Exception e) {
            return fail("生成图片失败: " + e.getMessage());
        }
    }

    // ================= 工具列表 =================
    private static Result tool_list(Context c, JsonObject a) {
        // 与工具注入保持一致：生图模型未启用时不暴露云端生图工具，仅保留本地生图 local_image
        java.util.List<String> visible = new java.util.ArrayList<>();
        boolean imageEnabled = Config.isImageEnabled(c);
        for (String n : TOOL_NAMES) {
            if (!imageEnabled && "generate_image".equals(n)) continue;
            visible.add(n);
        }
        Result r = ok("本地已支持 " + visible.size() + " 个工具；图片生成请用 local_image（本地生图，无需云端接口）"
                + (imageEnabled ? "，或使用已启用的 generate_image（云端图片接口）。" : "。"), null);
        r.data.put("tools", visible);
        return r;
    }

    private static final List<String> TOOL_NAMES = java.util.Arrays.asList(
            "write_file","read_file","list_files","edit_file","create_csv","create_excel","create_docx","download_url","create_ppt","workspace_shell",
            "workspace_read_file","workspace_write_file","workspace_edit_file","workspace_shell_status","workspace_shell_close",
            "get_time","calculate","random_number","fetch_url_text","hash_text","date_convert","date_add","unit_convert","extract_urls",
            "text_transform","count_substring","split_text","sort_lines","json_to_csv","file_to_base64",
            "base64_to_file","http_get","check_url","get_http_headers",
            "timestamp_now","days_between","random_string","random_float","random_choice","truncate_text","repeat_text","find_all_matches","csv_to_json",
            "extract_numbers","extract_emails",
            "extract_phones","unicode_escape","unicode_unescape","percentage","clamp","gcd_lcm",
            "is_prime","factorial","currency_format","hash_file","hex_encode","hex_decode","rot13",
            "sha3_hash","hmac_sign","workspace_mkdir","workspace_list","generate_image","local_image","ask_user","get_tools",
            "memory_add","memory_search","memory_delete","memory_get","memory_update",
            "knowledge_add","knowledge_search","knowledge_delete","knowledge_get","knowledge_update");

    // ============ 记忆库 / 知识库（AI 可调用工具） ============

    private static Result memory_add(Context c, JsonObject a) {
        String content = a.has("content") ? a.get("content").getAsString().trim() : "";
        if (content.isEmpty()) return fail("memory_add 缺少 content");
        String category = a.has("category") ? a.get("category").getAsString().trim() : "事实";
        if (category.isEmpty()) category = "事实";
        if (!category.equals("偏好") && !category.equals("身份") && !category.equals("事实")
                && !category.equals("约定") && !category.equals("其他")) category = "事实";
        if (content.length() > 400) content = content.substring(0, 400);
        Long conv = CUR_CONV.get();
        String source = "tool:conv" + (conv == null ? 0 : conv);
        try {
            LocalStore st = LocalStore.get(c);
            if (st.memoryExists(content)) {
                return ok("该记忆已存在，未重复写入：" + content, null);
            }
            long id = st.addMemory(content, category, source);
            Result r = ok("已写入记忆库（id=" + id + "）：" + content, null);
            r.data.put("id", id);
            r.data.put("content", content);
            r.data.put("category", category);
            return r;
        } catch (Exception e) {
            return fail("写入记忆库失败: " + e.getMessage());
        }
    }

    private static Result memory_search(Context c, JsonObject a) {
        String query = a.has("query") ? a.get("query").getAsString().trim() : "";
        try {
            List<Models.Memory> all = LocalStore.get(c).listMemories();
            StringBuilder sb = new StringBuilder();
            JsonArray arr = new JsonArray();
            int shown = 0;
            for (Models.Memory m : all) {
                if (m == null || m.content == null) continue;
                if (!query.isEmpty() && !m.content.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))
                        && !((m.category == null ? "" : m.category).contains(query))) continue;
                shown++;
                if (shown > 60) break;
                sb.append("#").append(m.id).append(" [").append(m.category == null ? "事实" : m.category).append("] ")
                  .append(m.content).append("\n");
                JsonObject o = new JsonObject();
                o.addProperty("id", m.id);
                o.addProperty("content", m.content);
                o.addProperty("category", m.category == null ? "事实" : m.category);
                arr.add(o);
            }
            Result r = ok(query.isEmpty()
                    ? "记忆库共 " + all.size() + " 条，返回 " + shown + " 条"
                    : "记忆库检索到 " + shown + " 条匹配", null);
            r.data.put("count", shown);
            r.data.put("memories", sb.length() == 0 ? "（空）" : sb.toString());
            r.data.put("items", arr.toString());
            return r;
        } catch (Exception e) {
            return fail("搜索记忆库失败: " + e.getMessage());
        }
    }

    private static Result memory_delete(Context c, JsonObject a) {
        try {
            LocalStore st = LocalStore.get(c);
            int deleted = 0;
            if (a.has("id") && a.get("id").isJsonPrimitive()) {
                long id = a.get("id").getAsLong();
                st.deleteMemory(id);
                deleted = 1;
            } else if (a.has("content")) {
                String q = a.get("content").getAsString().trim();
                if (q.isEmpty()) return fail("memory_delete 需要 id 或 content");
                for (Models.Memory m : st.listMemories()) {
                    if (m != null && m.content != null && m.content.contains(q)) {
                        st.deleteMemory(m.id);
                        deleted++;
                    }
                }
            } else {
                return fail("memory_delete 需要 id 或 content 参数");
            }
            return ok("已从记忆库删除 " + deleted + " 条记忆", null);
        } catch (Exception e) {
            return fail("删除记忆失败: " + e.getMessage());
        }
    }

    private static Result memory_get(Context c, JsonObject a) {
        try {
            LocalStore st = LocalStore.get(c);
            Models.Memory found = null;
            if (a.has("id") && a.get("id").isJsonPrimitive()) {
                long id = a.get("id").getAsLong();
                for (Models.Memory m : st.listMemories()) {
                    if (m != null && m.id == id) { found = m; break; }
                }
                if (found == null) return fail("未找到 id=" + id + " 的记忆");
            } else if (a.has("content")) {
                String q = a.get("content").getAsString().trim();
                if (q.isEmpty()) return fail("memory_get 需要 id 或 content");
                for (Models.Memory m : st.listMemories()) {
                    if (m != null && m.content != null && m.content.contains(q)) { found = m; break; }
                }
                if (found == null) return fail("未找到包含『" + q + "』的记忆");
            } else {
                return fail("memory_get 需要 id 或 content 参数");
            }
            String detail = "id=" + found.id + "｜分类=" + (found.category == null ? "事实" : found.category)
                    + "｜来源=" + (found.source == null ? "-" : found.source)
                    + "｜引用=" + found.hitCount + " 次\n内容：" + found.content;
            Result r = ok("已找到记忆", null);
            r.data.put("id", found.id);
            r.data.put("content", found.content == null ? "" : found.content);
            r.data.put("category", found.category == null ? "事实" : found.category);
            r.data.put("detail", detail);
            return r;
        } catch (Exception e) {
            return fail("读取记忆失败: " + e.getMessage());
        }
    }

    private static Result memory_update(Context c, JsonObject a) {
        if (!a.has("id") || !a.get("id").isJsonPrimitive()) return fail("memory_update 需要 id 参数（先用 memory_search/get 查到 id）");
        long id = a.get("id").getAsLong();
        boolean hasContent = a.has("content");
        boolean hasCat = a.has("category");
        if (!hasContent && !hasCat) return fail("memory_update 至少需要 content 或 category 之一");
        try {
            LocalStore st = LocalStore.get(c);
            Models.Memory old = null;
            for (Models.Memory m : st.listMemories()) {
                if (m != null && m.id == id) { old = m; break; }
            }
            if (old == null) return fail("未找到 id=" + id + " 的记忆，无法更新");
            String content = hasContent ? a.get("content").getAsString().trim() : old.content;
            String cat = hasCat ? a.get("category").getAsString().trim() : old.category;
            if (content == null || content.isEmpty()) return fail("更新后的 content 不能为空");
            if (cat == null || cat.isEmpty()) cat = "事实";
            if (!cat.equals("偏好") && !cat.equals("身份") && !cat.equals("事实")
                    && !cat.equals("约定") && !cat.equals("其他")) cat = "事实";
            if (content.length() > 400) content = content.substring(0, 400);
            st.updateMemory(id, content, cat);
            Result r = ok("已更新记忆（id=" + id + "）：" + content, null);
            r.data.put("id", id);
            r.data.put("content", content);
            r.data.put("category", cat);
            return r;
        } catch (Exception e) {
            return fail("更新记忆失败: " + e.getMessage());
        }
    }

    private static Result knowledge_add(Context c, JsonObject a) {
        String title = a.has("title") ? a.get("title").getAsString().trim() : "";
        String content = a.has("content") ? a.get("content").getAsString().trim() : "";
        if (title.isEmpty()) title = a.has("name") ? a.get("name").getAsString().trim() : "";
        if (title.isEmpty()) return fail("knowledge_add 缺少 title");
        if (content.isEmpty()) content = a.has("text") ? a.get("text").getAsString().trim() : "";
        if (content.isEmpty()) return fail("knowledge_add 缺少 content");
        String tags = a.has("tags") ? a.get("tags").getAsString().trim() : "";
        try {
            long id = LocalStore.get(c).addKnowledge(title, content, tags);
            Result r = ok("已写入知识库（id=" + id + "）：" + title, null);
            r.data.put("id", id);
            r.data.put("title", title);
            r.data.put("content", content);
            return r;
        } catch (Exception e) {
            return fail("写入知识库失败: " + e.getMessage());
        }
    }

    private static Result knowledge_search(Context c, JsonObject a) {
        String query = a.has("query") ? a.get("query").getAsString().trim() : "";
        if (query.isEmpty()) query = a.has("keyword") ? a.get("keyword").getAsString().trim() : "";
        try {
            LocalStore st = LocalStore.get(c);
            List<Models.Knowledge> ks = query.isEmpty()
                    ? st.listKnowledge()
                    : st.searchKnowledge(query, 20);
            StringBuilder sb = new StringBuilder();
            JsonArray arr = new JsonArray();
            for (Models.Knowledge k : ks) {
                if (k == null) continue;
                String t = (k.title == null || k.title.trim().isEmpty()) ? "知识条目" : k.title.trim();
                sb.append("#").append(k.id).append(" 【").append(t).append("】\n")
                  .append(k.content == null ? "" : k.content).append("\n");
                JsonObject o = new JsonObject();
                o.addProperty("id", k.id);
                o.addProperty("title", t);
                o.addProperty("content", k.content == null ? "" : k.content);
                o.addProperty("tags", k.tags == null ? "" : k.tags);
                arr.add(o);
            }
            Result r = ok(query.isEmpty()
                    ? "知识库共 " + st.listKnowledge().size() + " 条，返回 " + ks.size() + " 条"
                    : "知识库检索到 " + ks.size() + " 条匹配", null);
            r.data.put("count", ks.size());
            r.data.put("knowledge", sb.length() == 0 ? "（空）" : sb.toString());
            r.data.put("items", arr.toString());
            return r;
        } catch (Exception e) {
            return fail("搜索知识库失败: " + e.getMessage());
        }
    }

    private static Result knowledge_delete(Context c, JsonObject a) {
        try {
            LocalStore st = LocalStore.get(c);
            int deleted = 0;
            if (a.has("id") && a.get("id").isJsonPrimitive()) {
                st.deleteKnowledge(a.get("id").getAsLong());
                deleted = 1;
            } else if (a.has("title")) {
                String q = a.get("title").getAsString().trim();
                if (q.isEmpty()) return fail("knowledge_delete 需要 id 或 title");
                for (Models.Knowledge k : st.listKnowledge()) {
                    if (k != null && k.title != null && k.title.contains(q)) {
                        st.deleteKnowledge(k.id);
                        deleted++;
                    }
                }
            } else {
                return fail("knowledge_delete 需要 id 或 title 参数");
            }
            return ok("已从知识库删除 " + deleted + " 条知识", null);
        } catch (Exception e) {
            return fail("删除知识失败: " + e.getMessage());
        }
    }

    private static Result knowledge_get(Context c, JsonObject a) {
        try {
            LocalStore st = LocalStore.get(c);
            Models.Knowledge found = null;
            if (a.has("id") && a.get("id").isJsonPrimitive()) {
                long id = a.get("id").getAsLong();
                for (Models.Knowledge k : st.listKnowledge()) {
                    if (k != null && k.id == id) { found = k; break; }
                }
                if (found == null) return fail("未找到 id=" + id + " 的知识");
            } else if (a.has("title")) {
                String q = a.get("title").getAsString().trim();
                if (q.isEmpty()) return fail("knowledge_get 需要 id 或 title");
                for (Models.Knowledge k : st.listKnowledge()) {
                    if (k != null && k.title != null && k.title.contains(q)) { found = k; break; }
                }
                if (found == null) return fail("未找到标题包含『" + q + "』的知识");
            } else {
                return fail("knowledge_get 需要 id 或 title 参数");
            }
            String title = (found.title == null || found.title.trim().isEmpty()) ? "知识条目" : found.title;
            String detail = "id=" + found.id + "｜标题=" + title
                    + "｜标签=" + (found.tags == null ? "-" : found.tags)
                    + "｜引用=" + found.hitCount + " 次\n正文：" + (found.content == null ? "" : found.content);
            Result r = ok("已找到知识", null);
            r.data.put("id", found.id);
            r.data.put("title", title);
            r.data.put("content", found.content == null ? "" : found.content);
            r.data.put("tags", found.tags == null ? "" : found.tags);
            r.data.put("detail", detail);
            return r;
        } catch (Exception e) {
            return fail("读取知识失败: " + e.getMessage());
        }
    }

    private static Result knowledge_update(Context c, JsonObject a) {
        if (!a.has("id") || !a.get("id").isJsonPrimitive()) return fail("knowledge_update 需要 id 参数（先用 knowledge_search/get 查到 id）");
        long id = a.get("id").getAsLong();
        boolean hasTitle = a.has("title");
        boolean hasContent = a.has("content");
        boolean hasTags = a.has("tags");
        if (!hasTitle && !hasContent && !hasTags) return fail("knowledge_update 至少需要 title/content/tags 之一");
        try {
            LocalStore st = LocalStore.get(c);
            Models.Knowledge old = null;
            for (Models.Knowledge k : st.listKnowledge()) {
                if (k != null && k.id == id) { old = k; break; }
            }
            if (old == null) return fail("未找到 id=" + id + " 的知识，无法更新");
            String title = hasTitle ? a.get("title").getAsString().trim() : old.title;
            String content = hasContent ? a.get("content").getAsString().trim() : old.content;
            String tags = hasTags ? a.get("tags").getAsString().trim() : old.tags;
            if ((title == null || title.isEmpty()) && (content == null || content.isEmpty()))
                return fail("更新后的 title 与 content 不能同时为空");
            if (title == null || title.isEmpty()) title = content.length() > 12 ? content.substring(0, 12) : content;
            st.updateKnowledge(id, title, content, tags);
            Result r = ok("已更新知识（id=" + id + "）：" + title, null);
            r.data.put("id", id);
            r.data.put("title", title);
            r.data.put("content", content == null ? "" : content);
            r.data.put("tags", tags == null ? "" : tags);
            return r;
        } catch (Exception e) {
            return fail("更新知识失败: " + e.getMessage());
        }
    }

    // ============ AI 提问用户（ask_user）：气泡内提问卡，等待用户作答 ============
    private static Result tool_askUser(Context c, JsonObject a) {
        String question = a.has("question") ? a.get("question").getAsString().trim() : "";
        List<String> options = new ArrayList<>();
        if (a.has("options") && a.get("options").isJsonArray()) {
            for (JsonElement el : a.getAsJsonArray("options")) {
                if (el.isJsonPrimitive() && !el.getAsString().trim().isEmpty()) {
                    options.add(el.getAsString().trim());
                }
            }
        }
        if (question.isEmpty()) return fail("ask_user 缺少 question 参数");
        if (options.isEmpty()) { options.add("是"); options.add("否"); }
        if (options.size() > 6) options = new ArrayList<>(options.subList(0, 6));
        // 强制统一追加"其他"选项（去重 AI 可能自带的"其他/其它/other"变体）
        List<String> cleaned = new ArrayList<>();
        for (String op : options) {
            String low = op.toLowerCase(Locale.ROOT);
            if ("其他".equals(op) || "其它".equals(op) || "other".equals(low)) continue;
            cleaned.add(op);
        }
        cleaned.add("其他");
        Long convId = CUR_CONV.get();
        if (convId == null || convId <= 0) return fail("ask_user 缺少会话上下文");
        String askId = "ask_" + UUID.randomUUID().toString().substring(0, 8);
        LocalEngine.AskAnswer ans = LocalEngine.awaitUserAsk(convId, askId, question, cleaned);
        Result r = ok("已向用户提问并收到回答", null);
        r.data.put("ask_id", askId);
        r.data.put("question", question);
        r.data.put("options", cleaned);
        if (ans == null) {
            r.summary = "用户未在限定时间内回答，已跳过该提问";
            r.data.put("answered", false);
            return r;
        }
        r.summary = "用户已选择：" + ans.answer;
        r.data.put("answered", true);
        r.data.put("answer", ans.answer);
        r.data.put("is_other", ans.isOther);
        r.data.put("other_text", ans.otherText == null ? "" : ans.otherText);
        return r;
    }

    // ================= 工具方法 =================
    private static Result ok(String summary, File f) {
        Result r = new Result();
        r.ok = true;
        r.summary = summary;
        if (f != null) {
            r.path = f.getAbsolutePath();
            if (f.getName().matches(".*\\.(docx|pptx|xlsx|csv|doc|ppt|xls|txt|md|json|zip)")) r.action = "create";
        }
        return r;
    }

    private static Result okResult(String summary, File f) {
        Result r = new Result();
        r.ok = true;
        r.summary = summary;
        if (f != null) r.path = f.getAbsolutePath();
        return r;
    }

    private static Result fail(String e) {
        Result r = new Result();
        r.ok = false;
        r.error = e;
        r.summary = e;
        return r;
    }

    private static Result createResult(File f, String action) {
        Result r = new Result();
        r.ok = true;
        r.path = f.getAbsolutePath();
        r.action = action;
        return r;
    }

    private static Result updateResult(File f) {
        Result r = new Result();
        r.ok = true;
        r.path = f.getAbsolutePath();
        r.action = "update";
        return r;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static byte[] unhex(String s) {
        if (s.length() % 2 != 0) throw new IllegalArgumentException("长度必须为偶数");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    private static String hashBytes(byte[] data, String alg) throws Exception {
        if (alg.toLowerCase(Locale.ROOT).contains("sha3")) {
            MessageDigest md = MessageDigest.getInstance(alg.toUpperCase(Locale.ROOT).replace("-", "-"));
            return hex(md.digest(data));
        }
        try {
            MessageDigest md = MessageDigest.getInstance(alg.toUpperCase(Locale.ROOT));
            return hex(md.digest(data));
        } catch (Exception e) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest(data));
        }
    }

    // ---------------- 自动测试闭环：run_tests / verify ----------------

    /** 运行测试命令并回传真实输出（exit + output） */
    private static Result run_tests(Context c, JsonObject a) {
        String command = a.has("command") ? a.get("command").getAsString() : "";
        if (command.isEmpty()) return fail("缺少 command（要执行的测试命令）");
        Long conv = CUR_CONV.get();
        long convId = conv == null ? 0 : conv;
        // 高危命令同样走确认卡
        String risk = Risky.check(command);
        if (risk != null) {
            String cmdId = "tst_" + java.util.UUID.randomUUID().toString().substring(0, 8);
            boolean allow = LocalEngine.awaitShellConfirm(convId, cmdId, command, risk);
            if (!allow) return fail("用户拒绝了高危命令，未执行：" + command);
        }
        Result r = shellBlock(c, convId, command);
        r.data.put("command", command);
        return r;
    }

    /** 校验清单：逐条执行并断言输出包含 expect_contains */
    private static Result verify_checks(Context c, JsonObject a) {
        JsonArray checks = a.has("checks") && a.get("checks").isJsonArray() ? a.getAsJsonArray("checks") : new JsonArray();
        if (checks.size() == 0) return fail("缺少 checks 数组（[{name, command, expect_contains}]）");
        Long conv = CUR_CONV.get();
        long convId = conv == null ? 0 : conv;
        JsonArray results = new JsonArray();
        int pass = 0, failN = 0;
        for (JsonElement ce : checks) {
            JsonObject chk = ce.getAsJsonObject();
            String name = chk.has("name") ? chk.get("name").getAsString() : "校验";
            String command = chk.has("command") ? chk.get("command").getAsString() : "";
            String expect = chk.has("expect_contains") ? chk.get("expect_contains").getAsString() : "";
            if (command.isEmpty()) { failN++; continue; }
            String risk = Risky.check(command);
            if (risk != null) {
                String cmdId = "vrf_" + java.util.UUID.randomUUID().toString().substring(0, 8);
                boolean allow = LocalEngine.awaitShellConfirm(convId, cmdId, command, risk);
                if (!allow) {
                    JsonObject r = new JsonObject();
                    r.addProperty("name", name);
                    r.addProperty("pass", false);
                    r.addProperty("detail", "高危命令被用户拒绝，未执行");
                    results.add(r);
                    failN++;
                    continue;
                }
            }
            Result res = shellBlock(c, convId, command);
            String output = (res == null || res.data == null) ? "" : String.valueOf(res.data.getOrDefault("output", ""));
            boolean ok = res != null && res.ok && (expect.isEmpty() || output.contains(expect));
            JsonObject r = new JsonObject();
            r.addProperty("name", name);
            r.addProperty("pass", ok);
            String detail = ok ? "通过" : ((res == null || !res.ok) ? "命令执行失败" : "输出未包含期望内容: " + expect);
            r.addProperty("detail", detail);
            if (!ok) r.addProperty("output", output.length() > 600 ? output.substring(0, 600) + "…" : output);
            results.add(r);
            if (ok) pass++; else failN++;
        }
        Result r = (failN == 0) ? okResult("全部 " + pass + " 项校验通过", null) : fail(pass + " 项通过，" + failN + " 项失败");
        r.data.put("pass_count", pass);
        r.data.put("fail_count", failN);
        r.data.put("results", results.toString());
        return r;
    }

    // ---------------- 架构先行：design_arch ----------------

    /** 架构设计前置：产出架构文档 + 弹确认卡；用户允许才返回 ok 继续实现 */
    private static Result design_arch(Context c, JsonObject a) {
        String task = a.has("task") ? a.get("task").getAsString() : "";
        String content = a.has("content") ? a.get("content").getAsString() : "";
        if (task.isEmpty() && content.isEmpty()) return fail("缺少设计内容（task/content）");
        Long conv = CUR_CONV.get();
        long convId = conv == null ? 0 : conv;
        String title = a.has("title") ? a.get("title").getAsString() : task;
        if (title.length() > 60) title = title.substring(0, 60);

        // 1) 落盘架构文档 ws/arch/xxx.md
        try {
            java.io.File archDir = new java.io.File(ws(c), "arch");
            if (!archDir.exists()) archDir.mkdirs();
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            java.io.File f = new java.io.File(archDir, "arch_" + stamp + ".md");
            try (java.io.FileWriter w = new java.io.FileWriter(f)) {
                w.write("# 架构设计：" + title + "\n\n");
                w.write("任务目标：" + task + "\n\n");
                w.write("---\n\n");
                w.write(content == null ? "" : content);
                w.write("\n");
            }
            String relPath = "arch/" + f.getName();

            // 2) 弹确认卡（复用高危确认机制）
            String preview = content == null ? "" : content;
            if (preview.length() > 220) preview = preview.substring(0, 220) + "…";
            String cmdId = "arch_" + java.util.UUID.randomUUID().toString().substring(0, 6);
            boolean allow = LocalEngine.awaitShellConfirm(convId, cmdId, title,
                    "〔架构设计确认〕是否按此设计开始实施？\n" + preview + "\n(文档已存 " + relPath + ")\n点击“允许”确认，点击“拒绝”让 AI 修改设计。");
            if (allow) {
                Result r = okResult("架构设计已确认，按方案实施", null);
                r.path = relPath;
                r.action = "create";
                r.data.put("path", relPath);
                r.data.put("confirmed", true);
                return r;
            } else {
                return fail("架构设计未获确认，请根据用户反馈调整设计后重新调用 design_arch（不进入实施）");
            }
        } catch (Exception e) {
            return fail("架构设计流程异常: " + e.getMessage());
        }
    }

    // ---------------- 语义检索：semantic_search_code ----------------

    /** 对工作区代码做语义检索（符号优先），返回 TopN 文件与行片段 */
    private static Result code_search(Context c, JsonObject a) {
        String query = a.has("query") ? a.get("query").getAsString() : "";
        if (query.trim().isEmpty()) return fail("缺少 query 检索关键词");
        int topK = 10;
        try {
            if (a.has("top_k")) topK = a.get("top_k").getAsInt();
        } catch (Exception ignored) {
        }
        java.io.File wsRoot = ws(c);
        // 构建索引（首次全量，之后增量；构建期间阻塞等待）
        CodeIndexer.ensureIndex(wsRoot);
        CodeSearch.Result sr = CodeSearch.search(query, wsRoot, topK);
        if (!sr.ok) return fail(sr.message);
        Result r = okResult(sr.message, null);
        StringBuilder sb = new StringBuilder();
        for (CodeSearch.Item it : sr.items) {
            String syms = String.join(",", it.symbols);
            sb.append(it.path).append(":").append(it.line).append(" [").append(syms).append("] ").append(it.snippet).append("\n");
        }
        r.data.put("query", query);
        r.data.put("total_files", sr.totalFiles);
        r.data.put("results", sb.toString());
        return r;
    }
}