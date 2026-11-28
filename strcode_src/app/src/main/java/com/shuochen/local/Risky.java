package com.shuochen.local;

import java.util.regex.Pattern;

/**
 * AI 终端命令高危静态检测：命中任一规则返回说明文字，否则返回 null。
 * 命中后由 LocalTools 在真正执行前弹出确认卡，用户同意才放行。
 * 检测策略：宁可漏（相对路径、工作区内的删除等不动），不可频繁误拦截（会打断 AI 干活）。
 */
public final class Risky {

    /** 命中即高危的命令模式（按序组合匹配，空格折叠为单空格后检测） */
    private static final Pattern[] PATTERNS = new Pattern[]{
            // 1. 删除根目录：rm -rf /、rm -rf /*
            Pattern.compile("\\brm\\s+(-[a-zA-Z]*[rf][a-zA-Z]*\\s*)+/\\s*(\\*|$|&{2}|\\|)"),
            // 2. 删除系统绝对路径：rm -rf /etc、rm -rf /usr/bin
            Pattern.compile("\\brm\\s+(-[a-zA-Z]*[rf][a-zA-Z]*\\s*)+/(bin|boot|etc|dev|proc|sys|usr|var|root|system|data)(/|\\s|$)"),
            // 3. 格式化 / 分区
            Pattern.compile("\\b(mkfs(\\.\\w+)?|fdisk|parted|cfdisk|sfdisk)\\b"),
            // 4. 直接写块设备
            Pattern.compile("\\bdd\\b[^|&]*(/dev/(sd|mmcblk|nvme|block))"),
            Pattern.compile("(^|[^>])>\\s*/dev/(sd|mmcblk|nvme)"),
            // 5. fork bomb
            Pattern.compile(":\\s*\\(\\s*\\)\\s*\\{"),
            // 6. 关机 / 重启 / 切换运行级
            Pattern.compile("\\b(shutdown|poweroff|reboot|halt|init\\s+[06])\\b"),
            // 7. 远程脚本管道直接执行
            Pattern.compile("\\b(curl|wget)\\b[^|&\\n]*\\|\\s*(sudo\\s+)?(sh|bash|zsh)\\b"),
            // 8. 覆盖系统配置文件
            Pattern.compile("\\b(echo|cat|tee|dd)\\b[^>]*>\\s*/(etc|usr|bin|boot|var|root)/"),
            // 9. 递归修改根目录权限/属主
            Pattern.compile("\\bch(own|mod)\\s+(-[a-zA-Z]*R[a-zA-Z]*\\s*)+[^ ]*/\\s*($|&{2}|\\|)"),
            // 10. --no-preserve-root 变体（配合 rm 删除系统根，前面规则因 / 后跟选项而漏网）
            Pattern.compile("--no-preserve-root"),
            // 11. rm 带 -r/-R/-f 删除任意目标（含相对路径 rm -rf .、rm -rf *、rm -rf ~、rm -rf /tmp/xx、rm -f 文件等）
            Pattern.compile("\\brm\\s+(-[a-zA-Z]*[rRfF][a-zA-Z]*\\s*)+"),
            Pattern.compile("\\brm\\s+(--recursive|--force)(\\s|$)"),
            // 12. 进程杀伤：kill -9 / pkill / killall
            Pattern.compile("\\b(pkill|killall)\\b"),
            Pattern.compile("\\bkill\\s+-\\s*[a-zA-Z0-9]*9[a-zA-Z0-9]*"),
            // 13. 挂载/卸载文件系统
            Pattern.compile("\\b(mount|umount|unmount)\\b"),
            // 14. 防火墙规则变更
            Pattern.compile("\\biptables\\b"),
            Pattern.compile("\\bnft\\b\\s+.*\\b(flush|add|delete|replace|rename|insert)\\b"),
            // 15. 递归权限清零/递归改权（chmod -R / chmod -R000 等，任意目标）
            Pattern.compile("\\bchmod\\s+(-[a-zA-Z]*R[a-zA-Z]*\\s*)+"),
            // 16. cd 拼接整目录删除双保险
            Pattern.compile("\\bcd\\s+\\S+\\s*(&&|;)\\s*rm\\b"),
    };

    private Risky() {
    }

    /** 检测命令是否高危；命中返回风险描述，安全返回 null */
    public static String check(String command) {
        if (command == null || command.isEmpty()) return null;
        String joined = command.replaceAll("\\s+", " ").trim();
        // 多行命令逐行检测，避免一条长命令把后续无关内容卷进来
        String[] lines = joined.split("(;|&&|\\|\\|)");
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            for (Pattern p : PATTERNS) {
                if (p.matcher(t).find()) return "高危命令，执行前需你确认";
            }
        }
        return null;
    }
}