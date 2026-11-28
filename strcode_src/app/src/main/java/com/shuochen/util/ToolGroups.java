package com.shuochen.util;

import java.util.HashMap;
import java.util.Map;

/**
 * AI 本地工具的功能分组（单一真相源）。
 * 供工具管理页（分类卡片）与配置层（分组总开关）共用。
 * 每个工具恰好属于一个分组；分组列表与 tools.json 一一对应。
 */
public final class ToolGroups {

 /** 分组元数据：id、中文名、所含工具名 */
 public static final class Group {
 public final String id;
 public final String name;
 public final String[] tools;

 Group(String id, String name, String tools) {
 this.id = id;
 this.name = name;
 this.tools = tools.split(" ");
 }
 }

 public static final Group[] GROUPS = {
 new Group("file", "文件管理",
 "write_file read_file list_files edit_file "
 + " "
 + " "),
 new Group("shell", "终端命令",
 "workspace_shell workspace_read_file workspace_write_file workspace_edit_file "
 + "workspace_shell_status workspace_shell_close workspace_mkdir workspace_list"),
 new Group("net", "联网下载",
 "download_url fetch_url_text http_get check_url get_http_headers"),
 new Group("text", "文本处理",
 " "
 + " json_to_csv csv_to_json "),
 new Group("math", "数学计算", "calculate unit_convert "),
 new Group("time", "时间日期", "get_time "),
 new Group("ai", "AI 与工程",
 "generate_image local_image get_tools run_tests verify design_arch semantic_search_code parallel_execute ask_user"),
 new Group("memory", "记忆与知识库",
 "memory_add memory_search memory_delete memory_get memory_update "
 + "knowledge_add knowledge_search knowledge_delete knowledge_get knowledge_update"),
 };

 private static final Map<String, String> TOOL_TO_GROUP = new HashMap<>();
 static {
 for (Group g : GROUPS) {
 for (String t : g.tools) TOOL_TO_GROUP.put(t, g.id);
 }
 }

 /** 工具所属分组 id，未登记返回 null */
 public static String groupOf(String toolName) {
 return toolName == null ? null : TOOL_TO_GROUP.get(toolName);
 }

 public static Group findGroup(String groupId) {
 if (groupId == null) return null;
 for (Group g : GROUPS) if (g.id.equals(groupId)) return g;
 return null;
 }

 private ToolGroups() {}
}
