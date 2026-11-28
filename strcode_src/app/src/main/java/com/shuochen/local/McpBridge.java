package com.shuochen.local;

import android.content.Context;

import com.google.gson.JsonObject;
import com.shuochen.util.McpStore;

/**
 * MCP 工具桥接：把启用中的 MCP server 暴露给 AI 的工具名统一加
 * "mcp_{serverId}_" 前缀注入，执行时按前缀反解回远端 server 与原始工具名，
 * 经 {@link McpClient} 调用远端工具，输出转成 {@link LocalTools.Result} 供引擎回传模型。
 */
public final class McpBridge {

    private static final String PREFIX = "mcp_";

    private McpBridge() {}

    public static boolean isMcpTool(String name) {
        return name != null && name.startsWith(PREFIX);
    }

    /** 从带前缀的工具名解析 server id；非法返回 -1 */
    public static long serverIdOf(String name) {
        if (name == null || !name.startsWith(PREFIX)) return -1;
        String rest = name.substring(PREFIX.length());
        int idx = rest.indexOf('_');
        if (idx <= 0) return -1;
        try {
            return Long.parseLong(rest.substring(0, idx));
        } catch (Exception e) {
            return -1;
        }
    }

    /** 从带前缀的工具名还原远端原始工具名；非法返回原始输入 */
    public static String remoteNameOf(String name) {
        if (name == null || !name.startsWith(PREFIX)) return name;
        String rest = name.substring(PREFIX.length());
        int idx = rest.indexOf('_');
        if (idx <= 0) return name;
        return rest.substring(idx + 1);
    }

    /** 执行 MCP 远端工具调用，返回与 LocalTools.execute 同构的结果 */
    public static LocalTools.Result execute(Context c, String prefixedName, JsonObject args) {
        LocalTools.Result r = new LocalTools.Result();
        try {
            long id = serverIdOf(prefixedName);
            if (id < 0) {
                r.ok = false;
                r.error = "MCP 工具名格式错误: " + prefixedName;
                return r;
            }
            McpStore.Server s = McpStore.find(c, id);
            if (s == null) {
                r.ok = false;
                r.error = "MCP 服务不存在或已删除";
                return r;
            }
            if (!s.enabled) {
                r.ok = false;
                r.error = "MCP 服务「" + s.name + "」已关闭";
                return r;
            }
            JsonObject result = McpClient.callTool(s, remoteNameOf(prefixedName), args);
            String text = McpClient.formatToolResult(result);
            String summary = text.trim();
            if (summary.isEmpty()) summary = "执行成功（无输出）";
            if (summary.length() > 200) summary = summary.substring(0, 200) + "…";
            r.ok = true;
            r.summary = summary;
            r.action = "invoke";
            r.data.put("output", text);
            return r;
        } catch (Exception e) {
            r.ok = false;
            r.error = e.getMessage() == null ? "MCP 工具调用失败" : e.getMessage();
            return r;
        }
    }
}