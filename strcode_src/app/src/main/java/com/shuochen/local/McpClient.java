package com.shuochen.local;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuochen.util.McpStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * MCP (Model Context Protocol) 客户端：
 * 支持 Streamable HTTP 与 SSE 两种传输协议，实现 initialize / tools/list / tools/call。
 * 通过 JSON-RPC 2.0 与远端 MCP server 通信，请求/响应均按协议标准解析。
 */
public final class McpClient {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    /** 协议版本候选（新→旧），按顺序尝试；服务器若返回 supportedProtocolVersions 则优先采用 */
    private static final String[] PROTOCOL_CANDIDATES = {"2025-06-18", "2024-11-05"};

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();

    private McpClient() {}

    private static JsonObject rpc(McpStore.Server s, String method, JsonObject params) throws IOException {
        JsonObject req = new JsonObject();
        req.addProperty("jsonrpc", "2.0");
        req.addProperty("id", 1);
        req.addProperty("method", method);
        if (params != null) req.add("params", params);
        // 协议版本协商：按候选依次尝试；服务器抛 Invalid MCP-Protocol-Version 时读取其支持的版本重试
        List<String> tried = new ArrayList<>();
        List<String> queue = new ArrayList<>();
        for (String candidate : PROTOCOL_CANDIDATES) queue.add(candidate);
        while (!queue.isEmpty()) {
            String ver = queue.remove(0);
            if (tried.contains(ver)) continue;
            tried.add(ver);
            JsonObject cur = req.deepCopy();
            if (cur.has("params") && cur.get("params").isJsonObject()
                    && cur.getAsJsonObject("params").has("protocolVersion")) {
                cur.getAsJsonObject("params").addProperty("protocolVersion", ver);
            }
            try {
                if ("sse".equalsIgnoreCase(s.protocol)) {
                    return sseRpc(s, cur, ver);
                }
                return httpRpc(s, cur, ver);
            } catch (VersionMismatchException e) {
                if (e.supported != null && !tried.contains(e.supported)
                        && !queue.contains(e.supported)) {
                    queue.add(0, e.supported);
                }
            }
        }
        throw new IOException("MCP 连接失败：无法与服务器协商协议版本");
    }

    private static String extractSupportedVersion(Response resp, String body) {
        try {
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            if (o.has("error") && o.get("error").isJsonObject()) {
                JsonObject err = o.getAsJsonObject("error");
                if (err.has("data") && err.get("data").isJsonObject()
                        && err.getAsJsonObject("data").has("supportedProtocolVersions")
                        && err.getAsJsonObject("data").getAsJsonArray("supportedProtocolVersions").size() > 0) {
                    return err.getAsJsonObject("data").getAsJsonArray("supportedProtocolVersions")
                            .get(0).getAsString();
                }
            }
        } catch (Exception ignored) {
        }
        String hv = resp.header("MCP-Protocol-Version");
        if (hv != null && hv.trim().matches("\\d{4}-\\d{2}-\\d{2}")) {
            return hv.trim();
        }
        return null;
    }

    private static final class VersionMismatchException extends IOException {
        final String supported;

        VersionMismatchException(String supported) {
            super("protocol version mismatch");
            this.supported = supported;
        }
    }

    private static void applyAuth(McpStore.Server s, Request.Builder rb) {
        if (s.apiKey != null && !s.apiKey.trim().isEmpty()) {
            rb.header("Authorization", "Bearer " + s.apiKey.trim());
        }
    }

