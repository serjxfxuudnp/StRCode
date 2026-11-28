package com.shuochen.local;

import android.content.Context;
import android.content.res.Resources;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 多 Agent 并行任务规划器：把一个大任务拆成多个子任务，并行执行。
 * 每个子任务拥有独立的会话上下文与工具循环（最多 MAX_ROUND 轮），
 * 汇总各子任务结果后交给主模型整合。
 */
public final class TaskPlanner {
    private static final int MAX_ROUNDS = 3;

    private TaskPlanner() {}

    /** 子任务描述 */
    public static final class Subtask {
        public String id;
        public String desc;
        Subtask(String id, String desc) { this.id = id; this.desc = desc; }
    }

    /**
     * 并行执行子任务列表。
     * @return 汇总文本（各子任务结果按 id 分段），供主模型继续整合
     */
    public static String runParallel(Context c, long convId, String endpoint, String key, String model,
                                     JsonArray subtasks, int maxParallel) {
        if (subtasks == null || subtasks.size() == 0) return "没有可执行的子任务";
        List<Subtask> list = new ArrayList<>();
        for (JsonElement e : subtasks) {
            JsonObject o = e.getAsJsonObject();
            String id = o.has("id") ? o.get("id").getAsString() : "t" + (list.size() + 1);
            String desc = o.has("desc") ? o.get("desc").getAsString() : "";
            if (desc.isEmpty() && o.has("task")) desc = o.get("task").getAsString();
            if (desc.isEmpty()) continue;
            list.add(new Subtask(id, desc));
        }
        if (list.isEmpty()) return "子任务列表为空";
        int par = Math.max(1, Math.min(maxParallel <= 0 ? 3 : maxParallel, list.size()));
        ExecutorService pool = Executors.newFixedThreadPool(par);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (final Subtask st : list) {
                futures.add(pool.submit(new Callable<String>() {
                    @Override public String call() throws Exception {
                        try {
                            return runSubtask(c, convId, endpoint, key, model, st);
                        } catch (Exception ex) {
                            return "[子任务异常] " + ex.getMessage();
                        }
                    }
                }));
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < futures.size(); i++) {
                String result;
                try {
                    result = futures.get(i).get(10, TimeUnit.MINUTES);
                } catch (java.util.concurrent.TimeoutException te) {
                    result = "(子任务执行超时，已单独跳过，不影响其他子任务)";
                } catch (Exception ex) {
                    result = "(子任务取结果异常: " + ex.getMessage() + ")";
                }
                Subtask st = list.get(i);
                if (sb.length() > 0) sb.append("\n\n");
                sb.append("=== 子任务 ").append(st.id).append("：").append(trunc(st.desc, 80)).append(" ===\n").append(result == null ? "(无输出)" : trunc(result, 6000));
            }
            return sb.toString();
        } catch (Exception ex) {
            return "[并行执行失败] " + ex.getMessage();
        } finally {
            pool.shutdownNow();
        }
    }

    /** 单个子任务：独立对话 + 工具循环 */
    private static String runSubtask(Context c, long convId, String endpoint, String key, String model, Subtask st) throws Exception {
        List<JsonObject> msgs = new ArrayList<>();
        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        sys.addProperty("content", "你是一个并行子任务执行 Agent，只负责完成分配给你的这一个子任务。"
                + "你可以使用提供的本地工具读写工作区文件、执行命令、查询信息。"
                + "请直接给出最终结果或产出，不要输出与子任务无关的内容。");
        msgs.add(sys);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", "子任务：" + st.desc + "\n完成后用简洁中文总结你做了什么、产出在哪个路径。");
        msgs.add(user);

        JsonArray tools = loadTools(c);
        String lastContent = "";
        for (int round = 0; round < MAX_ROUNDS; round++) {
            JsonObject msg = ContextCompressor.chatOnceJson(c, endpoint, key, model, msgs, tools);
            JsonElement contentEl = msg.get("content");
            String content = (contentEl == null || contentEl.isJsonNull()) ? "" : contentEl.getAsString();
            if (!content.isEmpty()) lastContent = content;

            JsonArray tcs = msg.has("tool_calls") && !msg.get("tool_calls").isJsonNull()
                    ? msg.getAsJsonArray("tool_calls") : null;
            if (tcs == null || tcs.size() == 0) {
                if (!lastContent.isEmpty()) return lastContent;
                return "(子任务未产生文本输出)";
            }
            JsonObject asst = new JsonObject();
            asst.addProperty("role", "assistant");
            JsonArray cleanTcs = new JsonArray();
            for (JsonElement tc : tcs) {
                JsonObject t = tc.getAsJsonObject();
                JsonObject clean = new JsonObject();
                if (t.has("id")) clean.addProperty("id", t.get("id").getAsString());
                JsonObject fn = t.has("function") ? t.getAsJsonObject("function") : new JsonObject();
                JsonObject cleanFn = new JsonObject();
                if (fn.has("name")) cleanFn.addProperty("name", fn.get("name").getAsString());
                if (fn.has("arguments")) cleanFn.addProperty("arguments", fn.get("arguments").getAsString());
                clean.add("function", cleanFn);
                cleanTcs.add(clean);
            }
            asst.add("tool_calls", cleanTcs);
            msgs.add(asst);

            for (JsonElement tc : cleanTcs) {
                JsonObject t = tc.getAsJsonObject();
                String id = t.has("id") ? t.get("id").getAsString() : ("call_" + round + "_" + msgs.size());
                JsonObject fn = t.has("function") ? t.getAsJsonObject("function") : new JsonObject();
                String name = fn.has("name") ? fn.get("name").getAsString() : "";
                if (name.isEmpty()) continue;
                JsonObject argsObj = new JsonObject();
                try {
                    String a = fn.has("arguments") ? fn.get("arguments").getAsString() : "{}";
                    argsObj = JsonParser.parseString(a.isEmpty() ? "{}" : a).getAsJsonObject();
                } catch (Exception ignored) {
                }
                LocalTools.Result res = LocalTools.execute(c, convId, name, argsObj);
                JsonObject tr = new JsonObject();
                tr.addProperty("role", "tool");
                tr.addProperty("tool_call_id", id);
                JsonObject contentObj = new JsonObject();
                boolean ok = res != null && res.ok;
                contentObj.addProperty("ok", ok);
                contentObj.addProperty("summary", res == null ? "" : (res.summary == null ? "" : res.summary));
                if (res != null && res.data != null && !res.data.isEmpty()) {
                    JsonObject real = new JsonObject();
                    for (Map.Entry<String, Object> en : res.data.entrySet()) {
                        String s = en.getValue() == null ? "" : String.valueOf(en.getValue());
                        if (s.length() > 12000) s = s.substring(0, 12000) + "…(截断)";
                        real.addProperty(en.getKey(), s);
                    }
                    contentObj.add("data", real);
                }
                tr.addProperty("content", contentObj.toString());
                msgs.add(tr);
            }
        }
        return lastContent.isEmpty() ? "(子任务经过 " + MAX_ROUNDS + " 轮工具执行，最终没有文本输出)" : lastContent;
    }

    /** 从 raw/tools.json 读取全部工具 schema */
    private static JsonArray loadTools(Context c) {
        try {
            Resources res = c.getResources();
            int id = res.getIdentifier("tools", "raw", c.getPackageName());
            java.io.InputStream in = res.openRawResource(id);
            byte[] buf = new byte[in.available()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            in.close();
            JsonElement e = JsonParser.parseString(new String(buf, 0, off, java.nio.charset.StandardCharsets.UTF_8));
            JsonArray arr = e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
            // 与主对话引擎保持一致：过滤禁用工具；生图模型未启用时不注入云端生图工具
            boolean imageEnabled = com.shuochen.util.Config.isImageEnabled(c);
            JsonArray kept = new JsonArray();
            for (JsonElement te : arr) {
                if (!te.isJsonObject()) continue;
                JsonObject fn = te.getAsJsonObject().has("function")
                        && te.getAsJsonObject().get("function").isJsonObject()
                        ? te.getAsJsonObject().getAsJsonObject("function") : null;
                if (fn == null || !fn.has("name")) continue;
                String name = fn.get("name").getAsString();
                if (!imageEnabled && "generate_image".equals(name)) continue;
                if (com.shuochen.util.Config.isToolDisabled(c, name)) continue;
                kept.add(te);
            }
            return kept;
        } catch (Exception e) {
            return new JsonArray();
        }
    }

    private static String trunc(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }
}