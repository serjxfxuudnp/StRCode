package com.shuochen.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

import com.shuochen.R;
import com.shuochen.local.QqBot;
import com.shuochen.ui.QqBotActivity;

/**
 * QQ 机器人常驻服务：
 * 启用后在后台维持 WebSocket 长连接，保证退出 App 后仍能收发 QQ 消息。
 * 通知渠道为低优先级，可点进 QQ 机器人设置页查看状态。
 */
public class QqBotService extends Service {

    private static final String CHANNEL_ID = "qqbot_running";
    private static final int NOTIF_ID = 2002;

    /** 启动（幂等） */
    public static void start(Context c) {
        try {
            Intent i = new Intent(c, QqBotService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
        } catch (Exception ignored) {
        }
    }

    /** 停止（幂等） */
    public static void stop(Context c) {
        try {
            c.stopService(new Intent(c, QqBotService.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            createChannel();
            startForeground(NOTIF_ID, buildNotification());
        } catch (Exception e) {
            // 前台通知起不来时不反复重启，交由用户手动重开
            stopSelf();
            return START_NOT_STICKY;
        }
        QqBot.start(this);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        QqBot.stop(this);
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
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "QQ机器人", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("QQ 机器人后台长连接");
                nm.createNotificationChannel(ch);
            }
        } catch (Exception ignored) {
        }
    }

    private Notification buildNotification() {
        Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Intent open = new Intent(this, QqBotActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                android.os.Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return b.setSmallIcon(R.drawable.ic_stat_terminal)
                .setContentTitle("QQ机器人运行中")
                .setContentText("正在接收 QQ 消息并自动回复")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }
}
