package com.shuochen;

import android.app.Application;

import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;

public class App extends Application {
    /** 把未捕获异常：写 logcat + 落盘 crash_*.log + 写入 SharedPreferences，供下次启动弹窗展示（无 adb 环境也能拿到堆栈） */
    private void logUncaughtExceptions() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            android.util.Log.e("Shuochen-Crash", "未捕获异常 thread=" + t.getName(), e);
            String stack;
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            stack = sw.toString();
            try {
                String stamp = String.valueOf(System.currentTimeMillis());
                String content = "App: " + getPackageName() + "\ntime: " + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date()) + "\nthread=" + t.getName() + "\n" + stack;
                java.io.File dir = new java.io.File(getExternalFilesDir(null), "crash");
                if (!dir.exists()) dir.mkdirs();
                java.io.File f = new java.io.File(dir, "crash_" + stamp + ".log");
                java.io.FileWriter w = new java.io.FileWriter(f);
                w.write(content);
                w.close();
                // 同步写一份到公共下载目录（Download/ShuochCrash/），无 adb 环境也能用文件管理器/日志工具取到
                try {
                    java.io.File pub = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "ShuochCrash");
                    if (!pub.exists()) pub.mkdirs();
                    java.io.File pf = new java.io.File(pub, "crash_" + stamp + ".log");
                    java.io.FileWriter pw = new java.io.FileWriter(pf);
                    pw.write(content);
                    pw.close();
                } catch (Exception ignoredPub) { }
            } catch (Exception ignored) { }
            try {
                getSharedPreferences("shuochen_crash", MODE_PRIVATE).edit()
                        .putString("last", "thread=" + t.getName() + "\n" + stack)
                        .putLong("at", System.currentTimeMillis())
                        .apply();
            } catch (Exception ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    @Override
    public void onCreate() {
        super.onCreate();
        // 崩溃日志处理必须最先注册：让任何早期初始化异常都能落盘（公共目录 + prefs 弹窗）
        logUncaughtExceptions();
        try {
            T.load(this);
        } catch (Throwable ignored) { }
        // 冷启动清理：进程被杀后 DB 里残留的 running 消息，其后台任务已随进程一起消亡，
        // 绝不能恢复成"生成中"占位（永久卡住）或让发送键处于矛盾的可点态。
        // Application.onCreate 只在进程真正启动时执行一次；此时 LocalEngine 内存任务表必为空，
        // 所以任何 running 都是上次进程遗留 —— 统一标记为 interrupted，由 UI 显示"生成被中断"。
        try {
            com.shuochen.local.LocalStore.get(this).markRunningAsInterrupted();
        } catch (Throwable ignored) { }
        // 主题模式：跟随系统 / 浅色 / 深色（设置页「主题」入口可切换）
        try {
            ThemeUtil.apply(this);
        } catch (Throwable ignored) { }
        // QQ 机器人：已启用且参数完整时恢复后台长连接（默认关闭，不影响其他流程）
        try {
            if (com.shuochen.util.QqBotStore.isEnabled(this)
                    && com.shuochen.util.QqBotStore.isConfigured(this)) {
                com.shuochen.service.QqBotService.start(this);
            }
        } catch (Throwable ignored) { }
        // 终端：首次使用时后台静默安装内置 rootfs（无界面、无提示、无进度），
        // 解压在独立线程进行，不阻塞启动；已安装或正在安装会自动跳过。
        try {
            com.shuochen.util.TerminalManager.installInBackground(this);
        } catch (Throwable ignored) { }
    }
}
