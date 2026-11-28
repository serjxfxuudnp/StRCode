package com.shuochen.local;

import android.content.Context;
import android.util.Log;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.api.Models;
import com.shuochen.util.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * 记忆库 & 知识库引擎。
 *
 * 1) 注入：每轮对话构造 system prompt 时，把「记忆库」全量（限量）+「知识库」按当前
 *    用户输入检索到的相关条目，拼成一段中文提示注入，让 AI 具备跨会话的长期记忆与
 *    可检索的领域知识。
 * 2) 自动记忆：一轮对话正常结束后，异步调用模型从本轮「用户最后一条消息 + AI 回复」
 *    中抽取值得长期记住的事实（用户偏好、身份、项目约定、重要事实），去重后入库。
 *
 * 全部失败均静默吞掉，绝不影响主对话流程。
 */
public final class MemoryEngine {

    private static final String TAG = "MemoryEngine";
    /** 注入 system prompt 的记忆条数上限（避免占用过多上下文） */
    private static final int MAX_MEMORY_INJECT = 40;
    /** 注入的知识库条目数上限 */
    private static final int MAX_KNOWLEDGE_INJECT = 6;
    /** 单条记忆/知识正文截断长度 */
    private static final int MAX_ITEM_CHARS = 500;

    private MemoryEngine() {}

    /** 构建要追加到 system prompt 的注入文本；无内容返回空串。 */
    public static String buildInjection(Context c, String userText) {
        if (c == null) return "";
        StringBuilder sb = new StringBuilder();
        LocalStore st;
        try {
            st = LocalStore.get(c);
        } catch (Throwable t) {
            return "";
        }

        // ---- 记忆库 ----
        if (Config.isMemoryInjectEnabled(c)) {
            try {
                List<Models.Memory> mems = st.listMemories();
                if (mems != null && !mems.isEmpty()) {
                    int n = Math.min(MAX_MEMORY_INJECT, mems.size());
                    sb.append("\n\n【长期记忆 / Long-term Memory】\n")
                      .append("以下是你在此前对话中记住的、关于用户和项目的长期事实。请在相关话题中主动参考并保持一致，但不要生硬复述。\n");
                    List<Long> hits = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        Models.Memory m = mems.get(i);
                        if (m == null || m.content == null || m.content.trim().isEmpty()) continue;
                        String cat = (m.category == null || m.category.trim().isEmpty()) ? "事实" : m.category.trim();
                        sb.append("- [").append(cat).append("] ").append(clip(m.content)).append("\n");
                        if (m.id > 0) hits.add(m.id);
                    }
                    try { st.bumpMemoryHits(hits); } catch (Throwable ignored) { }
                }
            } catch (Throwable t) {
                Log.w(TAG, "inject memory failed", t);
            }
        }

        // ---- 知识库 ----
        if (Config.isKnowledgeEnabled(c) && userText != null && !userText.trim().isEmpty()) {
            try {
                List<Models.Knowledge> ks = st.searchKnowledge(userText, MAX_KNOWLEDGE_INJECT);
                if (ks != null && !ks.isEmpty()) {
                    sb.append("\n\n【知识库 / Knowledge Base】\n")
                      .append("以下是与本次提问相关的知识条目，可作为回答依据；若与你的判断冲突，以更可靠的信息为准。\n");
                    List<Long> hits = new ArrayList<>();
                    for (Models.Knowledge k : ks) {
                        if (k == null) continue;
                        String title = (k.title == null || k.title.trim().isEmpty()) ? "知识条目" : k.title.trim();
                        sb.append("〔").append(title).append("〕\n").append(clip(k.content)).append("\n");
                        if (k.id > 0) hits.add(k.id);
                    }
                    try { st.bumpKnowledgeHits(hits); } catch (Throwable ignored) { }
                }
            } catch (Throwable t) {
                Log.w(TAG, "inject knowledge failed", t);
            }
        }

