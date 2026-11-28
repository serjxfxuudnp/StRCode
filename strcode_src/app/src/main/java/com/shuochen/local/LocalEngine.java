package com.shuochen.local;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.api.Models;
import com.shuochen.service.TaskRunService;
import com.shuochen.util.Config;
import com.shuochen.util.Notifier;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 本地流式对话引擎：直连用户配置的 OpenAI 兼容接口（Chat Completions SSE），
 * 工具调用全部在 App 内执行（LocalTools），除生成图片外不再依赖任何服务端。
 */
public final class LocalEngine {

    public interface EngineListener {
        void onEvent(Models.Evt e);
        void onDone();
        void onError(String msg);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final int MAX_TOOL_ROUNDS = 50;

    /** 五大增强能力的行为提示，注入每轮对话开头 */
    private static final String SYSTEM_CAPABILITIES =
            "【工作区·最高优先级】\n"
            + "唯一工作区：/root/Workspace（手机上的 Linux 容器）。所有文件操作都在此完成。手机本地设备上的文件不属于工作区，不要直接读写，一律通过终端命令在 /root/Workspace 内操作。\n"
            + "\n"
            + "文本处理、编码解码、JSON、正则、统计、网络请求、UUID/时间/计算等优先用 workspace_shell。执行脚本用 python3 /root/Workspace/xxx.py 或 node /root/Workspace/xxx.js，如实回报真实输出。\n"
            + "\n"
            + "能力使用：\n"
            + "\n"
            + "1. 改完代码后调用 run_tests 测试，用 verify 做多项校验，按真实输出逐轮修复，全部通过再交付。\n"
            + "2. 多文件、多方向任务先用 parallel_execute 拆成独立子任务并行，再汇总。\n"
            + "3. 复杂工程或大改动前先用 design_arch 出方案，等用户确认后再写代码。\n"
            + "4. 定位代码优先用 semantic_search_code 语义检索，再用 cat/sed 精确阅读。\n"
            + "5. memory_* 与 knowledge_* 全部可用，直接调用。用户身份、偏好、长期事实、重要约定用 memory_；需长期留存的资料/笔记/规范用 knowledge_。\n"
            + "\n"
            + "生图分步：\n"
            + "\n"
            + "1) image_canvas：只传少量基础参数建画布（ratio、background、quality、style、palette）。\n"
            + "2) image_draw：重复调用 6-12 次，每次只提交一小段 SVG 元素，按背景到主体逐层绘制；禁止一次提交整图或大量参数。\n"
            + "3) image_done：收尾渲染保存，可选 format、saturation、brightness、contrast、vignette。\n"
            + "   简单场景用 local_image 一次生成，只写 prompt、ratio 等关键项。\n"
            + "\n"
            + "终端环境：workspace_shell 运行在手机本地 Linux 容器，系统 StR StRCode2.5，开发者 StR3694799004，官网 https://strcode.stryinl.xyz。以 root 执行，内置 python3（含 pip/venv/tkinter/Pillow）、node/npm、bash、curl、wget、git/git-lfs、jq、tree、vim、less、diff、unzip/zip、nano、busybox。第三方库用 pip install 或 python3 -m venv。查看工作区用 cd /root/Workspace && ls -la；文本读写用 workspace_read_file / workspace_write_file / workspace_edit_file（根目录即 /root/Workspace），命令行优先。\n"
            + "\n"
            + "问系统/开发者/组件信息时按上述事实回答，工具均为系统内置/自带，不要说是额外安装；开发者是 StR3694799004。问工具/环境状态或报错时，先实际执行验证命令并返回真实输出。终端命令开 15 分钟临时会话，有命令则续期；完成后可调用 workspace_shell_close 关闭。git 已配 GitHub 加速：clone/pull/fetch https://github.com/... 自动走 ghproxy.net；失效可改用 codeload.github.com 取源码包、raw.githubusercontent.com 取单文件。";

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();

    private LocalEngine() {}

    private static class SessionImpl {
        volatile Call call;
        /** 本会话最近一次请求发送的上下文估算 tokens（会话级，避免多并发会话互相覆盖） */
        volatile int usedTokens = 0;
        volatile boolean closed;   // HTTP 中断 / 强终止：退出时保存已有内容
        volatile boolean aborted;  // 重新生成等强终止：不写库
        volatile boolean imagePlaceholderSent = false; // 生图占位只发一次，后续步骤用真实进度推进
        volatile EngineListener listener;
        Context app;
        long convId;
        long msgId;                // assistant 占位消息 id（库内持续更新）
        long startedAt = System.currentTimeMillis();
        volatile StringBuilder curBuf = new StringBuilder();
        /** 本轮思考内容累积（reasoning_content），落库时作为 reasoning 段持久化 */
        volatile StringBuilder curReasoning = new StringBuilder();
        void abort() {
            aborted = true;
            closed = true;
            Call c = call;
            if (c != null) c.cancel();
        }
    }

    /** SSE 流式工具调用增量累积 */
    private static class ToolCallDelta {
        String id;
        String type;
        String name = "";
        String arguments = "";
    }

    /** pending 中是否存在真正可执行的工具调用（name 非空）。名称为空的多半是流碎片，不做派发。 */
    /** 是否为生图类工具（本地生图 / 云端生图），统一走图片卡片展示 */
    private static boolean isImageToolName(String name) {
        if (name == null) return false;
        return "generate_image".equals(name) || "local_image".equals(name)
                || "draw_image".equals(name) || "本地生图".equals(name)
                || "image_canvas".equals(name) || "image_draw".equals(name) || "image_done".equals(name);
    }

    private static boolean hasValidToolCall(Map<Integer, ToolCallDelta> pending) {
        if (pending == null || pending.isEmpty()) return false;
        for (ToolCallDelta d : pending.values()) {
            if (d != null && d.name != null && !d.name.trim().isEmpty()) return true;
        }
        return false;
    }

