package com.shuochen.api;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/** Gson 数据模型 */
public class Models {
    public static final Gson GSON = new Gson();

    public static class User {
        public long id;
        public String email;
        public String name;
        public double points;
        public long pointsInt;
        public int pointsMax;
        public double costPerChar;
    }

    public static class LoginResult {
        public boolean ok;
        public String token;
        public boolean isNew;
        public String msg;
        public User user;
    }

    public static class Conversation {
        public long id;
        public String title;
    }

    public static class ApiList {
        public boolean ok;
        public List<Conversation> list;
    }

    public static class FileItem {
        public String path;
        public String name;
        public boolean dir;
        public long size;
    }

    public static class FileList {
        public boolean ok;
        public List<FileItem> list;
    }

    public static class ContentResult {
        public boolean ok;
        public String content;
        public String msg;
        public String path;
    }

    public static class OkResult {
        public boolean ok;
        public String error;
        public String msg;
        public String taskId;
        public long id;
        public double points;
    }

    /** 历史消息 */
    public static class Msg {
        public long id;
        public String role;
        public String content;
        public String image;    // 用户图片(data URL)
        public JsonElement tools; // 有序段落；用户消息为 null，需用 JsonElement 接收
        public double pointsCost;
        public String status;
    }

    public static class MsgList {
        public boolean ok;
        public List<Msg> list;
    }

    /** 消息段落（文本 或 工具） */
    public static class Seg {
        public String type;      // text / tool
        public String text;      // type=text
        public String name;      // type=tool
        public boolean success;  // type=tool
        public String summary;   // type=tool
        public String path;      // type=tool（generate_image：服务端自有图片 URL）
        public String action;    // type=tool：文件产物动作 create / update，无则 null
        public int progress;     // type=tool(generate_image)：服务端下载进度 0-100
        public String ratio;     // type=tool(generate_image)：目标图片比例（如 1:1 / 16:9）
        public List<String> options; // ask_card：AI 提问卡候选选项（不含强制追加的"其他"）
        public transient boolean cardAnimated; // 运行态卡片出现动画只播一次（不参与序列化/入库）
    }

    public static List<Seg> parseSegs(JsonElement arr) {
        List<Seg> out = new ArrayList<>();
        if (arr == null || !arr.isJsonArray()) return out;
        for (JsonElement e : arr.getAsJsonArray()) {
            try {
                out.add(GSON.fromJson(e, Seg.class));
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** SSE 流式事件 */
    public static class Evt {
        public long convId;   // 本地引擎事件归属的对话 id（跨对话任务路由用）
        public String type;
        public String text;
        public String reasoning; // 思考内容增量（type=reasoning）
        public String name;
        public boolean success;
        public String summary;
        public String path;
        public String action;  // type=tool：文件产物动作 create / update
        public String msg;
        public double pointsCost;
        public double pointsLeft;
        public long tokenUsed;   // 本轮请求总共消耗的 tokens（估算法：输入上下文 + AI 回复输出）
        public int percent;   // type=image_progress：服务端下载百分比 0-100
        public String ratio;  // type=image_progress：目标图片比例（如 1:1 / 16:9）
        public List<String> options; // type=ask_card：AI 提问卡候选选项
    }

    /** 对话自动压缩摘要（上下文整理用，本地库） */
    public static class CompactSummary {
        public long convId;
        public String summary;
        public long lastMsgId;   // 摘要覆盖到的最后一条 messages.id
    }

    /** 记忆库条目：AI 跨对话记住的长期事实 / 用户偏好 / 项目约定 */
    public static class Memory {
        public long id;
        public String content;      // 记忆正文（一句到数句）
        public String category;     // 分类：偏好 / 身份 / 事实 / 约定 / 其他
        public String source;       // 来源 convId 或 "manual"
        public long createdAt;
        public long updatedAt;
        public int hitCount;        // 被注入次数（用于按热度排序）
    }

    /** 知识库条目：用户导入/录入的知识，对话时按关键词检索注入 */
    public static class Knowledge {
        public long id;
        public String title;        // 标题
        public String content;      // 正文
        public String tags;         // 标签（逗号分隔）
        public long createdAt;
        public long updatedAt;
        public int hitCount;
    }
}