        return sb.toString();
    }

    private static String clip(String s) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > MAX_ITEM_CHARS ? s.substring(0, MAX_ITEM_CHARS) + "…" : s;
    }

    /**
     * 自动记忆抽取：从本轮对话（用户最后一条消息 + AI 最终回复）中抽取值得长期记住的事实。
     * 在后台线程执行，失败静默。仅当开启「自动记忆」时生效。
     *
     * @param userText 本轮用户输入
     * @param aiText   本轮 AI 回复
     */
    public static void autoExtractAsync(final Context c, final long convId, final String userText,
                                        final String aiText, final String endpoint,
                                        final String key, final String model) {
        if (c == null || !Config.isAutoMemoryEnabled(c)) return;
        if (userText == null || userText.trim().isEmpty()) return;
        if (aiText == null || aiText.trim().isEmpty()) return;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                extractSync(app, convId, userText, aiText, endpoint, key, model);
            } catch (Throwable t) {
                Log.w(TAG, "autoExtract failed", t);
            }
        }, "mem-extract").start();
    }

    /** 同步抽取实现：调用模型输出 JSON 数组 [{category, content}]，去重入库。 */
    private static void extractSync(Context c, long convId, String userText, String aiText,
                                    String endpoint, String key, String model) throws Exception {
        if (endpoint == null || endpoint.trim().isEmpty() || model == null || model.trim().isEmpty()) return;

        // 只取用户消息与回复的合理长度，避免抽取请求本身过大
        String u = userText.trim();
        String a = aiText.trim();
        if (u.length() > 1500) u = u.substring(0, 1500);
        if (a.length() > 2500) a = a.substring(0, 2500);

        List<JsonObject> req = new ArrayList<>();
        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        sys.addProperty("content",
                "你是长期记忆抽取助手。从给定的一段对话中，抽取值得在今后所有对话中长期记住的" +
                "稳定事实，例如：用户的身份/职业、明确表达的偏好与习惯、长期项目背景与约定、" +
                "重要的固定配置。忽略临时性提问、寒暄、一次性的任务指令和 AI 自己的泛泛建议。\n" +
                "严格只输出一个 JSON 数组，元素形如 {\"category\":\"偏好\",\"content\":\"用户偏好深色主题\"}；" +
                "category 只能是 偏好/身份/事实/约定/其他 之一；content 用中文一句话陈述。" +
                "若没有任何值得记住的内容，只输出 []。不要输出任何 JSON 之外的文字。");
        req.add(sys);
        JsonObject usr = new JsonObject();
        usr.addProperty("role", "user");
        usr.addProperty("content", "【用户说】\n" + u + "\n\n【AI 回复】\n" + a);
        req.add(usr);

        String out = ContextCompressor.chatOnce(c, endpoint, key, model, req);
        if (out == null || out.trim().isEmpty()) return;
        String json = stripFence(out.trim());
        JsonArray arr;
        try {
            JsonElement el = JsonParser.parseString(json);
            if (el == null || !el.isJsonArray()) return;
            arr = el.getAsJsonArray();
        } catch (Exception pe) {
            Log.w(TAG, "memory extract JSON parse failed: " + json.substring(0, Math.min(200, json.length())));
            return;
        }

        LocalStore st = LocalStore.get(c);
        String source = "conv:" + convId;
        int added = 0;
        for (JsonElement e : arr) {
            if (added >= 8) break; // 单轮最多记 8 条，防止刷屏
            try {
                if (e == null || !e.isJsonObject()) continue;
                JsonObject o = e.getAsJsonObject();
                String content = getStr(o, "content");
                if (content == null || content.trim().length() < 4) continue;
                content = content.trim();
                if (content.length() > 300) content = content.substring(0, 300);
                String category = getStr(o, "category");
                if (category == null || category.trim().isEmpty()) category = "事实";
                if (!category.equals("偏好") && !category.equals("身份") && !category.equals("事实")
                        && !category.equals("约定") && !category.equals("其他")) category = "事实";
                // 去重
                if (st.memoryExists(content)) continue;
                st.addMemory(content, category, source);
                added++;
            } catch (Throwable ignored) { }
        }
        Log.d(TAG, "auto memory added=" + added);
    }

    /** 从模型输出中剥离 ```json ... ``` 代码围栏 */
    private static String stripFence(String s) {
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            if (nl > 0) s = s.substring(nl + 1);
            int end = s.lastIndexOf("```");
            if (end > 0) s = s.substring(0, end);
        }
        return s.trim();
    }

    private static String getStr(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) return null;
        return e.getAsString();
    }
}
