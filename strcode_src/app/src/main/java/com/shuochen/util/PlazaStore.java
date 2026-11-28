package com.shuochen.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.shuochen.api.Api;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 技能广场 / 人格广场：服务端拉取 + 内置兜底 + 本地应用状态。
 *
 * <p>服务端协议见随包 plaza.php 示例：
 * GET https://strcode.stryinl.xyz/plaza.php?type=persona|skill
 * 返回 {ok:true, items:[{id,name,desc,author,icon,version,prompt}]}</p>
 *
 * <p>人格：选用后其 prompt 写入「设置-自定义提示词」（替换式）。
 * 技能：启用后把 prompt 片段追加到自定义提示词之后（叠加式），可多选、可关闭。</p>
 */
public final class PlazaStore {
    private static final String PREFS = "plaza_store";
    private static final String K_ENABLED_SKILLS = "enabled_skills";   // 逗号分隔的技能 id
    private static final String K_SKILL_PROMPTS = "skill_prompts";     // id=prompt 用 \u0001 分隔的基础编码
    private static final String K_PERSONA_NAME = "persona_name";       // 当前人格名（仅展示用）

    /** 广场接口：与更新接口同域名 */
    public static String url(String type) {
        return "https://strcode.stryinl.xyz/plaza.php?type="
                + ("skill".equals(type) ? "skill" : "persona");
    }

    private PlazaStore() {}

    public static final class Item {
        public String id = "";
        public String name = "";
        public String desc = "";
        public String author = "";
        public String icon = "";
        public String version = "";
        public String prompt = "";

        static Item from(JsonObject o) {
            Item it = new Item();
            it.id = str(o, "id");
            it.name = str(o, "name");
            it.desc = str(o, "desc");
            it.author = str(o, "author");
            it.icon = str(o, "icon");
            it.version = str(o, "version");
            it.prompt = str(o, "prompt");
            return it;
        }

        private static String str(JsonObject o, String k) {
            try {
                if (!o.has(k) || o.get(k).isJsonNull()) return "";
                return o.get(k).getAsString();
            } catch (Exception e) {
                return "";
            }
        }
    }

    public interface ListCb {
        void onOk(List<Item> items, boolean offline);
        void onErr(String msg);
    }

    /** 拉取广场：全部来自服务端；失败/空时用上次缓存，无缓存则空列表 */
    public static void load(final Context c, final String type, final ListCb cb) {
        Api.getPublic(c, url(type), new Api.Cb() {
            @Override public void onOk(JsonObject o) {
                try {
                    List<Item> list = new ArrayList<>();
                    if (o.has("ok") && o.get("ok").getAsBoolean() && o.has("items")
                            && o.get("items").isJsonArray()) {
                        JsonArray arr = o.getAsJsonArray("items");
                        for (JsonElement e : arr) {
                            if (e.isJsonObject()) {
                                Item it = Item.from(e.getAsJsonObject());
                                if (!it.name.isEmpty()) list.add(it);
                            }
                        }
                    }
                    if (list.isEmpty()) {
                        List<Item> cached = readCache(c, type);
                        cb.onOk(cached == null ? new ArrayList<Item>() : cached, true);
                    } else {
                        // 服务端成功：缓存到本地，离线时展示上次内容
                        cache(c, type, o.getAsJsonArray("items").toString());
                        cb.onOk(list, false);
                    }
                } catch (Exception e) {
                    List<Item> cached = readCache(c, type);
                    cb.onOk(cached == null ? new ArrayList<Item>() : cached, true);
                }
            }
            @Override public void onErr(String msg) {
                List<Item> cached = readCache(c, type);
                cb.onOk(cached == null ? new ArrayList<Item>() : cached, true);
            }
        });
    }

    // ==================== 本地应用状态 ====================

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 已启用技能 id 集合 */
    public static Set<String> enabledSkillIds(Context c) {
        Set<String> out = new LinkedHashSet<>();
        String v = sp(c).getString(K_ENABLED_SKILLS, "");
        if (v == null || v.isEmpty()) return out;
        for (String s : v.split(",")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }

    public static boolean isSkillEnabled(Context c, String id) {
        return enabledSkillIds(c).contains(id);
    }

    /** 读取已缓存的技能 prompt（启用时用），key 存 "id|prompt" */
    public static String cachedSkillPrompt(Context c, String id) {
        String all = sp(c).getString(K_SKILL_PROMPTS, "");
        if (all == null || all.isEmpty()) return "";
        for (String pair : all.split("\u0001")) {
            int p = pair.indexOf('|');
            if (p > 0 && pair.substring(0, p).equals(id)) return pair.substring(p + 1);
        }
        return "";
    }

    private static void cacheSkillPrompt(Context c, String id, String prompt) {
        String all = sp(c).getString(K_SKILL_PROMPTS, "");
        List<String> pairs = new ArrayList<>();
        if (all != null && !all.isEmpty()) {
            for (String pair : all.split("\u0001")) {
                int p = pair.indexOf('|');
                if (p <= 0 || !pair.substring(0, p).equals(id)) pairs.add(pair);
            }
        }
        pairs.add(id + "|" + prompt);
        StringBuilder sb = new StringBuilder();
        for (String pair : pairs) {
            if (sb.length() > 0) sb.append('\u0001');
            sb.append(pair);
        }
        sp(c).edit().putString(K_SKILL_PROMPTS, sb.toString()).apply();
    }

    /** 切换技能启用：返回是否处于启用态 */
    public static boolean toggleSkill(Context c, Item it) {
        Set<String> ids = enabledSkillIds(c);
        boolean enable = !ids.contains(it.id);
        if (enable) {
            ids.add(it.id);
            cacheSkillPrompt(c, it.id, it.prompt);
        } else {
            ids.remove(it.id);
        }
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        sp(c).edit().putString(K_ENABLED_SKILLS, sb.toString()).apply();
        return enable;
    }

    /** 应用人格：把人格 prompt 写入自定义提示词（替换式），并记录人格名 */
    public static void applyPersona(Context c, Item it) {
        Config.setSystemPrompt(c, it.prompt);
        sp(c).edit().putString(K_PERSONA_NAME, it.name).apply();
    }

    public static String currentPersonaName(Context c) {
        return sp(c).getString(K_PERSONA_NAME, "");
    }

    /** 拼装最终 system 提示词：人格/自定义打底 + 已启用技能片段叠加 */
    public static String buildSystemPrompt(Context c) {
        String base = Config.getSystemPrompt(c);
        Set<String> ids = enabledSkillIds(c);
        if (ids.isEmpty()) return base;
        StringBuilder sb = new StringBuilder(base == null ? "" : base);
        for (String id : ids) {
            String p = cachedSkillPrompt(c, id);
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("【技能·").append(id).append("】\n").append(p.trim());
        }
        return sb.toString();
    }

    // ==================== 服务端缓存 ====================

    private static void cache(Context c, String type, String json) {
        sp(c).edit().putString("cache_" + type, json).apply();
    }

    private static List<Item> readCache(Context c, String type) {
        String json = sp(c).getString("cache_" + type, "");
        if (json == null || json.isEmpty()) return null;
        try {
            JsonArray arr = com.google.gson.JsonParser.parseString(json).getAsJsonArray();
            List<Item> list = new ArrayList<>();
            for (JsonElement e : arr) if (e.isJsonObject()) list.add(Item.from(e.getAsJsonObject()));
            return list.isEmpty() ? null : list;
        } catch (Exception e) {
            return null;
        }
    }
}
