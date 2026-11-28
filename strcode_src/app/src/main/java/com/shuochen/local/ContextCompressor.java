package com.shuochen.local;

import android.content.Context;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.api.Models;
import com.shuochen.util.Config;
import com.shuochen.util.Tokenizer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 上下文压缩引擎（本地版）：估算上下文占用；超阈值时调用主模型把历史压成摘要，
 * 保留尾部最近消息原文，并将摘要落库供后续轮次继续追加。只改内存消息列表，不动 db 原文。
 */
public final class ContextCompressor {
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build();

    private ContextCompressor() {}

    // ---------------- 配置（高级参数 scope=context） ----------------
    // ratio: 上下文长度触发压缩的阈值比例（预估 token / 上下文上限），默认 0.6
    // keep : 压缩后尾部保留的原始消息条数，默认 20
    // max : 上下文 token 上限的估算值，默认 16000
    private static double ratio(Context c) {
        return parseRatio(Config.getAdvParam(c, "context", "ratio"), 0.6);
    }
    private static int keepCount(Context c) {
        try {
            int v = Integer.parseInt(Config.getAdvParam(c, "context", "keep").trim());
            return Math.max(5, Math.min(v, 40));
        } catch (Exception e) { return 20; }
    }
    private static long maxTokens(Context c) {
        try {
            long v = Long.parseLong(Config.getAdvParam(c, "context", "max").trim());
            return Math.max(4000, v);
        } catch (Exception e) { return 16000; }
    }
    private static double parseRatio(String s, double def) {
        try {
            double v = Double.parseDouble(s.trim());
            return (v > 0 && v <= 1) ? v : def;
        } catch (Exception e) { return def; }
    }

    // ---------------- token 估算 ----------------
    private static long estimateMessages(List<JsonObject> messages) {
        long t = 0;
        for (JsonObject m : messages) {
            t += 64; // 消息头开销
            JsonElement c = m.get("content");
            if (c == null || c.isJsonNull()) continue;
            if (c.isJsonPrimitive()) {
                t += Tokenizer.estimateTokens(c.getAsString());
            } else if (c.isJsonArray()) {
                for (JsonElement pe : c.getAsJsonArray()) {
                    if (pe.isJsonObject() && pe.getAsJsonObject().has("text")) {
                        t += Tokenizer.estimateTokens(pe.getAsJsonObject().get("text").getAsString());
                    }
                }
            }
        }
        return t;
    }

