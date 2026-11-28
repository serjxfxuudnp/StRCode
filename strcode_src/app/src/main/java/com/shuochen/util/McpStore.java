package com.shuochen.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * MCP (Model Context Protocol) 服务配置：SharedPreferences 持久化 server 列表。
 * 每个 server 支持 http(streamable) / sse 两种传输协议，可独立启用/关闭，
 * 已启用 server 的工具会自动合并进 AI 的工具列表，供模型调用。
 */
public final class McpStore {

    /** MCP server 模型 */
    public static class Server {
        public long id;
        public String name = "";
        public String protocol = "http";     // http | sse
        public String url = "";
        public String apiKey = "";            // 可选，Bearer 鉴权
        public String requestKey = "";        // 可选，MCP-Protocol-Version 之外的额外 header 值
        public boolean enabled = false;      // 新增服务默认关闭，需手动启用
        public String toolsJson = "[]";       // 缓存 tools/list 返回的工具数组
        public long updatedAt = 0;            // 工具列表刷新时间

        /** 列表副标题 */
        public String describe() {
            String p = "http".equalsIgnoreCase(protocol) ? "Streamable HTTP" : "SSE";
            return p + " · " + (url == null || url.isEmpty() ? "未配置地址" : url);
        }

        /** toolsJson 中的工具数量 */
        public int toolCount() {
            try {
                return com.google.gson.JsonParser.parseString(toolsJson == null ? "[]" : toolsJson)
                        .getAsJsonArray().size();
            } catch (Exception e) {
                return 0;
            }
        }
    }

    private static final String PREF = "shuochen";
    private static final String KEY_SERVERS = "mcp_servers";
    private static final String KEY_NEXT_ID = "mcp_next_id";

    private McpStore() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static final Gson GSON = new GsonBuilder().create();
    private static final Type SERVER_LIST = new TypeToken<ArrayList<Server>>() {}.getType();

    private static synchronized void persist(Context c, List<Server> list) {
        sp(c).edit().putString(KEY_SERVERS, GSON.toJson(list)).apply();
    }

    private static long nextId(Context c) {
        long id = sp(c).getLong(KEY_NEXT_ID, 1);
        sp(c).edit().putLong(KEY_NEXT_ID, id + 1).apply();
        return id;
    }

    public static synchronized List<Server> list(Context c) {
        String raw = sp(c).getString(KEY_SERVERS, "");
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        try {
            List<Server> l = GSON.fromJson(raw, SERVER_LIST);
            return l == null ? new ArrayList<>() : l;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static synchronized Server find(Context c, long id) {
        for (Server s : list(c)) {
            if (s.id == id) return s;
        }
        return null;
    }

    /** 新增：分配新 id 并保存 */
    public static synchronized long add(Context c, Server s) {
        List<Server> l = list(c);
        if (s.id <= 0) s.id = nextId(c);
        l.add(s);
        persist(c, l);
        return s.id;
    }

    /** 更新已有 server（不存在则新增） */
    public static synchronized void update(Context c, Server s) {
        List<Server> l = list(c);
        boolean found = false;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id == s.id) {
                l.set(i, s);
                found = true;
                break;
            }
        }
        if (!found) {
            if (s.id <= 0) s.id = nextId(c);
            l.add(s);
        }
        persist(c, l);
    }

    public static synchronized void delete(Context c, long id) {
        List<Server> l = list(c);
        l.removeIf(s -> s.id == id);
        persist(c, l);
    }

    /** 切换启用状态 */
    public static synchronized void setEnabled(Context c, long id, boolean v) {
        Server s = find(c, id);
        if (s != null) {
            s.enabled = v;
            update(c, s);
        }
    }

    /** 已启用的 server 列表（按 id 排序） */
    public static synchronized List<Server> enabledList(Context c) {
        List<Server> l = new ArrayList<>();
        for (Server s : list(c)) {
            if (s.enabled) l.add(s);
        }
        l.sort((a, b) -> Long.compare(a.id, b.id));
        return l;
    }
}