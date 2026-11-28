package com.shuochen.local;

import android.content.Context;
import android.content.Intent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.api.Models;
import com.shuochen.util.Config;
import com.shuochen.util.QqBotStore;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * QQ 官方机器人对接（OpenAPI v2 + WebSocket 网关）。
 *
 * 流程与官方文档一致：
 *   1) POST https://bots.qq.com/app/getAppAccessToken  用 AppID + AppSecret 换 access_token（默认 7200 秒）
 *   2) GET  https://api.sgroup.qq.com/gateway          取 wss 网关地址，Header: Authorization: QQBot {token}
 *   3) 连接网关 → 收 op=10 Hello（heartbeat_interval）→ 发 op=2 Identify(intents=1<<25)
 *   4) op=0 事件：C2C_MESSAGE_CREATE（单聊）/ GROUP_AT_MESSAGE_CREATE（群@）/ GROUP_MESSAGE_CREATE（群全量）
 *   5) 回复：POST /v2/users/{openid}/messages 或 /v2/groups/{group_openid}/messages
 *
 * 回复内容由当前配置的模型（设置页的接口地址/密钥/模型）生成，上下文按会话隔离。
 * 说明：官方开放平台允许第三方自建应用直接接入，AppID / AppSecret 即接入票据，不依赖任何预设服务商列表。
 */
public final class QqBot {

    public static final String TOKEN_URL = "https://bots.qq.com/app/getAppAccessToken";
    public static final String API_BASE = "https://api.sgroup.qq.com";
    public static final String SANDBOX_BASE = "https://sandbox.api.sgroup.qq.com";
    /** 当前生效的接口域名：沙箱 / 正式 */
    private static volatile String API = API_BASE;
    /** GROUP_AND_C2C_EVENT：单聊消息 + 群 @ 消息 */
    public static final int INTENTS_GROUP_AND_C2C = 1 << 25;

    public static final String ST_IDLE = "idle";
    public static final String ST_CONNECTING = "connecting";
    public static final String ST_ONLINE = "online";
    public static final String ST_ERROR = "error";

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .build();

    private static volatile boolean running = false;
    /** 连接代次：每次 stop/start 自增，用于丢弃上一代连接的迟到回调 */
    private static volatile int gen = 0;
    private static volatile String state = ST_IDLE;
    private static volatile String detail = "";
    private static volatile String botName = "";

    private static volatile String accessToken = "";
    private static volatile long tokenExpireAt = 0L;
    private static volatile WebSocket socket;
    private static volatile int seq = 0;
    private static volatile int reconnectAttempt = 0;

    private static ExecutorService pool;
    private static ExecutorService msgPool;
    private static ScheduledExecutorService heartbeat;

    private static final Map<String, Deque<JsonObject>> CONTEXTS = new HashMap<>();
    private static final Set<String> SEEN = new LinkedHashSet<>();
    private static final int MAX_SEEN = 300;

    private QqBot() {}

    public static String state() { return state; }

    public static String detail() { return detail; }

    public static String botName() { return botName; }

    public static boolean isRunning() { return running; }

    /** 建立连接（幂等）。调用方需保证已启用且参数完整。 */
    public static void start(final Context c) {
        if (running) return;
        final Context app = c.getApplicationContext();
        if (!QqBotStore.isConfigured(app)) {
            setState(ST_ERROR, "缺少 AppID 或 AppSecret");
            return;
        }
        running = true;
        reconnectAttempt = 0;
        final int myGen = ++gen;
        // 参数可能已变：清掉旧凭证，强制用最新 AppID/AppSecret 重新换取
        accessToken = "";
        tokenExpireAt = 0L;
        API = QqBotStore.isSandbox(app) ? SANDBOX_BASE : API_BASE;
        setState(ST_CONNECTING, QqBotStore.isSandbox(app) ? "正在获取访问凭证（沙箱）" : "正在获取访问凭证");
        executor().submit(() -> connect(app, myGen));
    }

    /** 主动断开（关闭开关或服务销毁时调用）。 */
    public static void stop(Context c) {
        running = false;
        gen++;
        accessToken = "";
        tokenExpireAt = 0L;
        ExecutorService p = pool;
        if (p != null) { try { p.shutdownNow(); } catch (Throwable ignored) { } }
        stopHeartbeat();
        WebSocket ws = socket;
        socket = null;
        if (ws != null) {
            try { ws.close(1000, "client stop"); } catch (Exception ignored) { }
        }
        seq = 0;
        botName = "";
        setState(ST_IDLE, "");
    }