    // ---------------- 非流式对话（压缩/规划/子任务复用） ----------------
    /** 完整响应版：返回 choices[0].message 的 JSON（含 tool_calls），供子任务循环使用 */
    public static JsonObject chatOnceJson(Context c, String endpoint, String key, String model,
                                          List<JsonObject> messages, JsonArray tools) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        JsonArray arr = new JsonArray();
        for (JsonObject m : messages) arr.add(m);
        body.add("messages", arr);
        if (tools != null && tools.size() > 0) body.add("tools", tools);
        body.addProperty("stream", false);
        body.addProperty("max_tokens", 3000);
        Config.applyAdvanced(c, body, "chat");
        Request.Builder rb = new Request.Builder()
                .url(endpoint)
                .post(RequestBody.create(JSON, body.toString()));
        if (key != null && !key.trim().isEmpty()) rb.header("Authorization", "Bearer " + key.trim());
        try (Response resp = HTTP.newCall(rb.build()).execute()) {
            String s = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) {
                throw new Exception("HTTP " + resp.code() + ": " + (s.length() > 300 ? s.substring(0, 300) : s));
            }
            JsonObject o = JsonParser.parseString(s).getAsJsonObject();
            if (!o.has("choices") || o.getAsJsonArray("choices").size() == 0) {
                throw new Exception("响应无 choices");
            }
            JsonObject message = o.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message");
            if (message == null) throw new Exception("响应无 message");
            return message;
        }
    }

    public static String chatOnce(Context c, String endpoint, String key, String model, List<JsonObject> messages) throws Exception {
        JsonObject message = chatOnceJson(c, endpoint, key, model, messages, null);
        JsonElement contentEl = message.get("content");
        if (contentEl == null || contentEl.isJsonNull()) {
            // 兼容 reasoning 模型：无 content 时取 reasoning_content
            JsonElement rc = message.get("reasoning_content");
            if (rc != null && !rc.isJsonNull()) return "[思考过程]\n" + rc.getAsString();
            return "";
        }
        return contentEl.getAsString();
    }

    /**
     * 若上下文超阈值则执行压缩，返回替换后的消息列表；未触发或压缩失败返回原列表。
     * history 仅用于定位摘要边界与取原文，不修改数据库。
     */
    public static List<JsonObject> maybeCompact(Context c, long convId,
                                                List<Models.Msg> history, List<JsonObject> messages,
                                                String endpoint, String key, String model) {
        try {
            long max = maxTokens(c);
            long total = estimateMessages(messages);
            long trigger = (long) (max * ratio(c));
            if (total <= trigger) return messages;   // 未到阈值，不压缩

            int keep = keepCount(c);
            if (messages.size() <= keep + 3) return messages;   // 消息太少，无意义
            int cut = messages.size() - keep;
            if (cut <= 0) return messages;

            // 组织待压缩原文（history 前 cut 条，跳过 running 占位）
            StringBuilder seg = new StringBuilder();
            long lastId = 0;
            int appended = 0;
            for (int i = 0; i < cut && i < history.size(); i++) {
                Models.Msg m = history.get(i);
                if ("assistant".equals(m.role) && "running".equals(m.status)) continue;
                String content = m.content == null ? "" : m.content.trim();
                if (content.isEmpty() || "[]".equals(content)) continue;
                String roleName = "user".equals(m.role) ? "用户" : "助手";
                if (content.length() > 300) content = content.substring(0, 300) + "…";
                seg.append(roleName).append(": ").append(content).append("\n");
                if (appended == 0 || m.id >= lastId) lastId = m.id;
                appended++;
            }
            if (appended == 0) return messages;
            if (seg.length() > 9000) seg.setLength(9000);

            // 取已有历史摘要（跨轮次持续压缩）
            Models.CompactSummary old = LocalStore.get(c).getCompactSummary(convId);

            List<JsonObject> req = new ArrayList<>();
            req.add(userMsg("你是一个对话压缩助手。请把用户给出的聊天记录压缩成要点式摘要，要求：\n"
                    + "1) 用中文，按“目标 / 关键结论 / 关键文件路径与改动点 / 用户明确要求与偏好 / 待办事项”分节；\n"
                    + "2) 保留所有命令、文件路径、函数名、参数等硬信息，不要概括掉具体内容；\n"
                    + "3) 丢弃寒暄、重复表述与无关过程；\n"
                    + "4) 总长度不超过 500 字。"));
            req.add(userMsg(seg.toString()));
            if (old != null && old.summary != null && !old.summary.trim().isEmpty()) {
                req.add(userMsg("注意：以下已有本对话更早期的摘要，请在新摘要开头用一句话承接旧摘要大意，不要重复展开旧摘要细节：\n" + old.summary));
            }
            req.add(userMsg("请直接输出摘要正文，不要输出任何解释或前后缀。"));
            String summary;
            try {
                summary = chatOnce(c, endpoint, key, model, req);
            } catch (Exception ex) {
                return messages;   // 压缩失败不中断主流程
            }
            if (summary == null || summary.trim().isEmpty()) return messages;
            summary = summary.trim();

            String merged = (old != null && old.summary != null && !old.summary.trim().isEmpty())
                    ? old.summary.trim() + "\n\n〔近期补充〕\n" + summary
                    : summary;
            LocalStore.get(c).saveCompactSummary(convId, merged, lastId);

            // 组装新消息列表：摘要 + 尾部 keep 条原文
            List<JsonObject> out = new ArrayList<>();
            out.add(userMsg("[AI 会话整理摘要] 以下为本次对话较早内容的自动摘要，此后消息为原文：\n" + merged));
            for (int i = cut; i < messages.size(); i++) out.add(messages.get(i));
            return out;
        } catch (Exception e) {
            return messages;
        }
    }

    private static JsonObject userMsg(String text) {
        JsonObject m = new JsonObject();
        m.addProperty("role", "user");
        m.addProperty("content", text);
        return m;
    }
}