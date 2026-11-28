package com.shuochen.util;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.shuochen.R;
import com.shuochen.ui.MainActivity;

/**
 * 通知工具：任务完成提醒。文案固定为 任务{对话名称}已完成（不含括号）。
 */
public final class Notifier {

    public static final String CHANNEL_DONE = "task_done";
    private static final int NOTIF_ID_TASK_DONE = 3001;

    private Notifier() {}

    /** 创建任务完成通知渠道（幂等） */
    public static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL_DONE) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_DONE, "任务完成提醒", NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("AI 后台任务完成后提醒");
                nm.createNotificationChannel(ch);
            }
        } catch (Exception ignored) {
        }
    }

    /** 弹任务完成通知：标题与正文均为 任务{对话名称}已完成 */
    public static void notifyTaskDone(Context c, String convTitle) {
        try {
            // Android 13+ 未授予通知权限时静默跳过，避免 SecurityException
            if (Build.VERSION.SDK_INT >= 33 &&
                    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            ensureChannel(c);
            String t = (convTitle == null || convTitle.trim().isEmpty()) ? "任务" : convTitle.trim();
            String text = "任务" + t + "已完成";
            post(c, text, text, 0);
        } catch (Exception ignored) {
        }
    }

    /** 弹任务开始通知：任务{名称}已开始（受"任务进行时通知"开关控制） */
    public static void notifyTaskStart(Context c, String taskName) {
        try {
            if (Build.VERSION.SDK_INT >= 33 &&
                    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            ensureChannel(c);
            String t = (taskName == null || taskName.trim().isEmpty()) ? "任务" : taskName.trim();
            String text = "任务「" + t + "」已开始";
            post(c, text, "AI 正在后台执行，请稍候", 1);
        } catch (Exception ignored) {
        }
    }

    private static void post(Context c, String title, String text, int seed) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, seed, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_stat_terminal)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(3001 + seed, b.build());
    }
}