    private static synchronized ExecutorService executor() {
        if (pool == null || pool.isShutdown()) {
            pool = Executors.newSingleThreadExecutor();
        }
        return pool;
    }

    /** 消息处理单独一个线程池，避免模型调用阻塞连接与重连调度 */
    private static synchronized ExecutorService msgExecutor() {
        if (msgPool == null || msgPool.isShutdown()) {
            msgPool = Executors.newSingleThreadExecutor();
        }
        return msgPool;
    }

    private static void setState(String s, String d) {
        state = s;
        detail = d == null ? "" : d;
    }

    // ==================== 连接流程 ====================

    private static void connect(Context app, int myGen) {
        if (!running || myGen != gen) return;
        try {
            String token = ensureToken(app, myGen);
            if (myGen != gen) return;
            if (token == null || token.isEmpty()) {
                setState(ST_ERROR, "无法获取 access_token，请检查 AppID 与 AppSecret");
                running = false;
                return;
            }
            String gateway = fetchGateway(token);
            if (myGen != gen) return;
            if (gateway == null || gateway.isEmpty()) {
                setState(ST_ERROR, "无法获取网关地址，请确认机器人已上线");
                running = false;
                return;
            }
            if (!running || myGen != gen) return;
            setState(ST_CONNECTING, "正在连接 QQ 网关");
            Request req = new Request.Builder().url(gateway).build();
            if (myGen != gen) return;
            socket = HTTP.newWebSocket(req, new SocketListener(app, gateway, myGen));
        } catch (Throwable e) {
            if (myGen != gen) return;
            setState(ST_ERROR, "连接失败：" + shortMsg(e));
            scheduleReconnect(app, myGen);
        }
    }

    private static String ensureToken(Context app, int myGen) {
        if (myGen != gen) return null;
        long now = System.currentTimeMillis();
        if (accessToken != null && !accessToken.isEmpty() && now < tokenExpireAt) return accessToken;
        String appId = QqBotStore.getAppId(app);
        String secret = QqBotStore.getSecret(app);
        if (appId.isEmpty() || secret.isEmpty()) return null;
        JsonObject body = new JsonObject();
        body.addProperty("appId", appId);
        body.addProperty("clientSecret", secret);
        Request req = new Request.Builder()
                .url(TOKEN_URL)
                .post(RequestBody.create(JSON, body.toString()))
                .build();
        try (Response resp = HTTP.newCall(req).execute()) {
            String text = resp.body() == null ? "" : resp.body().string();
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            if (o.has("access_token") && !o.get("access_token").isJsonNull()) {
                if (myGen != gen) return null;
                accessToken = o.get("access_token").getAsString();
                long expires = 7200L;
                if (o.has("expires_in") && !o.get("expires_in").isJsonNull()) {
                    try { expires = Long.parseLong(o.get("expires_in").getAsString()); } catch (Exception ignored) { }
                }
                tokenExpireAt = System.currentTimeMillis() + Math.max(60L, expires - 60L) * 1000L;
                return accessToken;
            }
            setState(ST_ERROR, describeTokenError(text));
            return null;
        } catch (Throwable e) {
            setState(ST_ERROR, "获取凭证失败：" + shortMsg(e));
            return null;
        }
    }

    private static String describeTokenError(String text) {
        try {
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            int code = o.has("code") ? o.get("code").getAsInt() : 0;
            String msg = o.has("message") ? o.get("message").getAsString() : "";
            switch (code) {
                case 100007: return "AppID 无效或机器人状态异常（" + msg + "）";
                case 100016: return "AppID 或 AppSecret 不正确（" + msg + "）";
                case 10004: return "AppID 对应的机器人不存在（" + msg + "）";
                case 100001: return "请求过于频繁，请稍后再试";
                default: return "获取凭证失败：" + (msg.isEmpty() ? text : msg);
            }
        } catch (Exception e) {
            return "获取凭证失败";
        }
    }