    private static JsonObject httpRpc(McpStore.Server s, JsonObject req, String version) throws IOException {
        Request.Builder rb = new Request.Builder()
                .url(s.url)
                .post(RequestBody.create(JSON, req.toString()));
        rb.header("Accept", "application/json, text/event-stream");
        rb.header("Content-Type", "application/json; charset=utf-8");
        rb.header("MCP-Protocol-Version", version);
        applyAuth(s, rb);
        Response resp = HTTP.newCall(rb.build()).execute();
        try {
            String ct = resp.header("Content-Type", "");
            String body = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) {
                String supported = extractSupportedVersion(resp, body);
                if (supported != null && !supported.equals(version)) {
                    throw new VersionMismatchException(supported);
                }
                throw new IOException("HTTP " + resp.code() + ": " + (body.isEmpty() ? "请求失败" : body));
            }
            if (body.trim().isEmpty()) {
                throw new IOException("远端无响应");
            }
            if (ct.contains("text/event-stream") || body.startsWith("event:")) {
                return parseSseForId(body, req.get("id"));
            }
            return JsonParser.parseString(body).getAsJsonObject();
        } finally {
            resp.close();
        }
    }

    private static JsonObject sseRpc(McpStore.Server s, JsonObject req, String version) throws IOException {
        Request.Builder rb = new Request.Builder()
                .url(s.url)
                .post(RequestBody.create(JSON, req.toString()));
        rb.header("Accept", "text/event-stream");
        rb.header("Content-Type", "application/json; charset=utf-8");
        rb.header("MCP-Protocol-Version", version);
        applyAuth(s, rb);
        Response resp = HTTP.newCall(rb.build()).execute();
        try {
            String body = resp.body() != null ? resp.body().string() : "";
            if (!resp.isSuccessful()) {
                String supported = extractSupportedVersion(resp, body);
                if (supported != null && !supported.equals(version)) {
                    throw new VersionMismatchException(supported);
                }
                throw new IOException("HTTP " + resp.code() + ": " + (body.isEmpty() ? "请求失败" : body));
            }
            String ct = resp.header("Content-Type", "");
            if (ct.contains("text/event-stream")) {
                return parseSseForId(body, req.get("id"));
            }
            JsonElement e = JsonParser.parseString(body);
            if (e.isJsonObject()) return e.getAsJsonObject();
            if (e.isJsonArray()) {
                JsonArray arr = e.getAsJsonArray();
                if (arr.size() > 0) return arr.get(arr.size() - 1).getAsJsonObject();
            }
            throw new IOException("无法解析 MCP SSE 响应");
        } finally {
            resp.close();
        }
    }

    private static final String PREFIX = "data:";

    private static JsonObject parseSseForId(String body, JsonElement wantId) throws IOException {
        JsonObject found = null;
        StringBuilder lastData = new StringBuilder();
        String[] lines = body.split("\n");
        for (String line : lines) {
            if (!line.startsWith(PREFIX)) continue;
            String data = line.substring(PREFIX.length()).trim();
            if (data.isEmpty()) continue;
            try {
                JsonObject ev = JsonParser.parseString(data).getAsJsonObject();
                boolean hasResult = ev.has("result") || ev.has("error");
                if (hasResult) {
                    String got = ev.has("id") && !ev.get("id").isJsonNull()
                            ? ev.get("id").getAsString() : "";
                    String want = wantId == null ? "" : wantId.getAsString();
                    if (want.isEmpty() || got.equals(want) || got.isEmpty()) {
                        found = ev;
                    }
                }
                if (lastData.length() < 4000) lastData.append(data);
            } catch (Exception ignored) {
            }
        }
        if (found != null) return found;
        if (lastData.length() > 0) {
            try {
                return JsonParser.parseString(lastData.toString()).getAsJsonObject();
            } catch (Exception ignored) {
            }
        }
        throw new IOException("SSE 响应中未找到结果");
    }

    public static JsonObject initialize(McpStore.Server s) throws IOException {
        JsonObject params = new JsonObject();
        params.addProperty("protocolVersion", PROTOCOL_CANDIDATES[0]);
        JsonObject caps = new JsonObject();
        JsonObject roots = new JsonObject();
        roots.addProperty("listChanged", false);
        caps.add("roots", roots);
        params.add("capabilities", caps);
        JsonObject client = new JsonObject();
        client.addProperty("name", "StRCode");
        client.addProperty("version", "2.0");
        params.add("clientInfo", client);
        JsonObject r = rpc(s, "initialize", params);
        return r.has("result") ? r.getAsJsonObject("result")
                : (r.has("error") ? throwMcpError(r) : r);
    }

    public static JsonObject listTools(McpStore.Server s) throws IOException {
        JsonObject r = rpc(s, "tools/list", null);
        return r.has("result") ? r.getAsJsonObject("result")
                : (r.has("error") ? throwMcpError(r) : new JsonObject());
    }

    public static JsonObject callTool(McpStore.Server s, String toolName, JsonObject arguments) throws IOException {
        JsonObject params = new JsonObject();
        params.addProperty("name", toolName);
        if (arguments == null) arguments = new JsonObject();
        params.add("arguments", arguments);
        JsonObject r = rpc(s, "tools/call", params);
        return r.has("result") ? r.getAsJsonObject("result")
                : (r.has("error") ? throwMcpError(r) : r);
    }

    private static JsonObject throwMcpError(JsonObject r) throws IOException {
        JsonObject err = r.has("error") && r.get("error").isJsonObject()
                ? r.getAsJsonObject("error") : new JsonObject();
        String msg = err.has("message") ? err.get("message").getAsString() : "未知 RPC 错误";
        throw new IOException("MCP 错误: " + msg);
    }

    public static String formatToolResult(JsonObject result) {
        try {
            StringBuilder sb = new StringBuilder();
            if (result.has("content") && result.get("content").isJsonArray()) {
                JsonArray arr = result.getAsJsonArray("content");
                for (JsonElement e : arr) {
                    JsonObject c = e.getAsJsonObject();
                    String type = c.has("type") ? c.get("type").getAsString() : "";
                    if ("text".equals(type)) {
                        sb.append(c.has("text") ? c.get("text").getAsString() : "");
                    } else if ("json".equals(type)) {
                        sb.append(c.has("text") ? c.get("text").getAsString()
                                : (c.has("json") ? c.get("json").toString() : ""));
                    } else if ("image".equals(type)) {
                        sb.append("[图片]");
                    } else if (c.has("text")) {
                        sb.append(c.get("text").getAsString());
                    }
                }
            }
            if (sb.length() == 0 && result.has("text")) {
                sb.append(result.get("text").getAsString());
            }
            boolean isErr = result.has("isError") && result.get("isError").getAsBoolean();
            if (sb.length() == 0) sb.append(result.toString());
            return (isErr ? "[MCP 工具错误] " : "") + sb;
        } catch (Exception e) {
            return result.toString();
        }
    }
}