    /**
     * 从"可能是坏 JSON"的工具参数原始串里宽松提取一个字符串字段。
     * 生图 prompt 常含未转义引号/换行，整体 parseString 会失败；但单个字段值仍可顺序扫描取到。
     * 逐字符收集到配对的结束引号（尊重反斜杠转义），支持 \" \\ \n \r \t 及未知转义降级；取不到返回 null。
     */
    private static String lenientStringField(String raw, String key) {
        if (raw == null || key == null) return null;
        try {
            String needle = "\"" + key + "\"";
            int k = raw.indexOf(needle);
            if (k < 0) return null;
            int colon = raw.indexOf(':', k + needle.length());
            if (colon < 0) return null;
            int q = colon + 1;
            while (q < raw.length() && Character.isWhitespace(raw.charAt(q))) q++;
            if (q >= raw.length() || raw.charAt(q) != '"') return null;
            q++;
            StringBuilder sb = new StringBuilder();
            while (q < raw.length()) {
                char ch = raw.charAt(q);
                if (ch == '\\' && q + 1 < raw.length()) {
                    char nx = raw.charAt(q + 1);
                    switch (nx) {
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        default: sb.append(nx); break;
                    }
                    q += 2;
                    continue;
                }
                if (ch == '"') break;
                sb.append(ch);
                q++;
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 【通用宽松 JSON 参数解析】把模型"基本能看懂但不够严格"的 arguments 尽量救回来执行，
     * 避免工具被判 argsBroken 后只提示重试、实际从未调用（用户说的"AI说调用了却没调用"）。
     *
     * 逐级尝试、任一级成功即返回：
     *   1) 原样严格解析；
     *   2) 去掉 ```json ... ``` 围栏后解析；
     *   3) 截取首个 '{' 到末个 '}'（丢掉前后说明文字）后解析；
     *   4) 状态机修复字符串内的裸引号/裸换行/裸控制符后解析（最常见）；
     *   5) 外层是转义 JSON 字符串时再解一层。
     * 全部失败返回 null，交给调用方走 argsBroken 兜底重试。
     */
    private static JsonObject parseToolArguments(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return new JsonObject();

        // 1) 原样解析
        JsonObject o = asJsonObject(tryParseJson(s));
        if (o != null) return o;

        // 2) 去 markdown 围栏
        String unfenced = stripCodeFence(s);
        o = asJsonObject(tryParseJson(unfenced));
        if (o != null) return o;

        // 3) 截取 { ... }
        String obj = extractJsonObject(unfenced);
        if (obj == null) return null;
        o = asJsonObject(tryParseJson(obj));
        if (o != null) return o;

        // 4) 修复字符串内裸引号/裸控制符（长中文文本最常见的失败原因）
        String repaired = repairJsonStringLiterals(obj);
        o = asJsonObject(tryParseJson(repaired));
        if (o != null) return o;

        // 5) 有些端点把整个 arguments 再序列化成一个 JSON 字符串（"{\"path\":...}"）
        JsonElement primitive = tryParseJson(unfenced);
        if (primitive != null && primitive.isJsonPrimitive()) {
            String inner = primitive.getAsString();
            o = asJsonObject(tryParseJson(inner));
            if (o != null) return o;
            String innerObj = extractJsonObject(inner);
            if (innerObj != null) {
                o = asJsonObject(tryParseJson(repairJsonStringLiterals(innerObj)));
                if (o != null) return o;
            }
        }
        return null;
    }

    private static JsonElement tryParseJson(String s) {
        if (s == null) return null;
        try { return JsonParser.parseString(s); }
        catch (Throwable ignored) { return null; }
    }

    private static JsonObject asJsonObject(JsonElement e) {
        return (e != null && e.isJsonObject()) ? e.getAsJsonObject() : null;
    }

    /** 去掉包裹的 ```json / ``` 围栏，取回里面的正文 */
    private static String stripCodeFence(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (!t.startsWith("```")) return t;
        int nl = t.indexOf('\n');
        if (nl < 0) return t;
        String body = t.substring(nl + 1);
        int end = body.lastIndexOf("```");
        if (end >= 0) body = body.substring(0, end);
        return body.trim();
    }

    /** 截取第一个 '{' 到最后一个 '}'，丢掉前后的解释性文字；找不到返回 null */
    private static String extractJsonObject(String s) {
        if (s == null) return null;
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        return s.substring(a, b + 1);
    }

    /**
     * 状态机扫描：把 JSON 字符串字面量内部的"裸引号/裸换行/裸控制符"转义成合法形式。
     * 裸引号的判定：字符串内的 '"' 后面若紧跟 , } ] : 或字符串结尾，视为正常结束引号；
     * 否则视为内容里未转义的引号，补反斜杠。中文引号（“ ” ‘ ’）是合法字符，原样保留。
     */
    private static String repairJsonStringLiterals(String s) {
        if (s == null) return null;
        StringBuilder out = new StringBuilder(s.length() + 16);
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (escaped) {
                // 上一个字符是反斜杠，本字符是它的转义对象：原样(minimal)保留这一段
                out.append('\\').append(ch);
                escaped = false;
                continue;
            }
            if (!inString) {
                out.append(ch);
                if (ch == '"') inString = true;
                continue;
            }
            // 字符串内部
            if (ch == '\\') { escaped = true; continue; }
            if (ch == '\n') { out.append("\\n"); continue; }
            if (ch == '\r') { out.append("\\r"); continue; }
            if (ch == '\t') { out.append("\\t"); continue; }
            if (ch < 0x20) { out.append(String.format("\\u%04x", (int) ch)); continue; }
            if (ch == '"') {
                int j = i + 1;
                while (j < s.length() && Character.isWhitespace(s.charAt(j))) j++;
                char next = j < s.length() ? s.charAt(j) : '\0';
                boolean closing = (next == ',' || next == '}' || next == ']' || next == ':' || next == '\0');
                if (closing) { out.append('"'); inString = false; }
                else out.append("\\\"");
                continue;
            }
            out.append(ch);
        }
        if (escaped) out.append('\\');
        return out.toString();
    }

    /** 全局运行中的本地引擎任务：convId -> 运行会话（跨 Activity 生命周期存活） */
    private static final java.util.concurrent.ConcurrentHashMap<Long, SessionImpl> JOBS =
            new java.util.concurrent.ConcurrentHashMap<>();

    // ==================== 终端命令确认与实时日志桥 ====================
    // LocalTools 在工具执行线程调用；确认卡按钮在 UI 线程应答；
    // 所有事件经 session.listener（dispatched 包装，已注入 convId 且防重入）回 UI 线程。

    /** 向指定对话推送引擎事件（供工具回调/确认卡片使用，线程安全） */
    public static void pushEvent(long convId, Models.Evt e) {
        if (convId <= 0 || e == null) return;
        SessionImpl s = JOBS.get(convId);
        if (s != null && s.listener != null) s.listener.onEvent(e);
    }

    // ==================== 跨端实时同步：事件订阅总线 ====================
    // 软件端 UI、网页端 SSE、QQ/定时任务等都可订阅；引擎所有事件都会广播给订阅者。
    // 订阅者按 convId 精确订阅，或用 ALL_CONV 订阅全部会话（网页端长连接用）。
    public static final long ALL_CONV = -1L;
    private static final java.util.concurrent.ConcurrentHashMap<Long,
            java.util.concurrent.CopyOnWriteArrayList<EngineListener>> OBSERVERS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 订阅某会话的事件（convId=ALL_CONV 表示订阅所有会话）。可重复订阅同一 listener，内部去重。 */
    public static void subscribe(long convId, EngineListener l) {
        if (l == null) return;
        java.util.concurrent.CopyOnWriteArrayList<EngineListener> list = OBSERVERS.get(convId);
        if (list == null) {
            java.util.concurrent.CopyOnWriteArrayList<EngineListener> fresh =
                    new java.util.concurrent.CopyOnWriteArrayList<>();
            list = OBSERVERS.putIfAbsent(convId, fresh);
            if (list == null) list = fresh;
        }
        if (!list.contains(l)) list.add(l);
    }

    public static void unsubscribe(long convId, EngineListener l) {
        if (l == null) return;
        java.util.concurrent.CopyOnWriteArrayList<EngineListener> list = OBSERVERS.get(convId);
        if (list != null) { list.remove(l); if (list.isEmpty()) OBSERVERS.remove(convId, list); }
    }

    /** 通知所有订阅端"会话数据已变更"（新消息落库/新建会话），让对端刷新列表与历史。
     *  以特殊 Evt 形式广播，订阅端按 type=__data_changed__ 处理。线程安全。 */
    public static void notifyDataChanged(final long convId) {
        Models.Evt e = new Models.Evt();
        e.type = "__data_changed__";
        e.convId = convId;
        final Models.Evt copy;
        try { copy = Models.GSON.fromJson(Models.GSON.toJson(e), Models.Evt.class); }
        catch (Throwable t) { return; }
        copy.convId = convId;
        MAIN.post(() -> {
            java.util.concurrent.CopyOnWriteArrayList<EngineListener> all = OBSERVERS.get(ALL_CONV);
            if (all != null) for (final EngineListener l : all) {
                try { l.onEvent(copy); } catch (Throwable ignored) { }
            }
            java.util.concurrent.CopyOnWriteArrayList<EngineListener> exact = OBSERVERS.get(convId);
            if (exact != null) for (final EngineListener l : exact) {
                try { l.onEvent(copy); } catch (Throwable ignored) { }
            }
        });
    }

    /** 广播"某会话新增了一条用户消息"，让对端渲染对方发来的那句话（用户消息本身不进引擎事件流）。
     *  convId/msgId/text/img 一并带上，对端可据此显示，避免只看到 AI 回复却看不到对方提问。 */
    public static void notifyUserMessage(final long convId, final long msgId,
                                         final String text, final String img) {
        Models.Evt e = new Models.Evt();
        e.type = "__user_message__";
        e.convId = convId;
        e.name = String.valueOf(msgId);       // 复用 name 带 msgId
        e.text = text;
        e.summary = img;                       // 复用 summary 带图片路径（可为 null）
        final Models.Evt copy;
        try { copy = Models.GSON.fromJson(Models.GSON.toJson(e), Models.Evt.class); }
        catch (Throwable t) { return; }
        copy.convId = convId;
        MAIN.post(() -> {
            java.util.concurrent.CopyOnWriteArrayList<EngineListener> all = OBSERVERS.get(ALL_CONV);
            if (all != null) for (final EngineListener l : all) {
                try { l.onEvent(copy); } catch (Throwable ignored) { }
            }
            java.util.concurrent.CopyOnWriteArrayList<EngineListener> exact = OBSERVERS.get(convId);
            if (exact != null) for (final EngineListener l : exact) {
                try { l.onEvent(copy); } catch (Throwable ignored) { }
            }
        });
    }

    /** 退订某 listener 的所有会话（页面销毁时一次性清理） */
    public static void unsubscribeAll(EngineListener l) {
        if (l == null) return;
        for (java.util.Map.Entry<Long, java.util.concurrent.CopyOnWriteArrayList<EngineListener>> e : OBSERVERS.entrySet()) {
            e.getValue().remove(l);
        }
        for (java.util.Map.Entry<Long, java.util.concurrent.CopyOnWriteArrayList<EngineListener>> e : new java.util.ArrayList<>(OBSERVERS.entrySet())) {
            if (e.getValue().isEmpty()) OBSERVERS.remove(e.getKey(), e.getValue());
        }
    }

    /** 把事件广播给所有订阅者（主线程、深拷贝、异常隔离，不回灌、不递归）。
     *  仅由 dispatched 包装在注入 convId 后调用，是唯一的广播出口。 */
    private static void broadcast(Models.Evt src, long convId, EngineListener origin) {
        if (src == null) return;
        final java.util.List<EngineListener> targets = new java.util.ArrayList<>();
        java.util.concurrent.CopyOnWriteArrayList<EngineListener> exact = OBSERVERS.get(convId);
        if (exact != null) targets.addAll(exact);
        java.util.concurrent.CopyOnWriteArrayList<EngineListener> all = OBSERVERS.get(ALL_CONV);
        if (all != null && !all.isEmpty()) {
            for (EngineListener l : all) if (!targets.contains(l)) targets.add(l);
        }
        if (targets.isEmpty()) return;
        // 深拷贝：避免订阅者（尤其异端 UI）改动事件对象影响发起方或其它订阅者
        final Models.Evt copy;
        try { copy = Models.GSON.fromJson(Models.GSON.toJson(src), Models.Evt.class); }
        catch (Throwable t) { return; }
        copy.convId = convId;
        for (final EngineListener l : targets) {
            if (l == origin) continue;  // 发起方已通过 incoming 收到，避免重复
            MAIN.post(() -> {
                try { l.onEvent(copy); } catch (Throwable ignored) { }
            });
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Object> CONFIRM_GATES =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Boolean> CONFIRM_RESULTS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 进行中的高危确认（按会话路由，供切回对话时恢复确认卡避免 UI 与线程状态脱节） */
    public static final class PendingConfirm {
        public final String cmdId;
        public final String command;
        public final String risk;
        PendingConfirm(String cmdId, String command, String risk) {
            this.cmdId = cmdId;
            this.command = command;
            this.risk = risk;
        }
    }

    /** 无人值守会话（如 QQ 机器人接入）：高危命令自动拒绝、提问卡自动跳过，避免阻塞等待 UI */
    private static final java.util.Set<Long> AUTO_RUN =
            java.util.Collections.synchronizedSet(new java.util.HashSet<Long>());

    public static void setAutoRun(long convId, boolean on) {
        if (on) AUTO_RUN.add(convId); else AUTO_RUN.remove(convId);
    }

    public static boolean isAutoRun(long convId) {
        return AUTO_RUN.contains(convId);
    }

    /** 无人值守会话中是否自动放行高危命令（QQ 机器人开启"自动执行"时使用） */
    private static final java.util.Set<Long> AUTO_ALLOW =
            java.util.Collections.synchronizedSet(new java.util.HashSet<Long>());

    public static void setAutoAllow(long convId, boolean on) {
        if (on) AUTO_ALLOW.add(convId); else AUTO_ALLOW.remove(convId);
    }

    public static boolean isAutoAllow(long convId) {
        return AUTO_ALLOW.contains(convId);
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, PendingConfirm> PENDING_CONFIRMS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 查询指定对话是否还有等待用户应答的高危确认（切回对话时恢复弹窗用） */
    public static PendingConfirm getPendingConfirm(long convId) {
        if (convId <= 0) return null;
        return PENDING_CONFIRMS.get(convId);
    }

    /** 高危命令确认：向 UI 弹确认卡并阻塞等待用户应答；超时 5 分钟视为拒绝。 */
    public static boolean awaitShellConfirm(long convId, String cmdId, String command, String risk) {
        if (AUTO_RUN.contains(convId)) {
            // 无人值守场景：没有 UI 可点确认；开启自动放行时直接执行，否则拒绝
            return AUTO_ALLOW.contains(convId);
        }
        // 先注册门与结果容器，再通知 UI 弹卡：避免用户秒点时门尚未建立导致应答丢失
        final Object gate = new Object();
        CONFIRM_RESULTS.remove(cmdId);
        CONFIRM_GATES.put(cmdId, gate);
        PENDING_CONFIRMS.put(convId, new PendingConfirm(cmdId, command, risk));
        Models.Evt e = new Models.Evt();
        e.type = "cmd_confirm";
        e.name = cmdId;
        e.text = command;
        e.summary = risk;
        pushEvent(convId, e);
        boolean allow = false;
        synchronized (gate) {
            // 结果可能已在等待前到达；未到达才 wait，避免 notify 丢失导致白等满超时
            long deadline = System.currentTimeMillis() + 5 * 60 * 1000L;
            while (!CONFIRM_RESULTS.containsKey(cmdId)) {
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) break;
                try { gate.wait(remain); } catch (Exception ignored) { }
            }
            allow = Boolean.TRUE.equals(CONFIRM_RESULTS.get(cmdId));
        }
        CONFIRM_GATES.remove(cmdId);
        CONFIRM_RESULTS.remove(cmdId);
        PENDING_CONFIRMS.computeIfPresent(convId, (k, v) -> v.cmdId.equals(cmdId) ? null : v);
        return allow;
    }

    /** UI 应答高危命令确认：cmdId + 是否允许执行 */
    public static void respondShellConfirm(String cmdId, boolean allow) {
        Object gate = CONFIRM_GATES.get(cmdId);
        if (gate == null) return; // 已超时或不存在
        CONFIRM_RESULTS.put(cmdId, allow);
        synchronized (gate) { gate.notifyAll(); }
    }

    // ==================== AI 提问卡（ask_user） ====================
    // ask_user 工具：AI 自定义问题+选项，气泡下方弹提问小卡；用户点选（可选其他并输入）确定后，
    // 把答案作为工具结果回传模型继续。机制与高危确认卡同构：工具线程阻塞 + UI 线程应答。

    /** ask_user 用户回答 */
    public static final class AskAnswer {
        public final String answer;
        public final boolean isOther;
        public final String otherText;
        AskAnswer(String answer, boolean isOther, String otherText) {
            this.answer = answer;
            this.isOther = isOther;
            this.otherText = otherText;
        }
    }

    /** 进行中的 AI 提问（按会话路由，供切回对话时恢复提问卡） */
    public static final class PendingAsk {
        public final String askId;
        public final String question;
        public final List<String> options;
        PendingAsk(String askId, String question, List<String> options) {
            this.askId = askId;
            this.question = question;
            this.options = options;
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Long, PendingAsk> PENDING_ASKS =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Object> ASK_GATES =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, AskAnswer> ASK_RESULTS =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 查询指定对话是否还有等待用户回答的 AI 提问（切回对话时恢复提问卡用） */
    public static PendingAsk getPendingAsk(long convId) {
        if (convId <= 0) return null;
        return PENDING_ASKS.get(convId);
    }

    /** AI 提问用户：向 UI 弹提问卡并阻塞等待用户作答；超时 10 分钟视为放弃。 */
    public static AskAnswer awaitUserAsk(long convId, String askId, String question, List<String> options) {
        if (AUTO_RUN.contains(convId)) {
            // 无人值守场景：按首个候选继续，避免会话卡死
            String pick = (options == null || options.isEmpty()) ? "（无人工确认，按默认继续）" : options.get(0);
            return new AskAnswer(pick, false, "");
        }
        // 先注册门与结果容器，再通知 UI 弹卡：避免用户秒点时门尚未建立导致应答丢失
        final Object gate = new Object();
        ASK_RESULTS.remove(askId);
        ASK_GATES.put(askId, gate);
        PENDING_ASKS.put(convId, new PendingAsk(askId, question, options));
        Models.Evt e = new Models.Evt();
        e.type = "ask_card";
        e.name = askId;
        e.text = question;
        e.options = options;
        pushEvent(convId, e);
        AskAnswer ans;
        synchronized (gate) {
            long deadline = System.currentTimeMillis() + 10 * 60 * 1000L;
            while (!ASK_RESULTS.containsKey(askId)) {
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) break;
                try { gate.wait(remain); } catch (Exception ignored) { }
            }
            ans = ASK_RESULTS.get(askId);
        }
        ASK_GATES.remove(askId);
        ASK_RESULTS.remove(askId);
        PENDING_ASKS.computeIfPresent(convId, (k, v) -> v.askId.equals(askId) ? null : v);
        return ans;
    }

    /** UI 应答 AI 提问：askId + 所选内容（其他选项时附输入文本）；返回是否成功应答（false=等待已超时/不存在） */
    public static boolean respondAsk(String askId, String answer, boolean isOther, String otherText) {
        Object gate = ASK_GATES.get(askId);
        if (gate == null) {
            // 等待已超时或 askId 不匹配：仍记录结果，避免极端时序下唤醒丢失
            ASK_RESULTS.put(askId, new AskAnswer(answer, isOther, otherText));
            return false;
        }
        ASK_RESULTS.put(askId, new AskAnswer(answer, isOther, otherText));
        synchronized (gate) { gate.notifyAll(); }
        return true;
    }

    /** 实时终端日志推送（chunk 级，UI 累积进日志小卡） */
    public static void pushCommandLog(long convId, String cmdId, String chunk) {
        if (convId <= 0 || cmdId == null || chunk == null || chunk.isEmpty()) return;
        Models.Evt e = new Models.Evt();
        e.type = "cmd_log";
        e.name = cmdId;
        e.text = chunk;
        pushEvent(convId, e);
    }

    /** 终端执行结束（成功/失败均触发）：UI 自动关闭对应日志小卡 */
    public static void closeCommandLog(long convId, String cmdId, boolean ok) {
        if (convId <= 0 || cmdId == null) return;
        Models.Evt e = new Models.Evt();
        e.type = "cmd_closed";
        e.name = cmdId;
        e.success = ok;
        pushEvent(convId, e);
    }

    public static void start(Context c, long convId, EngineListener l) {
        final Context app = c.getApplicationContext();
        synchronized (JOBS) {
            SessionImpl ex = JOBS.get(convId);
            if (ex != null && !ex.closed) {
                // 同对话仍有任务在跑：避免重复请求，强停旧任务由新任务接管
                ex.abort();
            }
        }
        final SessionImpl session = new SessionImpl();
        session.app = app;
        session.convId = convId;
        session.listener = l;
        JOBS.put(convId, session);
        // 后台执行：任务期间拉起前台服务+唤醒锁，切后台不被系统杀，结束自动停
        TaskRunService.start(app);

        // 事件统一注入 convId，UI 侧按当前对话过滤；任务本身与 Activity 解耦继续执行。
        // 注意：转发目标必须捕获原始 listener（incoming），严禁再走 session.listener 间接寻址——
        // 该字段稍后会被赋值为 dispatched 自身，间接转发会形成 onEvent 无限递归（主线程
        // StackOverflowError 闪退，即"发送瞬间崩溃、重开可见消息"）。见 crash_1793429196135.log。
        final EngineListener incoming = l;
        final EngineListener dispatched = new EngineListener() {
            @Override public void onEvent(Models.Evt e) {
                e.convId = session.convId;
                if (incoming != null) incoming.onEvent(e);
                // 广播给跨端订阅者（软件端 UI / 网页端 SSE / QQ 等），深拷贝+异常隔离，不递归
                // done/error 也是 Evt（loop 里 evt(doneEv,l)），订阅端靠它完成收尾，必须广播
                broadcast(e, session.convId, incoming);
            }
            @Override public void onDone() {
                if (incoming != null) incoming.onDone();
            }
            @Override public void onError(String msg) {
                if (incoming != null) incoming.onError(msg);
            }
        };
        session.listener = dispatched;

        final String base = Config.getActiveBase(app);
        final String key = Config.getActiveKey(app);
        final String model = Config.getModel(app);
        if (base == null || base.trim().isEmpty() || model == null || model.trim().isEmpty()) {
            TaskRunService.stop(app);
            evt(err("请先在设置页配置接口地址、密钥与模型"), l);
            done(l);
            JOBS.remove(convId, session);
            return;
        }
        String url = base.trim();
        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (!url.endsWith("/chat/completions")) url = url + "/chat/completions";
        final String endpoint = url;

        // 【修复·退出后AI回复整条消失】助手占位消息必须在任务一启动就落库，
        // 绝不能只等退后台 checkpoint()：生图过程中用户直接退出/强杀进程时根本来不及
        // checkpoint，DB 里便只有用户消息、AI 回复从未入库，重开自然整条消失。
        // 提前落库后，冷启动 markRunningAsInterrupted() 会把它标记为 interrupted，
        // 重开显示"生成被中断"而非凭空消失。checkpoint/saveAssistant 复用同一个 msgId。
        try {
            if (session.msgId <= 0) {
                session.msgId = LocalStore.get(app).insertAssistantPlaceholder(convId);
            }
        } catch (Exception ignored) {
        }

        new Thread(() -> {
            try {
                List<Models.Msg> history = LocalStore.get(app).listMessages(convId);
                List<JsonObject> messages = new ArrayList<>();
                for (Models.Msg m : history) {
                    if ("user".equals(m.role) || "assistant".equals(m.role)) {
                        // 流式占位（running）不进入上下文，避免把空壳消息发给模型
                        if ("assistant".equals(m.role) && "running".equals(m.status)) continue;
                        messages.add(toApiMsg(m));
                    }
                }
                if (messages.isEmpty()) {
                    fail(l, "没有可发送的消息");
                    finishEnd(session, null, "", new ArrayList<Models.Seg>(), "interrupted");
                    return;
                }
                // 功能2-长上下文压缩：估算超阈值时自动把较早历史压成摘要（按设置项，默认 60% 阈值触发）
                messages = ContextCompressor.maybeCompact(app, convId, history, messages, endpoint, key, model);
                // 能力行为提示（system 消息置于最前）；个性化入口可自定义 AI 提示，追加在最前
                JsonObject sysCap = new JsonObject();
                sysCap.addProperty("role", "system");
                String customPrompt = com.shuochen.util.PlazaStore.buildSystemPrompt(app);
                String sysContent = customPrompt.isEmpty()
                        ? SYSTEM_CAPABILITIES
                        : customPrompt + "\n\n" + SYSTEM_CAPABILITIES;
                // 记忆库 + 知识库注入：取本轮最后一条用户输入作为知识检索词
                String lastUserText = "";
                for (int i = history.size() - 1; i >= 0; i--) {
                    Models.Msg hm = history.get(i);
                    if (hm != null && "user".equals(hm.role) && hm.content != null) {
                        lastUserText = hm.content;
                        break;
                    }
                }
                String injection = MemoryEngine.buildInjection(app, lastUserText);
                if (injection != null && !injection.isEmpty()) sysContent = sysContent + injection;
                sysCap.addProperty("content", sysContent);
                messages.add(0, sysCap);
                // 视觉模型启用时：图片消息先交给视觉模型识别为文字描述，再走主对话模型，
                // 兼容不支持图片输入的主模型；识别失败保留原消息，不阻塞主流程。
                visionEnrich(app, messages);
                JsonArray tools = loadTools(app);
                // 仅首次对话（尚无任何完成的 AI 回复）注入标题生成工具：
                // 标题取 AI 通过工具参数返回的 title 字段（结构化参数），
                // 不依赖 AI 回复开头文本——开头可能是用户配置的固定内容，不能当标题。
                boolean firstTurn = true;
                for (Models.Msg m : history) {
                    if ("assistant".equals(m.role) && !"running".equals(m.status)) {
                        firstTurn = false;
                        break;
                    }
                }
                if (firstTurn) {
                    JsonArray withTitle = new JsonArray();
                    withTitle.add(titleTool());
                    for (int i = 0; i < tools.size(); i++) withTitle.add(tools.get(i));
                    tools = withTitle;
                }
                loop(app, convId, session, endpoint, key, model, messages, tools, session.listener);
            } catch (Exception e) {
                if (session.aborted) {
                    finishEnd(session, null, null, new ArrayList<Models.Seg>(), null);
                    return;
                }
                fail(session.listener, "本地引擎异常: " + e.getMessage());
                finishEnd(session, null, "", new ArrayList<Models.Seg>(), "error");
            }
        }, "local-engine-" + convId).start();
    }

    /** 是否还有未结束的任务（切回对话 / 防重复发送时检查） */
    public static boolean isRunning(long convId) {
        SessionImpl s = JOBS.get(convId);
        return s != null && !s.closed;
    }

    /** UI 切走 / 应用退后台：只落盘当前进度，不终止任务 */
    public static void checkpoint(long convId) {
        SessionImpl s = JOBS.get(convId);
        if (s == null || s.aborted || s.closed) return;
        if (s.msgId <= 0) {
            try {
                s.msgId = LocalStore.get(s.app).insertAssistantPlaceholder(convId);
            } catch (Exception ignored) {
            }
        }
        if (s.msgId <= 0) return;
        StringBuilder cur = s.curBuf;
        try {
            // 只落正文/状态进度，绝不覆盖 tools：工具段（含生图本地 path）由 finishEnd 统一写入。
            // 旧实现传 buildSegJson(s,null) 会用"只有 reasoning、没有图片段"的 JSON 覆盖库，
            // 把已生成的图片 path 抹成空 → 切对话回来变占位且再也不会还原成图片。
            LocalStore.get(s.app).updateAssistantProgress(s.msgId,
                    cur == null ? "" : cur.toString(), "running");
        } catch (Exception ignored) {
        }
    }

    /** 强终止（重新生成前调用）：不保留内容 */
    public static void abort(long convId) {
        SessionImpl s = JOBS.get(convId);
        if (s != null) s.abort();
    }


    private static void loop(Context c, long convId, SessionImpl session, String endpoint, String key, String model,
                             List<JsonObject> messages, JsonArray tools, EngineListener l) throws Exception {
        int round = 0;
        boolean saved = false;
        List<Models.Seg> toolSegs = new ArrayList<>();

        while (!session.closed) {
            if (round >= MAX_TOOL_ROUNDS) {
                evt(err("工具调用轮次过多已停止"), l);
                finishEnd(session, c, session.curBuf == null ? "" : session.curBuf.toString(), toolSegs, "error");
                return;
            }
            JsonObject body = new JsonObject();
            body.addProperty("model", model);
            updateUsage(session, messages);
            JsonArray arr = new JsonArray();
            for (JsonObject m : messages) arr.add(m);
            body.add("messages", arr);
            if (tools != null && tools.size() > 0) body.add("tools", tools);
            body.addProperty("stream", true);
            Config.applyModelAdvanced(c, body, model);

            Request.Builder rb = new Request.Builder()
                    .url(endpoint)
                    .post(RequestBody.create(JSON, body.toString()));
            if (key != null && !key.trim().isEmpty()) rb.header("Authorization", "Bearer " + key.trim());
            Call call = HTTP.newCall(rb.build());
            session.call = call;

            StringBuilder content = new StringBuilder();
            session.curBuf = content;
            Map<Integer, ToolCallDelta> pending = new HashMap<>();

            try (Response resp = call.execute()) {
                if (session.closed) return;
                if (!resp.isSuccessful() || resp.body() == null) {
                    String apiErr = "接口错误 " + resp.code() + "：" + readErrBody(resp);
                    evt(err(apiErr), l);
                    // 把原报错作为正文落库，切换/重开后仍能显示红色报错
                    // 必须走 finishEnd：清理 JOBS（否则 isRunning 恒真，无法重新发送/重新生成）并停止前台服务
                    finishEnd(session, c, apiErr, toolSegs, "error");
                    done(l);
                    return;
                }
                BufferedReader br = new BufferedReader(new InputStreamReader(resp.body().byteStream(), StandardCharsets.UTF_8));
                String line;
                while (!session.closed && (line = br.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) continue;
                    if (line.startsWith("data:")) line = line.substring(5).trim();
                    if (line.equals("[DONE]")) break;
                    JsonObject o;
                    try {
                        o = JsonParser.parseString(line).getAsJsonObject();
                    } catch (Exception ignored) {
                        continue;
                    }
                    if (o.has("error") && !o.get("error").isJsonNull()) {
                        String apiErr = o.get("error").toString();
                        evt(err(apiErr), l);
                        // 流内错误必须结束本轮任务并清理 JOBS，否则 isRunning 恒真，
                        // 用户再次发送会被"正在生成中"拦截；原报错作为正文落库供重开展示。
                        finishEnd(session, c, apiErr, toolSegs, "error");
                        done(l);
                        return;
                    }
                    JsonElement ch = o.get("choices");
                    if (ch == null || !ch.isJsonArray() || ch.getAsJsonArray().size() == 0) continue;
                    JsonObject choice = ch.getAsJsonArray().get(0).getAsJsonObject();
                    JsonObject delta = choice.has("delta") ? choice.getAsJsonObject("delta") : new JsonObject();

                    if (delta.has("reasoning_content") && !delta.get("reasoning_content").isJsonNull()) {
                        String t = delta.get("reasoning_content").getAsString();
                        if (t != null && !t.isEmpty()) {
                            session.curReasoning.append(t);   // 累积，落库时持久化为 reasoning 段
                            Models.Evt ev = new Models.Evt();
                            ev.type = "reasoning";
                            ev.reasoning = t;
                            evt(ev, l);
                        }
                    }
                    if (delta.has("content") && !delta.get("content").isJsonNull()) {
                        String t = delta.get("content").getAsString();
                        if (t != null && !t.isEmpty()) {
                            content.append(t);
                            Models.Evt ev = new Models.Evt();
                            ev.type = "text";
                            ev.text = t;
                            evt(ev, l);
                        }
                    }
                    if (delta.has("tool_calls") && delta.get("tool_calls").isJsonArray()) {
                        for (JsonElement tcElem : delta.getAsJsonArray("tool_calls")) {
                            JsonObject tc = tcElem.getAsJsonObject();
                            int idx = tc.has("index") ? tc.get("index").getAsInt() : 0;
                            ToolCallDelta d = pending.get(idx);
                            if (d == null) {
                                d = new ToolCallDelta();
                                pending.put(idx, d);
                            }
                            if (tc.has("id") && !tc.get("id").isJsonNull()) d.id = tc.get("id").getAsString();
                            if (tc.has("type") && !tc.get("type").isJsonNull()) d.type = tc.get("type").getAsString();
                            if (tc.has("function")) {
                                JsonObject fn = tc.getAsJsonObject("function");
                                if (fn.has("name") && !fn.get("name").isJsonNull()) d.name += fn.get("name").getAsString();
                                if (fn.has("arguments") && !fn.get("arguments").isJsonNull()) d.arguments += fn.get("arguments").getAsString();
                            }
                        }
                    }
                    // 兼容旧式 function_call（部分 OpenAI 兼容端点仍用此格式，且 finish_reason=function_call）
                    if (delta.has("function_call") && !delta.get("function_call").isJsonNull()) {
                        JsonObject fn = delta.getAsJsonObject("function_call");
                        ToolCallDelta d = pending.get(0);
                        if (d == null) { d = new ToolCallDelta(); pending.put(0, d); }
                        if (d.id == null) d.id = "call_0";
                        if (fn.has("name") && !fn.get("name").isJsonNull()) d.name += fn.get("name").getAsString();
                        if (fn.has("arguments") && !fn.get("arguments").isJsonNull()) d.arguments += fn.get("arguments").getAsString();
                    }
                }
            } catch (Exception e) {
                if (session.closed) {
                    // 请求被中止：把已生成内容保留下来（气泡不丢）
                    finishEnd(session, c, session.curBuf == null ? "" : session.curBuf.toString(),
                            toolSegs, "interrupted");
                    return;
                }
                evt(err("请求失败: " + e.getMessage()), l);
                finishEnd(session, c, content.toString(), toolSegs, "error");
                return;
            }

            // 只要解析到有效的工具调用就派发，不再严格依赖 finish_reason。
            // 部分端点在返回 tool_calls 时 finish_reason 为 stop/空/function_call，
            // 旧逻辑因 toolMode 未置位而漏派发，表现为 AI 说"我现在就调用"却什么都没执行。
            if (hasValidToolCall(pending)) {
                // 组装 assistant 工具调用消息
                JsonObject asst = new JsonObject();
                asst.addProperty("role", "assistant");
                asst.addProperty("content", content.length() == 0 ? null : content.toString());
                JsonArray tcs = new JsonArray();
                List<Integer> idxs = new ArrayList<>(pending.keySet());
                idxs.sort(Comparator.naturalOrder());
                for (int idx : idxs) {
                    ToolCallDelta d = pending.get(idx);
                    JsonObject tc = new JsonObject();
                    tc.addProperty("id", d.id == null ? ("call_" + idx) : d.id);
                    tc.addProperty("type", d.type == null ? "function" : d.type);
                    JsonObject fn = new JsonObject();
                    fn.addProperty("name", d.name);
                    fn.addProperty("arguments", d.arguments == null ? "{}" : d.arguments);
                    tc.add("function", fn);
                    tcs.add(tc);
                }
                asst.add("tool_calls", tcs);
                messages.add(asst);

                for (int idx : idxs) {
                    if (session.closed) break;
                    ToolCallDelta d = pending.get(idx);
                    final String name = d.name == null ? "" : d.name;
                    if (name.isEmpty()) continue;
                    final boolean isImageTool = isImageToolName(name);
                    final String rawArg = d.arguments == null || d.arguments.isEmpty() ? "{}" : d.arguments.trim();

                    // 【修复·占位前置】只要识别到是生图工具，立刻发 image_progress 让 UI 建占位卡片。
                    // 绝不能等参数解析成功才发——长中文 prompt 的 JSON 一旦解析失败会走 argsBroken 的
                    // continue，占位就永远发不出去（用户看到的"没有任何占位图"）。比例从原始串宽松提取。
                    // 占位只发一次：分步绘制每个工具调用都会进到这里，
                    // 若每步都发 8% 会把上一步已推进的真实进度打回起点。
                    if (isImageTool && !session.imagePlaceholderSent) {
                        Models.Evt prog = new Models.Evt();
                        prog.type = "image_progress";
                        prog.name = "generate_image";
                        prog.percent = 8;
                        String rr = lenientStringField(rawArg, "ratio");
                        if (rr != null && !rr.isEmpty()) prog.ratio = rr;
                        session.imagePlaceholderSent = true;
                        evt(prog, l);
                    }

                    // 【修复·通用宽松解析】模型常把长中文 prompt / 命令 / 文件内容里的引号、
                    // 换行直接写进 JSON，甚至包 ```json 围栏或补说明文字，严格 JsonParser 会抛异常
                    // → 旧逻辑直接判 argsBroken、工具"说调用却没执行"。这里统一走多级宽松解析，
                    // 覆盖所有工具（不只生图），实在修不了才走下面的 argsBroken 重试兜底。
                    JsonObject argsObj = parseToolArguments(rawArg);
                    boolean argsBroken = (argsObj == null);
                    if (argsObj == null) argsObj = new JsonObject();
                    // 【修复·宽松容错】生图参数：模型常把长中文 prompt 里的引号/换行写进 JSON 导致解析失败。
                    // 不再直接判 broken 反复重试（既无占位又拖到轮次耗尽报"抱歉"），而是正则提取
                    // prompt/ratio 后继续执行生图，让生图真正跑起来。
                    if (argsBroken && isImageTool) {
                        String p = lenientStringField(rawArg, "prompt");
                        if (p == null || p.isEmpty()) p = lenientStringField(rawArg, "text");
                        if (p != null && !p.isEmpty()) {
                            argsObj.addProperty("prompt", p);
                            String rr = lenientStringField(rawArg, "ratio");
                            if (rr != null && !rr.isEmpty()) argsObj.addProperty("ratio", rr);
                            argsBroken = false;
                        }
                    }
                    // 参数不是合法 JSON：回写明确错误让模型纠正重试，而不是拿空 {} 静默执行导致"调用了却没效果"
                    if (argsBroken) {
                        // 这是可恢复的中间状态（发完即 continue 让模型重试，任务并未失败），
                        // 绝不能发成 error 终态：否则 UI 会 finishAssistant("error") 弹"暂时无法响应"，
                        // 而后台其实还在继续重试——正是用户看到的"报错但仍在干活"。
                        // 改为 notice 非终态事件：UI 只弹一个不打断流程的轻提示，不停止处理态。
                        Models.Evt pe = new Models.Evt();
                        pe.type = "notice";
                        pe.msg = "工具 " + name + " 参数格式错误，正在自动重试";
                        evt(pe, l);
                        JsonObject badArgsMsg = new JsonObject();
                        badArgsMsg.addProperty("role", "tool");
                        badArgsMsg.addProperty("tool_call_id", d.id == null ? ("call_" + idx) : d.id);
                        JsonObject bad = new JsonObject();
                        bad.addProperty("ok", false);
                        bad.addProperty("error", "arguments 不是合法的 JSON 对象，请重新输出该工具调用，确保 arguments 为完整 JSON。原始内容：" +
                                (d.arguments == null ? "" : d.arguments.substring(0, Math.min(500, d.arguments.length()))));
                        badArgsMsg.addProperty("content", bad.toString());
                        messages.add(badArgsMsg);
                        continue;
                    }
                    // 隐藏标题工具：从 AI 返回的工具参数 title 取 8 字标题，改名会话，不展示不落段
                    if ("generate_title".equals(name)) {
                        String t = argsObj.has("title") ? argsObj.get("title").getAsString() : "";
                        String title = cleanTitle(t);
                        if (title != null) {
                            try {
                                LocalStore.get(c).renameConversation(session.convId, title);
                            } catch (Exception ignored) {
                            }
                        }
                        JsonObject titleToolMsg = new JsonObject();
                        titleToolMsg.addProperty("role", "tool");
                        titleToolMsg.addProperty("tool_call_id", d.id == null ? ("call_" + idx) : d.id);
                        titleToolMsg.addProperty("content", "{\"ok\":true,\"summary\":\"标题已设置\"}");
                        messages.add(titleToolMsg);
                        continue;
                    }
                    // 【修复·异常隔离】单个工具执行抛异常不得冒泡到 loop 外层 catch——
                    // 那会触发 fail() 发 error 终态，令 UI finishAssistant("error") 弹"抱歉"，
                    // 即便此刻生图占位卡片正在显示也会被终态覆盖。异常一律转成该工具的失败结果，
                    // 交给模型继续下一轮，回合本身不终结。
                    LocalTools.Result res;
                    // 本地生图（local_image）会调用推理模型生成 SVG：注入重试提示回调，
                    // 把"接口报错、5 秒后重试第 N/5 次"以 notice 轻提示送到聊天界面，不打断处理态。
                    final boolean localSvgTool = "local_image".equals(name) || "draw_image".equals(name)
                            || "本地生图".equals(name);
                    if (localSvgTool) {
                        LocalImageGenerator.setRetryNotifier((attempt, max, reason) -> {
                            Models.Evt ne = new Models.Evt();
                            ne.type = "notice";
                            ne.msg = "本地生图接口报错，5 秒后自动重试（第 " + attempt + "/" + max + " 次）";
                            evt(ne, l);
                        });
                    }
                    try {
                        if (McpBridge.isMcpTool(name)) {
                            // MCP 远端工具：名称形如 mcp_{serverId}_{toolName}，经 McpBridge 桥接到远端执行
                            res = McpBridge.execute(c, name, argsObj);
                        } else if ("parallel_execute".equals(name)) {
                            // 功能3-多 Agent 子任务并行拆分：不占主工具循环，子任务各自独立会话执行
                            JsonArray subs = argsObj.has("subtasks") && argsObj.get("subtasks").isJsonArray()
                                    ? argsObj.getAsJsonArray("subtasks") : new JsonArray();
                            int maxPar = 3;
                            try {
                                if (argsObj.has("max_parallel")) maxPar = argsObj.get("max_parallel").getAsInt();
                            } catch (Exception ignored) {
                            }
                            String plSummary = TaskPlanner.runParallel(c, session.convId, endpoint, key, model, subs, maxPar);
                            res = new LocalTools.Result();
                            res.ok = true;
                            res.summary = "并行子任务执行完成（共 " + subs.size() + " 个）";
                            res.data.put("results", plSummary);
                        } else {
                            res = LocalTools.execute(c, session.convId, name, argsObj);
                        }
                    } catch (Throwable tex) {
                        res = new LocalTools.Result();
                        res.ok = false;
                        String em = tex.getMessage() == null ? tex.getClass().getSimpleName() : tex.getMessage();
                        res.summary = "工具 " + name + " 执行异常：" + em;
                        res.error = res.summary;
                    }
                    boolean ok = res != null && res.ok;

                    // 【本地生图·推理模型 API 重试耗尽】调用推理模型生成 SVG 的接口报错，
                    // 本地已自动重试 5 次（每次间隔 5 秒）仍失败：直接以 error 终态输出「原报错」
                    // （红色 errorTag + 落库），不再把失败回写给模型让它继续瞎编。
                    if (res != null && res.data != null && Boolean.TRUE.equals(res.data.get("fatal"))) {
                        String fatalMsg = String.valueOf(res.data.get("fatal_msg"));
                        if (fatalMsg == null || fatalMsg.isEmpty() || "null".equals(fatalMsg))
                            fatalMsg = "本地生图失败（推理模型接口报错，已重试 5 次）";
                        evt(err(fatalMsg), l);
                        finishEnd(session, c, fatalMsg, toolSegs, "error");
                        done(l);
                        return;
                    }

                    Models.Seg seg = new Models.Seg();
                    seg.type = "tool";
                    // 生图类工具统一用 generate_image 作为展示名，复用图片卡片渲染与进度占位
                    seg.name = isImageTool ? "generate_image" : name;
                    seg.success = ok;
                    seg.summary = res != null ? res.summary : "";
                    seg.path = res != null ? res.path : null;
                    seg.action = res != null ? res.action : null;
                    if (isImageTool) {
                        String ratioV = lenientStringField(rawArg, "ratio");
                        if (ratioV == null || ratioV.isEmpty()) {
                            try { if (argsObj.has("ratio")) ratioV = argsObj.get("ratio").getAsString(); } catch (Throwable ignored) {}
                        }
                        if (ratioV != null && !ratioV.isEmpty()) seg.ratio = ratioV;
                    }

                    // 【真实进度】分步绘图每一步的工具返回都带 progress(0-100)，
                    // 在 tool 结果事件之前推出，让 UI 先把进度条推到新值再决定显示成品卡片。
                    if (isImageTool && res != null && res.data != null) {
                        Object pv = res.data.get("progress");
                        if (pv != null) {
                            try {
                                int pp = Integer.parseInt(String.valueOf(pv));
                                Models.Evt pe = new Models.Evt();
                                pe.type = "image_progress";
                                pe.name = "generate_image";
                                pe.percent = pp;
                                if (seg.ratio != null && !seg.ratio.isEmpty()) pe.ratio = seg.ratio;
                                evt(pe, l);
                            } catch (Throwable ignored) {
                            }
                        }
                    }

                    Models.Evt ev = new Models.Evt();
                    ev.type = "tool";
                    ev.name = isImageTool ? "generate_image" : name;
                    ev.success = ok;
                    ev.summary = seg.summary;
                    ev.path = seg.path;
                    ev.action = seg.action;
                    ev.ratio = seg.ratio;
                    // 分步绘图的中间步骤（建画布 / 逐层绘制）只推真实进度，不推 tool 段：
                    // 否则 appendTool 每次都走 renderSegs -> removeAllViews 重建占位卡片，
                    // 彩色流光与白色扫光每步都被打断（正是"占位有文本但没动画"的体验）。
                    // 工具结果仍照常回写 messages 给模型继续推理，只是 UI 不展示中间步骤。
                    boolean intermediateDraw = "image_canvas".equals(name) || "image_draw".equals(name);
                    if (!intermediateDraw) {
                        evt(ev, l);
                        toolSegs.add(seg);
                    }

                    JsonObject toolMsg = new JsonObject();
                    toolMsg.addProperty("role", "tool");
                    toolMsg.addProperty("tool_call_id", d.id == null ? ("call_" + idx) : d.id);
                    JsonObject toolContent = new JsonObject();
                    toolContent.addProperty("ok", ok);
                    toolContent.addProperty("summary", seg.summary == null ? "" : seg.summary);
                    if (seg.path != null) toolContent.addProperty("path", seg.path);
                    if (seg.action != null) toolContent.addProperty("action", seg.action);
                    if (!ok) toolContent.addProperty("error", res == null ? "执行失败" : res.error);
                    // 回传工具真实输出数据（shell stdout、文件内容、目录列表、网络正文等），
                    // 防止模型只看到 summary 固定文案而拿不到执行结果
                    if (res != null && res.data != null && !res.data.isEmpty()) {
                        JsonObject real = new JsonObject();
                        for (Map.Entry<String, Object> en : res.data.entrySet()) {
                            String s = en.getValue() == null ? "" : String.valueOf(en.getValue());
                            if (s.length() > 12000) s = s.substring(0, 12000) + "\n…(输出过长已截断)";
                            real.addProperty(en.getKey(), s);
                        }
                        toolContent.add("data", real);
                    }
                    toolMsg.addProperty("content", toolContent.toString());
                    messages.add(toolMsg);
                }
                round++;
                continue;
            }

            // 正常结束
            finishEnd(session, c, content.toString(), toolSegs, "done");
            // 任务完成提醒：受"任务完成后通知"开关控制（取会话标题，不含括号）
            try {
                if (com.shuochen.util.Config.isNotifyTaskDone(c)) {
                    String convTitle = LocalStore.get(c).getConversationTitle(session.convId);
                    Notifier.notifyTaskDone(c, convTitle);
                }
            } catch (Exception ignored) {
            }
            // 记录 token 用量统计（数据统计页）
            try {
                int inputTok = session.usedTokens;
                int outputTok = estTokens(content.toString());
                int reasonTok = 0;
                if (session.curReasoning != null) reasonTok = estTokens(session.curReasoning.toString());
                long dur = Math.max(0, System.currentTimeMillis() - session.startedAt);
                LocalStore.get(c).recordTokenUsage(session.convId, inputTok, outputTok, reasonTok, dur);
            } catch (Exception ignored) {
            }
            Models.Evt doneEv = new Models.Evt();
            doneEv.type = "done";
            doneEv.pointsCost = 0;
            doneEv.tokenUsed = session.usedTokens + estTokens(content.toString());
            evt(doneEv, l);
            done(l);
            saved = true;
            return;
        }
        if (!saved) {
            finishEnd(session, c, session.curBuf == null ? "" : session.curBuf.toString(),
                    toolSegs, "interrupted");
            done(l);
        }
    }

    // ---------- 工具函数 ----------

    /** 按发送的 messages 估算上下文 tokens 并刷新会话级 usedTokens。 */
    private static void updateUsage(SessionImpl session, List<JsonObject> messages) {
        int t = 0;
        for (JsonObject m : messages) t += estTokens(m);
        session.usedTokens = t;
    }

    /** 估算一段纯文本 tokens：英文约 4 字符/token，中文约 1 字/token。 */
    private static int estTokens(String s) {
        if (s == null || s.isEmpty()) return 0;
        int ascii = 0, non = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < 128) ascii++; else non++;
        }
        return ascii / 4 + non;
    }

    /** 估算一条消息的 token：英文约 4 字符/token，中文约 1 字/token。 */
    private static int estTokens(JsonObject m) {
        String s = (m.get("content") == null || m.get("content").isJsonNull())
                ? "" : m.get("content").toString();
        int ascii = 0, non = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < 128) ascii++; else non++;
        }
        return ascii / 4 + non + 8; // +8 近似 role 与消息头开销
    }

    private static JsonObject toApiMsg(Models.Msg m) {
        JsonObject msg = new JsonObject();
        msg.addProperty("role", m.role);
        if ("user".equals(m.role) && m.image != null && !m.image.isEmpty()) {
            JsonArray parts = new JsonArray();
            JsonObject p1 = new JsonObject();
            p1.addProperty("type", "text");
            p1.addProperty("text", m.content == null ? "" : m.content);
            parts.add(p1);
            JsonObject p2 = new JsonObject();
            p2.addProperty("type", "image_url");
            JsonObject u = new JsonObject();
            u.addProperty("url", m.image.startsWith("http") ? m.image : "data:image/png;base64," + m.image);
            p2.add("image_url", u);
            parts.add(p2);
            msg.add("content", parts);
        } else {
            msg.addProperty("content", m.content == null ? "" : m.content);
        }
        return msg;
    }

    // ==================== 视觉模型（可选） ====================

    /** 启用视觉模型时，把消息列表中的图片内容识别为文字描述并替换（不落库）。
     *  识别失败保留原图片消息，不阻塞主流程。 */
    private static void visionEnrich(Context c, List<JsonObject> messages) {
        if (!Config.isVisionEnabled(c)) return;
        final String base = Config.getVisionBase(c);
        final String model = Config.getVisionModel(c);
        final String key = Config.getVisionKey(c);
        if (base == null || base.trim().isEmpty() || model == null || model.trim().isEmpty()) return;
        for (JsonObject m : messages) {
            try {
                if (!"user".equals(m.get("role").getAsString())) continue;
                if (!(m.get("content") instanceof JsonArray)) continue;
                JsonArray parts = m.getAsJsonArray("content");
                String text = null;
                String imgUrl = null;
                for (JsonElement pe : parts) {
                    JsonObject p = pe.getAsJsonObject();
                    String type = p.has("type") ? p.get("type").getAsString() : "";
                    if ("text".equals(type)) {
                        text = p.has("text") ? p.get("text").getAsString() : "";
                    } else if ("image_url".equals(type)) {
                        JsonObject u = p.getAsJsonObject("image_url");
                        if (u != null && u.has("url")) imgUrl = u.get("url").getAsString();
                    }
                }
                if (imgUrl == null) continue;
                String desc = visionDescribe(c, base, key, model, text, imgUrl);
                if (desc == null) continue;
                StringBuilder sb = new StringBuilder();
                if (text != null && !text.isEmpty()) sb.append(text);
                sb.append("\n\n〔图片识别内容〕").append(desc.trim());
                m.addProperty("content", sb.toString());
            } catch (Exception ignored) {
            }
        }
    }

    private static String visionDescribe(Context c, String base, String key, String model, String text, String imgUrl) {
        try {
            String url = base.trim();
            if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
            if (!url.endsWith("/chat/completions")) url += "/chat/completions";
            JsonObject body = new JsonObject();
            body.addProperty("model", model);
            JsonArray arr = new JsonArray();
            JsonObject msg = new JsonObject();
            msg.addProperty("role", "user");
            JsonArray parts = new JsonArray();
            JsonObject t = new JsonObject();
            t.addProperty("type", "text");
            t.addProperty("text", (text == null || text.isEmpty())
                    ? "请描述这张图片的内容，尽量详细准确，供后续模型参考。"
                    : text);
            parts.add(t);
            JsonObject im = new JsonObject();
            im.addProperty("type", "image_url");
            JsonObject u = new JsonObject();
            u.addProperty("url", imgUrl);
            im.add("image_url", u);
            parts.add(im);
            msg.add("content", parts);
            arr.add(msg);
            body.add("messages", arr);
            body.addProperty("stream", false);
            Config.applyAdvanced(c, body, "vision");
            Request.Builder rb = new Request.Builder()
                    .url(url)
                    .post(RequestBody.create(JSON, body.toString()));
            if (key != null && !key.trim().isEmpty()) rb.header("Authorization", "Bearer " + key.trim());
            try (Response resp = HTTP.newCall(rb.build()).execute()) {
                String s = resp.body() != null ? resp.body().string() : "";
                if (!resp.isSuccessful()) return null;
                JsonObject o = JsonParser.parseString(s).getAsJsonObject();
                if (!o.has("choices") || o.getAsJsonArray("choices").size() == 0) return null;
                JsonObject message = o.getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message");
                JsonElement contentEl = message == null ? null : message.get("content");
                if (contentEl == null || contentEl.isJsonNull()) return null;
                return contentEl.getAsString();
            }
        } catch (Exception e) {
            return null;
        }
    }


    /** 首次对话注入的隐藏标题工具：AI 以工具参数（title）返回 8 字标题，不落 UI、不占消息段 */
    private static JsonObject titleTool() {
        JsonObject fn = new JsonObject();
        fn.addProperty("type", "function");
        JsonObject f = new JsonObject();
        f.addProperty("name", "generate_title");
        f.addProperty("description", "为本次对话生成一个八个字的标题（8 个汉字以内，不含标点符号）。仅当对话刚刚开始、需要设定标题时调用一次，不要修改已有标题。");
        JsonObject params = new JsonObject();
        params.addProperty("type", "object");
        JsonObject props = new JsonObject();
        JsonObject title = new JsonObject();
        title.addProperty("type", "string");
        title.addProperty("description", "八个字以内的对话标题");
        props.add("title", title);
        params.add("properties", props);
        JsonArray req = new JsonArray();
        req.add("title");
        params.add("required", req);
        f.add("parameters", params);
        fn.add("function", f);
        return fn;
    }

    /** 清洗标题：去首尾引号/空白/括号，最多保留 8 个字符 */
    private static String cleanTitle(String raw) {
        if (raw == null) return null;
        String t = raw.replaceFirst("^[\\s\"“”'‘’\\[\\]【】{}()（）]+", "")
                      .replaceFirst("[\\s\"“”'‘’\\[\\]【】{}()（）]+$", "")
                      .trim();
        if (t.isEmpty()) return null;
        int[] cps = t.codePoints().limit(8).toArray();
        return new String(cps, 0, cps.length);
    }

    private static JsonArray loadTools(Context c) {
        JsonArray arr = new JsonArray();
        try {
            byte[] buf;
            try (java.io.InputStream in = c.getResources().openRawResource(com.shuochen.R.raw.tools)) {
                buf = new byte[in.available()];
                int off = 0;
                while (off < buf.length) {
                    int n = in.read(buf, off, buf.length - off);
                    if (n < 0) break;
                    off += n;
                }
            }
            JsonElement e = JsonParser.parseString(new String(buf, 0, buf.length, java.nio.charset.StandardCharsets.UTF_8));
            if (e.isJsonArray()) arr = e.getAsJsonArray();
        } catch (Exception ignored) {
        }
        // 过滤用户禁用的本地工具（工具管理页关闭的条目不再注入给模型）
        // 同时：生图模型未启用时，不把云端生图工具 generate_image 注入给模型，
        // 避免模型看到并尝试调用一个当前不可用的工具（此时仅保留本地生图 local_image）。
        try {
            boolean imageEnabled = com.shuochen.util.Config.isImageEnabled(c);
            JsonArray kept = new JsonArray();
            for (JsonElement te : arr) {
                if (!te.isJsonObject()) continue;
                String name = te.getAsJsonObject().has("function")
                        && te.getAsJsonObject().get("function").isJsonObject()
                        ? (te.getAsJsonObject().getAsJsonObject("function").has("name")
                        ? te.getAsJsonObject().getAsJsonObject("function").get("name").getAsString() : "")
                        : "";
                if (!imageEnabled && "generate_image".equals(name)) continue;
                if (!com.shuochen.util.Config.isToolDisabled(c, name)) kept.add(te);
            }
            arr = kept;
        } catch (Exception ignored) {
        }
        // 合并启用中的 MCP server 工具：工具名加 "mcp_{serverId}_" 前缀，
        // 描述标注来源服务，参数按 OpenAI function 格式重映射。
        try {
            java.util.List<com.shuochen.util.McpStore.Server> servers = com.shuochen.util.McpStore.enabledList(c);
            for (com.shuochen.util.McpStore.Server s : servers) {
                try {
                    JsonElement e = JsonParser.parseString(s.toolsJson == null ? "[]" : s.toolsJson);
                    if (!e.isJsonArray()) continue;
                    for (JsonElement te : e.getAsJsonArray()) {
                        if (!te.isJsonObject()) continue;
                        JsonObject t = te.getAsJsonObject();
                        String tn = t.has("name") ? t.get("name").getAsString() : "";
                        if (tn.isEmpty()) continue;
                        StringBuilder clean = new StringBuilder();
                        for (int i = 0; i < tn.length(); i++) {
                            char ch = tn.charAt(i);
                            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                                    || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-') {
                                clean.append(ch);
                            } else {
                                clean.append('_');
                            }
                        }
                        if (clean.toString().isEmpty()) continue;
                        JsonObject f = new JsonObject();
                        f.addProperty("type", "function");
                        JsonObject fn = new JsonObject();
                        fn.addProperty("name", "mcp_" + s.id + "_" + clean);
                        String desc = t.has("description") && !t.get("description").isJsonNull()
                                ? t.get("description").getAsString() : tn;
                        desc = desc + "\n\n[来自 MCP 服务：" + s.name + "（" + s.protocol + "）]";
                        fn.addProperty("description", desc);
                        JsonObject params = new JsonObject();
                        params.addProperty("type", "object");
                        if (t.has("input_schema") && t.get("input_schema").isJsonObject()) {
                            JsonObject schema = t.getAsJsonObject("input_schema");
                            if (schema.has("properties")) params.add("properties", schema.get("properties"));
                            if (schema.has("required")) params.add("required", schema.get("required"));
                        }
                        fn.add("parameters", params);
                        f.add("function", fn);
                        arr.add(f);
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return arr;
    }


    private static void finishEnd(SessionImpl session, Context c, String content,
                                  List<Models.Seg> toolSegs, String status) {
        if (session.aborted) {
            TaskRunService.stop(c != null ? c : session.app);
            return;               // 强终止：不落盘
        }
        TaskRunService.stop(c != null ? c : session.app); // 任务结束：停后台前台服务与唤醒锁
        synchronized (JOBS) {
            if (JOBS.get(session.convId) == session) JOBS.remove(session.convId, session);
        }
        saveAssistant(status == null ? null : c, session, content, toolSegs, status);
    }

    /** 组装消息段落 JSON：思考内容（reasoning 段优先）+ 工具段；无任何段时返回 null */
    private static JsonArray buildSegJson(SessionImpl session, List<Models.Seg> toolSegs) {
        JsonArray segArr = new JsonArray();
        String reason = session.curReasoning == null ? "" : session.curReasoning.toString();
        if (reason.length() > 0) {
            JsonObject r = new JsonObject();
            r.addProperty("type", "reasoning");
            r.addProperty("text", reason);
            segArr.add(r);
        }
        if (toolSegs != null) {
            for (Models.Seg s : toolSegs) {
                JsonObject o = new JsonObject();
                o.addProperty("type", "tool");
                o.addProperty("name", s.name);
                o.addProperty("success", s.success);
                o.addProperty("summary", s.summary == null ? "" : s.summary);
                if (s.path != null) o.addProperty("path", s.path);
                if (s.action != null) o.addProperty("action", s.action);
                if (s.ratio != null && !s.ratio.isEmpty()) o.addProperty("ratio", s.ratio);
                segArr.add(o);
            }
        }
        return segArr.size() == 0 ? null : segArr;
    }

    /** 写库：优先更新占位消息（msgId），否则新建；状态由调用方指定 */
    private static void saveAssistant(Context c, SessionImpl session, String content,
                                      List<Models.Seg> toolSegs, String status) {
        try {
            if (session.aborted) return;
            if (c == null) return;
            JsonArray segArr = buildSegJson(session, toolSegs);
            LocalStore st = LocalStore.get(c);
            long msgId = session.msgId;
            if (msgId <= 0) msgId = st.findRunningAssistant(session.convId);
            if (msgId > 0) {
                session.msgId = msgId;
                st.updateAssistantMessage(msgId,
                        content == null ? "" : content, segArr,
                        status == null ? "done" : status);
            } else {
                session.msgId = st.insertAssistantMessage(session.convId,
                        content == null ? "" : content, segArr,
                        status == null ? "done" : status);
            }
            // 跨端同步：AI 回复已落库，通知其它订阅端刷新会话列表与历史
            notifyDataChanged(session.convId);
            // 记忆库：对话正常结束后异步抽取值得长期记住的事实（失败静默，不影响主流程）
            if (status == null || "done".equals(status)) {
                try {
                    String lastUser = "";
                    List<Models.Msg> hs = st.listMessages(session.convId);
                    for (int i = hs.size() - 1; i >= 0; i--) {
                        Models.Msg hm = hs.get(i);
                        if (hm != null && "user".equals(hm.role) && hm.content != null) {
                            lastUser = hm.content; break;
                        }
                    }
                    String base = com.shuochen.util.Config.getActiveBase(c);
                    String key = com.shuochen.util.Config.getActiveKey(c);
                    String model = com.shuochen.util.Config.getModel(c);
                    String url = base == null ? "" : base.trim();
                    if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
                    if (!url.endsWith("/chat/completions")) url = url + "/chat/completions";
                    MemoryEngine.autoExtractAsync(c, session.convId, lastUser,
                            content == null ? "" : content, url, key, model);
                } catch (Throwable ignored) { }
            }
        } catch (Exception ignored) {
        }
    }

    private static String readErrBody(Response resp) {
        try {
            if (resp.body() == null) return "";
            String s = resp.body().string();
            if (s.length() > 400) s = s.substring(0, 400);
            try {
                JsonObject o = JsonParser.parseString(s).getAsJsonObject();
                if (o.has("error")) return o.get("error").toString();
            } catch (Exception ignored) {
            }
            return s;
        } catch (Exception e) {
            return "";
        }
    }

    private static Models.Evt err(String msg) {
        Models.Evt ev = new Models.Evt();
        ev.type = "error";
        ev.msg = msg;
        return ev;
    }

    private static void evt(Models.Evt e, EngineListener l) {
        if (l == null) return;
        MAIN.post(() -> l.onEvent(e));
    }

    private static void done(EngineListener l) {
        if (l == null) return;
        MAIN.post(l::onDone);
    }

    private static void fail(EngineListener l, String msg) {
        evt(err(msg), l);
        done(l);
    }

    /**
     * 通过 GET {apiBase}/models 探测当前模型上下文窗口，命中后将结果写入
     * Config.setContextDetected（仅在用户未手动填写的槽位下生效）。
     * @param onDone 探测结束回调（主线程，无论成功失败都会调用）
     */
    public static void detectContextSize(final Context ctx, final Runnable onDone) {
        final String base = Config.getActiveBase(ctx);
        final String key = Config.getActiveKey(ctx);
        new Thread(() -> {
            try {
                String b = base == null ? "" : base;
                if (b.endsWith("/chat/completions")) {
                    b = b.substring(0, b.length() - "/chat/completions".length());
                }
                while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
                if (!b.toLowerCase().startsWith("http")) return;

                Request.Builder rb = new Request.Builder().url(b + "/models").get();
                if (key != null && !key.isEmpty()) rb.header("Authorization", "Bearer " + key);
                try (Response resp = HTTP.newCall(rb.build()).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) return;
                    String text = resp.body().string();
                    JsonObject root = JsonParser.parseString(text).getAsJsonObject();
                    if (!root.has("data") || !root.get("data").isJsonArray()) return;

                    String want = Config.getModel(ctx).toLowerCase();
                    for (JsonElement e : root.getAsJsonArray("data")) {
                        if (e == null || !e.isJsonObject()) continue;
                        JsonObject mo = e.getAsJsonObject();
                        String id = mo.has("id") && !mo.get("id").isJsonNull()
                                ? mo.get("id").getAsString().toLowerCase() : "";
                        if (want.isEmpty() || !id.contains(want)) continue;
                        int size = readCtxField(mo);
                        if (size <= 0) continue;
                        Config.setContextDetected(ctx, size);
                        break;
                    }
                }
            } catch (Exception ignored) {
                // 探测失败静默，回落模型名识别
            }
            if (onDone != null) {
                MAIN.post(onDone);
            }
        }).start();
    }

    /** 从 /models 返回的单个模型对象中读取常见上下文窗口字段 */
    private static int readCtxField(JsonObject mo) {
        String[] keys = {"context_window", "context_length", "max_context", "max_context_window", "max_tokens", "context"};
        for (String k : keys) {
            if (mo.has(k) && !mo.get(k).isJsonNull()) {
                try {
                    int v = mo.get(k).getAsInt();
                    if (v > 1000) return v; // 过滤明显异常值
                } catch (Exception ignored) {
                }
            }
        }
        return 0;
    }
}