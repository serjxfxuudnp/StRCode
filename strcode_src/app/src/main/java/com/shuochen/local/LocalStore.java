package com.shuochen.local;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.shuochen.api.Models;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 本地会话/消息存储（SQLite）。替代原服务端 /api/conversations 与 /api/chat。
 */
public final class LocalStore {

    private static LocalStore INSTANCE;
    private final SQLiteDatabase db;

    public static synchronized LocalStore get(Context c) {
        if (INSTANCE == null) INSTANCE = new LocalStore(c.getApplicationContext());
        return INSTANCE;
    }

    private LocalStore(Context c) {
        db = new Helper(c).getWritableDatabase();
    }

    private static class Helper extends SQLiteOpenHelper {
        Helper(Context c) {
            super(c, "shuochen_local.db", null, 4);
        }
        @Override public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE conversations (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, created_at INTEGER)");
            d.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, conv_id INTEGER, role TEXT, content TEXT, image TEXT, tools TEXT, status TEXT, created_at INTEGER)");
            d.execSQL("CREATE TABLE conv_summary (conv_id INTEGER PRIMARY KEY, summary TEXT, last_msg_id INTEGER, updated_at INTEGER)");
            d.execSQL("CREATE TABLE token_stats (id INTEGER PRIMARY KEY AUTOINCREMENT, day_start INTEGER, conv_id INTEGER, input_tokens INTEGER DEFAULT 0, output_tokens INTEGER DEFAULT 0, reasoning_tokens INTEGER DEFAULT 0, duration_ms INTEGER DEFAULT 0, rounds INTEGER DEFAULT 0, max_round_tokens INTEGER DEFAULT 0)");
            d.execSQL("CREATE TABLE memories (id INTEGER PRIMARY KEY AUTOINCREMENT, content TEXT, category TEXT, source TEXT, created_at INTEGER, updated_at INTEGER, hit_count INTEGER DEFAULT 0)");
            d.execSQL("CREATE TABLE knowledge (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, content TEXT, tags TEXT, created_at INTEGER, updated_at INTEGER, hit_count INTEGER DEFAULT 0)");
        }
        @Override public void onUpgrade(SQLiteDatabase d, int a, int b) {
            if (a < 2) {
                d.execSQL("CREATE TABLE IF NOT EXISTS conv_summary (conv_id INTEGER PRIMARY KEY, summary TEXT, last_msg_id INTEGER, updated_at INTEGER)");
            }
            if (a < 3) {
                d.execSQL("CREATE TABLE IF NOT EXISTS token_stats (id INTEGER PRIMARY KEY AUTOINCREMENT, day_start INTEGER, conv_id INTEGER, input_tokens INTEGER DEFAULT 0, output_tokens INTEGER DEFAULT 0, reasoning_tokens INTEGER DEFAULT 0, duration_ms INTEGER DEFAULT 0, rounds INTEGER DEFAULT 0, max_round_tokens INTEGER DEFAULT 0)");
            }
            if (a < 4) {
                d.execSQL("CREATE TABLE IF NOT EXISTS memories (id INTEGER PRIMARY KEY AUTOINCREMENT, content TEXT, category TEXT, source TEXT, created_at INTEGER, updated_at INTEGER, hit_count INTEGER DEFAULT 0)");
                d.execSQL("CREATE TABLE IF NOT EXISTS knowledge (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, content TEXT, tags TEXT, created_at INTEGER, updated_at INTEGER, hit_count INTEGER DEFAULT 0)");
            }
        }
    }

    // ---------------- conversations ----------------
    public long createConversation() {
        ContentValues v = new ContentValues();
        v.put("title", "新对话");
        v.put("created_at", System.currentTimeMillis());
        return db.insert("conversations", null, v);
    }

    public void renameConversation(long id, String title) {
        ContentValues v = new ContentValues();
        v.put("title", title);
        db.update("conversations", v, "id=?", new String[]{String.valueOf(id)});
    }

    /** 按 id 查会话标题；找不到返回 null */
    public String getConversationTitle(long id) {
        if (id <= 0) return null;
        Cursor cur = db.rawQuery("SELECT title FROM conversations WHERE id=?", new String[]{String.valueOf(id)});
        try {
            if (cur.moveToFirst()) return cur.getString(0);
        } finally {
            cur.close();
        }
        return null;
    }

    public void deleteConversation(long id) {
        db.delete("messages", "conv_id=?", new String[]{String.valueOf(id)});
        db.delete("conversations", "id=?", new String[]{String.valueOf(id)});
    }

    public List<Models.Conversation> listConversations() {
        List<Models.Conversation> out = new ArrayList<>();
        // 【最近对话】按该会话最后一条"用户消息"的时间倒序：在哪个对话发过消息，它就排到最前。
        // 只统计 role='user' 的消息：避免某会话 AI 回复完成得晚、assistant 时间更近而把
        // "用户其实最后在别的对话发言"的会话抢回第一位——要的是"我最近在哪个对话发过消息"。
        // 新会话还没有用户消息时回退到自身 created_at。
        // 动态排序而非固定置顶：别的对话一旦发了新消息，就会顶到它前面。
        // 时间相同再按 id DESC 兜底，避免同毫秒内顺序抖动。
        String sql = "SELECT c.id, c.title FROM conversations c "
                + "LEFT JOIN (SELECT conv_id, MAX(created_at) AS last_t FROM messages "
                + "WHERE role='user' GROUP BY conv_id) m ON c.id = m.conv_id "
                + "ORDER BY COALESCE(m.last_t, c.created_at) DESC, c.id DESC";
        Cursor cur = db.rawQuery(sql, null);
        try {
            while (cur.moveToNext()) {
                Models.Conversation c = new Models.Conversation();
                c.id = cur.getLong(0);
                c.title = cur.getString(1);
                out.add(c);
            }
        } finally {
            cur.close();   // 查询/读取异常时也要关闭游标，避免锁库
        }
        return out;
    }

    // ---------------- messages ----------------
    public long addMessage(long convId, String role, String content, String image, JsonArray tools, String status) {
        ContentValues v = new ContentValues();
        v.put("conv_id", convId);
        v.put("role", role);
        v.put("content", content);
        v.put("image", image);
        v.put("tools", tools == null ? null : tools.toString());
        v.put("status", status);
        v.put("created_at", System.currentTimeMillis());
        return db.insert("messages", null, v);
    }

    public long addMessage(long convId, String role, String content, String image, JsonArray tools) {
        return addMessage(convId, role, content, image, tools, role.equals("assistant") ? "done" : "ok");
    }

    public List<Models.Msg> listMessages(long convId) {
        List<Models.Msg> out = new ArrayList<>();
        Cursor cur = db.rawQuery("SELECT id, role, content, image, tools, status FROM messages WHERE conv_id=? ORDER BY id ASC", new String[]{String.valueOf(convId)});
        while (cur.moveToNext()) {
            Models.Msg m = new Models.Msg();
            m.id = cur.getLong(0);
            m.role = cur.getString(1);
            m.content = cur.getString(2);
            m.image = cur.getString(3);
            String tools = cur.getString(4);
            if (tools != null) {
                try {
                    m.tools = com.google.gson.JsonParser.parseString(tools).getAsJsonArray();
                } catch (Exception ignored) {
                    m.tools = null;   // 历史脏数据/非法 JSON 不崩溃，按无工具段处理
                }
            }
            m.status = cur.getString(5);
            out.add(m);
        }
        cur.close();
        return out;
    }

    /** 删除某条消息及其之后的所有消息（重新生成用） */
    public void truncateFrom(long convId, long anchorId) {
        db.delete("messages", "conv_id=? AND id>=?", new String[]{String.valueOf(convId), String.valueOf(anchorId)});
    }

    public void updateMessageTools(long msgId, JsonArray tools) {
        ContentValues v = new ContentValues();
        v.put("tools", tools == null ? null : tools.toString());
        v.put("status", "done");
        db.update("messages", v, "id=?", new String[]{String.valueOf(msgId)});
    }

    public void updateMessageStatus(long msgId, String status) {
        ContentValues v = new ContentValues();
        v.put("status", status);
        db.update("messages", v, "id=?", new String[]{String.valueOf(msgId)});
    }

    // ---------------- assistant 流式占位消息（跨对话任务持久化用） ----------------

    /** 插入一条空的 assistant 占位消息（status=running），返回消息 id */
    public long insertAssistantPlaceholder(long convId) {
        ContentValues v = new ContentValues();
        v.put("conv_id", convId);
        v.put("role", "assistant");
        v.put("content", "");
        v.put("image", (String) null);
        v.put("tools", (String) null);
        v.put("status", "running");
        v.put("created_at", System.currentTimeMillis());
        return db.insert("messages", null, v);
    }

    /** 插入一条 assistant 消息并指定状态（正常结束/中断均可用） */
    public long insertAssistantMessage(long convId, String content, JsonArray tools, String status) {
        return addMessage(convId, "assistant", content, null, tools, status);
    }

    /** 更新 assistant 消息：内容 + 工具段 + 状态（用于流式增量/checkpoint/结束） */
    public void updateAssistantMessage(long msgId, String content, JsonArray tools, String status) {
        ContentValues v = new ContentValues();
        v.put("content", content == null ? "" : content);
        v.put("tools", tools == null ? null : tools.toString());
        v.put("status", status);
        db.update("messages", v, "id=?", new String[]{String.valueOf(msgId)});
    }

    /**
     * 仅更新流式进度（正文 + 状态），绝不触碰 tools 字段。
     * checkpoint 专用：工具段（尤其生图产物的本地 path）由 finishEnd 一次性写入，
     * 中途 checkpoint 若用空 toolSegs 覆盖，会把已落库的图片 path 抹掉——
     * 表现为"生成时能看到图、切对话再切回变占位且永远不还原"。
     */
    public void updateAssistantProgress(long msgId, String content, String status) {
        ContentValues v = new ContentValues();
        v.put("content", content == null ? "" : content);
        v.put("status", status);
        db.update("messages", v, "id=?", new String[]{String.valueOf(msgId)});
    }

    /** 查询某对话最近一条 running 状态的 assistant 消息 id；没有返回 -1 */
    public long findRunningAssistant(long convId) {
        Cursor cur = db.rawQuery(
                "SELECT id FROM messages WHERE conv_id=? AND role='assistant' AND status='running' ORDER BY id DESC LIMIT 1",
                new String[]{String.valueOf(convId)});
        try {
            if (cur.moveToNext()) return cur.getLong(0);
        } finally {
            cur.close();
        }
        return -1L;
    }

    /**
     * 进程冷启动时调用：把所有残留 status='running' 的消息标记为 'interrupted'。
     * 进程被杀后 LocalEngine 的内存任务表（JOBS）随之清空，任何仍停留在 running 的
     * 消息都代表"任务随进程一起死了、永远不会再产出 done/error"。若不清理，
     * 重开 App 会把它们原样恢复成"生成中"占位 + 闪烁状态图标，且因 isRunning=false
     * 让发送键处于可点状态——出现"显示生成中却能发送消息"的矛盾。
     * 返回被清理的条数。
     */
    public int markRunningAsInterrupted() {
        ContentValues v = new ContentValues();
        v.put("status", "interrupted");
        return db.update("messages", v, "status='running'", null);
    }

    // ---------------- 上下文压缩摘要 ----------------

    /** 读取某对话的自动压缩摘要；无则返回 null */
    public Models.CompactSummary getCompactSummary(long convId) {
        Cursor cur = db.rawQuery("SELECT summary, last_msg_id FROM conv_summary WHERE conv_id=?",
                new String[]{String.valueOf(convId)});
        try {
            if (cur.moveToNext()) {
                Models.CompactSummary s = new Models.CompactSummary();
                s.convId = convId;
                s.summary = cur.getString(0);
                s.lastMsgId = cur.getLong(1);
                return s;
            }
            return null;
        } finally {
            cur.close();
        }
    }

    /** 保存/更新自动压缩摘要（覆盖式） */
    public void saveCompactSummary(long convId, String summary, long lastMsgId) {
        ContentValues v = new ContentValues();
        v.put("conv_id", convId);
        v.put("summary", summary == null ? "" : summary);
        v.put("last_msg_id", lastMsgId);
        v.put("updated_at", System.currentTimeMillis());
        db.insertWithOnConflict("conv_summary", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    // ==================== 数据统计 ====================

    /** 会话总数 */
    public int countConversations() {
        Cursor cur = db.rawQuery("SELECT COUNT(*) FROM conversations", null);
        try {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } finally {
            cur.close();
        }
    }

    /** 指定角色消息数；role 为 null 时统计全部消息 */
    public int countMessages(String role) {
        Cursor cur = role == null
                ? db.rawQuery("SELECT COUNT(*) FROM messages", null)
                : db.rawQuery("SELECT COUNT(*) FROM messages WHERE role=?", new String[]{role});
        try {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } finally {
            cur.close();
        }
    }

    /** 指定会话的消息数 */
    public int countMessagesOfConversation(long convId) {
        Cursor cur = db.rawQuery("SELECT COUNT(*) FROM messages WHERE conv_id=?", new String[]{String.valueOf(convId)});
        try {
            return cur.moveToFirst() ? cur.getInt(0) : 0;
        } finally {
            cur.close();
        }
    }

    /** 近 days 天按自然日统计消息数；返回 {当日起始毫秒, 条数}，按日期倒序 */
    public List<long[]> dailyMessageStats(int days) {
        List<long[]> list = new ArrayList<>();
        long day = 24L * 3600 * 1000;
        long todayStart = (System.currentTimeMillis() / day) * day;
        Cursor cur = db.rawQuery(
                "SELECT created_at/86400000 AS d, COUNT(*) AS c FROM messages GROUP BY d ORDER BY d DESC",
                null);
        try {
            while (cur.moveToNext()) {
                long dayIdx = cur.getLong(0);
                int cnt = cur.getInt(1);
                if (dayIdx >= (todayStart / day - days + 1) && dayIdx <= todayStart / day) {
                    list.add(new long[]{dayIdx * day, cnt});
                }
            }
        } finally {
            cur.close();
        }
        return list;
    }

    // ==================== token 使用统计（数据统计页） ====================

    /** 估算一段文本 tokens：英文约 4 字符/token，中文约 1 字/token */
    private static int estTokens(String s) {
        if (s == null || s.isEmpty()) return 0;
        int ascii = 0, non = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < 128) ascii++; else non++;
        }
        return ascii / 4 + non;
    }

    private static int estTokens(String s, int extra) {
        return estTokens(s) + extra;
    }

    /** 记录一次回复的 token 用量。同一天自动聚合到一条记录。 */
    public void recordTokenUsage(long convId, int inputTokens, int outputTokens, int reasoningTokens, long durationMs) {
        long day = 24L * 3600 * 1000;
        long dayStart = (System.currentTimeMillis() / day) * day;
        Cursor cur = db.rawQuery("SELECT id FROM token_stats WHERE day_start=? LIMIT 1", new String[]{String.valueOf(dayStart)});
        long id = -1;
        boolean exists;
        try {
            exists = cur.moveToFirst();
            id = exists ? cur.getLong(0) : -1;
        } finally {
            cur.close();
        }
        if (exists) {
            db.execSQL("UPDATE token_stats SET conv_id=?, input_tokens=input_tokens+?, output_tokens=output_tokens+?, " +
                            "reasoning_tokens=reasoning_tokens+?, duration_ms=duration_ms+?, rounds=rounds+1, " +
                            "max_round_tokens=MAX(max_round_tokens,?) WHERE id=?",
                    new Object[]{convId, inputTokens, outputTokens, reasoningTokens, durationMs,
                            outputTokens + reasoningTokens, id});
        } else {
            ContentValues v = new ContentValues();
            v.put("day_start", dayStart);
            v.put("conv_id", convId);
            v.put("input_tokens", inputTokens);
            v.put("output_tokens", outputTokens);
            v.put("reasoning_tokens", reasoningTokens);
            v.put("duration_ms", durationMs);
            v.put("rounds", 1);
            v.put("max_round_tokens", outputTokens + reasoningTokens);
            db.insert("token_stats", null, v);
        }
    }

    /**
     * 历史回填：基于 messages 估算各天 token 用量（仅当 token_stats 没有该天记录时）。
     * 输入=user 消息，输出=assistant 消息，推理=tools 段/空 content 消息估算；每行 +8 消息头近似。
     */
    public void backfillTokenStats() {
        long day = 24L * 3600 * 1000;
        long todayStart = (System.currentTimeMillis() / day) * day;
        // 已有记录的天
        java.util.Set<Long> done = new java.util.HashSet<>();
        Cursor has = db.rawQuery("SELECT DISTINCT day_start FROM token_stats", null);
        try {
            while (has.moveToNext()) done.add(has.getLong(0));
        } finally {
            has.close();
        }
        Cursor cur = db.rawQuery(
                "SELECT role, content, tools, created_at FROM messages ORDER BY created_at ASC", null);
        try {
            Map<Long, long[]> agg = new TreeMap<>();
            while (cur.moveToNext()) {
                String role = cur.getString(0);
                String content = cur.getString(1);
                String tools = cur.getString(2);
                long ts = cur.getLong(3);
                long dayStart = (ts / day) * day;
                if (done.contains(dayStart)) continue;
                long[] a = agg.get(dayStart);
                if (a == null) {
                    a = new long[]{0, 0, 0, 1}; // input, output, reasoning, rounds
                    agg.put(dayStart, a);
                }
                int t = estTokens(content, 8);
                if ("user".equals(role)) {
                    a[0] += t;
                } else {
                    a[1] += t;
                    if (tools != null && !tools.isEmpty() && tools.length() > 2) {
                        a[2] += estTokens(tools) / 2 + 8;
                    }
                }
                a[3]++;
            }
            for (Map.Entry<Long, long[]> e : agg.entrySet()) {
                long[] a = e.getValue();
                if (a[0] + a[1] + a[2] <= 0) continue;
                ContentValues v = new ContentValues();
                v.put("day_start", e.getKey());
                v.put("conv_id", 0L);
                v.put("input_tokens", a[0]);
                v.put("output_tokens", a[1]);
                v.put("reasoning_tokens", a[2]);
                v.put("duration_ms", 0L);
                v.put("rounds", a[3]);
                v.put("max_round_tokens", Math.max(a[1], a[2]));
                db.insert("token_stats", null, v);
            }
        } finally {
            cur.close();
        }
    }

    /** 统计页聚合数据快照 */
    public static class StatsSnapshot {
        public long totalInput, totalOutput, totalReasoning, totalCacheRead, totalCacheWrite;
        public long totalTokens;
        public int conversations, sessions, recordedRounds;
        public long totalDurationMs;
        public double avgSpeed, avgLatency;
        public long peakDay, peakTokens;
        public int maxRoundTokens;
        public List<long[]> daily7;   // {当日起始毫秒, 总tokens}  升序
        public List<long[]> daily14;  // {当日起始毫秒, 总tokens}  升序
        public List<long[]> speedSamples; // {时间戳, speed tok/s} 升序（最近7条）
    }

    /** 汇总 token 统计（先回填历史，再聚合）。 */
    public StatsSnapshot statsSnapshot(int speedSamplesCount) {
        backfillTokenStats();
        StatsSnapshot s = new StatsSnapshot();
        long day = 24L * 3600 * 1000;
        long todayStart = (System.currentTimeMillis() / day) * day;
        // 全量聚合
        Cursor c1 = db.rawQuery(
                "SELECT COALESCE(SUM(input_tokens),0), COALESCE(SUM(output_tokens),0), COALESCE(SUM(reasoning_tokens),0), " +
                        "COALESCE(SUM(duration_ms),0), COALESCE(SUM(rounds),0), COALESCE(MAX(max_round_tokens),0) FROM token_stats", null);
        if (c1.moveToFirst()) {
            s.totalInput = c1.getLong(0);
            s.totalOutput = c1.getLong(1);
            s.totalReasoning = c1.getLong(2);
            s.totalDurationMs = c1.getLong(3);
            s.recordedRounds = c1.getInt(4);
            s.maxRoundTokens = c1.getInt(5);
        }
        c1.close();
        s.totalTokens = s.totalInput + s.totalOutput + s.totalReasoning;
        s.sessions = countConversations();
        // 速度/延迟：仅基于有耗时的真实记录（历史回填无耗时被排除）
        Cursor c2 = db.rawQuery(
                "SELECT COALESCE(SUM(output_tokens+reasoning_tokens),0), COALESCE(SUM(duration_ms),0) FROM token_stats WHERE duration_ms>0", null);
        if (c2.moveToFirst()) {
            long outTok = c2.getLong(0);
            long durMs = c2.getLong(1);
            s.avgSpeed = durMs > 0 ? outTok * 1000.0 / durMs : 0;
        }
        c2.close();
        Cursor c3 = db.rawQuery(
                "SELECT COALESCE(SUM(duration_ms),0), COALESCE(SUM(rounds),0) FROM token_stats WHERE duration_ms>0", null);
        if (c3.moveToFirst()) {
            long dur = c3.getLong(0);
            long rnd = c3.getLong(1);
            s.avgLatency = rnd > 0 ? dur / 1000.0 / rnd : 0;
        }
        c3.close();
        // 峰值日（真实记录 + 回填合并，按 token 最大）
        Cursor c4 = db.rawQuery(
                "SELECT day_start, input_tokens+output_tokens+reasoning_tokens AS t FROM token_stats ORDER BY t DESC LIMIT 1", null);
        if (c4.moveToFirst()) {
            s.peakDay = c4.getLong(0);
            s.peakTokens = c4.getLong(1);
        }
        c4.close();
        // 近7天 / 近14天（含今天）
        s.daily7 = dailyTokenAgg(7);
        s.daily14 = dailyTokenAgg(14);
        // 速度样本（最近 N 天按天聚合速度均值：总输出/总耗时）
        s.speedSamples = new ArrayList<>();
        Cursor cs = db.rawQuery(
                "SELECT day_start, COALESCE(SUM(output_tokens+reasoning_tokens),0), COALESCE(SUM(duration_ms),0) " +
                        "FROM token_stats WHERE duration_ms>0 GROUP BY day_start ORDER BY day_start DESC LIMIT ?",
                new String[]{String.valueOf(Math.max(1, speedSamplesCount))});
        while (cs.moveToNext()) {
            long ds = cs.getLong(0);
            long tok = cs.getLong(1);
            long dur = cs.getLong(2);
            s.speedSamples.add(new long[]{ds, dur > 0 ? Math.round(tok * 1000.0 / dur) : 0});
        }
        cs.close();
        java.util.Collections.reverse(s.speedSamples);
        return s;
    }

    private List<long[]> dailyTokenAgg(int days) {
        List<long[]> out = new ArrayList<>();
        long day = 24L * 3600 * 1000;
        long todayStart = (System.currentTimeMillis() / day) * day;
        java.util.Map<Long, Long> map = new TreeMap<>();
        for (int i = 0; i < days; i++) map.put(todayStart - i * day, 0L);
        Cursor cur = db.rawQuery(
                "SELECT day_start, input_tokens+output_tokens+reasoning_tokens AS t FROM token_stats", null);
        try {
            while (cur.moveToNext()) {
                long ds = cur.getLong(0);
                if (map.containsKey(ds)) map.put(ds, map.get(ds) + cur.getLong(1));
            }
        } finally {
            cur.close();
        }
        for (Map.Entry<Long, Long> e : map.entrySet()) {
            out.add(new long[]{e.getKey(), e.getValue()});
        }
        return out;
    }

    // ==================== 记忆库 ====================
    private Models.Memory rowToMemory(Cursor c) {
        Models.Memory m = new Models.Memory();
        m.id = c.getLong(c.getColumnIndex("id"));
        m.content = c.getString(c.getColumnIndex("content"));
        m.category = c.getString(c.getColumnIndex("category"));
        m.source = c.getString(c.getColumnIndex("source"));
        m.createdAt = c.getLong(c.getColumnIndex("created_at"));
        m.updatedAt = c.getLong(c.getColumnIndex("updated_at"));
        m.hitCount = c.getInt(c.getColumnIndex("hit_count"));
        return m;
    }

    /** 全部记忆，按热度 + 最近更新排序 */
    public List<Models.Memory> listMemories() {
        List<Models.Memory> out = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT * FROM memories ORDER BY hit_count DESC, updated_at DESC", null);
        try {
            while (c.moveToNext()) out.add(rowToMemory(c));
        } finally {
            c.close();
        }
        return out;
    }

    public long addMemory(String content, String category, String source) {
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        v.put("content", content == null ? "" : content.trim());
        v.put("category", category == null ? "事实" : category);
        v.put("source", source == null ? "manual" : source);
        v.put("created_at", now);
        v.put("updated_at", now);
        v.put("hit_count", 0);
        return db.insert("memories", null, v);
    }

    public void updateMemory(long id, String content, String category) {
        ContentValues v = new ContentValues();
        v.put("content", content == null ? "" : content.trim());
        v.put("category", category == null ? "事实" : category);
        v.put("updated_at", System.currentTimeMillis());
        db.update("memories", v, "id=?", new String[]{String.valueOf(id)});
    }

    public void deleteMemory(long id) {
        db.delete("memories", "id=?", new String[]{String.valueOf(id)});
    }

    public void clearMemories() {
        db.delete("memories", null, null);
    }

    /** 是否已存在内容相同（忽略首尾空格）的记忆，用于自动记忆去重 */
    public boolean memoryExists(String content) {
        if (content == null || content.trim().isEmpty()) return false;
        Cursor c = db.rawQuery("SELECT 1 FROM memories WHERE content=? LIMIT 1",
                new String[]{content.trim()});
        try {
            return c.moveToNext();
        } finally {
            c.close();
        }
    }

    public void bumpMemoryHits(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        for (Long id : ids) {
            db.execSQL("UPDATE memories SET hit_count=hit_count+1 WHERE id=?",
                    new Object[]{id});
        }
    }

    // ==================== 知识库 ====================
    private Models.Knowledge rowToKnowledge(Cursor c) {
        Models.Knowledge k = new Models.Knowledge();
        k.id = c.getLong(c.getColumnIndex("id"));
        k.title = c.getString(c.getColumnIndex("title"));
        k.content = c.getString(c.getColumnIndex("content"));
        k.tags = c.getString(c.getColumnIndex("tags"));
        k.createdAt = c.getLong(c.getColumnIndex("created_at"));
        k.updatedAt = c.getLong(c.getColumnIndex("updated_at"));
        k.hitCount = c.getInt(c.getColumnIndex("hit_count"));
        return k;
    }

    public List<Models.Knowledge> listKnowledge() {
        List<Models.Knowledge> out = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT * FROM knowledge ORDER BY updated_at DESC", null);
        try {
            while (c.moveToNext()) out.add(rowToKnowledge(c));
        } finally {
            c.close();
        }
        return out;
    }

    public long addKnowledge(String title, String content, String tags) {
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        v.put("title", title == null ? "" : title.trim());
        v.put("content", content == null ? "" : content.trim());
        v.put("tags", tags == null ? "" : tags.trim());
        v.put("created_at", now);
        v.put("updated_at", now);
        v.put("hit_count", 0);
        return db.insert("knowledge", null, v);
    }

    public void updateKnowledge(long id, String title, String content, String tags) {
        ContentValues v = new ContentValues();
        v.put("title", title == null ? "" : title.trim());
        v.put("content", content == null ? "" : content.trim());
        v.put("tags", tags == null ? "" : tags.trim());
        v.put("updated_at", System.currentTimeMillis());
        db.update("knowledge", v, "id=?", new String[]{String.valueOf(id)});
    }

    public void deleteKnowledge(long id) {
        db.delete("knowledge", "id=?", new String[]{String.valueOf(id)});
    }

    public void clearKnowledge() {
        db.delete("knowledge", null, null);
    }

    /** 关键词检索知识库：在标题/标签/正文中匹配任一关键词，命中越多排越前 */
    public List<Models.Knowledge> searchKnowledge(String query, int limit) {
        List<Models.Knowledge> out = new ArrayList<>();
        if (query == null || query.trim().isEmpty()) return out;
        List<Models.Knowledge> all = listKnowledge();
        if (all.isEmpty()) return out;
        String q = query.toLowerCase();
        // 取查询里的中文词/英文词作为关键词（简单切分）
        java.util.List<String> kws = new ArrayList<>();
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("[\\u4e00-\\u9fa5]{2,}|[a-zA-Z0-9]{2,}");
        java.util.regex.Matcher mm = p.matcher(q);
        while (mm.find()) kws.add(mm.group());
        if (kws.isEmpty()) kws.add(q);
        final List<String> keys = kws;
        class Hit { Models.Knowledge k; int score; }
        List<Hit> hits = new ArrayList<>();
        for (Models.Knowledge k : all) {
            String title = (k.title == null ? "" : k.title).toLowerCase();
            String tags = (k.tags == null ? "" : k.tags).toLowerCase();
            String content = (k.content == null ? "" : k.content).toLowerCase();
            int score = 0;
            for (String kw : keys) {
                if (title.contains(kw)) score += 5;
                if (tags.contains(kw)) score += 3;
                if (content.contains(kw)) score += 1;
            }
            if (score > 0) {
                Hit h = new Hit(); h.k = k; h.score = score; hits.add(h);
            }
        }
        java.util.Collections.sort(hits, (x, y) -> Integer.compare(y.score, x.score));
        int n = Math.min(limit, hits.size());
        for (int i = 0; i < n; i++) out.add(hits.get(i).k);
        return out;
    }

    public void bumpKnowledgeHits(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        for (Long id : ids) {
            db.execSQL("UPDATE knowledge SET hit_count=hit_count+1 WHERE id=?", new Object[]{id});
        }
    }
}