    private static String fetchGateway(String token) {
        Request req = new Request.Builder()
                .url(API + "/gateway")
                .header("Authorization", "QQBot " + token)
                .build();
        try (Response resp = HTTP.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) return null;
            JsonObject o = JsonParser.parseString(resp.body().string()).getAsJsonObject();
            return o.has("url") && !o.get("url").isJsonNull() ? o.get("url").getAsString() : null;
        } catch (Throwable e) {
            return null;
        }
    }

    private static void scheduleReconnect(final Context app, final int myGen) {
        if (!running || myGen != gen) return;
        reconnectAttempt++;
        final long delay = Math.min(60L, 3L * reconnectAttempt);
        setState(ST_CONNECTING, "连接断开，" + delay + " 秒后重试");
        executor().submit(() -> {
            try { Thread.sleep(delay * 1000L); } catch (InterruptedException ignored) { }
            if (running && myGen == gen && socket == null) connect(app, myGen);
        });
    }

    // ==================== WebSocket ====================

    private static final class SocketListener extends WebSocketListener {
        private final Context app;
        private final String gateway;
        private final int myGen;

        SocketListener(Context app, String gateway, int myGen) {
            this.app = app;
            this.gateway = gateway;
            this.myGen = myGen;
        }

        @Override public void onOpen(WebSocket webSocket, Response response) {
            if (myGen != gen) { try { webSocket.close(1000, "stale"); } catch (Exception ignored) { } return; }
            setState(ST_CONNECTING, "已连接网关，等待鉴权");
        }

        @Override public void onMessage(WebSocket webSocket, String text) {
            if (myGen != gen) return;
            try {
                JsonObject o = JsonParser.parseString(text).getAsJsonObject();
                if (o.has("s") && !o.get("s").isJsonNull()) {
                    try { seq = o.get("s").getAsInt(); } catch (Exception ignored) { }
                }
                int op = o.has("op") ? o.get("op").getAsInt() : -1;
                if (op == 10) {
                    long interval = 45000L;
                    if (o.has("d") && o.get("d").isJsonObject()) {
                        JsonObject d = o.getAsJsonObject("d");
                        if (d.has("heartbeat_interval")) interval = d.get("heartbeat_interval").getAsLong();
                    }
                    startHeartbeat(webSocket, interval);
                    identify(webSocket);
                } else if (op == 0) {
                    String t = o.has("t") && !o.get("t").isJsonNull() ? o.get("t").getAsString() : "";
                    JsonObject d = o.has("d") && o.get("d").isJsonObject() ? o.getAsJsonObject("d") : new JsonObject();
                    if ("READY".equals(t)) {
                        reconnectAttempt = 0;
                        if (d.has("user") && d.get("user").isJsonObject()) {
                            JsonObject u = d.getAsJsonObject("user");
                            botName = u.has("username") ? u.get("username").getAsString() : "";
                        }
                        setState(ST_ONLINE, botName.isEmpty() ? "已连接" : "已连接：" + botName);
                    } else {
                        handleEvent(app, t, d);
                    }
                } else if (op == 7) {
                    reconnect(app, myGen);
                } else if (op == 9) {
                    accessToken = "";
                    tokenExpireAt = 0L;
                    reconnect(app, myGen);
                }
            } catch (Throwable ignored) {
            }
        }

        @Override public void onFailure(WebSocket webSocket, Throwable t, Response response) {
            if (myGen != gen) return;
            if (socket == webSocket) socket = null;
            stopHeartbeat();
            if (!running) return;
            setState(ST_CONNECTING, "连接异常：" + shortMsg(t));
            scheduleReconnect(app, myGen);
            try { webSocket.cancel(); } catch (Exception ignored) { }
        }

        @Override public void onClosed(WebSocket webSocket, int code, String reason) {
            if (myGen != gen) return;
            if (socket == webSocket) socket = null;
            stopHeartbeat();
            if (!running) return;
            scheduleReconnect(app, myGen);
        }
    }

    private static void reconnect(Context app, int myGen) {
        if (myGen != gen) return;
        WebSocket ws = socket;
        socket = null;
        stopHeartbeat();
        if (ws != null) {
            try { ws.cancel(); } catch (Exception ignored) { }
        }
        scheduleReconnect(app, myGen);
    }

    private static void identify(WebSocket ws) {
        JsonObject d = new JsonObject();
        d.addProperty("token", "QQBot " + accessToken);
        d.addProperty("intents", INTENTS_GROUP_AND_C2C);
        JsonArray shard = new JsonArray();
        shard.add(0);
        shard.add(1);
        d.add("shard", shard);
        JsonObject props = new JsonObject();
        props.addProperty("$os", "android");
        props.addProperty("$browser", "StRCode");
        props.addProperty("$device", "phone");
        d.add("properties", props);
        JsonObject payload = new JsonObject();
        payload.addProperty("op", 2);
        payload.add("d", d);
        try { ws.send(payload.toString()); } catch (Exception ignored) { }
    }

    private static synchronized void startHeartbeat(final WebSocket ws, long interval) {
        stopHeartbeat();
        heartbeat = Executors.newSingleThreadScheduledExecutor();
        final long period = Math.max(5000L, interval);
        heartbeat.scheduleAtFixedRate(() -> {
            try {
                JsonObject p = new JsonObject();
                p.addProperty("op", 1);
                if (seq > 0) p.addProperty("d", seq); else p.add("d", com.google.gson.JsonNull.INSTANCE);
                ws.send(p.toString());
            } catch (Exception ignored) {
            }
        }, period, period, TimeUnit.MILLISECONDS);
    }

    private static synchronized void stopHeartbeat() {
        if (heartbeat != null) {
            try { heartbeat.shutdownNow(); } catch (Exception ignored) { }
            heartbeat = null;
        }
    }

    // ==================== 事件处理 ====================

    private static void handleEvent(final Context app, String type, JsonObject d) {
        if (type == null || type.isEmpty()) return;
        if (!"C2C_MESSAGE_CREATE".equals(type)
                && !"GROUP_AT_MESSAGE_CREATE".equals(type)
                && !"GROUP_MESSAGE_CREATE".equals(type)) return;

        final String msgId = d.has("id") && !d.get("id").isJsonNull() ? d.get("id").getAsString() : "";
        String content = d.has("content") && !d.get("content").isJsonNull() ? d.get("content").getAsString().trim() : "";
        if (msgId.isEmpty() || content.isEmpty()) return;
        if (!markSeen(msgId)) return;

        String groupOpenid = d.has("group_openid") && !d.get("group_openid").isJsonNull()
                ? d.get("group_openid").getAsString() : "";
        String userOpenid = "";
        if (d.has("author") && d.get("author").isJsonObject()) {
            JsonObject a = d.getAsJsonObject("author");
            if (a.has("user_openid") && !a.get("user_openid").isJsonNull()) userOpenid = a.get("user_openid").getAsString();
            if (userOpenid.isEmpty() && a.has("member_openid") && !a.get("member_openid").isJsonNull()) {
                userOpenid = a.get("member_openid").getAsString();
            }
            if (userOpenid.isEmpty() && a.has("id") && !a.get("id").isJsonNull()) userOpenid = a.get("id").getAsString();
            if (a.has("bot") && !a.get("bot").isJsonNull() && a.get("bot").getAsBoolean()) return;
        }

        final boolean group = !groupOpenid.isEmpty();
        if (!group && userOpenid.isEmpty()) return;
        final String target = group ? groupOpenid : userOpenid;
        final String sessionKey = (group ? "group:" : "c2c:") + target;
        final String question = content;

        if (!Config.isConfigured(app)) {
            setState(ST_ERROR, "请先在设置页配置模型");
            return;
        }

        // 会话控制命令：/new 或 /reset 开新会话，/help 说明
        if (question.equalsIgnoreCase("/new") || question.equalsIgnoreCase("/reset")) {
            QqBotStore.clearConvId(app, sessionKey);
            msgExecutor().submit(() -> postReply(group, target, msgId, "已开始新会话，之前的上下文不再带入。", 1));
            return;
        }
        if (question.equalsIgnoreCase("/help")) {
            msgExecutor().submit(() -> postReply(group, target, msgId,
                    "可用命令：\n/new 开启新会话\n/help 查看说明\n\n其它消息走 App 内同一套对话引擎，可调用本地文件、Shell、MCP 等全部工具，回复实时分段推送。", 1));
            return;
        }

        msgExecutor().submit(() -> runLocalTurn(app, sessionKey, question, group, target, msgId));
    }

    private static synchronized boolean markSeen(String msgId) {
        if (SEEN.contains(msgId)) return false;
        SEEN.add(msgId);
        if (SEEN.size() > MAX_SEEN) {
            Iterator<String> it = SEEN.iterator();
            while (it.hasNext()) { it.next(); it.remove(); if (SEEN.size() <= MAX_SEEN - 50) break; }
        }
        return true;
    }

    // ==================== 模型回复 ====================

    /** 会话更新广播：QQ 后台跑完一轮后通知 App 界面刷新 */
    public static final String ACTION_TURN_DONE = "com.shuochen.QQBOT_TURN_DONE";

    /**
     * 把 QQ 消息接入 App 的完整对话链路，并边生成边推送：
     * 创建/复用本地会话 -> 写入用户消息 -> 走 LocalEngine 完整一轮（系统提示、工具调用、上下文压缩、落库）
     * -> 引擎每个流式增量事件立即按段落推到 QQ（同一 msg_id 递增 msg_seq）。
     */
    private static void runLocalTurn(Context app, String sessionKey, String question, boolean group, String target, String msgId) {
        final StreamSender out = new StreamSender(group, target, msgId);
        long convId;
        try {
            convId = QqBotStore.getConvId(app, sessionKey);
            String title = convId > 0 ? LocalStore.get(app).getConversationTitle(convId) : null;
            if (convId <= 0L || title == null) {
                convId = LocalStore.get(app).createConversation();
                LocalStore.get(app).renameConversation(convId, group ? "QQ群聊" : "QQ单聊");
                QqBotStore.setConvId(app, sessionKey, convId);
            }
        } catch (Throwable t) {
            setState(ST_ERROR, "创建会话失败：" + shortMsg(t));
            out.shutdown("创建会话失败：" + shortMsg(t));
            return;
        }

        if (LocalEngine.isRunning(convId)) {
            out.shutdown("上一条消息还在处理中，请稍后再发。");
            return;
        }

        try {
            LocalStore.get(app).addMessage(convId, "user", question, null, null);
        } catch (Throwable t) {
            setState(ST_ERROR, "写入消息失败：" + shortMsg(t));
            out.shutdown("写入消息失败：" + shortMsg(t));
            return;
        }

        // 首个 token 较慢时先给一条提示，避免用户以为没响应
        out.armThinkingNotice();

        final CountDownLatch latch = new CountDownLatch(1);
        final String[] err = new String[1];
        // 无人值守：没有 UI 点确认；高危命令默认拒绝，开启自动放行后直接执行，提问卡自动取首项
        LocalEngine.setAutoRun(convId, true);
        LocalEngine.setAutoAllow(convId, QqBotStore.isAutoAllow(app));
        try {
            LocalEngine.start(app, convId, new LocalEngine.EngineListener() {
                @Override public void onEvent(Models.Evt e) {
                    if (e == null) return;
                    if ("text".equals(e.type) && e.text != null) {
                        out.feed(e.text);
                    } else if ("tool".equals(e.type) && e.name != null) {
                        out.toolHint(e.name);
                    }
                }
                @Override public void onDone() { latch.countDown(); }
                @Override public void onError(String msg) { err[0] = msg; latch.countDown(); }
            });
            if (!latch.await(5, TimeUnit.MINUTES)) {
                LocalEngine.abort(convId);
                err[0] = "处理超时";
            }
        } catch (Throwable t) {
            err[0] = shortMsg(t);
        } finally {
            LocalEngine.setAutoRun(convId, false);
            LocalEngine.setAutoAllow(convId, false);
        }

        notifyUi(app, convId);
        if (err[0] != null && !err[0].isEmpty()) {
            out.shutdown("处理失败：" + err[0]);
        } else {
            out.shutdown(lastAssistant(app, convId));
        }
    }

    /** 取会话里最后一条非空助手回复 */
    private static String lastAssistant(Context app, long convId) {
        try {
            java.util.List<Models.Msg> list = LocalStore.get(app).listMessages(convId);
            for (int i = list.size() - 1; i >= 0; i--) {
                Models.Msg m = list.get(i);
                if (m != null && "assistant".equals(m.role) && m.content != null && !m.content.trim().isEmpty()) {
                    return m.content.trim();
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static void notifyUi(Context app, long convId) {
        try {
            Intent i = new Intent(ACTION_TURN_DONE);
            i.setPackage(app.getPackageName());
            i.putExtra("conv_id", convId);
            app.sendBroadcast(i);
        } catch (Throwable ignored) { }
    }

    private static String askModel(Context app, String sessionKey, String question) {
        String base = Config.getActiveBase(app);
        String key = Config.getActiveKey(app);
        String model = Config.getModel(app);
        if (base == null || base.trim().isEmpty() || model == null || model.trim().isEmpty()) return null;
        String url = base.trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (!url.endsWith("/chat/completions")) url = url + "/chat/completions";

        JsonArray messages = new JsonArray();
        JsonObject sys = new JsonObject();
        sys.addProperty("role", "system");
        String prompt = Config.getSystemPrompt(app);
        if (prompt == null || prompt.trim().isEmpty()) {
            prompt = "你是通过 QQ 与用户对话的 AI 助手，回答简洁、准确，避免冗长格式，控制在 500 字以内。";
        }
        sys.addProperty("content", prompt);
        messages.add(sys);

        Deque<JsonObject> history;
        synchronized (CONTEXTS) {
            history = CONTEXTS.get(sessionKey);
            if (history == null) {
                history = new ArrayDeque<>();
                CONTEXTS.put(sessionKey, history);
            }
            for (JsonObject m : history) messages.add(m.deepCopy());
        }
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", question);
        messages.add(user);

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("stream", false);
        body.add("messages", messages);

        Request.Builder rb = new Request.Builder().url(url).post(RequestBody.create(JSON, body.toString()));
        if (key != null && !key.trim().isEmpty()) rb.header("Authorization", "Bearer " + key.trim());
        String answer = null;
        try (Response resp = HTTP.newCall(rb.build()).execute()) {
            String text = resp.body() == null ? "" : resp.body().string();
            if (!resp.isSuccessful()) {
                setState(ST_ERROR, "模型接口错误 " + resp.code());
                return null;
            }
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            if (o.has("choices") && o.get("choices").isJsonArray() && o.getAsJsonArray("choices").size() > 0) {
                JsonObject choice = o.getAsJsonArray("choices").get(0).getAsJsonObject();
                if (choice.has("message") && choice.get("message").isJsonObject()) {
                    JsonObject msg = choice.getAsJsonObject("message");
                    if (msg.has("content") && !msg.get("content").isJsonNull()) {
                        answer = msg.get("content").getAsString();
                    }
                }
            }
        } catch (Throwable e) {
            setState(ST_ERROR, "模型请求失败：" + shortMsg(e));
            return null;
        }
        if (answer != null && !answer.trim().isEmpty()) remember(sessionKey, question, answer);
        return answer;
    }

    private static void remember(String sessionKey, String question, String answer) {
        synchronized (CONTEXTS) {
            Deque<JsonObject> history = CONTEXTS.get(sessionKey);
            if (history == null) {
                history = new ArrayDeque<>();
                CONTEXTS.put(sessionKey, history);
            }
            JsonObject u = new JsonObject();
            u.addProperty("role", "user");
            u.addProperty("content", question);
            JsonObject a = new JsonObject();
            a.addProperty("role", "assistant");
            a.addProperty("content", answer);
            history.addLast(u);
            history.addLast(a);
            while (history.size() > 12) history.pollFirst();
        }
    }

    // ==================== 发送消息 ====================

    /** 同一 msg_id 的被动回复最多 5 次，预留 1 次给最终收口 */
    private static final int MAX_REPLY_STEPS = 5;
    /** 分段最小字符数 */
    private static final int CHUNK_MIN_CHARS = 160;
    /** 分段最小间隔（毫秒），避免刷屏 */
    private static final long CHUNK_MIN_GAP_MS = 1500L;
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor();

    /**
     * QQ 实时输出器：把引擎的流式增量按段落推到 QQ。
     * 发送走独立单线程，既保证 msg_seq 顺序，也不阻塞引擎回调。
     */
    static final class StreamSender {
        private final boolean group;
        private final String target;
        private final String msgId;
        private final ExecutorService sender = Executors.newSingleThreadExecutor();
        private final StringBuilder buf = new StringBuilder();
        private int seq = 0;
        private long lastFlushAt = System.currentTimeMillis();
        private boolean closed = false;

        StreamSender(boolean group, String target, String msgId) {
            this.group = group;
            this.target = target;
            this.msgId = msgId;
        }

        /** 流式文本增量 */
        synchronized void feed(String delta) {
            if (closed || delta == null || delta.isEmpty()) return;
            buf.append(delta);
            long now = System.currentTimeMillis();
            int threshold = CHUNK_MIN_CHARS * (1 + seq);
            boolean sizeHit = buf.length() >= threshold;
            boolean timeHit = now - lastFlushAt >= CHUNK_MIN_GAP_MS && buf.length() >= 40;
            if (sizeHit || timeHit) flush(false);
        }

        /** 工具调用提示：仅在还没有正文输出时提示一次，节省条数额度 */
        void toolHint(String name) {
            synchronized (this) {
                if (closed || seq > 0 || buf.length() > 0) return;
                if (name == null || name.trim().isEmpty()) return;
                push("正在调用工具：" + name.trim() + " …");
            }
        }

        /** 首 token 慢时的兜底提示 */
        void armThinkingNotice() {
            try {
                TIMER.schedule(() -> {
                    synchronized (StreamSender.this) {
                        if (closed || seq > 0 || buf.length() > 0) return;
                        push("已收到，正在处理…");
                    }
                }, 1200, TimeUnit.MILLISECONDS);
            } catch (Throwable ignored) { }
        }

        private void flush(boolean force) {
            if (buf.length() == 0) return;
            if (!force && seq >= MAX_REPLY_STEPS - 1) return; // 留最后一条给收口
            String chunk = buf.toString().trim();
            buf.setLength(0);
            if (chunk.isEmpty()) return;
            lastFlushAt = System.currentTimeMillis();
            push(chunk);
        }

        private void push(String text) {
            if (closed || seq >= MAX_REPLY_STEPS) return;
            String t = text == null ? "" : text.trim();
            if (t.isEmpty()) return;
            final int s = ++seq;
            try {
                sender.submit(() -> postReply(group, target, msgId, t, s));
            } catch (Throwable ignored) { }
        }

        /** 收口：发出剩余内容；完全没有内容时用兜底文本 */
        void shutdown(String fallback) {
            String remain;
            boolean truncated = false;
            synchronized (this) {
                if (closed) return;
                remain = buf.toString().trim();
                buf.setLength(0);
                truncated = seq >= MAX_REPLY_STEPS - 1;
                closed = true;
            }
            String tail = truncated ? "\n（内容较长，完整回复已保存在 App 的 QQ 会话中）" : "";
            if (!remain.isEmpty()) {
                sendFinal(remain + tail);
            } else if (seq == 0 && fallback != null && !fallback.trim().isEmpty()) {
                sendFinal(fallback);
            }
            try { sender.shutdown(); } catch (Throwable ignored) { }
        }

        private void sendFinal(String text) {
            String t = text == null ? "" : text.trim();
            if (t.isEmpty()) return;
            if (t.length() > 1500) {
                t = t.substring(0, 1500) + "\n（内容较长，完整回复已保存在 App 的 QQ 会话中）";
            }
            final int s = Math.min(seq + 1, MAX_REPLY_STEPS);
            final String body = t;
            try {
                sender.submit(() -> postReply(group, target, msgId, body, s));
            } catch (Throwable ignored) { }
        }
    }

    private static void postReply(boolean group, String target, String msgId, String content, int msgSeq) {
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) return;
        if (text.length() > 1500) text = text.substring(0, 1500) + "…";
        String path = group
                ? "/v2/groups/" + target + "/messages"
                : "/v2/users/" + target + "/messages";
        JsonObject body = new JsonObject();
        body.addProperty("content", text);
        body.addProperty("msg_type", 0);
        body.addProperty("msg_id", msgId);
        body.addProperty("msg_seq", Math.max(1, msgSeq));
        Request req = new Request.Builder()
                .url(API + path)
                .header("Authorization", "QQBot " + accessToken)
                .post(RequestBody.create(JSON, body.toString()))
                .build();
        try (Response resp = HTTP.newCall(req).execute()) {
            if (!resp.isSuccessful()) {
                setState(ST_ERROR, "发送消息失败 " + resp.code());
            }
        } catch (Throwable e) {
            setState(ST_ERROR, "发送消息失败：" + shortMsg(e));
        }
    }

    private static String shortMsg(Throwable e) {
        if (e == null) return "";
        String m = e.getMessage();
        if (m == null || m.trim().isEmpty()) m = e.getClass().getSimpleName();
        return m.length() > 120 ? m.substring(0, 120) : m;
    }
}
