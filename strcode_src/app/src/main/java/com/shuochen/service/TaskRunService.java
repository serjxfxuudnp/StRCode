package com.shuochen.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;

import com.shuochen.R;
import com.shuochen.util.Notifier;

/**
 * 后台任务前台服务：
 * AI 会话任务执行期间拉起前台通知 + 持有弱唤醒锁，保证切到后台后任务仍能继续跑，
 * 任务结束（引擎 finishEnd）自动停止。
 */
public class TaskRunService extends Service {

    private static final String CHANNEL_ID = "task_running";
    private static final int NOTIF_ID = 2001;
    private static PowerManager.WakeLock wakeLock;

    /** 启动前台服务（引擎任务开始时调用；幂等） */
    public static void start(Context c) {
        try {
            Intent i = new Intent(c, TaskRunService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
            acquireWake(c);
        } catch (Exception ignored) {
        }
    }

    /** 停止前台服务（引擎所有结束路径调用；幂等） */
    public static void stop(Context c) {
        try {
            c.stopService(new Intent(c, TaskRunService.class));
        } catch (Exception ignored) {
        }
        releaseWake();
    }

    private static synchronized void acquireWake(Context c) {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) c.getApplicationContext().getSystemService(POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Shuochen:TaskRun");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(30 * 60 * 1000L); // 单次最长 30 分钟，防泄漏
            }
        } catch (Exception ignored) {
        }
    }

    private static synchronized void releaseWake() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Notifier.ensureChannel(this);
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            createChannel();
            startForeground(NOTIF_ID, buildNotification());
        } catch (Exception e) {
            // 前台通知起不来就退出，避免反复重启
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        releaseWake();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "后台任务", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("AI 后台执行任务时的提示");
                nm.createNotificationChannel(ch);
            }
        } catch (Exception ignored) {
        }
    }

    private Notification buildNotification() {
        Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_stat_terminal)
                .setContentTitle("任务执行中")
                .setContentText("AI 正在后台执行任务，完成后会通知你")
                .setOngoing(true)
                .build();
    }
}